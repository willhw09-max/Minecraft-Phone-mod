package dev.pocket;

import java.awt.image.BufferedImage;
import java.nio.file.*;
import java.util.*;
import java.util.function.BooleanSupplier;
import java.security.MessageDigest;

public final class PhotoAlbumsTest {
    static int checks;
    static void check(boolean b,String msg){if(!b)throw new AssertionError(msg);checks++;}
    static void tap(Phone p,int x,int y,String route){p.transition=p.wake=0;p.noteUntil=0;p.render();p.click(x,y,0);check(p.page.equals(route),"Expected "+route+" got "+p.page);}
    static void wait(Phone p,BooleanSupplier b)throws Exception{long end=System.nanoTime()+8_000_000_000L;while(!b.getAsBoolean()&&System.nanoTime()<end){p.photoAlbums.tick(p);Thread.sleep(10);}p.photoAlbums.tick(p);check(b.getAsBoolean(),"Timed out");}
    static void password(Phone p,String pass,boolean setup){p.input="hidden.pass";p.type(pass);if(setup){p.input="hidden.confirm";p.type(pass);}tap(p,180,348,p.page);}
    public static void main(String[] args)throws Exception{
        Path dir=Files.createTempDirectory("pocket-albums-test"),original;
        byte[] hash;
        try(Phone p=new Phone(dir,"AlbumTester")){
            BufferedImage b=new BufferedImage(80,60,BufferedImage.TYPE_INT_RGB);b.setRGB(15,15,0xffafcdeb);
            p.album.save(b,false);original=p.album.pathOf(b);wait(p,()->Files.exists(original));hash=MessageDigest.getInstance("SHA-256").digest(Files.readAllBytes(original));
            p.home();p.open("Library");tap(p,221,77,"Albums");tap(p,296,52,"New Album");p.type("Adventures");tap(p,180,216,"Albums");
            check(p.photoAlbums.names().contains("Adventures"),"created");
            p.back();tap(p,50,130,"Photo");tap(p,305,579,"Photo Albums");tap(p,180,177,"Photo Albums");
            check(p.photoAlbums.pictures("Adventures").size()==1,"membership");
            p.back();p.back();tap(p,221,77,"Albums");tap(p,80,263,"Photo Album");tap(p,50,135,"Photo");tap(p,305,579,"Photo Albums");
            tap(p,180,117,"Hide Gate");password(p,"Test-password-123",true);wait(p,()->p.page.equals("Library"));
            check(p.album.pics.isEmpty(),"hidden removed from camera roll");check(!Files.exists(original),"plaintext removed");
            check(p.photoAlbums.pictures("Adventures").isEmpty(),"hidden absent from album");
            Path sealed=dir.resolve("hidden").resolve(original.getFileName()+".vault");
            check(Files.isRegularFile(sealed),"encrypted file exists");byte[] data=Files.readAllBytes(sealed);
            check(!(data[0]==(byte)0x89&&data[1]=='P'&&data[2]=='N'&&data[3]=='G'),"not plaintext PNG");
            tap(p,221,77,"Albums");tap(p,180,172,"Hidden Gate");password(p,"Wrong-password",false);wait(p,()->!p.photoAlbums.busy);
            check(p.page.equals("Hidden Gate")&&p.photoAlbums.hidden.isEmpty(),"wrong password rejected");
            password(p,"Test-password-123",false);wait(p,()->p.page.equals("Hidden"));
            check(p.photoAlbums.hidden.size()==1,"unlocked photo");
            tap(p,50,135,"Hidden Photo");check(p.photoAlbums.selected.image().getRGB(15,15)==0xffafcdeb,"exact restored pixel");
            p.back();tap(p,289,52,"Change Password");password(p,"Next-password-456",true);wait(p,()->p.page.equals("Hidden"));
            p.home();check(p.photoAlbums.key==null&&p.photoAlbums.hidden.isEmpty(),"exit locks private data");
            p.open("Library");tap(p,221,77,"Albums");tap(p,180,172,"Hidden Gate");password(p,"Test-password-123",false);wait(p,()->!p.photoAlbums.busy);
            check(p.page.equals("Hidden Gate"),"old password rejected");
            password(p,"Next-password-456",false);wait(p,()->p.page.equals("Hidden"));
            p.tick(0,false);check(p.page.equals("Albums")&&p.photoAlbums.key==null,"loss of focus locks");
        }
        try(Phone p=new Phone(dir,"AlbumTester")){
            wait(p,()->p.photoAlbums.names().contains("Adventures"));check(p.album.pics.isEmpty(),"not visible across restart");
            p.home();p.open("Library");tap(p,221,77,"Albums");tap(p,180,172,"Hidden Gate");password(p,"Next-password-456",false);wait(p,()->p.page.equals("Hidden"));
            tap(p,50,135,"Hidden Photo");tap(p,180,580,"Hidden Photo");wait(p,()->p.page.equals("Hidden"));
            check(p.album.pics.size()==1&&Files.exists(original),"unhidden restored");
            check(MessageDigest.isEqual(hash,MessageDigest.getInstance("SHA-256").digest(Files.readAllBytes(original))),"identical original bytes");
            // Ordinary Library delete is an explicit two-step action.
            BufferedImage extra=new BufferedImage(40,30,BufferedImage.TYPE_INT_RGB);
            p.album.save(extra,false);Path extraFile=p.album.pathOf(extra);
            wait(p,()->Files.isRegularFile(extraFile));
            p.home();p.open("Library");tap(p,50,130,"Photo");
            check(p.photo==extra,"correct selected photo");
            tap(p,300,50,"Delete Photo");tap(p,180,474,"Photo");
            check(Files.exists(extraFile)&&p.album.pics.contains(extra),"cancel preserves photo");
            tap(p,305,579,"Photo Albums");tap(p,180,177,"Photo Albums");
            p.back();p.back();tap(p,221,77,"Albums");tap(p,80,263,"Photo Album");
            tap(p,50,135,"Photo");tap(p,300,50,"Delete Photo");tap(p,180,412,"Delete Photo");
            wait(p,()->p.page.equals("Photo Album"));
            check(!Files.exists(extraFile)&&!p.album.pics.contains(extra)&&p.album.pathOf(extra)==null,"selected file removed");
            check(p.photoAlbums.members("Adventures").isEmpty()&&p.photoAlbums.pictures("Adventures").isEmpty(),"removed from all named albums");
            check(Files.exists(original),"unselected original retained");
            BufferedImage direct=new BufferedImage(32,24,BufferedImage.TYPE_INT_RGB);
            p.album.save(direct,false);Path directFile=p.album.pathOf(direct);
            wait(p,()->Files.exists(directFile));
            p.home();p.open("Library");tap(p,50,130,"Photo");
            check(p.photo==direct,"newest direct Library photo selected");
            tap(p,300,50,"Delete Photo");tap(p,180,412,"Delete Photo");
            wait(p,()->p.page.equals("Library"));
            check(!Files.exists(directFile)&&Files.exists(original)&&p.album.pics.size()==1,"direct delete returns to Library, keeps unselected photos");

            // Hide again, then verify permanent deletion never restores plaintext or touches the key.
            p.home();p.open("Library");tap(p,50,130,"Photo");tap(p,305,579,"Photo Albums");
            tap(p,180,117,"Hide Gate");password(p,"Next-password-456",false);wait(p,()->p.page.equals("Library"));
            Path sealed=dir.resolve("hidden").resolve(original.getFileName()+".vault");
            check(Files.isRegularFile(sealed)&&!Files.exists(original),"second hide");
            tap(p,221,77,"Albums");tap(p,180,172,"Hidden Gate");password(p,"Next-password-456",false);wait(p,()->p.page.equals("Hidden"));
            tap(p,50,135,"Hidden Photo");tap(p,300,50,"Delete Hidden Photo");tap(p,180,474,"Hidden Photo");
            check(Files.exists(sealed)&&p.photoAlbums.hidden.size()==1,"hidden delete cancel preserves item");
            tap(p,300,50,"Delete Hidden Photo");
            p.tick(0,false);check(p.page.equals("Albums")&&p.photoAlbums.key==null&&Files.exists(sealed),"unconfirmed deletion cancelled by lock");
            tap(p,180,172,"Hidden Gate");password(p,"Next-password-456",false);wait(p,()->p.page.equals("Hidden"));
            tap(p,50,135,"Hidden Photo");tap(p,300,50,"Delete Hidden Photo");tap(p,180,412,"Delete Hidden Photo");
            wait(p,()->p.page.equals("Hidden"));
            check(p.photoAlbums.hidden.isEmpty()&&!Files.exists(sealed)&&!Files.exists(original),"only encrypted selected item removed");
            check(Files.isRegularFile(dir.resolve("hidden/vault.key")),"vault credentials preserved");
            // A malformed path cannot delete another file or an unrelated wallpaper.
            Path arbitrary=dir.resolve("outside.png");Files.writeString(arbitrary,"sentinel");
            try{Album.checkedMedia(dir,"photos",arbitrary,".png");throw new AssertionError("Unexpected foreign file accepted");}catch(java.io.IOException expected){}
            check(Files.readString(arbitrary).equals("sentinel"),"foreign file not touched");

        }
        try(Phone p=new Phone(dir,"AlbumTester")){
            wait(p,()->p.photoAlbums.names().contains("Adventures"));
            check(p.album.pics.isEmpty()&&p.photoAlbums.members("Adventures").isEmpty(),"deletion persists across restart");
            p.home();p.open("Library");tap(p,221,77,"Albums");tap(p,180,172,"Hidden Gate");password(p,"Next-password-456",false);wait(p,()->p.page.equals("Hidden"));
            check(p.photoAlbums.hidden.isEmpty(),"hidden deletion persists across restart");
        }
        System.out.println("Photo albums and encrypted Hidden album PASS "+checks+" checks");
    }
}
