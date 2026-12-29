package dev.pocket;

import java.awt.*;
import java.awt.image.BufferedImage;
import java.nio.file.*;
import java.util.function.BooleanSupplier;

/** Round-trip the actual camera recorder and Phone UI in a headless JVM. */
public final class VideoPlayerTest {
    static int checks;
    static void check(boolean x,String reason){if(!x)throw new AssertionError(reason);checks++;}
    static void waitFor(BooleanSupplier ready,String reason)throws Exception{
        long stop=System.nanoTime()+5_000_000_000L;
        while(!ready.getAsBoolean()&&System.nanoTime()<stop)Thread.sleep(10);
        check(ready.getAsBoolean(),reason);
    }
    static BufferedImage color(int i){
        BufferedImage image=new BufferedImage(360,480,BufferedImage.TYPE_INT_RGB);
        Graphics2D g=image.createGraphics();g.setColor(i<60?Color.RED:Color.BLUE);g.fillRect(0,0,360,480);g.dispose();return image;
    }
    static boolean blue(BufferedImage frame){return frame!=null&&(frame.getRGB(120,120)&255)>200;}
    static boolean red(BufferedImage frame){return frame!=null&&((frame.getRGB(120,120)>>>16)&255)>200;}
    static void draw(Phone p){p.transition=p.wake=p.noticeStart=0;p.noteUntil=0;p.render();}
    static void tap(Phone p,int x,int y,String page){draw(p);p.click(x,y,0);p.release(x,y);check(p.page.equals(page),"Tapped "+page+" got "+p.page);}
    public static void main(String[] args)throws Exception{
        Path dir=Files.createTempDirectory(Path.of("build"),"video-playback-test-");
        try(Phone p=new Phone(dir,"Preview")){
            p.home();p.open("Camera");p.frame=color(0);
            CameraUI.toggleRecording(p);check(p.recorder.active(),"actual phone camera recording");
            long start=System.nanoTime(),id=p.recorder.session();
            for(int i=0;i<120;i++){
                p.recorder.submit(id,start+Math.round(i*1e9/VideoRecorder.FPS),color(i));
                Thread.sleep(12);
            }
            p.open("Library");check(!p.recorder.active(),"camera exit finalizes recording");
            waitFor(()->!p.recorder.clips().isEmpty(),"video visible in Library");
            Path clip=p.recorder.clips().getFirst();
            try(VideoPlayer.Clip reader=new VideoPlayer.Clip(clip)){
                check(reader.count()==120&&reader.fps==60&&reader.duration()==2,"record and indexed duration");
                check(red(reader.decode(0))&&blue(reader.decode(reader.count()-1)),"real recorded frames");
            }
            tap(p,130,77,"Videos");tap(p,150,115,"Video");
            waitFor(()->p.videoPlayer.snapshot().image()!=null,"in-phone decoded image");
            check(p.videoPlayer.snapshot().playing(),"autoplay");
            tap(p,180,587,"Video");check(!p.videoPlayer.snapshot().playing(),"pause button");
            double paused=p.videoPlayer.snapshot().position();Thread.sleep(100);
            check(Math.abs(p.videoPlayer.snapshot().position()-paused)<.001,"pause holds timeline");
            tap(p,294,531,"Video");waitFor(()->blue(p.videoPlayer.snapshot().image()),"seek shows later frame");
            check(p.videoPlayer.snapshot().position()>1,"seek updates time");
            tap(p,35,531,"Video");waitFor(()->red(p.videoPlayer.snapshot().image()),"seek backwards");
            tap(p,180,587,"Video");check(p.videoPlayer.snapshot().playing(),"resume");
            p.videoPlayer.seek(0.95);
            waitFor(()->!p.videoPlayer.snapshot().playing(),"end stops playback");
            tap(p,180,587,"Video");check(p.videoPlayer.snapshot().playing(),"replay");
            tap(p,35,50,"Videos");check(p.videoPlayer.snapshot().image()==null,"leaving releases player");
            tap(p,150,115,"Video");waitFor(()->p.videoPlayer.snapshot().image()!=null,"reopen same video");
            p.tick(0,false);check(!p.videoPlayer.snapshot().playing(),"hide pauses playback");
            Path invalid=dir.resolve("videos").resolve("bad.avi");Files.writeString(invalid,"not a video");
            p.videoPlayer.open(invalid);waitFor(()->!p.videoPlayer.snapshot().error().isEmpty(),"damaged file handled");
        }
        System.out.println("In-phone video playback PASS "+checks+" checks");
    }
}
