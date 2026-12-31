package dev.pocket;

import dev.pocket.Wire.P;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.lang.reflect.Method;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyStore;
import java.util.*;
import java.util.concurrent.BlockingQueue;
import java.util.function.BooleanSupplier;
import javax.net.ssl.KeyManagerFactory;

/** Two actual Cloud endpoints with a local in-memory relay. No real account or socket. */
public final class CloudMediaTest {
    private static int checks;
    static void check(boolean ok,String why){if(!ok)throw new AssertionError(why);checks++;}
    static Object field(Object owner,String name,Object... set)throws Exception{
        var f=owner.getClass().getDeclaredField(name);f.setAccessible(true);
        if(set.length!=0)f.set(owner,set[0]);
        return f.get(owner);
    }
    private static PairIdentity synthetic(Path folder)throws Exception{
        char[] pass=UUID.randomUUID().toString().toCharArray();
        var store=KeyStore.getInstance("PKCS12");
        try(var in=new ByteArrayInputStream(PrivateHost.keyStore(folder,"127.0.0.1",pass,true))){store.load(in,pass);}
        var factory=KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm());factory.init(store,pass);
        return new PairIdentity(factory.getKeyManagers(),Wire.fingerprint(store.getCertificate("pocket")));
    }
    static final class End {
        final String number,session;
        final PairIdentity identity;
        final Comms comms;
        final Cloud cloud;
        final BlockingQueue<Object> in,out;
        final Method receive;
        final long generation;
        @SuppressWarnings("unchecked")
        End(Comms c,String digits)throws Exception{
            number="P"+digits;session=digits.substring(0,1).repeat(16);comms=c;
            check(!c.cloudMode&&!c.online,"test requires an offline phone");
            Path dir=Files.createTempDirectory("pocket-peer-");
            cloud=new Cloud(c.me);identity=synthetic(dir);
            field(cloud,"identityFolder",dir);field(cloud,"identity",identity);
            field(c,"cloud",cloud);c.cloudMode=true;
            in=(BlockingQueue<Object>)field(cloud,"inbound");out=(BlockingQueue<Object>)field(cloud,"outbound");
            receive=Comms.class.getDeclaredMethod("receive",long.class,P.class);receive.setAccessible(true);
            generation=(long)field(c,"generation");
            directory("FEATURES","","tls1");directory("READY","",digits);
        }
        void directory(String op,String peer,String data){
            in.add(op+"\t"+peer+"\t"+data+"\t\t1\t");
        }
        void meet(End other){
            directory("CONTACT",other.number,other.number.substring(1));
            directory("PEER",other.number,other.identity.pin()+other.session);
        }
        void deliver(End other)throws Exception{
            if(!in.isEmpty()){
                P end=new P("SENTINEL","","");
                in.add(end);
                for(P packet;(packet=cloud.read())!=end;)receive.invoke(comms,generation,packet);
            }
            for(Object flight;(flight=out.poll())!=null;){
                ByteBuffer buf=((ByteBuffer)field(flight,"data")).duplicate();
                byte[] bytes=new byte[buf.remaining()];buf.get(bytes);
                check(bytes.length<=106520&&new String(bytes,0,24,StandardCharsets.US_ASCII).equals(other.number+other.session),"valid Cloud flight");
                System.arraycopy((number+session).getBytes(StandardCharsets.US_ASCII),0,bytes,0,24);
                other.in.add(bytes);
            }
        }
        boolean busy(){return !in.isEmpty()||!out.isEmpty();}
    }
    static final class Pair implements AutoCloseable {
        final End left,right;
        Pair(Comms a,Comms b)throws Exception{
            left=new End(a,"1111111");right=new End(b,"2222222");
            left.meet(right);right.meet(left);pump();
            String code=a.safetyCode(right.number);
            check(!code.isEmpty()&&code.equals(b.safetyCode(left.number)),"safety codes agree");
            check(!a.mediaReady(right.number)&&!b.mediaReady(left.number),"apps unavailable before approval");
            check(a.verifyPeer(right.number,code),"approve first phone");pump();
            check(!a.mediaReady(right.number)&&!b.mediaReady(left.number),"both approvals required");
            check(b.verifyPeer(left.number,code),"approve second phone");pump();
            check(a.mediaReady(right.number)&&b.mediaReady(left.number),"both phones advertised apps");
        }
        void pump()throws Exception{
            for(int i=0;i<100;i++){
                left.deliver(right);right.deliver(left);
                if(!left.busy()&&!right.busy())return;
            }
            throw new AssertionError("unexpected loop");
        }
        void await(BooleanSupplier ready)throws Exception{
            for(int i=0;i<200;i++){pump();if(ready.getAsBoolean())return;Thread.sleep(15);}
            throw new AssertionError("timed out waiting for media");
        }
        public void close(){left.comms.disconnect();right.comms.disconnect();}
    }

    static void protocol(){
        List<P> log=new ArrayList<>(),wire=new ArrayList<>();
        var conversation=new PrivateConversation("Alex",log::add,(who,p)->wire.add(p));
        String bob="P2222222",eve="P3333333",id=UUID.randomUUID().toString();
        byte[] image={(byte)255,(byte)216,1,2,3,4,5,6,(byte)255,(byte)217};
        P snap=new P("SNAP",bob,"","",0,image),apps=new P("APPS","","media1");
        check(!conversation.send(snap)&&conversation.send(new P("TEXT",bob,"Hi")),"legacy chat works without new media");
        conversation.receive(bob,apps);conversation.receive(eve,apps);
        check(conversation.send(snap),"offer");
        P offer=wire.get(wire.size()-1);
        check(offer.op().equals("SNAP_OFFER")&&offer.bytes().length==0,"sender holds the image");
        P open=new P("SNAP_OPEN","","",offer.id());
        conversation.receive(eve,open);conversation.receive(bob,open);conversation.receive(bob,open);
        check(wire.stream().filter(p->p.op().equals("SNAP_VIEW")).count()==1,"one-time release");
        check(wire.get(wire.size()-3).op().equals("SNAP_GONE")&&wire.get(wire.size()-2).op().equals("SNAP_VIEW"),"bound to recipient");
        check(!conversation.send(new P("DROP",bob,"",id,0,new byte[16])),"no clip without consent");
        conversation.receive(bob,new P("VOICE","","640000",id,65536,new byte[65536]));
        conversation.receive(bob,new P("VOICE","","999999",id,0,new byte[65536]));
        conversation.receive(bob,new P("VOICE","","3",id,0,new byte[3]));
        conversation.receive(bob,new P("SNAP_VIEW","","",id,0,image));
        check(log.stream().noneMatch(p->Set.of("VOICE","SNAP_VIEW").contains(p.op())),"malformed audio and unsolicited photos ignored");
        conversation.away(bob);
        check(!conversation.mediaReady(bob)&&!conversation.send(snap),"disconnect resets capabilities");
    }
    public static void main(String[] args)throws Exception{
        protocol();
        try(Comms a=new Comms("Alex");Comms b=new Comms("Steve");Pair link=new Pair(a,b)){
            String alice=link.left.number,bob=link.right.number,id=UUID.randomUUID().toString();
            byte[] note=new byte[600000];new Random(42).nextBytes(note);
            check(a.sendMemo(bob,note),"enqueue voice");link.pump();
            check(Arrays.equals(note,b.messages(alice).get(0).voice()),"ordered voice chunks");
            check(Arrays.equals(note,a.messages(bob).get(0).voice()),"sender sees a delivered voice note");
            b.read(alice);link.pump();check(a.messages(bob).get(0).read(),"voice read receipt");
            var photo=new BufferedImage(540,720,BufferedImage.TYPE_INT_RGB);
            check(a.sendSnap(bob,photo),"enqueue snap");link.await(()->!b.snapOffers().isEmpty());
            String sid=b.snapOffers().get(0).id();
            check(b.openSnap(sid),"claim snap");link.pump();
            check(b.currentSnap()!=null&&b.currentSnap().photo().getWidth()==540&&!b.openSnap(sid),"one view");
            b.cancelSnapView();check(b.messages(alice).size()==1,"snap is absent from chats");
            for(String kind:List.of("POST:hello","STORY:hi","MAP:0","WATCH:","XYZ:XYZ -4, 20, 15","STOP:")){
                String body="C19:"+kind.replaceFirst(":",":"+id+":");
                a.game(bob,body);link.pump();
                check(b.events.stream().anyMatch(e->e.from().equals(alice)&&e.type().equals("game")&&e.text().equals(body)),"control "+kind);
            }
            var seen=new ArrayList<P>();b.mediaPacket=seen::add;a.mediaPacket=seen::add;
            a.game(bob,"C19:VIDEO:"+id+":65552");link.pump();
            check(!a.sendMedia(bob,id,0,new byte[65536]),"acceptance required");
            b.game(alice,"C19:OK:"+id+":");link.pump();
            check(!a.sendMedia(bob,id,12,new byte[8]),"wrong offset");
            check(a.sendMedia(bob,id,0,new byte[65536])&&a.sendMedia(bob,id,65536,new byte[16]),"clip chunks");
            link.pump();check(seen.size()==2&&seen.get(1).time()==65536,"clip arrived in order");
            check(b.sendMedia(alice,id,65552,new byte[0]),"clip ack");link.pump();
            check(seen.size()==3&&seen.get(2).peer().equals(bob),"clip ack received");
            check(!b.sendMedia(alice,id,65552,new byte[0]),"clip ack one use");
            // Exercise the original 480-pixel wire format with pre-1.11.2 capabilities.
            // CloudFrameQualityTest covers negotiated video in both directions.
            var capabilities=(PrivateConversation)field(link.left.cloud,"conversation");
            capabilities.away(bob);
            capabilities.receive(bob,new P("APPS","","media1"));
            capabilities.receive(bob,new P("APPS","","scores1"));
            check(a.mediaReady(bob)&&!link.left.cloud.hdVideo(bob),"old peer keeps the original capabilities");
            a.call(bob,true);link.pump();check(b.incoming,"FaceTime ring");
            b.answer(true);link.pump();check(a.active&&b.active,"FaceTime answered");
            a.camera(true);a.frame(photo);
            link.await(()->b.frames.containsKey(alice));
            check(b.frames.get(alice).getHeight()==480,"video frame over verified tunnel");
            a.camera(false);link.pump();check(!b.frames.containsKey(alice),"stop clears peer camera");
            a.hangup();link.pump();check(!a.active&&!b.active,"hangup");
            Object old=a.mediaBinding(bob);
            link.left.directory("AWAY",bob,"");link.right.directory("AWAY",alice,"");link.pump();
            check(!a.mediaReady(bob)&&!a.sendMemo(bob,note),"offline media rejected");
            link.left.meet(link.right);link.right.meet(link.left);link.pump();
            check(a.mediaReady(bob)&&a.mediaBinding(bob)!=old,"new session, same verified contact");
            check(!a.boundMedia(new P("VOICE",bob,"","",0,note),old),"stale capture blocked");
        }
        System.out.println("Cloud media: "+checks+" checks passed");
    }
}
