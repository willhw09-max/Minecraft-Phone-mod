package dev.pocket;
import java.awt.image.BufferedImage;
import java.net.InetAddress;
import java.nio.file.*;
import java.util.List;
import static dev.pocket.GameRelayTest.*;

/** A fresh profile plus a pair of real clients and a disposable loopback relay. */
public final class Pocket19Test {
    static Object field(Object obj,String key)throws Exception{
        var f=obj.getClass().getDeclaredField(key);f.setAccessible(true);return f.get(obj);
    }
    static Object value(Object obj,String key){
        try{return field(obj,key);}catch(Exception ex){throw new AssertionError(key,ex);}
    }
    static void code(Phone p,String digits){digits.chars().forEach(c->p.key(c,false,""));}
    static void local(Path path)throws Exception{
        try(Phone p=new Phone(path,"Rowan")){
            p.tick(0,true);p.home();
            for(String name:PhoneShell.NEW){
                p.open(name);p.tick(0,true);p.transition=p.wake=0;
                check(p.render()!=null&&p.paintedPage.equals(name)&&p.hits.size()>1,name);
                p.home();
            }
            p.open("Calendar");p.inputs.put("event","Meet at spawn");tap(p,160,280);
            check(p.album.get("event.title0","").equals("Meet at spawn"),"calendar");
            p.home();p.open("Performance");tap(p,300,259);
            check(p.number("fps.level",0)==3,"144 setting");
            p.open("Arrange");String first=p.shell.all(p).getFirst();p.transition=0;p.render();
            p.click(55,164,0);p.drag(308,551);p.release(308,551);
            check(p.shell.all(p).get(20).equals(first),"drag between pages");
            p.home();p.open("Passcode");code(p,"159753159753");
            waitFor("enabled",()->!p.album.get("screen.pass","").isEmpty(),p);
            p.open("Calendar");p.render();p.tick(0,false);
            check(p.page.equals("Lock")&&p.shell.guarded(p),"lock on focus loss");
            p.tick(0,true);p.notify("Taylor","test","Thread");check(!p.banner(),"locked banner hidden");
            p.open("Messages");check(p.page.equals("Passcode"),"link guarded");
            code(p,"111111");waitFor("wrong code rejected",()->value(p.shell,"job")==null,p);
            check(p.shell.guarded(p)&&p.page.equals("Passcode"),"still guarded");
            code(p,"159753");waitFor("correct code",()->p.page.equals("Home")&&!p.shell.guarded(p),p);
            p.density(3);check(p.landscape==null,"lazy allocation");
            p.open("8 Block Pool");p.render();check(p.landscape!=null,"landscape");
            p.home();p.render();check(p.landscape==null,"landscape released");
        }
        try(Phone p=new Phone(path,"Rowan")){
            check(p.shell.guarded(p)&&p.album.get("event.title0","").equals("Meet at spawn"),"settings restored");
        }
    }
    static void transfer(Phone a,Phone b)throws Exception{
        a.open("AirDrop");b.open("AirDrop");
        a.circle.offer(a,"Taylor","CARD",null,null);
        waitFor("card offer",()->b.circle.incoming!=null,a,b);
        check(b.circle.card.isEmpty()&&b.circle.watch==null,"approval required");
        tap(b,265,418);b.tick(0,true);b.tick(0,true);
        waitFor("card reply",()->!b.circle.card.isEmpty(),a,b);
        check(a.net.number.equals(b.circle.card),"verified number");
        a.open("Find My");b.open("Find My");a.location=()->"XYZ -87, 61, 3";
        a.circle.offer(a,"Taylor","MAP",null,null);
        waitFor("map invitation",()->b.circle.incoming!=null,a,b);
        check(b.circle.fix.isEmpty()&&a.circle.share.isEmpty(),"no fix before approval");
        tap(b,265,418);
        waitFor("coordinates",()->b.circle.fix.equals("XYZ -87, 61, 3"),a,b);
        b.tick(0,false);check(b.circle.fix.isEmpty(),"clear on focus loss");
        waitFor("stop location",()->a.circle.share.isEmpty(),a,b);
        a.open("AirDrop");b.open("AirDrop");
        BufferedImage image=VideoRecorderTest.frame(1,320,240);
        check(a.recorder.motion(java.util.Collections.nCopies(15,image)),"create movie");
        waitFor("movie ready",()->!a.recorder.clips().isEmpty(),a,b);
        Path src=a.recorder.clips().getFirst();
        a.circle.offer(a,"Taylor","VIDEO",null,src);
        waitFor("video invitation",()->b.circle.incoming!=null,a,b);
        check(!b.drop.active()&&b.recorder.clips().isEmpty(),"no transfer before acceptance");
        tap(b,265,418);
        waitFor("clip delivery",()->!b.recorder.clips().isEmpty()&&!a.drop.active(),a,b);
        check(Files.mismatch(src,b.recorder.clips().getFirst())==-1,"byte-identical video");
        b.photoShare.nearby=List::of;
        check(!b.drop.accept(b,"Alex",Circle.id(),500),"reject distant");
        b.open("Circle");a.open("Circle");a.circle.peer="Taylor";a.inputs.put(Circle.EDIT,"Want to play?");
        tap(a,170,370);
        waitFor("private post",()->!b.circle.posts.isEmpty(),a,b);tap(b,77,389);
        waitFor("like",()->a.circle.posts.getFirst().liked,a,b);
        b.home();a.home();
    }
    static void game(Phone a,Phone b)throws Exception{
        b.open("Game Center");a.open("Game Center");
        tap(b,112,447);tap(b,113,159);
        waitFor("request to watch",()->"Taylor".equals(value(a.center,"pending")),a,b);
        check(a.center.viewer().isEmpty(),"no automatic stream");
        tap(a,263,338);check(a.center.viewer().equals("Taylor"),"approval");
        a.open("Checkers");a.transition=a.wake=0;a.render();
        waitFor("game frames",()->value(b.center,"feed")!=null,a,b);
        a.home();check(a.center.viewer().isEmpty(),"stop on exit");
        waitFor("watch ended",()->value(b.center,"feed")==null,a,b);
        b.home();
    }
    static void call(Phone a,Phone b)throws Exception{
        a.net.call("Taylor",true);waitFor("ring",()->b.net.incoming,a,b);
        b.net.answer(true);waitFor("connected",()->a.net.active&&b.net.active,a,b);
        ((Wire.Link)field(a.net,"link")).close();
        waitFor("loss",()->!a.net.active&&!b.net.active,a,b);
        waitFor("new connection",()->a.net.reconnectOffer()!=null,a,b);
        check(!a.net.camera&&!a.net.mic&&!b.net.incoming&&b.net.reconnectOffer()==null,"no automatic sharing or call");
        a.net.redial(a.net.reconnectOffer());waitFor("call again",()->b.net.incoming,a,b);
        b.net.answer(false);waitFor("declined",()->!a.calling()&&!b.calling(),a,b);
        check(a.net.reconnectOffer()==null,"no repeat");
    }
    public static void main(String[] args)throws Exception{
        Path dir=Files.createTempDirectory(Path.of("build"),"integration19-");
        local(dir.resolve("local"));
        String alice=Relay.provision(dir,"Alex"),bob=Relay.provision(dir,"Taylor");
        try(Relay r=new Relay(dir,InetAddress.getByName("127.0.0.1"),0,null);
            Phone a=new Phone(dir.resolve("a"),"Alex");Phone b=new Phone(dir.resolve("b"),"Taylor")){
            Thread.startVirtualThread(r::run);
            a.net.connect("127.0.0.1",r.port(),alice);b.net.connect("127.0.0.1",r.port(),bob);
            waitFor("connect",()->a.net.online&&b.net.online,a,b);
            a.net.request("Taylor");waitFor("request",()->b.net.requests.contains("Alex"),a,b);
            b.net.accept("Alex");waitFor("address book",()->a.net.numbers.containsKey("Taylor")&&b.net.numbers.containsKey("Alex")&&a.net.present.contains("Taylor")&&b.net.present.contains("Alex"),a,b);
            a.home();b.home();a.photoShare.nearby=()->List.of("Taylor");b.photoShare.nearby=()->List.of("Alex");
            transfer(a,b);game(a,b);call(a,b);
        }
        System.out.println("Pocket 1.9 integration PASS "+checks+" checks");
    }
}