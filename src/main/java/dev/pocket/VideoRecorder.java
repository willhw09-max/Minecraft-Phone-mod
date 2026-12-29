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

/** Local camera recorder. One bounded producer queue and one JPEG/AVI worker. */
final class VideoRecorder implements AutoCloseable {
    static final int FPS=Refresh.PHONE_FPS;
    private static final int MAX_FRAMES=FPS*600;
    private static final int QUEUE=6;
    private final Path directory;
    private final AtomicReference<Result> result=new AtomicReference<>();
    private volatile Session current;
    private volatile List<Path> clips=List.of();
    private long ids;
    private volatile Thread exporting;
    enum Speed {
        SLOW(FPS,FPS/2,"½×"),NORMAL(FPS,FPS,"1×"),LAPSE(FPS/6,FPS,"6×");
        final int input,output;final String label;
        Speed(int input,int output,String label){this.input=input;this.output=output;this.label=label;}
    }
    record Result(Path path,int frames,int dropped,String error){}
    private record Frame(long time,BufferedImage image){}
    private static final class Session {
        final long id,started;
        final int width,height;
        final Speed speed;
        final CameraAudio audio;
        final ArrayBlockingQueue<Frame> queue=new ArrayBlockingQueue<>(QUEUE);
        final AtomicInteger dropped=new AtomicInteger();
        volatile boolean accepting=true;
        volatile long stopped;
        Thread thread;
        Session(long id,int width,int height,long started,Speed speed,boolean mic){
            this.speed=speed;audio=mic?new CameraAudio():null;this.id=id;this.width=width;this.height=height;this.started=started;}
    }
    VideoRecorder(Path directory){
        this.directory=directory;
        Thread.startVirtualThread(this::refresh);
    }
    List<Path> clips(){return clips;}
    synchronized void refresh(){
        try{
            Files.createDirectories(directory);
            try(var paths=Files.list(directory)){
                clips=paths.filter(p->Files.isRegularFile(p,LinkOption.NOFOLLOW_LINKS)&&p.getFileName().toString().endsWith(".avi"))
                    .sorted(Comparator.comparing((Path p)->p.getFileName().toString()).reversed()).limit(100).toList();
            }
        }catch(IOException ignored){}
    }
    synchronized boolean start(int width,int height,long time){
        return start(width,height,time,Speed.NORMAL,false);
    }
    int captureRate(){Session s=current;return s==null?FPS:s.speed.input;}
    boolean withMic(){Session s=current;return s!=null&&s.accepting&&s.audio!=null;}
    synchronized boolean start(int width,int height,long time,Speed speed,boolean mic){
        if(busy()||speed==null||mic&&speed!=Speed.NORMAL||width<1||height<1||width>1920||height>1920)return false;
        Session s=new Session(++ids,width,height,time,speed,mic);
        current=s;
        s.thread=Thread.ofPlatform().daemon().name("Pocket video writer").start(()->write(s));
        return true;
    }
    long session(){Session s=current;return s!=null&&s.accepting?s.id:-1;}
    boolean active(){return session()>=0;}
    boolean busy(){return current!=null||exporting!=null;}
    long elapsed(long now){Session s=current;return s==null?0:Math.max(0,((s.accepting?now:s.stopped)-s.started)/1_000_000_000L);}
    Result poll(){return result.getAndSet(null);}
    synchronized void stop(){
        Session s=current;
        if(s!=null&&s.accepting){s.stopped=System.nanoTime();s.accepting=false;if(s.audio!=null)s.audio.stop();}
    }
    synchronized void submit(long session,long time,BufferedImage image){
        Session s=current;
        if(s==null||!s.accepting||s.id!=session||image==null)return;
        Frame f=new Frame(time,image);
        if(!s.queue.offer(f)){s.queue.poll();s.dropped.incrementAndGet();s.queue.offer(f);}
    }
    private static byte[] jpeg(BufferedImage image,BufferedImage rgb,ImageWriter writer,ByteArrayOutputStream bytes)throws IOException{
        Graphics2D g=rgb.createGraphics();
        try{
            // The processed, fully opaque camera frame always covers the recorder's output.
            // Avoid clearing and alpha-blending 691,200 pixels before every HD JPEG.
            g.setComposite(AlphaComposite.Src);
            double scale=Math.max((double)rgb.getWidth()/image.getWidth(),(double)rgb.getHeight()/image.getHeight());
            int w=(int)Math.ceil(image.getWidth()*scale),h=(int)Math.ceil(image.getHeight()*scale);
            g.setRenderingHint(RenderingHints.KEY_INTERPOLATION,RenderingHints.VALUE_INTERPOLATION_BILINEAR);
            g.drawImage(image,(rgb.getWidth()-w)/2,(rgb.getHeight()-h)/2,w,h,null);
        }finally{g.dispose();}
        bytes.reset();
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
            ByteArrayOutputStream scratch=new ByteArrayOutputStream(128*1024);
            if(s.audio!=null){
                try{s.audio.open();}catch(IOException ex){error="Mic unavailable, video cancelled";return;}
            }
            try(MjpegAvi avi=new MjpegAvi(temp,s.width,s.height,s.speed.output,s.audio!=null)){
                byte[] previous=null;long last=s.started;
                while(s.accepting||!s.queue.isEmpty()){
                    Frame frame=s.queue.poll(100,TimeUnit.MILLISECONDS);
                    if(frame==null){
                        if(s.accepting&&System.nanoTime()-Math.max(s.started,last)>5_000_000_000L){
                            s.accepting=false;s.stopped=System.nanoTime();error="Camera stopped producing frames";
                        }
                        continue;
                    }
                    if(frame.time<last)continue;
                    last=frame.time;
                    int target=(int)Math.clamp(Math.round((frame.time-s.started)*s.speed.input/1_000_000_000.0),0,MAX_FRAMES);
                    if(target>=MAX_FRAMES){capped=true;break;}
                    if(target<avi.frames())continue;
                    // Preserve the start of the timeline even on slow startup or producer overflow.
                    // A missing initial frame is held from the first available image.
                    byte[] encoded=jpeg(frame.image,rgb,encoder,scratch);
                    if(previous==null)previous=encoded;
                    while(avi.frames()<target){
                        if(!avi.canWrite(previous)){capped=true;break;}
                        avi.frame(previous,s.audio==null?null:s.audio.read());
                    }
                    if(capped)break;
                    if(!avi.canWrite(encoded)){capped=true;break;}
                    avi.frame(encoded,s.audio==null?null:s.audio.read());previous=encoded;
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
            if(s.audio!=null)s.audio.close();
            if(encoder!=null)encoder.dispose();
            if(temp!=null)try{Files.deleteIfExists(temp);}catch(IOException ignored){}
            s.accepting=false;s.queue.clear();
            synchronized(this){
                if(current==s)current=null;
                result.set(new Result(count>0?finalPath:null,count,s.dropped.get(),error));
            }
        }
    }
    synchronized boolean trim(Path source,double in,double out,int effect){
        if(busy()||!clips.contains(source)||!(0<=in&&in<out&&out<=1))return false;
        return export(source,in,out,effect,null);
    }
    synchronized boolean motion(List<BufferedImage> frames){
        if(busy()||frames.size()<2||frames.size()>24)return false;
        return export(null,0,1,0,List.copyOf(frames));
    }
    private boolean export(Path path,double in,double out,int effect,List<BufferedImage> live){
        exporting=Thread.ofPlatform().daemon().name("Pocket video export").unstarted(()->{
            Path temp=null,saved=null;
            ImageWriter writer=null;
            int frames=0;
            String error="";
            try(VideoPlayer.Clip clip=path==null?null:new VideoPlayer.Clip(path)){
                int w=clip==null?live.getFirst().getWidth():clip.width;
                int h=clip==null?live.getFirst().getHeight():clip.height;
                int fps=clip==null?12:(int)Math.round(clip.fps);
                int n=clip==null?live.size():clip.count();
                int first=Math.clamp((int)Math.floor(in*n),0,n-1);
                int end=Math.clamp((int)Math.ceil(out*n),first+1,n);
                boolean sound=clip!=null&&clip.audio();
                Files.createDirectories(directory);
                temp=Files.createTempFile(directory,"pocket-edit-",".part");
                try(MjpegAvi avi=new MjpegAvi(temp,w,h,fps,sound)){
                    writer=ImageIO.getImageWritersByFormatName("jpeg").next();
                    var rgb=new BufferedImage(w,h,BufferedImage.TYPE_INT_RGB);
                    var scratch=new ByteArrayOutputStream(128*1024);
                    for(int i=first;i<end;i++){
                        if(Thread.currentThread().isInterrupted())throw new InterruptedIOException();
                        byte[] bytes;
                        if(clip!=null&&effect==0)bytes=clip.jpeg(i);
                        else bytes=jpeg(clip==null?live.get(i):PhotoEditor.apply(clip.decode(i),effect,0,false),rgb,writer,scratch);
                        avi.frame(bytes,sound?clip.pcm(i):null);
                    }
                    frames=avi.frames();
                }
                String stamp=LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss-SSS"));
                Path target=directory.resolve("Pocket-"+stamp+"-"+UUID.randomUUID().toString().substring(0,8)+".avi");
                Files.move(temp,target);saved=target;temp=null;refresh();
            }catch(IOException|RuntimeException e){error="Could not export video";}
            finally{
                if(writer!=null)writer.dispose();
                if(temp!=null)try{Files.deleteIfExists(temp);}catch(IOException ignored){}
                synchronized(this){exporting=null;result.set(new Result(saved,frames,0,error));}
            }
        });
        exporting.start();return true;
    }
    @Override public void close(){
        Thread task=exporting;
        if(task!=null)task.interrupt();
        stop();Session s=current;
        if(s!=null)try{s.thread.join(5000);}catch(InterruptedException ex){Thread.currentThread().interrupt();}
    }
}