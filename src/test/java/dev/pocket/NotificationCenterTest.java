package dev.pocket;

import java.nio.file.*;
import java.net.InetAddress;
import java.util.function.BooleanSupplier;
import java.awt.image.BufferedImage;
import javax.imageio.ImageIO;

/** Two synthetic users on a private loopback relay. No microphone, webcam or public browser. */
public final class NotificationCenterTest {
    private static int checks;
    private static void check(boolean test,String what){if(!test)throw new AssertionError(what);checks++;}
    private static void until(BooleanSupplier test,String what)throws Exception{
        long stop=System.nanoTime()+5_000_000_000L;
        while(!test.getAsBoolean()&&System.nanoTime()<stop)Thread.sleep(10);
        check(test.getAsBoolean(),what);
    }
    private static BufferedImage draw(Phone p){
        p.wake=p.noteUntil=p.transition=0;return p.render();
    }
    private static void tap(Phone p,int x,int y,String page){
        draw(p);p.click(x,y,0);
        check(p.page.equals(page),"Expected "+page+" at "+x+","+y+", got "+p.page);
    }
    private static void preview(Phone p,String page,BufferedImage strip,int x){
        p.go(page);
        var g=strip.createGraphics();g.drawImage(draw(p),x,0,396,680,null);g.dispose();
    }
    private static int[] bannerPixels(Phone p){
        BufferedImage image=p.hud();
        return image.getRGB(0,0,image.getWidth(),image.getHeight(),null,0,image.getWidth());
    }
    private static void connect(Phone p,Comms other,Relay relay,String mine,String theirs)throws Exception{
        p.net.connect("127.0.0.1",relay.port(),mine);other.connect("127.0.0.1",relay.port(),theirs);
        until(()->p.net.online&&other.online,"online");
        p.tick(0,true);other.request("Alice");
        until(()->p.net.requests.contains("Robin"),"contact request");
        p.net.accept("Robin");
        until(()->p.net.contacts.contains("Robin")&&other.contacts.contains("Alice"),"contact accepted");
        p.tick(0,true);p.home();
    }
    private static void integration(Path root)throws Exception{
        Path one=root.resolve("red"),two=root.resolve("blue");
        String a1=Relay.provision(one,"Alice"),a2=Relay.provision(two,"Alice");
        String r1=Relay.provision(one,"Robin"),r2=Relay.provision(two,"Robin");
        try(Phone p=new Phone(root.resolve("test-phone"),"Alice");Comms b=new Comms("Robin");
            Relay old=new Relay(one,InetAddress.getByName("127.0.0.1"),0,null);
            Relay fresh=new Relay(two,InetAddress.getByName("127.0.0.1"),0,null)){
            Thread.startVirtualThread(old::run);Thread.startVirtualThread(fresh::run);
            connect(p,b,old,a1,r1);
            b.send("Alice","First draft");
            until(()->p.unread()==1,"first unread");
            p.tick(0,true);p.open("Notification Center");
            var feed=p.alerts.feed;
            var oldKey=feed.rows(p).getFirst().key();
            tap(p,327,240,"Notification Center");
            check(feed.canUndo(p),"pending undo");
            b.send("Alice","New card");
            until(()->p.unread()==2,"new message after clear");
            p.tick(0,true);
            check(feed.rows(p).size()==1&&!feed.canUndo(p),"replacement deactivates obsolete undo");
            feed.undo(p);
            check(feed.rows(p).size()==1&&feed.rows(p).getFirst().detail().equals("New card"),"undo keeps newest");
            feed.open(p,oldKey);
            check(p.page.equals("Notification Center")&&p.unread()==2,"outdated notification click ignored");
            // The active banner must not reappear when leaving Center after dismissing.
            p.notify("Robin","New card","Thread");p.transition=0;p.render();p.click(325,238,0);p.back();
            check(p.noteUntil==0&&!p.banner(),"no replay after leaving center");
            check(p.unread()==2&&b.messages("Alice").stream().noneMatch(Comms.Msg::read),"no implicit read");
            p.album.set("alerts.anonymous",true);
            p.notify("Robin","Photo sent","");
            check(Alerts.social(p)&&Alerts.sender(p,"Robin").equals("Pocket"),"status name protected");
            int[] pixels=bannerPixels(p);
            p.notify("Another","Contact added","");
            check(java.util.Arrays.equals(pixels,bannerPixels(p)),"anonymous HUD renders no sender or status text");
            p.notify("Robin","First message","Thread");pixels=bannerPixels(p);
            p.notify("Robin","Second message","Thread");
            check(java.util.Arrays.equals(pixels,bannerPixels(p)),"anonymous HUD renders no message text");
            p.album.set("alerts.anonymous",false);p.album.set("alerts.private",true);
            p.notify("Robin","First message","Thread");pixels=bannerPixels(p);
            p.notify("Robin","Second message","Thread");
            check(java.util.Arrays.equals(pixels,bannerPixels(p)),"private HUD masks content");
            p.album.set("alerts.none",true);p.lock();
            tap(p,160,18,"Home");p.lock();tap(p,140,245,"Home");
            check(p.unread()==2,"hidden lock alerts expose no card actions");
            p.go("Hidden");p.photoAlbums.key=new byte[32];
            p.tick(0,false);check(p.photoAlbums.key==null&&p.page.equals("Albums"),"private photos relock on loss of focus");
            p.home();p.open("Notification Center");feed.undo(p);
            p.notify("Robin","Sensitive","Thread");
            draw(p);p.net.disconnect();p.click(134,236,0);
            check(p.page.equals("Notification Center")&&feed.rows(p).isEmpty()&&!feed.canUndo(p),"offline card ignored");
            p.notify("Robin","Sensitive","Thread");
            check(!Alerts.current(p)&&!Alerts.preview(p,p.note).contains("Sensitive")&&Alerts.sender(p,p.sender).equals("Pocket"),"disconnected HUD redaction");
            connect(p,b,fresh,a2,r2);
            check(feed.rows(p).isEmpty()&&p.unread()==0,"same-name new account has empty inbox");
            b.send("Alice","Second relay only");
            until(()->p.unread()==1,"new account message");
            p.album.set("alerts.private",false);
            check(feed.rows(p).size()==1&&feed.rows(p).getFirst().detail().equals("Second relay only"),"no stale previews");
            feed.open(p,oldKey);check(p.page.equals("Home")&&p.unread()==1,"cross-relay card ignored");
            p.net.block("Robin",true);until(()->p.net.blocked.contains("Robin"),"blocked");
            p.notify("Robin","Second relay only","Thread");
            check(!Alerts.current(p)&&feed.rows(p).isEmpty(),"blocked alerts disappear");
        }
    }
    public static void main(String[] args)throws Exception{
        Path dir=Files.createTempDirectory(Path.of("build"),"center-");
        Path storage=dir.resolve("phone");
        String alice=Relay.provision(dir,"Alice"),robin=Relay.provision(dir,"Robin");
        try(Relay r=new Relay(dir,InetAddress.getByName("127.0.0.1"),0,null);
            Phone p=new Phone(storage,"Alice");Comms b=new Comms("Robin")){
            Thread.startVirtualThread(r::run);
            p.net.connect("127.0.0.1",r.port(),alice);
            b.connect("127.0.0.1",r.port(),robin);
            until(()->p.net.online&&b.online,"connected");
            p.tick(.05,true);
            b.request("Alice");until(()->p.net.requests.contains("Robin"),"incoming contact");
            p.home();tap(p,166,17,"Notification Center");tap(p,120,235,"Contacts");
            check(p.net.requests.contains("Robin"),"request requires separate acceptance");
            p.net.accept("Robin");until(()->b.contacts.contains("Alice")&&p.net.contacts.contains("Robin"),"accepted");
            b.send("Alice","Meet at the jungle temple?");b.send("Alice","I have two maps.");
            until(()->p.unread()==2,"unread synced");
            p.tick(0,true);p.home();tap(p,166,17,"Notification Center");
            var f=p.alerts.feed;
            check(f.rows(p).size()==1&&f.rows(p).getFirst().count()==2,"group by sender");
            check(f.rows(p).getFirst().detail().equals("I have two maps."),"newest preview");
            tap(p,326,238,"Notification Center");
            check(f.rows(p).isEmpty()&&p.unread()==2&&f.canUndo(p),"dismiss only");
            tap(p,303,587,"Notification Center");
            check(!f.canUndo(p)&&f.rows(p).size()==1,"undo");
            tap(p,300,185,"Notification Center");
            check(f.rows(p).isEmpty()&&p.unread()==2,"clear all");
            p.now+=5050;check(!f.canUndo(p),"undo timeout");
            b.send("Alice","Let's explore.");
            until(()->p.unread()==3,"later message");
            check(f.rows(p).size()==1&&f.rows(p).getFirst().count()==3,"new activity revives a cleared group");
            check(b.messages("Alice").stream().noneMatch(Comms.Msg::read),"no read receipts while clearing");
            p.net.recent.add(new Comms.Call("Robin",true,"Missed",System.currentTimeMillis()));
            p.net.requests.add("Jules");
            check(f.rows(p).size()==3,"messages and activity");
            tap(p,289,143,"Notification Center");tap(p,300,185,"Notification Center");
            check(f.rows(p).size()==1&&f.rows(p).getFirst().key().kind()==AlertFeed.Kind.TEXT,"filtered clear");
            check(p.net.requests.contains("Jules")&&p.net.recent.size()==1,"activity preserved");
            tap(p,295,587,"Notification Center");tap(p,51,143,"Notification Center");
            check(f.rows(p).size()==3,"undo activity");
            BufferedImage preview=Display.canvas(396*4,680);
            preview(p,"Notification Center",preview,0);preview(p,"Lock",preview,396);
            preview(p,"Lock Screen",preview,792);preview(p,"Notifications",preview,1188);
            ImageIO.write(preview,"png",Path.of("build/notification-center.png").toFile());
            tap(p,49,165,"Notifications");
            check(f.rows(p).stream().noneMatch(t->t.detail().contains("explore")),"private cards");
            p.notify("Robin","Private note","Thread");
            check(Alerts.preview(p,p.note).equals("New message"),"private banner");
            tap(p,58,330,"Notifications");
            check(f.rows(p).stream().noneMatch(t->t.title().equals("Robin")||t.title().equals("Jules")),"anonymous cards");
            check(Alerts.sender(p,"Robin").equals("Pocket")&&Alerts.preview(p,p.note).equals("New notification"),"anonymous banner");
            tap(p,88,217,"Notifications");p.lock();
            tap(p,185,256,"Notification Center");
            check(p.unread()==3,"count opens center without reading");
            tap(p,180,142,"Notification Center");tap(p,99,231,"Thread");
            check(p.peer.equals("Robin"),"explicit thread correct");
            check(p.unread()==3,"opening a route alone must not send a read receipt");
            p.tick(0,true);draw(p);
            until(()->p.unread()==0&&b.messages("Alice").stream().allMatch(Comms.Msg::read),"explicit thread sends receipt");
            p.home();p.open("Lock Screen");tap(p,130,218,"Lock Screen");
            tap(p,55,460,"Lock Screen");tap(p,239,460,"Lock Screen");
            tap(p,151,558,"Lock");tap(p,50,567,"Messages");p.lock();tap(p,302,568,"Library");
            p.home();p.open("Notification Center");
            for(int i=0;i<8;i++)p.net.requests.add("Test"+i);
            draw(p);check(p.limit>0,"scrollable");p.scroll(-20);draw(p);
            check(p.scroll==p.limit,"scroll end");
            f.dismiss(p,f.rows(p));check(f.rows(p).isEmpty(),"dismiss all local");
            p.net.disconnect();check(f.rows(p).isEmpty(),"offline private");
            p.net.connect("127.0.0.1",r.port(),alice);
            check(!f.canUndo(p),"undo scoped to account");
        }
        try(Phone p=new Phone(storage,"Alice")){
            check(p.number("lock.tint",0)==1&&p.number("lock.left",0)==1&&p.number("lock.right",0)==1,"personalization saved");
            check(p.album.yes("alerts.anonymous")&&p.album.yes("alerts.private"),"privacy saved");
            String raw=Files.readString(storage.resolve("phone.properties"));
            check(!raw.contains("Robin")&&!raw.contains("maps.")&&!raw.contains("Jules"),"no notification history persisted");
        }
        integration(dir);
        System.out.println("Notification Center PASS "+checks+" checks");
    }
}
