package dev.pocket;

import java.nio.file.*;
import java.net.*;
import java.util.function.BooleanSupplier;
import javax.imageio.ImageIO;

public class RegressionTest {
    static int checks;
    static void check(boolean ok,String message){if(!ok)throw new AssertionError(message);checks++;}
    static void waitFor(BooleanSupplier b)throws Exception{
        long end=System.nanoTime()+6_000_000_000L;
        while(!b.getAsBoolean()){Thread.sleep(10);if(System.nanoTime()>end)throw new AssertionError("timeout "+checks);}
    }
    static void draw(Phone p){p.noteUntil=p.transition=p.wake=0;p.render();}
    public static void main(String[] args)throws Exception{
        Path root=Files.createTempDirectory(Path.of("build"),"regression-");
        String nick="Taylor";
        try(Phone a=new Phone(root.resolve("a"),"Alex")){
            for(int n=1;n<=2;n++){
                Path d=root.resolve("relay"+n);
                String ta=Relay.provision(d,"Alex"),tb=Relay.provision(d,nick);
                try(Relay srv=new Relay(d,InetAddress.getByName("127.0.0.1"),0,null);Comms b=new Comms(nick)){
                    Thread.startVirtualThread(srv::run);
                    a.home();a.open("Network");a.inputs.put("port",""+srv.port());a.inputs.put("token",ta);a.connect();
                    b.connect("127.0.0.1",srv.port(),tb);waitFor(()->b.online&&a.net.online);
                    a.net.request(nick);waitFor(()->b.requests.contains("Alex"));
                    b.accept("Alex");waitFor(()->a.net.contacts.contains(nick)&&b.contacts.contains("Alex"));
                    a.home();a.thread(nick);
                    if(n==1){a.type("draft for relay one");a.home();}
                    else{
                        check(a.get(a.input).isEmpty(),"cross-relay draft");
                        a.type("new relay");a.send();a.type("next draft");
                        waitFor(()->{a.tick(0,true);return !a.drafts.waiting(nick)&&!b.messages("Alex").isEmpty();});
                        check(b.messages("Alex").getFirst().text().equals("new relay"),"correct recipient");
                        check(a.get(a.input).equals("next draft"),"late ack erased new draft");
                        b.block("Alex",true);waitFor(()->!a.net.contacts.contains(nick));a.send();
                        check(a.get(a.input).equals("next draft"),"blocked draft lost");
                    }
                    a.net.disconnect();
                }
            }
            a.home();draw(a);a.net.incoming=true;a.click(55,97,0);
            check(a.page.equals("Home"),"incoming hit through");
            a.net.incoming=false;draw(a);a.alarm=true;a.click(55,97,0);
            check(a.page.equals("Home"),"alarm hit through");a.alarm=false;
            a.thread(nick);a.inputs.put(a.input,"");a.type("a".repeat(479)+"🐸");
            check(a.get(a.input).length()==479,"half an emoji");
            a.home();var pic=Display.canvas(32,32);a.album.save(pic,false);
            var first=a.album.pathOf(pic);a.album.save(pic,false);var second=a.album.pics.getFirst();
            a.album.io.submit(()->{}).get();
            check(second!=pic,"duplicate identity");a.album.delete(second,a.album.pathOf(second));
            check(Files.exists(first)&&a.album.pics.contains(pic)&&first.equals(a.album.pathOf(pic)),"lost file");
            a.go("Hidden");a.photoAlbums.key=new byte[32];a.tick(0,false);
            check(a.photoAlbums.key==null&&!a.page.equals("Hidden"),"focus lock");
            String code=RelayInvite.create(root.resolve("remote"),"Alex","relay.example.org","24751","ab".repeat(32));
            var parsed=RelayInvite.parse(code,"Alex");
            check(parsed.port()==24751&&!parsed.toString().contains(parsed.token()),"private invite");
            for(String bad:new String[]{code.replace("Alex","Someone"),code.replace("24751","65536"),code.replace("relay.example.org","user@host.invalid"),code.substring(0,code.length()-1)}){
                try{RelayInvite.parse(bad,"Alex");throw new AssertionError("malformed invite accepted");}catch(java.io.IOException expected){checks++;}
            }
            a.home();a.open("Notifications");draw(a);
            ImageIO.write(a.body,"png",Path.of("build/alerts170.png").toFile());
            a.click(90,165,0);check(a.album.yes("alerts.private"),"message privacy");
            a.open("Lock Screen");draw(a);a.click(205,263,0);
            check(a.album.yes("lock.pixel"),"pixel clock toggle");
            draw(a);a.click(205,312,0);
            check(a.album.yes("clock24")&&a.clock().length()==5,"time format");
            draw(a);a.click(170,550,0);draw(a);check(a.page.equals("Lock"),"lock preview");
            a.home();a.go("Hidden");a.photoAlbums.key=new byte[32];draw(a);a.go("Settings");a.go("Home");
            check(!a.recent.containsKey("Settings"),"unpainted route cannot retain private pixels");
        }
        System.out.println("Regression PASS "+checks+" checks");
    }
}