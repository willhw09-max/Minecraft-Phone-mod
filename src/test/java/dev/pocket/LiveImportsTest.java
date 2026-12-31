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
    private static void metadataBinding()throws Exception{
        Path base=Files.createTempDirectory("pocket-photo-binding"),root=base.resolve("pocket");
        var info=new PhotoDetails(1_700_000_000_000L,"minecraft:plains","XYZ 11, 22, 33");
        var original=new BufferedImage(41,32,BufferedImage.TYPE_INT_RGB);
        original.setRGB(2,3,0xffb43618);
        var replacement=new BufferedImage(19,12,BufferedImage.TYPE_INT_RGB);
        replacement.setRGB(2,3,0xff1818bc);
        Path png;
        try(Album album=new Album(root)){
            album.io.submit(()->{}).get();album.save(original,false,info);album.io.submit(()->{}).get();
            png=album.pathOf(original);
            check(info.equals(album.detailsOf(original))&&info.equals(PhotoDetails.read(png)),"capture details bound and persisted");
            check(Files.mismatch(png,album.exportScreenshot(original))==-1,"unchanged full-resolution export remains exact");
            var originalTime=Files.getLastModifiedTime(png);
            ImageIO.write(replacement,"png",png.toFile());
            // Even an overwrite with deliberately preserved timestamps must not inherit a v2 sidecar.
            Files.setLastModifiedTime(png,originalTime);
            check(PhotoDetails.read(png)==null,"changed PNG cannot inherit capture facts");
            var exported=ImageIO.read(album.exportScreenshot(original).toFile());
            check(exported.getWidth()==41&&exported.getRGB(2,3)==original.getRGB(2,3),"export still matches displayed selection after external replacement");
            album.updatePhoto(png);
            check(album.detailsOf(original)==null&&album.pics.size()==1&&album.pics.getFirst().getWidth()==19&&
                album.detailsOf(album.pics.getFirst())==null,"live reload discards stale capture information");
            Files.delete(png);album.updatePhoto(png);
            ImageIO.write(replacement,"png",png.toFile());album.updatePhoto(png);
            check(album.detailsOf(album.pics.getFirst())==null,"external filename reuse does not resurrect old coordinates");
        }
        try(Album album=new Album(root)){
            album.io.submit(()->{}).get();
            check(album.pics.size()==1&&album.detailsOf(album.pics.getFirst())==null,"restart does not reattach obsolete sidecar");
        }
        Path legacy=root.resolve("photos/legacy.png");ImageIO.write(original,"png",legacy.toFile());
        Path legacyInfo=root.resolve("photos/.captures/legacy.png.info");
        try(var out=new DataOutputStream(Files.newOutputStream(legacyInfo))){
            out.writeInt(0x50494331);out.writeLong(info.time());out.writeUTF(info.biome());out.writeUTF(info.coordinates());
        }
        var stamp=java.nio.file.attribute.FileTime.fromMillis(1_700_000_000_000L);
        Files.setLastModifiedTime(legacy,stamp);Files.setLastModifiedTime(legacyInfo,stamp);
        check(info.equals(PhotoDetails.read(legacy)),"legacy metadata remains readable for non-newer image");
        Files.setLastModifiedTime(legacy,java.nio.file.attribute.FileTime.fromMillis(stamp.toMillis()+10_000));
        check(PhotoDetails.read(legacy)==null,"legacy metadata rejected when image is newer");
        Path blocked=base.resolve("blocked/pocket");
        try(Album album=new Album(blocked)){
            album.io.submit(()->{}).get();
            Files.writeString(blocked.resolve("photos/.captures"),"synthetic blocked sidecar path");
            album.save(original,false,info);album.io.submit(()->{}).get();
            check(Files.isRegularFile(album.pathOf(original))&&album.detailsOf(original)==null&&
                album.error.equals("Saved photo without location details"),"failed sidecar leaves image but no in-memory location");
        }
    }
    public static void main(String[] args)throws Exception{
        metadataBinding();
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
