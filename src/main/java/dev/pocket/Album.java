package dev.pocket;

import java.awt.image.BufferedImage;
import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;
import javax.imageio.*;
import javax.imageio.stream.ImageInputStream;

final class Album implements AutoCloseable {
    final Path dir;
    final Properties prefs=new Properties();
    final List<BufferedImage> pics=new CopyOnWriteArrayList<>();
    final Map<BufferedImage,Path> photoPaths=Collections.synchronizedMap(new WeakHashMap<>());
    final ExecutorService io=Executors.newSingleThreadExecutor(r->Thread.ofPlatform().daemon().name("Pocket storage").unstarted(r));
    volatile String error="";
    volatile BufferedImage custom;
    Album(Path dir) {
        this.dir=dir;
        try{
            Files.createDirectories(dir.resolve("photos"));
            if(Files.exists(dir.resolve("phone.properties")))
                try(InputStream in=Files.newInputStream(dir.resolve("phone.properties"))){prefs.load(in);}
        }catch(Exception e){error="Could not read phone settings";}
        io.execute(()->{
            reload();
            try(var stream=Files.list(dir.resolve("photos"))){
                for(Path file:stream.filter(p->p.getFileName().toString().endsWith(".png")).sorted(Comparator.reverseOrder()).limit(72).toList()){
                    try{BufferedImage b=read(file);if(b!=null){photoPaths.put(b,file);if(!keep(b,false))break;}}catch(IOException ignored){}
                }
            }catch(IOException e){error="Can't read photo folder";}
        });
    }
    void reload(){
        try{
            Path file=dir.resolve("wallpaper.png");
            custom=Files.exists(file)?read(file):null;
        }catch(Exception e){error="Could not load wallpaper.png";}
    }
    private BufferedImage read(Path path)throws IOException{
        try(ImageInputStream stream=ImageIO.createImageInputStream(path.toFile())){
            if(stream==null)return null;
            var readers=ImageIO.getImageReaders(stream);
            if(!readers.hasNext())return null;
            ImageReader r=readers.next();
            try{
                r.setInput(stream);
                int w=r.getWidth(0),h=r.getHeight(0);if(w<=0||h<=0||w>8192||h>8192||(long)w*h>32_000_000)return null;
                var p=r.getDefaultReadParam();int sample=Math.max(1,(Math.max(w,h)+1279)/1280);
                p.setSourceSubsampling(sample,sample,0,0);
                return r.read(0,p);
            }finally{r.dispose();}
        }
    }
    String get(String k,String fallback){return prefs.getProperty(k,fallback);}
    boolean yes(String k){return Boolean.parseBoolean(get(k,"false"));}
    void set(String key,Object value){
        prefs.setProperty(key,String.valueOf(value));var snap=(Properties)prefs.clone();
        io.execute(()->{
            try{
                Path tmp=dir.resolve("phone.properties.tmp");
                try(OutputStream out=Files.newOutputStream(tmp)){snap.store(out,"Pocket phone");}
                replace(tmp,dir.resolve("phone.properties"));
            }catch(IOException e){error="Could not save settings";}
        });
    }
    void replace(Path a,Path b)throws IOException{
        try{Files.move(a,b,StandardCopyOption.REPLACE_EXISTING,StandardCopyOption.ATOMIC_MOVE);}
        catch(AtomicMoveNotSupportedException e){Files.move(a,b,StandardCopyOption.REPLACE_EXISTING);}
    }
    // Cap decoded memory independently from the user's on-disk originals.
    private synchronized boolean keep(BufferedImage image,boolean newest){
        if(newest)pics.add(0,image);else pics.add(image);
        long pixels=0;
        for(int i=0;i<pics.size();i++){
            BufferedImage b=pics.get(i);
            pixels+=(long)b.getWidth()*b.getHeight();
            if(i>=72||pixels>24_000_000L){
                while(pics.size()>i)pics.removeLast();
                return false;
            }
        }
        return true;
    }
    Path pathOf(BufferedImage image){return photoPaths.get(image);}
    void restored(Path path,BufferedImage image){photoPaths.put(image,path);keep(image,true);}
    // The UI can only remove an exact local camera-roll or vault file, never an
    // arbitrary path, wallpaper, linked file, or another folder's contents.
    static Path checkedMedia(Path root,String folder,Path candidate,String suffix)throws IOException{
        Path directory=root.resolve(folder).toAbsolutePath().normalize();
        Path file=candidate.toAbsolutePath().normalize();
        if(!directory.equals(file.getParent())||!file.getFileName().toString().endsWith(suffix)||
            !Files.isDirectory(directory,LinkOption.NOFOLLOW_LINKS)||
            !directory.toRealPath().equals(root.toRealPath().resolve(folder))||
            !Files.isRegularFile(file,LinkOption.NOFOLLOW_LINKS))throw new IOException("Local media is unavailable");
        return file;
    }
    void delete(BufferedImage image,Path expected)throws IOException{
        Path actual=pathOf(image);
        if(actual==null||!actual.equals(expected)||!pics.contains(image))throw new IOException("Photo selection changed");
        Files.delete(checkedMedia(dir,"photos",actual,".png"));
        pics.remove(image);photoPaths.remove(image);
    }
    void save(BufferedImage image,boolean wallpaper){
        Path path=dir.resolve(wallpaper?"wallpaper.png":"photos/"+System.currentTimeMillis()+"-"+UUID.randomUUID()+".png");
        if(wallpaper)custom=image;
        else{photoPaths.put(image,path);keep(image,true);}
        io.execute(()->{
            try{

                Path temp=path.resolveSibling(path.getFileName()+".tmp");
                ImageIO.write(image,"png",temp.toFile());replace(temp,path);
            }catch(IOException e){error="Could not write image";}
        });
    }
    @Override public void close(){
        io.shutdown();
        try{io.awaitTermination(2,TimeUnit.SECONDS);}catch(InterruptedException e){Thread.currentThread().interrupt();}
    }
}
