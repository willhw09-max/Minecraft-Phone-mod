package dev.pocket;

import java.awt.*;
import java.awt.image.BufferedImage;
import java.io.*;
import java.nio.file.*;
import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.List;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;
import javax.imageio.*;
import javax.imageio.stream.MemoryCacheImageOutputStream;

/** Local, video-only camera recorder. One bounded producer queue and one JPEG/AVI worker. */
final class VideoRecorder implements AutoCloseable {
    static final int FPS=Refresh.PHONE_FPS;
    private static final int MAX_FRAMES=FPS*600;
    private static final int QUEUE=6;
    private final Path directory;
    private final AtomicReference<Result> result=new AtomicReference<>();
    private volatile Session current;
    private volatile List<Path> clips=List.of();
    private long ids;
    record Result(Path path,int frames,int dropped,String error){}
    private record Frame(long time,BufferedImage image){}
    private static final class Session {
        final long id,started;
        final int width,height;
        final ArrayBlockingQueue<Frame> queue=new ArrayBlockingQueue<>(QUEUE);
        final AtomicInteger dropped=new AtomicInteger();
        volatile boolean accepting=true;
        volatile long stopped;
        Thread thread;
        Session(long id,int width,int height,long started){this.id=id;this.width=width;this.height=height;this.started=started;}
    }
    VideoRecorder(Path directory){
        this.directory=directory;
        Thread.startVirtualThread(this::refresh);
    }
    List<Path> clips(){return clips;}
    private synchronized void refresh(){
        try{
            Files.createDirectories(directory);
            try(var paths=Files.list(directory)){
                clips=paths.filter(p->Files.isRegularFile(p,LinkOption.NOFOLLOW_LINKS)&&p.getFileName().toString().endsWith(".avi"))
                    .sorted(Comparator.comparing((Path p)->p.getFileName().toString()).reversed()).limit(100).toList();
            }
        }catch(IOException ignored){}
    }
    synchronized boolean start(int width,int height,long time){
        if(current!=null||width<1||height<1||width>1920||height>1920)return false;
        Session s=new Session(++ids,width,height,time);
        current=s;
        s.thread=Thread.ofPlatform().daemon().name("Pocket video writer").start(()->write(s));
        return true;
    }
    long session(){Session s=current;return s!=null&&s.accepting?s.id:-1;}
    boolean active(){return session()>=0;}
    boolean busy(){return current!=null;}
    long elapsed(long now){Session s=current;return s==null?0:Math.max(0,((s.accepting?now:s.stopped)-s.started)/1_000_000_000L);}
    Result poll(){return result.getAndSet(null);}
    synchronized void stop(){
        Session s=current;
        if(s!=null&&s.accepting){s.stopped=System.nanoTime();s.accepting=false;}
    }
    synchronized void submit(long session,long time,BufferedImage image){
        Session s=current;
        if(s==null||!s.accepting||s.id!=session||image==null)return;
        Frame f=new Frame(time,image);
        if(!s.queue.offer(f)){s.queue.poll();s.dropped.incrementAndGet();s.queue.offer(f);}
    }
    private static byte[] jpeg(BufferedImage image,BufferedImage rgb,ImageWriter writer)throws IOException{
        Graphics2D g=rgb.createGraphics();
        try{g.setColor(Color.BLACK);g.fillRect(0,0,rgb.getWidth(),rgb.getHeight());
            double scale=Math.max((double)rgb.getWidth()/image.getWidth(),(double)rgb.getHeight()/image.getHeight());
            int w=(int)Math.ceil(image.getWidth()*scale),h=(int)Math.ceil(image.getHeight()*scale);
            g.setRenderingHint(RenderingHints.KEY_INTERPOLATION,RenderingHints.VALUE_INTERPOLATION_BILINEAR);
            g.drawImage(image,(rgb.getWidth()-w)/2,(rgb.getHeight()-h)/2,w,h,null);
        }finally{g.dispose();}
        ByteArrayOutputStream bytes=new ByteArrayOutputStream(64*1024);
        try(var out=new MemoryCacheImageOutputStream(bytes)){
            writer.setOutput(out);
            var param=writer.getDefaultWriteParam();
            param.setCompressionMode(ImageWriteParam.MODE_EXPLICIT);param.setCompressionQuality(.80f);
            writer.write(null,new IIOImage(rgb,null,null),param);out.flush();
        }finally{writer.reset();}
        return bytes.toByteArray();
    }
    private void write(Session s){
        Path temp=null,finalPath=null;
        int count=0;String error="";boolean capped=false;
        ImageWriter encoder=null;
        try{
            Files.createDirectories(directory);
            String name="Pocket-"+LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss-SSS"))+"-"+UUID.randomUUID().toString().substring(0,8)+".avi";
            finalPath=directory.resolve(name);
            temp=Files.createTempFile(directory,"pocket-video-",".part");
            var writers=ImageIO.getImageWritersByFormatName("jpeg");
            if(!writers.hasNext())throw new IOException("JPEG encoder unavailable");
            encoder=writers.next();
            BufferedImage rgb=new BufferedImage(s.width,s.height,BufferedImage.TYPE_INT_RGB);
            try(MjpegAvi avi=new MjpegAvi(temp,s.width,s.height,FPS)){
                byte[] previous=null;long first=0,last=0;
                while(s.accepting||!s.queue.isEmpty()){
                    Frame frame=s.queue.poll(100,TimeUnit.MILLISECONDS);
                    if(frame==null){
                        if(s.accepting&&System.nanoTime()-Math.max(s.started,last)>5_000_000_000L){
                            s.accepting=false;s.stopped=System.nanoTime();error="Camera stopped producing frames";
                        }
                        continue;
                    }
                    if(first==0)first=frame.time;
                    if(frame.time<last)continue;
                    last=frame.time;
                    int target=(int)Math.clamp(Math.round((frame.time-first)*FPS/1_000_000_000.0),0,MAX_FRAMES);
                    if(target>=MAX_FRAMES){capped=true;break;}
                    if(target<avi.frames())continue;
                    while(previous!=null&&avi.frames()<target){
                        if(!avi.canWrite(previous)){capped=true;break;}
                        avi.frame(previous);
                    }
                    if(capped)break;
                    byte[] encoded=jpeg(frame.image,rgb,encoder);
                    if(!avi.canWrite(encoded)){capped=true;break;}
                    avi.frame(encoded);previous=encoded;
                }
                count=avi.frames();
            }
            s.accepting=false;
            if(count==0){if(error.isEmpty())error="No camera frames recorded";}
            else{
                try{Files.move(temp,finalPath,StandardCopyOption.ATOMIC_MOVE);}
                catch(AtomicMoveNotSupportedException e){Files.move(temp,finalPath);}
                temp=null;
                if(capped)error="Recording limit reached";
                refresh();
            }
        }catch(IOException|InterruptedException|RuntimeException ex){error="Could not save video: "+ex.getClass().getSimpleName();finalPath=null;}
        finally{
            if(encoder!=null)encoder.dispose();
            if(temp!=null)try{Files.deleteIfExists(temp);}catch(IOException ignored){}
            s.accepting=false;s.queue.clear();
            synchronized(this){
                if(current==s)current=null;
                result.set(new Result(count>0?finalPath:null,count,s.dropped.get(),error));
            }
        }
    }
    @Override public void close(){
        stop();Session s=current;
        if(s!=null)try{s.thread.join(5000);}catch(InterruptedException ex){Thread.currentThread().interrupt();}
    }
}