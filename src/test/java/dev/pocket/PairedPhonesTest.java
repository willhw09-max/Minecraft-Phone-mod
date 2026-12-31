package dev.pocket;

import java.io.*;
import java.net.*;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;
import java.awt.image.BufferedImage;

/** Multiple hosts on real TLS sockets. No hardware, external route, clipboard or actual account. */
public final class PairedPhonesTest {
    static int checks;
    static void check(boolean x,String step){if(!x)throw new AssertionError(step);checks++;}
    static void waitFor(String step,BooleanSupplier test)throws Exception{
        long end=System.nanoTime()+TimeUnit.SECONDS.toNanos(12);
        while(!test.getAsBoolean()&&System.nanoTime()<end)Thread.sleep(12);
        check(test.getAsBoolean(),step);
    }
    interface Op{void run()throws Exception;}
    static void reject(String step,Op op)throws Exception{
        try{op.run();throw new AssertionError(step);}catch(IOException expected){checks++;}
    }
    static final class Device implements AutoCloseable {
        final String name;
        final Path dir;
        final PrivateHost host;
        final Comms net;
        final PeerHub peers;
        Device(Path root,String name)throws Exception{
            this.name=name;dir=root.resolve(name);
            var bind=PrivateHost.class.getDeclaredMethod("bind",Path.class,String.class,Inet4Address.class,int.class);
            bind.setAccessible(true);
            host=(PrivateHost)bind.invoke(null,dir,name,InetAddress.getByAddress(new byte[]{127,0,0,1}),0);
            net=new Comms(name);
            boolean early=name.equals("Blair");
            if(early)host.enablePairs();
            connect(net,host.ownerInvite());
            peers=host.enablePairs();
        }
        void connect(Comms c,String code)throws Exception{
            String[] fields=code.split("[|]");
            check(fields[1].equals("127.0.0.1")&&fields[3].equals(c.me),"loopback only");
            c.connect("127.0.0.1",Integer.parseInt(fields[2]),fields[4],fields[5]);
            waitFor("signed in "+name,()->c.online&&c.number.matches("[1-9][0-9]{6}"));
        }
        @Override public void close(){net.close();host.close();}
    }
    static PeerHub.Code demo(String raw)throws Exception{
        var parse=PeerHub.class.getDeclaredMethod("parse",String.class,boolean.class);
        parse.setAccessible(true);return (PeerHub.Code)parse.invoke(null,raw,true);
    }
    static void link(Device a,Device b)throws Exception{
        String raw=a.peers.code();
        reject("public parser excludes loopback",()->PeerHub.parse(raw));
        var code=demo(raw);
        check(!code.toString().contains(code.secret()),"redacted");
        b.peers.join(code);
        waitFor("approval prompt "+a.peers.status+" / "+b.peers.status,()->a.peers.request()!=null);
        var req=a.peers.request();
        check(req.name().equals(b.name)&&req.pin().equals(b.peers.fingerprint()),"device identity");
        check(!a.net.contacts.contains(b.name)&&!b.net.contacts.contains(a.name),"no premature contact");
        a.peers.answer(req,true);
        waitFor("linked",()->a.net.present.contains(b.name)&&b.net.present.contains(a.name));
        check(a.net.numbers.get(b.name).equals(b.net.number)&&b.net.numbers.get(a.name).equals(a.net.number),"preserve numbers");
        check(a.peers.remaining()==0,"single use");
        reject("already paired",()->b.peers.join(code));
    }
    static void talk(Device a,Device b)throws Exception{
        String nonce=UUID.randomUUID().toString();
        check(a.net.sendDraft(b.name,"ready",nonce),"send draft");
        waitFor("inbox",()->!b.net.messages(a.name).isEmpty());
        waitFor("receipt",()->a.net.events.stream().anyMatch(e->e.type().equals("ack")&&e.text().equals(nonce)));
        b.net.read(a.name);waitFor("read receipt",()->a.net.messages(b.name).getLast().read());
        b.net.send(a.name,"yes");
        waitFor("reply",()->a.net.messages(b.name).getLast().text().equals("yes"));
        a.net.game(b.name,"INVITE:Checkers:xyz");
        waitFor("game packet",()->b.net.events.stream().anyMatch(e->e.type().equals("game")&&e.from().equals(a.name)));
        BufferedImage frame=new BufferedImage(160,90,BufferedImage.TYPE_INT_RGB);
        a.net.photo(b.name,frame,"");
        waitFor("photo",()->b.net.messages(a.name).getLast().photo()!=null);
        b.net.call(a.name,true);waitFor("ring",()->a.net.incoming);
        a.net.answer(true);waitFor("answer",()->a.net.active&&b.net.active);
        check(!a.net.mic&&!b.net.mic&&!a.net.camera&&!b.net.camera,"no automatic mic/camera");
        a.net.camera(true);a.net.frame(frame);
        waitFor("camera",()->b.net.frames.containsKey(a.name));a.net.camera(false);
        waitFor("camera stopped",()->!b.net.frames.containsKey(a.name));
        b.net.hangup();waitFor("hang up",()->!a.net.active&&!b.net.active);
    }
    public static void main(String[] args)throws Exception{
        Path root=Files.createTempDirectory(Path.of("build"),"pair-check-");
        // Parallel game-version suites restart Alex while Blair reconnects to the saved port.
        // Give this test its own loopback endpoint instead of competing for the LAN default.
        Path portFile=Files.createDirectories(root.resolve("Alex/owner-alex/paired")).resolve("port.txt");
        try(ServerSocket probe=new ServerSocket(0,1,InetAddress.getByName("127.0.0.1"))){
            Files.writeString(portFile,Integer.toString(probe.getLocalPort()));
        }
        String id,number;
        String boundPort;
        try(Device a=new Device(root,"Alex");Device b=new Device(root,"Blair");Device c=new Device(root,"Casey");
            Comms guest=new Comms("Guest")){
            id=a.peers.fingerprint();number=a.net.number;
            boundPort=Files.readString(portFile);
            a.connect(guest,a.host.invite("Guest"));
            waitFor("guest present",()->a.net.present.contains("Guest"));
            String raw=a.peers.code();
            String example=raw.replace("127.0.0.1","192.168.2.20");
            check(PeerHub.parse(example).name().equals(a.name),"LAN parser");
            check(PeerHub.parse(raw.replace("127.0.0.1","100.90.0.1")).port()>0,"overlay parser");
            for(String ip:List.of("google.com","8.8.8.8","0.0.0.0","169.254.1.1","192.168.02.001","192.168.2.20|foo"))
                reject("bad destination",()->PeerHub.parse(raw.replace("127.0.0.1",ip)));
            a.peers.cancel();b.peers.join(demo(raw));
            waitFor("cancelled code rejected",()->!b.peers.busy());
            check(a.peers.request()==null&&a.peers.list().isEmpty(),"cancelled ticket");
            String decline=a.peers.code();b.peers.join(demo(decline));
            waitFor("prompt",()->a.peers.request()!=null);a.peers.answer(a.peers.request(),false);
            waitFor("decline",()->!b.peers.busy());check(b.peers.list().isEmpty(),"no pairing after rejection");
            b.peers.join(demo(decline));waitFor("replay denied",()->!b.peers.busy());
            check(a.peers.request()==null&&a.peers.list().isEmpty(),"no replay");
            b.peers.join(demo(a.peers.code()));
            waitFor("pending before cancel",()->a.peers.request()!=null);
            var stale=a.peers.request();b.peers.cancelJoin();
            waitFor("cancel clears both sides",()->a.peers.request()==null&&!b.peers.busy());
            a.peers.answer(stale,true);
            check(a.peers.list().isEmpty()&&b.peers.list().isEmpty(),"no stale approval");
            link(a,b);link(a,c);
            check(a.net.present.containsAll(List.of("Guest","Blair","Casey")),"parallel peers and local guest");
            check(!guest.present.contains(b.name)&&!b.net.present.contains("Guest")&&!b.net.present.contains(c.name),"no transitive visibility");
            reject("reserve paired account",()->a.host.invite("Blair"));
            talk(a,b);
            check(c.net.messages(a.name).isEmpty()&&!c.net.incoming,"third party isolation");
            c.net.call(a.name,false);waitFor("second friend ring",()->a.net.incoming);
            a.net.answer(false);waitFor("declined",()->c.net.callId.isEmpty());
            a.net.block(c.name,true);
            waitFor("blocked",()->!c.net.present.contains(a.name)&&a.net.blocked.contains(c.name));
            check(a.net.present.contains(b.name)&&guest.online,"block scoped");
            a.net.block(c.name,false);
            waitFor("unblocked",()->c.net.present.contains(a.name)&&a.net.present.contains(c.name));
            a.peers.remove(a.peers.list().stream().filter(f->f.name().equals(c.name)).findFirst().orElseThrow());
            waitFor("forgotten",()->!a.net.contacts.contains(c.name)&&!c.net.present.contains(a.name));
        }
        try(Device b=new Device(root,"Blair");Device a=new Device(root,"Alex")){
            check(a.peers.fingerprint().equals(id)&&a.net.number.equals(number),"stable identity & number");
            check(Files.readString(portFile).equals(boundPort),"paired host regained its port after restart");
            waitFor("automatic reconnect",()->a.net.present.contains(b.name)&&b.net.present.contains(a.name));
            waitFor("local history",()->a.net.messages(b.name).size()>=3&&b.net.messages(a.name).size()>=3);
            check(a.net.events.stream().noneMatch(e->e.type().equals("message")||e.text().equals("Contact added")),"no alerts for restored chats");
            check(!a.net.contacts.contains("Casey"),"forgotten stays gone");
            a.net.call(b.name,false);waitFor("voice ring",()->b.net.incoming);
            b.net.answer(true);waitFor("voice live",()->a.net.active&&b.net.active);
            a.host.close();waitFor("remote shutdown ends call",()->!b.net.active&&!b.net.present.contains(a.name));
        }
        System.out.println("Paired hosts PASS "+checks+" checks");
    }
}
