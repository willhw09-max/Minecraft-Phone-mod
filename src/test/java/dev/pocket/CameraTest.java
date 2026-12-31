package dev.pocket;

import java.awt.image.BufferedImage;
import java.nio.file.Files;
import java.nio.file.Path;
import javax.imageio.ImageIO;

/** Synthetic game frames only. No camera, microphone or game window needed. */
public final class CameraTest {
    private static int checks;
    private static void check(boolean value,String reason){
        if(!value)throw new AssertionError(reason);
        checks++;
    }
    static void draw(Phone p){
        p.transition=0;
        p.renderAt(p.now+450);
    }
    static void tap(Phone p,int x,int y){
        draw(p);p.click(x,y,0);
    }
    private static void lifecycle(Path scratch)throws Exception{
        try(Phone p=new Phone(Files.createTempDirectory(scratch,"camera-epoch-"),"Preview")){
            p.home();p.open("Camera");
            var previous=Display.resized(Display.art("Frog Pond"),360,480);
            var fresh=Display.resized(Display.art("Night Watch"),360,480);
            p.frame=previous;p.directPreview=true;p.snap();
            long rear=CameraUI.captureRevision(p);
            check(p.requestPhoto,"direct preview waits for GPU shutter frame");
            lifecycleTap(p,310,579);
            check(p.selfie&&p.frame==null&&!p.requestPhoto&&CameraUI.captureRevision(p)>rear,
                "first flip invalidates pending photo");
            lifecycleTap(p,310,579);
            check(!p.selfie&&CameraUI.captureRevision(p)>rear&&p.frame==null,
                "rear-front-rear cannot reuse original capture revision");
            p.frame=previous;p.requestPhoto=true;
            long z=CameraUI.captureRevision(p);
            lifecycleTap(p,198,500);lifecycleTap(p,160,500);
            check(p.zoom==1&&CameraUI.captureRevision(p)>z&&!p.requestPhoto&&p.frame==null,
                "zoom 1-2-1 retires old reads and queued shutter");
            p.frame=previous;p.requestPhoto=true;
            long f=CameraUI.captureRevision(p);
            for(int i=0;i<3;i++)lifecycleTap(p,258,578);
            check(p.filter==0&&CameraUI.captureRevision(p)>f&&!p.requestPhoto&&p.frame==null,
                "filter ABA cannot revive capture after three changes");
            p.frame=fresh;
            var raw=CameraUI.videoFrame(p);
            check(raw==fresh&&CameraUI.shot(p)==raw,"clean video and still share current image, not UI");
            p.requestPhoto=true;
            long aspect=CameraUI.captureRevision(p);
            lifecycleTap(p,283,24);
            check(CameraUI.captureRevision(p)>aspect&&!p.requestPhoto,
                "changing aspect revokes queued full-frame shutter");
            var fitted=CameraUI.videoFrame(p);
            check(fitted.getWidth()==fitted.getHeight()&&CameraUI.shot(p)==fitted,
                "video and still agree on current square crop");
            long steady=CameraUI.captureRevision(p);
            lifecycleTap(p,328,24); // Grid is display-only.
            check(CameraUI.captureRevision(p)==steady&&CameraUI.shot(p)==fitted,
                "grid toggle does not alter captured pixels or source revision");
            long beforeLeave=CameraUI.captureRevision(p);
            p.requestPhoto=true;p.directPreview=true;p.shutter=p.now+3000;
            p.open("Library");
            check(!p.requestPhoto&&!p.directPreview&&p.shutter==0&&p.frame==null&&
                CameraUI.captureRevision(p)>beforeLeave,"leaving Camera revokes all outstanding capture state");
            p.open("Camera");
            check(CameraUI.captureRevision(p)>beforeLeave&&CameraUI.videoFrame(p)==null,
                "reopening Camera cannot display prior preview");
        }
    }
    private static void lifecycleTap(Phone p,int x,int y){
        p.wake=p.noteUntil=p.noticeStart=0;tap(p,x,y);
    }

    public static void main(String[] args)throws Exception{
        Path scratch=Path.of("build");Files.createDirectories(scratch);
        lifecycle(scratch);
        try(Phone p=new Phone(Files.createTempDirectory(scratch,"camera-test-"),"Player")){
            p.open("Camera");
            var frame=Display.resized(Display.art("Frog Pond"),720,960);
            p.frame=frame;draw(p);
            if(args.length>0)ImageIO.write(p.portrait,"png",Path.of(args[0]).toFile());
            var first=CameraUI.shot(p);
            check(first==frame,"standard capture has no guides or overlays");
            tap(p,122,499);
            check(p.zoom==0&&p.frame==null,"0.5x lens invalidates stale crop");
            for(float v:new float[]{50,70,85,98}){
                float wide=SelfieGeometry.ultrawide(v);
                check(Math.abs(Math.tan(Math.toRadians(wide/2))/Math.tan(Math.toRadians(v/2))-2)<.0001,
                    "0.5x sees twice the field span");
            }
            check(SelfieGeometry.ultrawide(135)==140,"ultrawide projection cap");
            CameraUI.leave(p);
            check(p.zoom==1,"closing resets 0.5x");
            var reader=new FrameReader();
            var plan=reader.samplingPlan(1920,1080,1,2);
            check(plan==reader.samplingPlan(1920,1080,1,2),"reuse crop plan");
            check(plan!=reader.samplingPlan(1920,1080,2,2),"refresh crop on zoom");
            reader.close();
            tap(p,310,579);
            check(p.selfie&&p.frame==null,"flip to front discards previous frame");
            p.frame=frame;
            check(CameraUI.shot(p)!=null,"selfie");
            tap(p,122,544);check(!p.selfie,"photo label switches back");
            p.frame=frame;
            tap(p,180,501);check(p.zoom==2,"2x zoom");
            p.frame=frame;
            check(CameraUI.shot(p)!=null,"zoomed photo");
            tap(p,258,578);check(p.filter==1,"filter");
            p.frame=frame;
            tap(p,283,24);var square=CameraUI.shot(p);
            check(square.getWidth()==square.getHeight(),"square crop");
            tap(p,283,24);var tall=CameraUI.shot(p);
            check(tall.getWidth()*16==tall.getHeight()*9,"9:16 crop");
            tap(p,283,24);
            tap(p,31,25);var lit=CameraUI.shot(p);
            check(lit.getRGB(30,42)!=first.getRGB(30,42),"fill changes light");
            tap(p,80,26);check(CameraUI.shot(p).getRGB(30,42)!=lit.getRGB(30,42),"shadow lift");
            tap(p,230,24);check(p.delay==3,"countdown");
            tap(p,180,579);check(p.shutter>p.now,"shutter starts countdown");
            tap(p,180,579);check(p.shutter==0,"shutter cancels countdown");
            tap(p,303,544);var portrait=CameraUI.shot(p);
            check((portrait.getRGB(0,0)>>>24)==255,"portrait edges opaque");
            tap(p,264,544);
            check(CameraUI.shot(p)==null&&CameraUI.shot(p)==null,"strip waits for three frames");
            var strip=CameraUI.shot(p);check(strip.getHeight()>frame.getHeight()*3,"strip assembled");
            tap(p,36,544);tap(p,56,544);tap(p,101,544);p.frame=frame;
            check(CameraUI.shot(p)==null&&CameraUI.shot(p)==null,"panorama waits for three frames");
            check(CameraUI.shot(p).getWidth()>frame.getWidth()*2,"panorama assembled");
            tap(p,259,544);
            for(int i=0;i<3;i++){p.frame=Display.resized(frame,360,480);draw(p);}
            check(CameraUI.shot(p).getWidth()>1080,"moments collage");
            CameraUI.leave(p);check(CameraUI.shot(p)==null,"leaving discards unfinished frames");
            System.out.println("Camera PASS  "+checks+" checks");
        }
    }
}

