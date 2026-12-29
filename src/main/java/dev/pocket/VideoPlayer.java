package dev.pocket;

import java.awt.*;
import java.awt.image.BufferedImage;
import java.io.*;
import java.nio.file.*;
import java.util.ArrayList;
import javax.imageio.*;
import javax.imageio.stream.MemoryCacheImageInputStream;

/** In-hand, local MJPEG playback. Only the worker touches files or decodes JPEGs. */
final class VideoPlayer implements AutoCloseable {
    record Snapshot(BufferedImage image,double position,double duration,boolean playing,String error) {}
    private record Entry(long offset,int size) {}
    static final class Clip implements AutoCloseable {
        private final RandomAccessFile file;
        private final ArrayList<Entry> frames=new ArrayList<>();
        int width,height;
        double fps;
        private int declaredFrames;
        private boolean mjpeg;
        private static final int RIFF=0x52494646,AVI=0x41564920,LIST=0x4c495354,
            HDRL=0x6864726c,MOVI=0x6d6f7669,AVIH=0x61766968,STRL=0x7374726c,STRH=0x73747268,
            VIDS=0x76696473,MJPG=0x4d4a5047,FRAME=0x30306463;
        Clip(Path path)throws IOException {
            if(!Files.isRegularFile(path,LinkOption.NOFOLLOW_LINKS)||!path.getFileName().toString().endsWith(".avi"))
                throw new IOException("Not a local video.");
            file=new RandomAccessFile(path.toFile(),"r");
            try {
                if(file.length()<12||file.length()>MjpegAvi.MAX_BYTES||file.readInt()!=RIFF)throw bad();
                long end=8+u32();
                if(end!=file.length()||file.readInt()!=AVI)throw bad();
                parse(12,end,0,false);
                if(!mjpeg||width<1||height<1||width>1920||height>1920||fps<1||fps>120||
                    frames.isEmpty()||frames.size()!=declaredFrames)throw bad();
            }catch(IOException|RuntimeException ex){file.close();throw ex;}
        }
        private IOException bad(){return new IOException("Unsupported or damaged Pocket video");}
        private long u32()throws IOException{return Integer.toUnsignedLong(Integer.reverseBytes(file.readInt()));}
        private void parse(long pos,long end,int depth,boolean media)throws IOException{
            if(depth>4)throw bad();
            while(pos<end){
                if(end-pos<8)throw bad();
                file.seek(pos);
                int id=file.readInt();long size=u32(),body=pos+8,next=body+size+(size&1);
                if(next>end)throw bad();
                if(id==LIST){
                    if(size<4)throw bad();
                    int type=file.readInt();
                    if(type==HDRL||type==STRL||type==MOVI)parse(body+4,body+size,depth+1,media||type==MOVI);
                }else if(id==AVIH&&!media){
                    if(size<56)throw bad();
                    long usec=u32();if(usec<1)throw bad();
                    if(fps==0)fps=1_000_000.0/usec;
                    file.seek(body+16);declaredFrames=(int)u32();
                    file.seek(body+32);width=(int)u32();height=(int)u32();
                }else if(id==STRH&&!media){
                    if(size<56)throw bad();
                    if(file.readInt()==VIDS&&file.readInt()==MJPG){
                        file.seek(body+20);long scale=u32(),rate=u32();
                        if(scale<1||rate<1)throw bad();
                        fps=(double)rate/scale;mjpeg=true;
                    }
                }else if(id==FRAME&&media){
                    if(size==0||size>16*1024*1024||frames.size()>=72_000)throw bad();
                    frames.add(new Entry(body,(int)size));
                }
                pos=next;
            }
        }
        int count(){return frames.size();}
        double duration(){return count()/fps;}
        BufferedImage decode(int index)throws IOException{
            Entry e=frames.get(index);
            byte[] jpeg=new byte[e.size()];
            file.seek(e.offset());file.readFully(jpeg);
            try(var in=new MemoryCacheImageInputStream(new ByteArrayInputStream(jpeg))){
                var readers=ImageIO.getImageReaders(in);
                if(!readers.hasNext())throw bad();
                ImageReader r=readers.next();
                try{
                    if(!r.getFormatName().equalsIgnoreCase("jpeg"))throw bad();
                    r.setInput(in,true,true);
                    int w=r.getWidth(0),h=r.getHeight(0);
                    if(w!=width||h!=height)throw bad();
                    return r.read(0);
                }finally{r.dispose();}
            }
        }
        @Override public void close()throws IOException{file.close();}
    }

    private static final class Session {
        final Path path;
        volatile boolean closed;
        BufferedImage frame;
        double duration,fps,base;
        long anchor,version;
        boolean playing=true;
        String error="";
        Session(Path path){this.path=path;}
        synchronized double position(long now){
            return Math.clamp(base+(playing&&anchor!=0?Math.max(0,now-anchor)/1e9:0),0,duration);
        }
        synchronized void finish(long now){
            if(playing&&duration>0&&position(now)>=duration){
                base=duration;anchor=0;playing=false;
            }
        }
        synchronized void pause(){
            base=position(System.nanoTime());anchor=0;playing=false;notifyAll();
        }
        synchronized void toggle(){
            if(closed||duration<=0||!error.isEmpty())return;
            if(playing){pause();return;}
            if(base>=duration){base=0;version++;}
            anchor=System.nanoTime();playing=true;notifyAll();
        }
        synchronized void seek(double ratio){
            if(closed||duration<=0||!Double.isFinite(ratio))return;
            base=Math.clamp(ratio,0,1)*duration;anchor=playing?System.nanoTime():0;
            version++;notifyAll();
        }
        synchronized Snapshot snapshot(){
            finish(System.nanoTime());return new Snapshot(frame,position(System.nanoTime()),duration,playing,error);
        }
        synchronized void stop(){closed=true;playing=false;notifyAll();}
    }
    private volatile Session session;
    void open(Path path){
        close();
        Session s=new Session(path);session=s;
        Thread.ofPlatform().daemon().name("Pocket in-phone video player").start(()->play(s));
    }
    Snapshot snapshot(){Session s=session;return s==null?new Snapshot(null,0,0,false,"No video selected"):s.snapshot();}
    void pause(){Session s=session;if(s!=null)s.pause();}
    void toggle(){Session s=session;if(s!=null)s.toggle();}
    void seek(double ratio){Session s=session;if(s!=null)s.seek(ratio);}
    private void play(Session s){
        try(Clip clip=new Clip(s.path)){
            synchronized(s){
                if(s.closed)return;
                s.duration=clip.duration();s.fps=clip.fps;
                // First frame is always decoded before playback's clock begins.
            }
            int last=-1;
            while(!s.closed){
                int target;long version;
                synchronized(s){
                    long now=System.nanoTime();s.finish(now);
                    target=Math.clamp((int)(s.position(now)*clip.fps),0,clip.count()-1);
                    version=s.version;
                    if(target==last){
                        s.wait(s.playing?Math.max(2,Math.round(500/clip.fps)):250);
                        continue;
                    }
                }
                BufferedImage image=clip.decode(target);
                synchronized(s){
                    if(s.closed)return;
                    if(version!=s.version)continue;
                    s.frame=image;last=target;
                    if(s.playing&&s.anchor==0)s.anchor=System.nanoTime();
                }
            }
        }catch(InterruptedException ignored){Thread.currentThread().interrupt();}
        catch(IOException|RuntimeException ex){
            synchronized(s){if(!s.closed){s.error="Could not play this local video";s.playing=false;s.anchor=0;}}
        }
    }

    void draw(Phone p){
        Snapshot state=snapshot();
        p.rect(0,0,360,640,0,Display.BLACK);p.text("< Back",13,49,-16,Display.WHITE);
        p.hit(0,29,85,44,p::back);p.mid("Video",180,49,-18,Display.WHITE);
        BufferedImage image=state.image();
        if(image!=null){
            double scale=Math.min(356.0/image.getWidth(),440.0/image.getHeight());
            int w=(int)Math.round(image.getWidth()*scale),h=(int)Math.round(image.getHeight()*scale);
            p.g.setRenderingHint(RenderingHints.KEY_INTERPOLATION,RenderingHints.VALUE_INTERPOLATION_BILINEAR);
            p.g.drawImage(image,(360-w)/2,70+(440-h)/2,w,h,null);
            p.hit(2,70,356,440,this::toggle);
        }else p.mid(state.error().isEmpty()?"Loading video...":state.error(),180,289,16,0xd1d1d6);
        int sliderX=24,sliderW=312,sliderY=529;
        double ratio=state.duration()>0?Math.clamp(state.position()/state.duration(),0,1):0;
        p.rect(sliderX,sliderY,sliderW,4,2,0x525259);
        int filled=(int)Math.round(sliderW*ratio);
        if(filled>0)p.rect(sliderX,sliderY,filled,4,2,Display.WHITE);
        p.dot(sliderX+filled,sliderY+2,6,Display.WHITE);
        // Buttons provide precise seek positions while preserving Phone's ordinary hit routing.
        if(state.duration()>0)for(int i=0;i<104;i++){
            double target=(i+0.5)/104.0;
            p.hit(sliderX+i*3,sliderY-12,3,25,()->seek(target));
        }
        p.text(time(state.position()),24,551,13,0xd1d1d6);
        p.right(time(state.duration()),336,551,13,0xd1d1d6);
        p.button(state.playing()?"Pause":state.duration()>0&&state.position()>=state.duration()?"Replay":"Play",115,566,130,43,0x414149,this::toggle);
        p.button("-5 sec",18,570,84,35,0x303036,()->{Snapshot a=snapshot();if(a.duration()>0)seek((a.position()-5)/a.duration());});
        p.button("+5 sec",258,570,84,35,0x303036,()->{Snapshot a=snapshot();if(a.duration()>0)seek((a.position()+5)/a.duration());});
    }
    private static String time(double seconds){int t=(int)Math.max(0,seconds);return "%d:%02d".formatted(t/60,t%60);}
    @Override public void close(){Session s=session;session=null;if(s!=null)s.stop();}
}
