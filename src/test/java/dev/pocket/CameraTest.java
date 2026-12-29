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
    public static void main(String[] args)throws Exception{
        Path scratch=Path.of("build");Files.createDirectories(scratch);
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

