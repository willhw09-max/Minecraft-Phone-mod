package dev.pocket;

import dev.pocket.Wire.P;
import java.awt.image.BufferedImage;
import java.io.*;
import java.net.*;
import java.nio.file.*;
import java.security.KeyStore;
import java.util.*;
import java.util.function.BooleanSupplier;
import javax.net.ssl.*;

/** No external network, no real accounts and no microphone access. */
public final class RelayCheck {
    private static int checks;
    private static void check(boolean ok,String label){
        if(!ok)throw new AssertionError(label);
        System.out.println("ok "+(++checks)+"  "+label);
    }
    private static void waitFor(String label,BooleanSupplier test)throws InterruptedException {
        long end=System.nanoTime()+8_000_000_000L;
        while(!test.getAsBoolean()&&System.nanoTime()<end)Thread.sleep(10);
        check(test.getAsBoolean(),label);
    }
    private static boolean event(Comms c,String type,String data){
        return c.events.stream().anyMatch(e->type.equals(e.type())&&data.equals(e.text()));
    }
    private static void friends(Comms a,Comms b)throws Exception{
        a.request(b.me);waitFor("request "+a.me+" -> "+b.me,()->b.requests.contains(a.me));
        b.accept(a.me);
        waitFor("mutual "+a.me+" and "+b.me,()->a.contacts.contains(b.me)&&b.contacts.contains(a.me));
    }
    private static void connect(Comms a,int port,Map<String,String> tokens)throws Exception {
        a.connect("127.0.0.1",port,tokens.get(a.me));waitFor("connected "+a.me,()->a.online);
    }
    private static void group(Comms a,Comms b,Comms c,Comms d,Comms e)throws Exception{
        a.call(b.me,true);
        waitFor("caller/callee states",()->a.outgoing&&b.incoming&&b.caller.equals(a.me)&&b.video&&!b.mic&&!b.camera);
        b.answer(true);waitFor("accepted without enabling capture",()->a.active&&b.active&&!a.mic&&!a.camera&&!b.mic&&!b.camera);
        check(a.callSince>0&&a.callId.equals(b.callId)&&a.participants.size()==2,"shared call id and clock");
        a.invite(c.me);waitFor("group invite",()->c.incoming&&a.invited.contains(c.me));
        c.answer(false);waitFor("decline leaves existing call active",()->!c.incoming&&!a.invited.contains(c.me)&&a.active&&b.active);
        a.invite(c.me);waitFor("can reinvite",()->c.incoming);
        c.answer(true);waitFor("three members",()->c.active&&a.participants.size()==3&&b.participants.size()==3);
        a.invite(d.me);waitFor("fourth invited",()->d.incoming);
        d.answer(true);waitFor("four members",()->d.active&&a.participants.size()==4);
        a.invite(e.me);waitFor("fifth ringing without media",()->e.incoming&&a.invited.contains(e.me));
        BufferedImage sample=new BufferedImage(500,800,BufferedImage.TYPE_INT_ARGB);
        sample.setRGB(50,60,0xff990000);
        a.frame(sample);
        check(!a.camera&&a.frames.isEmpty(),"disabled camera rejects frames");
        a.camera(true);a.frame(sample);
        waitFor("video sent to accepted peers",()->b.frames.containsKey("Alice")&&c.frames.containsKey("Alice")&&d.frames.containsKey("Alice"));
        check(e.frames.isEmpty()&&b.frames.get(a.me).getHeight()==432,"group frames bounded and private");
        a.camera(false);
        waitFor("camera off clears local and remote previews",()->a.frames.isEmpty()&&b.frames.isEmpty()&&c.frames.isEmpty()&&d.frames.isEmpty());
        Thread.sleep(150);a.camera(true);a.frame(sample);a.camera(false);
        Thread.sleep(250);
        check(b.frames.isEmpty()&&c.frames.isEmpty(),"pending camera frame cannot reappear after switch off");
        e.answer(true);waitFor("fifth joins",()->e.active&&a.participants.size()==5&&e.participants.size()==5);
        a.frame(sample);check(e.frames.isEmpty(),"stopped camera remains off after new member joins");
        e.hangup();waitFor("fifth leaves",()->!e.active&&a.participants.size()==4);
        a.hangup();waitFor("group continues after host leaves",()->!a.active&&b.participants.size()==3&&c.active&&d.active);
        d.disconnect();waitFor("group membership follows disconnect",()->b.active&&b.participants.size()==2);
        b.hangup();waitFor("final participant leaves call",()->!b.active&&!c.active&&c.callId.isEmpty()&&c.frames.isEmpty()&&!c.mic&&!c.camera);
        waitFor("call log",()->!b.recent.isEmpty()&&b.recent.getFirst().video());
    }
    private static void voicePackets(int port,String token,Comms a)throws Exception{
        try(Socket s=new Socket("127.0.0.1",port)){
            s.setSoTimeout(4_000);
            DataOutputStream out=new DataOutputStream(s.getOutputStream());
            DataInputStream in=new DataInputStream(s.getInputStream());
            out.writeInt(0x504F4301);out.writeUTF("Eve");out.writeUTF(token);out.flush();
            check("OK".equals(in.readUTF()),"test device connects");
            while(!P.read(in).op().equals("READY")){}
            byte[] silence=new byte[3200];
            new P("VOICE","Alice","","",0,silence).write(out);out.flush();
            waitFor("voice note delivered",()->a.messages("Eve").stream().anyMatch(m->Arrays.equals(m.voice(),silence)));
            new P("GAME","Alice","pass","",0,Wire.NONE).write(out);out.flush();
            waitFor("sender identity comes from session",()->a.events.stream().anyMatch(e->e.type().equals("game")&&e.from().equals("Eve")&&e.text().equals("pass")));
        }
    }
    private static void mediaTest(int port,Map<String,String> tokens)throws Exception{
        try(Socket u=new Socket("127.0.0.1",port);Socket v=new Socket("127.0.0.1",port)){
            Socket[] sockets={u,v}; String[] ids={"Alice","Bob"};
            DataInputStream[] in=new DataInputStream[2];
            DataOutputStream[] out=new DataOutputStream[2];
            for(int j=0;j<2;j++){
                sockets[j].setSoTimeout(3000);in[j]=new DataInputStream(sockets[j].getInputStream());out[j]=new DataOutputStream(sockets[j].getOutputStream());
                out[j].writeInt(0x504F4301);out[j].writeUTF(ids[j]);out[j].writeUTF(tokens.get(ids[j]));out[j].flush();
                check("OK".equals(in[j].readUTF()),"test receiver "+ids[j]);
                while(!P.read(in[j]).op().equals("READY")){}
            }
            new P("CALL","Bob","0").write(out[0]);out[0].flush();
            P ring;do{ring=P.read(in[1]);}while(!ring.op().equals("RING"));
            new P("ANSWER","","1",ring.id()).write(out[1]);out[1].flush();
            P room;do{room=P.read(in[1]);}while(!room.op().equals("ROOM"));
            byte[] pcm=new byte[640];pcm[120]=1;
            new P("AUDIO","","",room.id(),0,pcm).write(out[0]);out[0].flush();
            P voice=P.read(in[1]);
            check(voice.op().equals("AUDIO")&&voice.peer().equals("Alice")&&Arrays.equals(pcm,voice.bytes()),"20 ms call packet reaches correct peer unmodified");
        }
    }
    @SuppressWarnings("try") // Closing and reconnecting the same game client is an explicit test.
    public static void main(String[] args)throws Exception{
        Path root=Path.of("work/nettest");Files.createDirectories(root);
        Path dir=Files.createTempDirectory(root,"relay-test-");
        InetAddress loop=InetAddress.getByName("127.0.0.1");
        Map<String,String> tokens=new HashMap<>();
        for(String name:List.of("Alice","Bob","Cara","Dean","Eve"))tokens.put(name,Relay.provision(dir,name));
        boolean denied=false;
        try {Relay.provision(dir,"alice");} catch(IOException expected){denied=true;}
        check(denied,"case collision refused");
        check(!Files.readString(dir.resolve("users.properties")).contains(tokens.get("Alice")),"plain token absent from disk");
        try{new Relay(dir,InetAddress.getByName("0.0.0.0"),0,null).close();throw new AssertionError("public cleartext");}
        catch(IOException expected){check(expected.getMessage().contains("PKCS12"),"non-local cleartext refused");}
        try {P.read(new DataInputStream(new ByteArrayInputStream(new byte[10])));throw new AssertionError("truncation");}
        catch(EOFException expected){check(true,"truncated packet rejected");}
        boolean bad=false;
        try{Comms.decode(new byte[]{1,2,3},1024);}catch(IOException expected){bad=true;}
        check(bad,"invalid photo skipped");
        int port;
        try(Comms a=new Comms("Alice");Comms b=new Comms("Bob");Comms c=new Comms("Cara");Comms d=new Comms("Dean");Comms e=new Comms("Eve")){
            Relay first=new Relay(dir,loop,0,null);
            try(first){
                port=first.port();Thread.startVirtualThread(first::run);
                a.connect("127.0.0.1",port,tokens.get("Alice"),"unrecognized");
                check(!a.online&&a.status.contains("fingerprint"),"malformed certificate pin rejected before dialing");
                a.connect("127.0.0.1",port,"invalid");waitFor("invalid account token refused",()->!a.online&&a.status.startsWith("Invalid"));
                connect(a,port,tokens);connect(b,port,tokens);connect(c,port,tokens);connect(d,port,tokens);connect(e,port,tokens);
                a.presence(true,0xff112233);
                waitFor("held phone color reaches peers",()->b.holding.contains("Alice")&&Integer.valueOf(0xff112233).equals(b.cases.get("Alice")));
                a.send("Bob","premature");waitFor("contacts only",()->event(a,"status","Add this contact first")&&b.messages("Alice").isEmpty());
                friends(a,b);friends(a,c);friends(a,d);friends(a,e);
                a.typing("Bob");waitFor("typing notice",()->b.typingNow("Alice"));
                a.send("Bob","hello \uD83D\uDC4B");waitFor("sent and received",()->b.messages("Alice").size()==1&&a.messages("Bob").size()==1&&!b.typingNow("Alice"));
                b.read("Alice");waitFor("read receipt",()->a.messages("Bob").getFirst().read());
                a.photo("Bob",new BufferedImage(1234,456,BufferedImage.TYPE_INT_RGB));
                waitFor("photo transmitted",()->b.messages("Alice").stream().anyMatch(m->m.photo()!=null&&m.photo().getWidth()==1024));
                a.game("Bob","game|invite|1");waitFor("game event",()->event(b,"game","game|invite|1"));
                group(a,b,c,d,e);
                e.disconnect();waitFor("disconnect presence",()->!a.present.contains("Eve"));voicePackets(port,tokens.get("Eve"),a);
                c.block("Alice",true);waitFor("block removes both contacts and hides presence",()->!a.contacts.contains("Cara")&&c.blocked.contains("Alice")&&!a.present.contains("Cara"));
                a.call("Cara",false);waitFor("block rejects call",()->event(a,"status","Contact unavailable")&&!c.incoming);
                c.block("Alice",false);waitFor("unblocking only restores presence",()->a.present.contains("Cara")&&!a.contacts.contains("Cara"));
                friends(a,c);
                a.call("Bob",false);b.call("Alice",false);
                waitFor("simultaneous calls resolve to one invitation",()->(a.incoming&&b.outgoing||b.incoming&&a.outgoing)&&a.callId.equals(b.callId));
                if(a.incoming)a.answer(false);else b.answer(false);
                waitFor("decline clears both sides",()->a.callId.isEmpty()&&b.callId.isEmpty());
                int logs=a.recent.size();
                a.call("Bob",false);a.hangup();
                waitFor("hang up before placement reply",()->a.recent.size()>logs&&a.callId.isEmpty()&&b.callId.isEmpty());
                a.call("Bob",true);waitFor("re-dial after cancellation",()->b.incoming&&a.outgoing);
                b.answer(true);b.hangup();
                waitFor("late join response cannot reopen call",()->a.callId.isEmpty()&&b.callId.isEmpty()&&!b.active&&!b.mic&&!b.camera);
                b.close();waitFor("closed client leaves",()->!a.present.contains("Bob"));
                a.send("Bob","offline message");waitFor("offline queue",()->a.messages("Bob").size()==3);
                connect(b,port,tokens);
                check(b.messages("Alice").getLast().text().equals("offline message"),"reopened client receives history");
                c.block("Alice",true);waitFor("block saved before restart",()->c.blocked.contains("Alice"));
            }
            waitFor("relay shutdown invalidates session",()->!a.online&&!b.online);
            try(Relay again=new Relay(dir,loop,port,null)){
                Thread.startVirtualThread(again::run);
                waitFor("automatic recovery after restart",()->a.online&&b.online&&c.online);
                check(a.contacts.contains("Bob")&&b.messages("Alice").size()==3&&a.messages("Bob").getFirst().read()
                    &&b.messages("Alice").get(1).photo()!=null&&!b.recent.isEmpty()&&c.blocked.contains("Alice"),"contacts, photo, text, receipt, log and block persisted");
                connect(d,port,tokens);
                a.close();b.close();c.close();
                waitFor("relay releases test accounts",()->!d.present.contains("Alice")&&!d.present.contains("Bob"));
                d.close();
                mediaTest(port,tokens);
            }
        }
        if(args.length>0){
            KeyStore ks=KeyStore.getInstance("PKCS12");
            char[] pw="test-only".toCharArray();
            try(InputStream file=Files.newInputStream(Path.of(args[0]))){ks.load(file,pw);}
            KeyManagerFactory km=KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm());km.init(ks,pw);
            SSLContext ctx=SSLContext.getInstance("TLS");ctx.init(km.getKeyManagers(),null,null);
            String pin=Wire.fingerprint(ks.getCertificate("test"));
            try(Relay secure=new Relay(dir,loop,0,ctx);Comms a=new Comms("Alice")){
                Thread.startVirtualThread(secure::run);
                a.connect("127.0.0.1",secure.port(),tokens.get("Alice"),"0".repeat(64));
                waitFor("incorrect TLS fingerprint refused",()->a.status.startsWith("TLS failed")&&!a.online);
                a.connect("127.0.0.1",secure.port(),tokens.get("Alice"),pin);
                waitFor("private TLS relay and history sync",()->a.online&&a.contacts.contains("Bob"));
            }
        }
        System.out.println("PASS  "+checks+" checks");
    }
}

