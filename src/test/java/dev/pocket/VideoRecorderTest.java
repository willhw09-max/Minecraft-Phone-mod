package dev.pocket;
import java.awt.*;
import java.awt.image.BufferedImage;
import java.io.*;
import java.nio.file.*;

public final class VideoRecorderTest {
    static int checks;
    static void check(boolean x,String reason){if(!x)throw new AssertionError(reason);checks++;}
    static BufferedImage frame(int i,int w,int h){
        BufferedImage img=new BufferedImage(w,h,BufferedImage.TYPE_INT_RGB);
        Graphics2D g=img.createGraphics();
        g.setPaint(new GradientPaint(0,0,new Color(0x4979c4),w,h,new Color(0x3c8f48)));g.fillRect(0,0,w,h);
        g.setColor(Color.WHITE);g.fillRect(4+i%Math.max(1,w-70),h/3,60,70);
        g.setFont(new Font("SansSerif",Font.BOLD,24));g.drawString("Pocket video frame "+i,10,40);g.dispose();return img;
    }
    static VideoRecorder.Result await(VideoRecorder rec)throws Exception{
        for(int i=0;i<200;i++){VideoRecorder.Result result=rec.poll();if(result!=null)return result;Thread.sleep(25);}
        throw new AssertionError("Video finalization timed out");
    }
    static void inspect(Path file,int expected)throws Exception{
        try(RandomAccessFile r=new RandomAccessFile(file.toFile(),"r")){
            check(r.readInt()==0x52494646,"RIFF");
            check(Integer.reverseBytes(r.readInt())==r.length()-8,"RIFF size patched");
            check(r.readInt()==0x41564920,"AVI");
            r.seek(48);check(Integer.reverseBytes(r.readInt())==expected,"avih total frames");
        }
    }
    public static void main(String[] args)throws Exception{
        Path dir=Files.createTempDirectory(Path.of("build"),"video-test-");
        try(VideoRecorder rec=new VideoRecorder(dir)){
            long start=System.nanoTime();check(rec.start(720,960,start),"start 60 FPS");
            long session=rec.session();
            for(int j=0;j<60;j++){
                rec.submit(session,start+Math.round(j*1e9/VideoRecorder.FPS),frame(j,720,960));
                Thread.sleep(16);
            }
            rec.stop();var result=await(rec);
            check(result.path()!=null&&Files.isRegularFile(result.path()),"completed AVI");
            check(result.frames()==60,"exact 60-frame timeline");
            inspect(result.path(),60);
            Files.copy(result.path(),Path.of("build","recording-test.avi"),StandardCopyOption.REPLACE_EXISTING);
            check(!rec.active(),"stopped");
            check(rec.clips().contains(result.path()),"Library index");
            start=System.nanoTime();check(rec.start(360,480,start),"new session");
            long next=rec.session();check(next!=session,"unique session");
            rec.submit(session,start,frame(99,360,480)); // stale callbacks ignored
            rec.submit(next,start,frame(0,360,480));Thread.sleep(40);
            rec.submit(next,start+50_000_000,frame(3,360,480));Thread.sleep(40);
            rec.stop();var gap=await(rec);check(gap.frames()==4,"gaps repeat previous frame without speeding video");
            inspect(gap.path(),4);
            start=System.nanoTime();
            check(rec.start(360,480,start),"slow camera startup");
            rec.submit(rec.session(),start+100_000_000L,frame(6,360,480));
            rec.stop();var first=await(rec);
            check(first.frames()==7,"slow first frame preserves elapsed slots");
            inspect(first.path(),7);
            check(rec.start(360,480,System.nanoTime()),"empty sequence");rec.stop();
            check(await(rec).path()==null,"no empty recording");
        }
        try(Phone p=new Phone(Files.createTempDirectory(dir,"phone-"),"Preview")){
            p.open("Camera");p.frame=frame(1,360,480);
            CameraUI.toggleRecording(p);check(p.recorder.active(),"camera record control");
            p.open("Library");check(!p.recorder.active(),"leaving camera stops recording");
        }
        System.out.println("Video recording PASS "+checks+" checks");
    }
}