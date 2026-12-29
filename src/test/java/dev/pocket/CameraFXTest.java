package dev.pocket;

import java.nio.file.*;
import java.util.*;
import java.io.ByteArrayOutputStream;
import javax.imageio.ImageIO;
import static dev.pocket.VideoRecorderTest.*;

/** Only generated images and bytes. No audio or game device. */
public final class CameraFXTest {
    public static void main(String[] args)throws Exception{
        Path dir=Files.createTempDirectory(Path.of("build"),"fx-");
        var image=frame(1,120,160);
        int old=image.getRGB(5,12);
        check(PhotoEditor.apply(image,1,1,false).getWidth()==160,"rotate");
        check(PhotoEditor.apply(image,2,0,true).getHeight()==120,"crop");
        check(PhotoEditor.apply(image,3,0,false).getRGB(5,12)!=old&&image.getRGB(5,12)==old,"copy");
        var bytes=new ByteArrayOutputStream();
        ImageIO.write(image,"jpg",bytes);
        Path source=dir.resolve("sample.avi");
        try(var avi=new MjpegAvi(source,120,160,60,true)){
            for(int i=0;i<12;i++){
                byte[] packet=new byte[800];packet[0]=(byte)i;
                avi.frame(bytes.toByteArray(),packet);
            }
        }
        try(var rec=new VideoRecorder(dir)){
            check(!rec.withMic(),"no consent");
            for(var speed:VideoRecorder.Speed.values()){
                long t=System.nanoTime();
                check(rec.start(120,160,t,speed,false)&&rec.captureRate()==speed.input,"rate");
                rec.submit(rec.session(),t,image);rec.submit(rec.session(),t+1_000_000_000L,image);rec.stop();
                try(var clip=new VideoPlayer.Clip(await(rec).path())){
                    check(clip.count()==speed.input+1&&clip.fps==speed.output&&!clip.audio(),"timeline");
                }
            }
            check(rec.trim(source,.25,.75,1),"trim");
            try(var clip=new VideoPlayer.Clip(await(rec).path())){
                check(clip.count()==6&&clip.audio()&&clip.pcm(0)[0]==3&&clip.pcm(5)[0]==8,"sync");
                int rgb=clip.decode(0).getRGB(0,0);
                check((rgb&255)==(rgb>>16&255),"filtered");
            }
            check(rec.motion(List.of(image,image)),"live");
            try(var clip=new VideoPlayer.Clip(await(rec).path())){
                check(clip.count()==2&&clip.fps==12&&!clip.audio(),"live output");
            }
        }
        System.out.println("Camera FX PASS "+VideoRecorderTest.checks+" checks");
    }
}