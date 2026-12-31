package dev.pocket;

import java.io.*;
import java.nio.file.*;
import java.util.*;
import javax.imageio.ImageIO;
import javax.sound.sampled.AudioSystem;
import static java.nio.file.StandardWatchEventKinds.*;

/** Profile-local folder changes and explicit drops. No network transfers or file launches. */
final class LiveImports implements AutoCloseable {
    private WatchService watcher;
    private final Map<Path,Long> pending=new LinkedHashMap<>();
    private volatile String status="";
    private volatile boolean busy;
    private long next;
    private boolean musicDirty;
    private static Path local(Path root,String name)throws IOException{
        Path dir=Files.createDirectories(root.resolve(name));
        if(!Files.isDirectory(dir,LinkOption.NOFOLLOW_LINKS)||!dir.toRealPath().equals(root.toRealPath().resolve(name)))
            throw new IOException("Not a local media directory");
        return dir;
    }
    void start(Path root){
        try{
            Files.createDirectories(root);
            watcher=root.getFileSystem().newWatchService();
            root.register(watcher,ENTRY_CREATE,ENTRY_MODIFY,ENTRY_DELETE);
            for(String sub:List.of("photos","music","videos")){
                try{local(root,sub).register(watcher,ENTRY_CREATE,ENTRY_MODIFY,ENTRY_DELETE);}
                catch(IOException ignored){}
            }
        }catch(IOException|UnsupportedOperationException e){status="Folder monitoring unavailable";}
    }
    void tick(Phone p){
        if(!status.isEmpty()){p.info(status);status="";}
        if(musicDirty&&!p.music.scanning()){musicDirty=false;p.music.refresh();}
        if(watcher==null||p.now<next)return;
        next=p.now+250;
        WatchKey key;
        while((key=watcher.poll())!=null){
            Path dir=(Path)key.watchable();
            for(var event:key.pollEvents()){
                if(event.kind()==OVERFLOW){musicDirty=true;p.album.io.execute(p.recorder::refresh);continue;}
                Path file=dir.resolve((Path)event.context());
                if(dir.equals(p.album.dir)&&!file.getFileName().toString().equals("wallpaper.png"))continue;
                pending.put(file,p.now+500);
            }
            key.reset();
        }
        boolean videos=false;
        for(var it=pending.entrySet().iterator();it.hasNext();){
            var e=it.next();
            if(e.getValue()>p.now)continue;
            it.remove();
            Path f=e.getKey(),dir=f.getParent();
            if(dir.equals(p.album.dir))p.album.io.execute(p.album::reload);
            else if(dir.endsWith("music"))musicDirty=true;
            else if(dir.endsWith("videos"))videos=true;
            else if(f.toString().endsWith(".png"))p.album.io.execute(()->{
                try{p.album.updatePhoto(f);}catch(IOException|RuntimeException ignored){}
            });
        }
        if(videos)p.album.io.execute(p.recorder::refresh);
    }
    void add(Phone p,List<Path> paths){
        if(paths.isEmpty())return;
        if(busy||paths.size()>16){p.info(busy?"Import in progress":"Drop up to 16 files");return;}
        busy=true;
        var batch=List.copyOf(paths);
        p.info("Importing local files…");
        p.album.io.execute(()->{
            int count=0;
            try{
                for(Path source:batch){
                    try{copy(p.album.dir,source);count++;}
                    catch(Exception ignored){}
                }
                status=count==0?"No supported files found":"Imported "+count+" of "+batch.size()+" files";
            }finally{busy=false;}
        });
    }
    static Path copy(Path root,Path source)throws Exception{
        if(!Files.isRegularFile(source,LinkOption.NOFOLLOW_LINKS))throw new IOException();
        String name=source.getFileName().toString();
        int dot=name.lastIndexOf('.');
        if(dot<=0)throw new IOException();
        String ext=name.substring(dot).toLowerCase(Locale.ROOT);
        boolean photo=Set.of(".png",".jpeg",".jpg").contains(ext),video=ext.equals(".avi");
        if(!photo&&!video&&!MusicUI.extension(source))throw new IOException();
        long size=Files.size(source);
        if(size<=0||size>(photo?32L<<20:video?MjpegAvi.MAX_BYTES:MusicUI.MAX_AUDIO_BYTES))throw new IOException();
        Path dir=local(root,photo?"photos":video?"videos":"music");
        if(Files.isSameFile(source.toAbsolutePath().getParent(),dir))throw new IOException();
        String target=photo?System.currentTimeMillis()+"-"+UUID.randomUUID()+".png":name.substring(0,dot)+ext;
        Path dest=dir.resolve(target);
        if(Files.exists(dest,LinkOption.NOFOLLOW_LINKS))dest=dir.resolve(name.substring(0,dot)+"-"+UUID.randomUUID()+ext);
        Path tmp=Files.createTempFile(dir,".import-",video?".avi":".tmp");
        try{
            if(photo){
                var image=Album.read(source);
                if(image==null||!ImageIO.write(image,"png",tmp.toFile()))throw new IOException();
            }else{
                try(var in=Files.newInputStream(source,LinkOption.NOFOLLOW_LINKS);var out=Files.newOutputStream(tmp)){
                    byte[] buffer=new byte[65536];long left=size;
                    while(left>0){int n=in.read(buffer,0,(int)Math.min(buffer.length,left));if(n<0)throw new EOFException();out.write(buffer,0,n);left-=n;}
                }
                if(video){try(var clip=new VideoPlayer.Clip(tmp)){}}
                else AudioSystem.getAudioFileFormat(tmp.toFile());
            }
            return Files.move(tmp,dest);
        }finally{Files.deleteIfExists(tmp);}
    }
    public void close(){if(watcher!=null)try{watcher.close();}catch(IOException ignored){}}
}
