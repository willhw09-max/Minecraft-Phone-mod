package dev.pocket;

import java.awt.image.BufferedImage;
import java.net.InetAddress;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.function.BooleanSupplier;

/** Private loopback-only, disposable end-to-end Snap protocol test. */
public final class SnapTest {
    private static int checks;
    private static void check(boolean q,String name){if(!q)throw new AssertionError(name);checks++;}
    private static void await(String label,BooleanSupplier q)throws Exception{
        long end=System.nanoTime()+6_000_000_000L;
        while(!q.getAsBoolean()&&System.nanoTime()<end)Thread.sleep(10);
        check(q.getAsBoolean(),label);
    }
    private static void join(Comms c,Relay r,String token)throws Exception{
        c.connect("127.0.0.1",r.port(),token);await("authenticated",()->c.online);
    }
    private static BufferedImage picture(){
        var image=new BufferedImage(128,96,BufferedImage.TYPE_INT_RGB);
        for(int y=0;y<image.getHeight();y++)for(int x=0;x<image.getWidth();x++)image.setRGB(x,y,((x*2)<<16)|((y*2)<<8)|100);
        return image;
    }
    private static void tap(Phone p,int x,int y){
        p.transition=p.wake=p.noticeStart=0;p.noteUntil=0;
        p.render();p.click(x,y,0);p.release(x,y);
    }
    private static void ui()throws Exception{
        Path dir=Files.createTempDirectory(Path.of("build"),"snap-ui-");
        String alice=Relay.provision(dir,"Alice"),bob=Relay.provision(dir,"Bob");
        try(Relay r=new Relay(dir,InetAddress.getByName("127.0.0.1"),0,null);
            Phone a=new Phone(dir.resolve("a"),"Alice");Phone b=new Phone(dir.resolve("b"),"Bob")){
            Thread.startVirtualThread(r::run);join(a.net,r,alice);join(b.net,r,bob);
            await("UI presence",()->a.net.present.contains("Bob"));
            a.net.request("Bob");await("UI request",()->b.net.requests.contains("Alice"));b.net.accept("Alice");
            await("UI acceptance",()->a.net.contacts.contains("Bob")&&b.net.contacts.contains("Alice"));
            a.album.set("hide.Snap",false);b.album.set("hide.Snap",false);a.home();b.home();a.open("Snap");b.open("Snap");
            a.album.save(picture(),false);
            tap(a,102,245);tap(a,45,188);tap(a,190,187);
            check(r.pendingSnaps()==0&&b.net.snapOffers().isEmpty(),"UI preview requires confirmation");
            tap(a,180,544);await("UI confirmed send",()->b.net.snapOffers().size()==1);
            tap(b,210,334);await("UI claimed",()->b.net.currentSnap()!=null);
            b.transition=b.wake=b.noticeStart=0;b.noteUntil=0;b.render();
            check(b.net.currentSnap()!=null&&b.album.pics.isEmpty(),"viewer doesn't save photo");
            tap(b,180,590);check(b.net.currentSnap()==null&&r.pendingSnaps()==0,"UI close clears claimed snap");
            check(a.net.sendSnap("Bob",picture()),"send another for focus test");await("focus offer",()->b.net.snapOffers().size()==1);
            tap(b,210,334);await("focus view",()->b.net.currentSnap()!=null);
            b.tick(.01,false);check(b.net.currentSnap()==null,"losing focus clears view");
            check(a.net.sendSnap("Bob",picture()),"send for TTL");await("TTL offer",()->b.net.snapOffers().size()==1);
            r.expireSnaps(System.nanoTime()+61_000_000_000L);await("relay TTL expiration",()->r.pendingSnaps()==0&&b.net.snapOffers().isEmpty());
            check(b.net.currentSnap()==null,"expired offer cannot reveal image");
        }
    }
    static void legacyCompatibility()throws Exception{
        Path dir=Files.createTempDirectory(Path.of("build"),"snap-legacy-");
        String token=Relay.provision(dir,"New"),legacy=Relay.provision(dir,"Old");
        InetAddress loop=InetAddress.getByName("127.0.0.1");
        try(Relay r=new Relay(dir,loop,0,null);Comms c=new Comms("New")){
            Thread.startVirtualThread(r::run);join(c,r,token);
            try(java.net.Socket socket=new java.net.Socket(loop,r.port())){
                socket.setSoTimeout(6000);var in=new java.io.DataInputStream(socket.getInputStream());var out=new java.io.DataOutputStream(socket.getOutputStream());
                out.writeInt(0x504F4301);out.writeUTF("Old");out.writeUTF(legacy);out.flush();check(in.readUTF().equals("OK"),"legacy handshake");
                Wire.P pkt;do{pkt=Wire.P.read(in);}while(!pkt.op().equals("READY"));
                // Old v1 client ignores the optional FEATURES advertisement.
                await("legacy presence",()->c.present.contains("Old"));c.request("Old");
                do{pkt=Wire.P.read(in);}while(!pkt.op().equals("REQUEST"));
                new Wire.P("ACCEPT","New","").write(out);out.flush();await("legacy contact",()->c.contacts.contains("Old"));
                check(c.sendSnap("Old",picture()),"new client can ask relay to send");
                await("legacy recipient version rejected",()->c.events.stream().anyMatch(e->e.text().contains("Both phones must support Snap")));
                check(r.pendingSnaps()==0,"no queued payload for legacy recipient");
                c.send("Old","legacy text still works");
                do{pkt=Wire.P.read(in);check(!pkt.op().equals("SNAP_OFFER"),"legacy receives no unsupported offer");}while(!pkt.op().equals("TEXT"));
                check(pkt.data().equals("legacy text still works"),"legacy messages remain compatible");
            }
        }
        // Minimal old relay replies with the original v1 handshake/snapshot, no FEATURES.
        var oldText=new java.util.concurrent.atomic.AtomicBoolean();
        try(java.net.ServerSocket old=new java.net.ServerSocket(0,8,loop);Comms fresh=new Comms("New")){
            Thread.startVirtualThread(()->{
                try(java.net.Socket socket=old.accept()){
                    socket.setSoTimeout(8000);var in=new java.io.DataInputStream(socket.getInputStream());var out=new java.io.DataOutputStream(socket.getOutputStream());
                    if(in.readInt()!=0x504F4301)return;in.readUTF();in.readUTF();
                    out.writeUTF("OK");new Wire.P("CONTACT","Old","1234567").write(out);new Wire.P("PRESENT","Old","0,0").write(out);new Wire.P("READY","","7654321").write(out);out.flush();
                    for(;;){Wire.P p=Wire.P.read(in);if(p.op().equals("TEXT")&&p.data().equals("still connected"))oldText.set(true);}
                }catch(java.io.IOException ignored){}
            });
            fresh.connect("127.0.0.1",old.getLocalPort(),"test-only");await("old relay connected",()->fresh.online);
            check(!fresh.snapSupported&&!fresh.sendSnap("Old",picture()),"old relay explicitly unsupported");
            fresh.send("Old","still connected");await("old relay receives regular text",oldText::get);
        }
    }
    public static void main(String[] args)throws Exception{
        Files.createDirectories(Path.of("build"));
        Path dir=Files.createTempDirectory(Path.of("build"),"snap-");
        String alice=Relay.provision(dir,"Alice"),bob=Relay.provision(dir,"Bob"),eve=Relay.provision(dir,"Eve");
        InetAddress loop=InetAddress.getByName("127.0.0.1");
        String unclaimed;
        try(Relay relay=new Relay(dir,loop,0,null);Comms a=new Comms("Alice");Comms b=new Comms("Bob");Comms c=new Comms("Eve")){
            Thread.startVirtualThread(relay::run);join(a,relay,alice);join(b,relay,bob);join(c,relay,eve);
            await("presence",()->a.present.contains("Bob")&&a.present.contains("Eve"));
            check(!a.sendSnap("Bob",picture()),"not contacts");
            a.request("Bob");await("request",()->b.requests.contains("Alice"));b.accept("Alice");
            await("mutual contact",()->a.contacts.contains("Bob")&&b.contacts.contains("Alice"));
            check(!a.sendSnap("Eve",picture()),"unrelated contact denied");
            check(a.sendSnap("Bob",picture()),"send chosen photo");
            await("recipient gets metadata",()->b.snapOffers().size()==1);
            Comms.SnapOffer offer=b.snapOffers().getFirst();check(offer.from().equals("Alice"),"authenticated sender");
            check(a.snapOffers().isEmpty()&&c.snapOffers().isEmpty(),"no sender or third-party inbox");
            check(b.currentSnap()==null&&b.messages("Alice").isEmpty(),"no photo until opened; not in history");
            check(!c.openSnap(offer.id()),"unoffered id cannot be opened");
            check(relay.pendingSnaps()==1,"relay holds only one ephemeral photo");
            check(b.openSnap(offer.id()),"claim");await("view delivered",()->b.currentSnap()!=null);
            check(b.currentSnap().photo().getWidth()==128,"valid decoded image");
            check(relay.pendingSnaps()==0&&!b.openSnap(offer.id()),"one-view relay deletion");
            check(b.currentSnap().expires()-System.nanoTime()<=10_000_000_000L,"10-second view");
            b.cancelSnapView();check(b.currentSnap()==null,"closing drops payload");
            check(a.sendSnap("Bob",picture()),"send another");await("second offer",()->b.snapOffers().size()==1);
            check(b.dismissSnap(b.snapOffers().getFirst().id()),"dismiss");
            await("dismiss relay deletion",()->relay.pendingSnaps()==0);
            check(a.sendSnap("Bob",picture()),"third send");await("third offer",()->b.snapOffers().size()==1);
            b.block("Alice",true);await("block purges both",()->b.blocked.contains("Alice")&&relay.pendingSnaps()==0&&b.snapOffers().isEmpty());
            check(!b.openSnap(offer.id())&&!a.sendSnap("Bob",picture()),"blocked contact denied");
            b.block("Alice",false);await("unblock",()->!b.blocked.contains("Alice"));a.request("Bob");
            await("new request",()->b.requests.contains("Alice"));b.accept("Alice");await("accepted",()->a.contacts.contains("Bob")&&b.contacts.contains("Alice"));
            check(a.sendSnap("Bob",picture()),"send to reaccepted contact");await("offer",()->b.snapOffers().size()==1);
            unclaimed=b.snapOffers().getFirst().id();
            b.disconnect();await("disconnect purges relay",()->relay.pendingSnaps()==0&&!a.present.contains("Bob"));
            check(b.snapOffers().isEmpty()&&!b.openSnap(unclaimed)&&!a.sendSnap("Bob",picture()),"offline not retained");
            join(b,relay,bob);await("presence after reconnect",()->a.present.contains("Bob"));
            check(a.sendSnap("Bob",picture()),"new pending before shutdown");await("pending again",()->b.snapOffers().size()==1);
        }
        try(Relay relay=new Relay(dir,loop,0,null);Comms b=new Comms("Bob")){
            Thread.startVirtualThread(relay::run);join(b,relay,bob);
            check(relay.pendingSnaps()==0&&b.snapOffers().isEmpty()&&b.messages("Alice").isEmpty(),"no restart persistence");
        }
        ui();legacyCompatibility();
        System.out.println("Snap PASS  "+checks+" checks");
    }
}
