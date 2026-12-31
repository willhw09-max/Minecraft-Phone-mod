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
    private final Map<BufferedImage,PhotoDetails> details=Collections.synchronizedMap(new WeakHashMap<>());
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
                    try{
                        if(!Files.isRegularFile(file,LinkOption.NOFOLLOW_LINKS))continue;
                        BufferedImage b=read(file);
                        if(b!=null){
                            PhotoDetails capture=PhotoDetails.read(file);
                            synchronized(this){
                                if(photoPaths.containsValue(file))continue;
                                photoPaths.put(b,file);
                                if(capture!=null)details.put(b,capture);
                                if(!keep(b,false))break;
                            }
                        }
                    }catch(IOException ignored){}
                }
            }catch(IOException e){error="Can't read photo folder";}
        });
    }
    private final Map<BufferedImage,java.nio.file.attribute.FileTime> savedTimes=Collections.synchronizedMap(new WeakHashMap<>());
    void updatePhoto(Path file)throws IOException{
        BufferedImage old=null;
        for(BufferedImage pic:pics)if(file.equals(pathOf(pic))){old=pic;break;}
        if(Files.notExists(file,LinkOption.NOFOLLOW_LINKS)){
            if(old!=null){pics.remove(old);photoPaths.remove(old);details.remove(old);}
            return;
        }
        checkedMedia(dir,"photos",file,".png");
        var modified=Files.getLastModifiedTime(file,LinkOption.NOFOLLOW_LINKS);
        if(old!=null&&modified.equals(savedTimes.get(old)))return;
        BufferedImage image=read(file);
        if(image==null||!Files.isRegularFile(file,LinkOption.NOFOLLOW_LINKS))return;
        savedTimes.put(image,modified);
        if(old!=null){pics.remove(old);photoPaths.remove(old);details.remove(old);}
        photoPaths.put(image,file);
        PhotoDetails capture=PhotoDetails.read(file);
        if(capture!=null)details.put(image,capture);
        keep(image,true);
    }
    void reload(){
        try{
            Path file=dir.resolve("wallpaper.png");
            custom=Files.isRegularFile(file,LinkOption.NOFOLLOW_LINKS)?read(file):null;
        }catch(Exception e){error="Could not load wallpaper.png";}
    }
    static BufferedImage read(Path path)throws IOException{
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
    PhotoDetails detailsOf(BufferedImage image){return details.get(image);}
    void forgetLocation(BufferedImage image,Path path)throws IOException{
        PhotoDetails.remove(path);
        details.remove(image);
    }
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
        Path file=checkedMedia(dir,"photos",actual,".png");
        forgetLocation(image,file);
        Files.delete(file);
        pics.remove(image);photoPaths.remove(image);
    }
    void save(BufferedImage image,boolean wallpaper){
        save(image,wallpaper,null);
    }
    synchronized void save(BufferedImage source,boolean wallpaper,PhotoDetails capture){
        // A chat image or a paused camera can supply the very same object twice.
        // Give every saved entry its own identity so removal never orphans a file.
        BufferedImage image;
        if(!wallpaper&&photoPaths.containsKey(source)){
            image=Display.canvas(source.getWidth(),source.getHeight());
            var g=image.createGraphics();
            try{g.setComposite(java.awt.AlphaComposite.Src);g.drawImage(source,0,0,null);}
            finally{g.dispose();}
        }else image=source;
        Path path=dir.resolve(wallpaper?"wallpaper.png":"photos/"+System.currentTimeMillis()+"-"+UUID.randomUUID()+".png");
        if(wallpaper)custom=image;
        else{photoPaths.put(image,path);if(capture!=null)details.put(image,capture);keep(image,true);}
        io.execute(()->{
            Path temp=null;
            try{
                temp=Files.createTempFile(path.getParent(),"pocket-",".tmp");
                if(!ImageIO.write(image,"png",temp.toFile()))throw new IOException("PNG encoding error");
                replace(temp,path);
                if(!wallpaper)try{savedTimes.put(image,Files.getLastModifiedTime(path));}catch(IOException ignored){}
            }catch(IOException e){
                if(!wallpaper){pics.remove(image);photoPaths.remove(image);details.remove(image);}
                error="Could not write image";return;
            }finally{if(temp!=null)try{Files.deleteIfExists(temp);}catch(IOException ignored){}}
            if(capture!=null&&!wallpaper)try{capture.write(path);}
            catch(IOException e){error="Saved photo without location details";}
        });
    }
    Path exportScreenshot(BufferedImage image)throws IOException{
        Path root=dir.toAbsolutePath().normalize().getParent();
        if(root==null)throw new IOException("No game directory");
        Path folder=root.resolve("screenshots");
        if(!Files.exists(folder,LinkOption.NOFOLLOW_LINKS))Files.createDirectory(folder);
        if(!Files.isDirectory(folder,LinkOption.NOFOLLOW_LINKS)||!folder.toRealPath().equals(root.toRealPath().resolve("screenshots")))
            throw new IOException("Screenshots folder unavailable");
        Path original=pathOf(image);
        if(original!=null)original=checkedMedia(dir,"photos",original,".png");
        Path output=folder.resolve("Pocket-"+UUID.randomUUID()+".png");
        // Preserve full-resolution local captures. Incoming images are encoded from pixels.
        if(original!=null&&detailsOf(image)!=null)Files.copy(original,output);
        else try(var out=Files.newOutputStream(output,StandardOpenOption.CREATE_NEW)){
            if(!ImageIO.write(image,"png",out))throw new IOException("PNG encoding error");
        }
        return output;
    }
    @Override public void close(){
        io.shutdown();
        try{io.awaitTermination(2,TimeUnit.SECONDS);}catch(InterruptedException e){Thread.currentThread().interrupt();}
    }
}
