package dev.pocket;

import dev.pocket.Wire.P;
import java.nio.file.Files;
import java.util.*;
import static dev.pocket.CloudMediaTest.field;
import static dev.pocket.GameRelayTest.tap;

/** Disposable phones and an in-memory Cloud relay. No account, socket or microphone needed. */
public final class CloudReliabilityTest {
    static final String A="P1111111",B="P2222222";
    static int checks;
    static void check(boolean ok,String why){if(!ok)throw new AssertionError(why);checks++;}
    static void cycle(CloudMediaTest.Pair link,Phone a,Phone b)throws Exception{
        link.pump();a.tick(0,true);b.tick(0,true);link.pump();
    }
    static void protocol()throws Exception{
        List<P> local=new ArrayList<>(),wire=new ArrayList<>();
        var c=new PrivateConversation(A,local::add,(who,p)->wire.add(p));
        String scores="GC:S"+"99999999,".repeat(GameCenter.games.size()-1)+"99999999";
        P full=new P("GAME",B,scores);
        check(scores.length()==282&&!c.send(full),"legacy peer must not silently drop long scores");
        c.receive(B,new P("APPS","","scores1"));
        check(c.send(full),"full score list accepted after negotiation");
        check(!c.send(new P("GAME",B,"a".repeat(201)))&&!c.send(new P("GAME",B,scores+"0"))&&
              !c.send(new P("GAME",B,scores.replace('9','x'))),"ordinary game and malformed score limits");
        c.away(B);
        check(!c.send(full),"new session must negotiate again");
        c.receive(B,new P("LOG","","1Missed"));
        check(local.isEmpty(),"remote call logs ignored");
        c.send(new P("CALL",B,"0","nonce"));
        field(c,"deadline",System.nanoTime()-1);c.tick();c.tick();
        check(local.stream().filter(p->p.op().equals("LOG")&&p.data().equals("0No answer")).count()==1,
            "unanswered dial still times out once");
        c.send(new P("TEXT",B,"hi"));
        String ticket=wire.get(wire.size()-1).id();
        c.receive(B,new P("RECEIVED","","",ticket));c.away(B);c.forgetReceipts(B);
        c.receive(B,new P("READ","","",ticket));
        check(local.stream().noneMatch(p->p.op().equals("READ")),"revoked trust cannot confirm an old read");
    }
    static void messages(CloudMediaTest.Pair link,Phone a,Phone b)throws Exception{
        a.thread(B);a.type("Keep this text");a.send();
        check(a.drafts.waiting(B),"pending draft");
        link.left.deliver(link.right);link.right.deliver(link.left);link.right.deliver(link.left);
        check(b.net.messages(A).size()==1&&!link.left.in.isEmpty(),"recipient sent acknowledgement");
        link.left.directory("AWAY",B,"");link.right.directory("AWAY",A,"");
        cycle(link,a,b);
        check(a.net.messages(B).size()==1&&!a.drafts.waiting(B)&&a.get("chat."+B).isEmpty(),
            "confirmed chat and draft ACK survive immediate AWAY");
        check(!a.net.messages(B).get(0).read(),"unread until the conversation opens");
        link.left.meet(link.right);link.right.meet(link.left);cycle(link,a,b);
        b.thread(A);b.wake=b.transition=b.noteUntil=0;b.render();cycle(link,a,b);
        check(a.net.messages(B).get(0).read(),"same verified contact can mark a prior message read");
        b.home();
        a.net.send(B,"earlier");Thread.sleep(25);b.net.send(A,"later");
        cycle(link,a,b);cycle(link,a,b);
        for(Phone p:List.of(a,b)){
            var messages=p.net.messages(p==a?B:A);
            check(messages.size()==3&&messages.get(1).time()<=messages.get(2).time(),"crossing messages in local time order");
        }
        a.home();b.home();
    }
    static void calls(CloudMediaTest.Pair link,Phone a,Phone b)throws Exception{
        a.net.call(B,false);link.pump();check(b.net.incoming,"phone rings");
        a.net.hangup();link.pump();
        check(a.net.recent.size()==1&&b.net.recent.size()==1&&b.net.recent.getFirst().state().equals("Missed")
            &&a.net.recent.getFirst().state().equals("Cancelled"),"missed vs cancelled");
        a.net.call(B,false);link.pump();b.net.answer(false);link.pump();
        check(b.net.recent.getFirst().state().equals("Declined"),"declined call is not missed");
        a.net.call(B,true);link.pump();b.net.answer(true);link.pump();
        check(a.net.active&&b.net.active,"video call established");
        field(field(link.left.cloud,"conversation"),"deadline",System.nanoTime()-1);
        link.left.directory("AWAY","P3333333","");link.pump();
        check(a.net.active&&b.net.active,"elapsed ring timer cannot terminate an active call");
        b.net.hangup();link.pump();
        check(a.net.recent.size()==3&&b.net.recent.size()==3&&a.net.recent.getFirst().video()
            &&a.net.recent.getFirst().state().equals("Outgoing")&&b.net.recent.getFirst().state().equals("Incoming"),
            "one connected video log on each phone");
    }
    static void posts(CloudMediaTest.Pair link,Phone a,Phone b)throws Exception{
        a.open("Circle");b.open("Circle");cycle(link,a,b);
        tap(a,180,109);tap(a,100,189);a.inputs.put(Circle.EDIT,"Test");tap(a,180,370);
        cycle(link,a,b);
        check(a.circle.posts.size()==1&&b.circle.posts.size()==1,"both phones have the post");
        var old=a.circle.posts.get(0);
        link.left.directory("AWAY",B,"");link.right.directory("AWAY",A,"");link.pump();
        b.net.connectionEpoch++;
        link.left.meet(link.right);link.right.meet(link.left);link.pump();
        check(!Circle.livePost(a,old),"old post cannot target replacement tunnel even before next UI tick");
        cycle(link,a,b);
        check(a.circle.posts.isEmpty()&&b.circle.posts.isEmpty(),"one reconnect retires posts for both peers");
    }
    @SuppressWarnings("unchecked")
    static void games(CloudMediaTest.Pair link,Phone a,Phone b)throws Exception{
        a.home();b.home();a.open("Game Center");b.open("Game Center");cycle(link,a,b);
        int n=GameCenter.games.size();
        Object conversation=field(link.left.cloud,"conversation");
        var enabled=(Set<String>)field(field(conversation,"media"),"enabled");
        var scores=(Map<String,int[]>)field(a.center,"scores");
        var otherScores=(Map<String,int[]>)field(b.center,"scores");
        enabled.remove(B);
        b.net.game(A,"GC:S"+"12,".repeat(n-1)+"34");b.net.game(A,"GC:Q");cycle(link,a,b);
        check(!Circle.eligible(a,B)&&scores.containsKey(B)&&scores.get(B)[n-1]==34&&field(a.center,"pending").equals(B),
            "legacy score and request work without giving media permission");
        tap(a,110,443);tap(a,141,162);cycle(link,a,b);
        check(field(b.center,"pending").equals(A),"request a legacy spectator session");
        enabled.add(B);
        for(int i=0;i<n;i++)a.album.set("center.best"+i,99999999);
        a.home();a.open("Game Center");cycle(link,a,b);tap(a,225,100);tap(a,145,215);
        var extended=(Set<String>)field(conversation,"longScores");
        extended.remove(B);tap(a,145,162);cycle(link,a,b);
        check(a.note.contains("not sent")&&otherScores.isEmpty(),"unsupported long scores show failure");
        extended.add(B);tap(a,145,162);cycle(link,a,b);
        check(otherScores.containsKey(A)&&Arrays.stream(otherScores.get(A)).allMatch(i->i==99999999),
            "all 31 eight-digit scores arrive");
    }
    public static void main(String[] args)throws Exception{
        protocol();
        var dir=Files.createTempDirectory("cloud-reliability-");
        try(Phone a=new Phone(dir.resolve("a"),"Alex");Phone b=new Phone(dir.resolve("b"),"Bob");
            var link=new CloudMediaTest.Pair(a.net,b.net)){
            a.home();b.home();cycle(link,a,b);
            messages(link,a,b);calls(link,a,b);posts(link,a,b);games(link,a,b);
        }
        System.out.println("Cloud reliability passed "+checks+" checks");
    }
}
