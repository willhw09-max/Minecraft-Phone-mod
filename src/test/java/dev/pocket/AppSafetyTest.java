package dev.pocket;

import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.atomic.AtomicInteger;
import javax.imageio.ImageIO;

/** Regression tests with synthetic media and disposable profiles. No network or sound devices. */
public final class AppSafetyTest {
    private static void check(boolean value,String reason){
        if(!value)throw new AssertionError(reason);
    }
    private static void tap(Phone p,int x,int y,String expected){
        p.transition=p.wake=p.noteUntil=0;p.render();p.click(x,y,0);p.release(x,y);
        check(expected.equals(p.page),"Expected "+expected+" but got "+p.page+" at "+x+","+y);
    }
    private static void note(Phone p,String title){
        tap(p,65,135,"Edit Note");p.type(title);p.key(257,false,"");p.type("Keep "+title);p.key(257,false,"");
    }
    private static void notes(Path dir)throws Exception{
        String answer="A".repeat(1199)+"🌙"+"B".repeat(2399)+"…";
        try(Phone p=new Phone(dir,"Alex")){
            p.home();p.album.set("hide.Notes",false);p.open("Notes");
            note(p,"Alpha");note(p,"Bravo");
            tap(p,140,234,"Edit Note");p.type(" draft");
            p.key(258,false,"");tap(p,60,180,"Notes");tap(p,140,295,"Edit Note");
            tap(p,90,585,"Notes");tap(p,35,45,"Edit Note");
            check(p.get(NotesUI.TITLE).equals("Bravo")&&p.get(NotesUI.BODY).equals("Keep Bravo draft"),"Restored the wrong draft");
            tap(p,319,54,"Notes");
            // While a draft is suspended, change the same note through another route.
            tap(p,140,234,"Edit Note");p.type(" older");
            p.open("Notes");tap(p,140,234,"Edit Note");p.type(" newer");tap(p,319,54,"Notes");
            tap(p,35,45,"Edit Note");tap(p,319,54,"Notes");
            check(p.notesUI.entries(p).size()==3,"A stale draft overwrote a newer edit");
            p.home();p.open("Assistant");p.assistant.add("assistant",answer);
            tap(p,226,518,"Edit Note");check(answer.equals(p.get(NotesUI.BODY)),"Truncated Assistant draft");
            tap(p,318,54,"Assistant");
        }
        try(Phone p=new Phone(dir,"Alex")){
            var list=p.notesUI.entries(p);
            check(list.size()==4&&list.stream().anyMatch(n->n.body().equals("Keep Alpha")),"Lost original note");
            check(list.stream().anyMatch(n->n.body().equals("Keep Bravo draft newer")),"Lost newer edit");
            check(list.stream().anyMatch(n->n.body().equals("Keep Bravo draft older")),"Lost suspended draft");
            check(answer.equals(list.get(0).body()),"Truncated persisted Assistant answer");
        }
        var largest=new ArrayList<NotesUI.Note>();
        for(int i=0;i<NotesUI.MAX_NOTES;i++)largest.add(new NotesUI.Note("n"+i,NotesUI.Kind.TEXT,"題".repeat(NotesUI.MAX_TITLE),"文".repeat(NotesUI.MAX_BODY),1,false));
        check(NotesUI.decode(NotesUI.encode(largest)).equals(largest),"Maximum valid notebook failed to reload");
    }
    private static void calendar(Path dir)throws Exception{
        try(Phone p=new Phone(dir,"Alex")){
            p.home();p.album.set("screen.pass",PhoneShell.derive("123456",""));p.lock();p.volume=0;
            check(p.tools.schedule(p,"Local reminder",p.now+100),"Schedule failed");
            p.now+=500;p.tools.reminders(p);
            check(!p.album.yes("event.seen0")&&!p.banner(),"Locked phone consumed reminder");
            var rings=new AtomicInteger();p.sound=n->rings.incrementAndGet();p.volume=8;
            p.now+=1200;p.tools.reminders(p);p.now+=1200;p.tools.reminders(p);
            check(rings.get()==1&&!p.banner()&&!p.album.yes("event.seen0"),"Locked reminder failed to chime once");
            p.key(257,false,"");"123456".chars().forEach(k->p.key(k,false,""));
            long end=System.nanoTime()+5_000_000_000L;
            while(p.shell.guarded(p)&&System.nanoTime()<end){p.shell.tick(p,true);Thread.sleep(10);}
            check(!p.shell.guarded(p),"Failed to unlock");
            p.tools.reminders(p);
            check(p.album.yes("event.seen0")&&p.banner()&&p.target.equals("Calendar"),"Overdue reminder did not appear");
            check(rings.get()==1,"Repeated reminder chime after unlock");
        }
    }
    private static void gallery(Path dir)throws Exception{
        var folder=Files.createDirectories(dir.resolve("videos"));
        var out=new ByteArrayOutputStream();
        ImageIO.write(new BufferedImage(4,4,BufferedImage.TYPE_INT_RGB),"jpeg",out);
        for(int i=0;i<10;i++)try(var avi=new MjpegAvi(folder.resolve("sample"+i+".avi"),4,4,10)){avi.frame(out.toByteArray());}
        try(Phone p=new Phone(dir,"Alex")){
            var requests=new AtomicInteger();p.openVideos=requests::incrementAndGet;p.recorder.refresh();
            p.home();p.open("Library");p.album.set("gallery.columns",5);
            tap(p,254,71,"Albums");check(p.number("gallery.columns",0)==5,"Albums changed the grid");p.back();
            tap(p,132,78,"Videos");p.render();p.scroll(-1);
            check(p.scroll>0,"Video list did not scroll");
            tap(p,277,78,"Videos");check(requests.get()==1,"Scrolled item covered folder control");
            tap(p,36,54,"Library");
        }
    }
    private static void finishPage(Phone p)throws Exception{
        // Restoring on a paged album queues a second job to fill the vacant slot.
        for(int i=0;i<2&&p.photoAlbums.busy;i++){
            p.album.io.submit(()->{}).get();p.photoAlbums.tick(p);
        }
        check(!p.photoAlbums.busy&&p.page.equals("Hidden"),"Hidden album did not open");
    }
    private static void hidden(Path dir)throws Exception{
        var photos=Files.createDirectories(dir.resolve("photos"));PhotoVault vault=new PhotoVault(dir);
        byte[] key=vault.create("test-only".toCharArray());
        for(int i=0;i<PhotoVault.PAGE_SIZE;i++){
            Path tiny=photos.resolve("photo"+i+".png");
            ImageIO.write(new BufferedImage(4,4,BufferedImage.TYPE_BYTE_GRAY),"png",tiny.toFile());vault.hide(tiny,key);
        }
        Path large=photos.resolve("z.png");
        ImageIO.write(new BufferedImage(5000,5000,BufferedImage.TYPE_BYTE_GRAY),"png",large.toFile());
        byte[] original=Files.readAllBytes(large);vault.hide(large,key);Arrays.fill(key,(byte)0);
        try(Phone p=new Phone(dir,"Alex")){
            p.home();p.open("Library");tap(p,221,77,"Albums");tap(p,180,172,"Hidden Gate");
            p.type("test-only");tap(p,180,348,"Hidden Gate");finishPage(p);
            var first=p.photoAlbums.hidden.get(0);
            check(first.id().equals("z.png")&&first.image().getWidth()<=1280,"Oversized or missing preview");
            tap(p,286,580,"Hidden");finishPage(p);check(p.photoAlbums.hidden.size()==1,"Oldest photo missing");
            tap(p,64,580,"Hidden");finishPage(p);tap(p,50,135,"Hidden Photo");tap(p,180,580,"Hidden Photo");
            finishPage(p);
            check(Arrays.equals(Files.readAllBytes(large),original),"Restoration changed original bytes");
            check(p.photoAlbums.hidden.size()==PhotoVault.PAGE_SIZE,"Paging left a gap after restoration");
        }
    }
    public static void main(String[] args)throws Exception{
        Path dir=Files.createTempDirectory("pocket-app-safety-");
        notes(dir.resolve("notes"));calendar(dir.resolve("calendar"));gallery(dir.resolve("gallery"));hidden(dir.resolve("hidden-test"));
        System.out.println("AppSafetyTest PASS");
    }
}
