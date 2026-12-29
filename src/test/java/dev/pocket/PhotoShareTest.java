package dev.pocket;

import java.io.*;
import java.net.*;
import java.awt.image.BufferedImage;
import java.nio.file.*;
import java.util.List;
import java.util.function.BooleanSupplier;
import javax.imageio.ImageIO;

/** Disposable local photos, fake nearby names and a real loopback Snap transfer. */
public final class PhotoShareTest {
    private static int checks;
    private static void check(boolean ok,String why){if(!ok)throw new AssertionError(why);checks++;}
    private static void waitFor(BooleanSupplier done,String why)throws Exception{
        long until=System.nanoTime()+6_000_000_000L;
        while(!done.getAsBoolean()&&System.nanoTime()<until)Thread.sleep(10);
        check(done.getAsBoolean(),why);
    }
    private static void tap(Phone p,int x,int y,String page){
        p.transition=p.wake=p.noticeStart=p.noteUntil=0;p.render();p.click(x,y,0);p.release(x,y);
        check(p.page.equals(page),"Expected "+page+" got "+p.page);
    }
    private static void idle(Phone p)throws Exception{p.album.io.submit(()->{}).get();p.photoAlbums.tick(p);}
    private static void open(Phone p,BufferedImage b){
        p.home();p.open("Library");p.photo=b;p.photoOrigin="";p.open("Photo");
        tap(p,43,579,"Photo Share");
    }
    public static void main(String[] args)throws Exception{
        Path root=Files.createTempDirectory(Path.of("build"),"photo-share-");
        Path pocket=root.resolve("pocket");
        try(Phone p=new Phone(pocket,"Alex")){
            idle(p);
            var image=Display.art("Frog Pond").getSubimage(10,10,512,512);
            p.album.save(image,false);Path first=p.album.pathOf(image);p.album.save(image,false);
            idle(p);
            BufferedImage copy=p.album.pics.getFirst();
            check(copy!=image&&copy.getWidth()==512&&copy.getHeight()==512,"duplicate dimensions");
            check(copy.getRGB(19,15)==image.getRGB(19,15),"duplicate pixel");
            check(p.album.pics.size()==2&&Files.exists(first)&&Files.exists(p.album.pathOf(copy)),"two independent files");
            p.album.delete(image,first);
            check(!Files.exists(first)&&Files.exists(p.album.pathOf(copy))&&p.album.pics.contains(copy),"remaining image still mapped");
            p.album.delete(copy,p.album.pathOf(copy));
            p.location=()->"XYZ 11, -30, 52";
            p.weatherUI.source=()->new WeatherUI.Reading(true,"minecraft:cherry_grove","minecraft:overworld",1230,true,true,false,false,WeatherUI.Precip.NONE,false);
            p.photoShare.capture(p,image);idle(p);
            check(p.album.detailsOf(image).subtitle().contains("Cherry grove"),"biome");
            check(!Files.readString(p.album.pathOf(image),java.nio.charset.StandardCharsets.ISO_8859_1).contains("XYZ 11"),"no embedded coordinates");
        }
        Path network=root.resolve("test");
        String a=Relay.provision(network,"Alex"),b=Relay.provision(network,"Taylor");
        try(Phone p=new Phone(pocket,"Alex");Relay r=new Relay(network,InetAddress.getByName("127.0.0.1"),0,null);Comms guest=new Comms("Taylor")){
            idle(p);
            BufferedImage image=p.album.pics.getFirst();Path png=p.album.pathOf(image);
            p.location=()->"XYZ 900, 34, 22";
            PhotoDetails info=p.album.detailsOf(image);
            check(info.coordinates().equals("XYZ 11, -30, 52")&&info.biome().equals("minecraft:cherry_grove"),"capture facts persist");
            open(p,image);tap(p,145,484,"Photo Share");idle(p);
            try(var files=Files.list(root.resolve("screenshots"))){
                var list=files.toList();
                check(list.size()==1&&ImageIO.read(list.getFirst().toFile()).getWidth()==512,"screenshots export");
                check(Files.mismatch(png,list.getFirst())==-1,"export matches original");
            }
            Thread.startVirtualThread(r::run);
            p.net.connect("127.0.0.1",r.port(),a);guest.connect("127.0.0.1",r.port(),b);
            waitFor(()->p.net.online&&guest.online,"connect");
            p.photoShare.nearby=()->List.of("Alex","Taylor","Other");
            check(p.photoShare.candidates(p,true).isEmpty(),"no strangers");
            p.net.request("Taylor");waitFor(()->guest.requests.contains("Alex"),"request");
            guest.accept("Alex");waitFor(()->p.photoShare.candidates(p,true).equals(List.of("Taylor")),"only the accepted friend");
            open(p,image);tap(p,98,270,"Photo Share");tap(p,92,257,"Photo Share");tap(p,181,578,"Thread");
            waitFor(()->guest.messages("Alex").size()==1,"private photo arrives");
            check(guest.messages("Alex").getFirst().text().isEmpty(),"no location by default");
            open(p,image);tap(p,299,538,"Photo Share");tap(p,98,270,"Photo Share");tap(p,92,257,"Photo Share");tap(p,181,578,"Thread");
            waitFor(()->guest.messages("Alex").size()==3,"opt-in photo and message");
            check(guest.messages("Alex").getLast().text().equals("XYZ 11, -30, 52"),"original location only");
            open(p,image);tap(p,299,538,"Photo Share");tap(p,120,324,"Nearby Toss");tap(p,110,254,"Nearby Toss");
            check(guest.snapOffers().isEmpty(),"no send from selection");
            p.photoShare.nearby=List::of;tap(p,181,579,"Nearby Toss");check(guest.snapOffers().isEmpty(),"moved out of range");
            p.photoShare.nearby=()->List.of("Taylor");tap(p,110,254,"Nearby Toss");tap(p,181,579,"Photo Share");
            waitFor(()->guest.snapOffers().size()==1,"confirmed offer");
            check(guest.currentSnap()==null&&guest.messages("Alex").size()==3,"no auto-open or coordinates");
            check(guest.dismissSnap(guest.snapOffers().getFirst().id()),"dismiss");
            p.album.delete(image,png);
            check(PhotoDetails.read(png)==null&&p.album.detailsOf(image)==null,"metadata cleanup");
        }
        System.out.println("Photo sharing PASS "+checks+" checks");
    }
}
