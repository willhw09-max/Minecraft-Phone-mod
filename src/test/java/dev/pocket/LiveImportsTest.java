package dev.pocket;

import java.awt.image.BufferedImage;
import java.io.*;
import java.nio.file.*;
import java.util.List;
import java.util.function.BooleanSupplier;
import javax.imageio.ImageIO;

public final class LiveImportsTest {
    static void check(boolean v,String s){if(!v)throw new AssertionError(s);}
    static void waitFor(Phone p,BooleanSupplier ready,String s)throws Exception{
        long deadline=System.nanoTime()+6_000_000_000L;
        while(System.nanoTime()<deadline){
            p.now=System.currentTimeMillis();p.imports.tick(p);
            if(ready.getAsBoolean())return;
            Thread.sleep(35);
        }
        throw new AssertionError(s);
    }
    public static void main(String[] args)throws Exception{
        Path base=Files.createTempDirectory("pocket-live"),root=base.resolve("pocket");
        try(Phone p=new Phone(root,"Alex")){
            p.home();p.open("Files");p.render();
            p.album.io.submit(()->{}).get();
            BufferedImage image=new BufferedImage(41,32,BufferedImage.TYPE_INT_RGB);
            Path a=base.resolve("example.jpg"),b=base.resolve("sample.avi"),c=MusicUITest.wav(base.resolve("example.wav"));
            ImageIO.write(image,"jpg",a.toFile());
            try(MjpegAvi avi=new MjpegAvi(b,41,32,30)){avi.frame(Files.readAllBytes(a));}
            Path bad=Files.writeString(base.resolve("broken.png"),"corrupt");
            p.imports.add(p,List.of(a,b,c,bad));
            waitFor(p,()->p.album.pics.size()==1&&p.music.tracks().size()==1&&p.recorder.clips().size()==1,"drop batch");
            check(p.album.pics.getFirst().getWidth()==41,"JPEG decoded");
            Path file=root.resolve("photos/new.png");
            ImageIO.write(image,"png",file.toFile());
            Files.copy(file,root.resolve("wallpaper.png"));
            waitFor(p,()->p.album.pics.size()==2&&p.album.custom!=null,"external PNG and wallpaper");
            ImageIO.write(new BufferedImage(52,33,1),"png",file.toFile());
            waitFor(p,()->p.album.pics.size()==2&&p.album.pics.getFirst().getWidth()==52,"replace");
            Files.delete(file);Files.delete(p.recorder.clips().getFirst());Files.delete(p.music.tracks().getFirst().path());
            waitFor(p,()->p.album.pics.size()==1&&p.music.tracks().isEmpty()&&p.recorder.clips().isEmpty(),"remove");
            check(!LiveImports.copy(root,c).equals(LiveImports.copy(root,c)),"preserve duplicate file names");
            p.open("Call");p.net.active=p.net.video=p.net.camera=p.net.mic=true;p.net.callId="menu";
            p.callInMenu=true;p.tick(0,false);
            check(p.callGameVideo()&&p.net.mic,"in-game menu continuity");
            p.away(0);check(!p.net.camera&&!p.net.mic,"world exit");
            System.out.println("Live media and call checks passed");
        }
    }
}
