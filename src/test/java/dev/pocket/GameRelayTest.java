package dev.pocket;

import java.net.InetAddress;
import java.nio.file.*;
import java.util.function.BooleanSupplier;

/** Two separate phones and the production TCP relay, using disposable accounts and loopback only. */
public final class GameRelayTest {
    static int checks;
    static void check(boolean ok,String what){
        if(!ok)throw new AssertionError(what);
        checks++;
    }
    static void waitFor(String what,BooleanSupplier condition,Phone... phones)throws Exception{
        long until=System.nanoTime()+6_000_000_000L;
        while(!condition.getAsBoolean()&&System.nanoTime()<until){
            for(var p:phones)p.tick(0,true);
            Thread.sleep(5);
        }
        check(condition.getAsBoolean(),what);
    }
    static void tap(Phone p,int x,int y){
        p.transition=p.wake=p.noteUntil=0;p.render();p.click(x,y,0);p.release(x,y);
    }
    static void advance(Phone p){
        for(int i=0;i<12;i++)p.advanceGame(.05,true);
    }
    static Games.Hands hands(Phone p){return (Games.Hands)p.games.current;}
    static boolean queued(Phone p,String op){
        return p.net.events.stream().anyMatch(e->e.type().equals("game")&&e.text().startsWith(op+":"));
    }
    static void invite(Phone a,Phone b)throws Exception{
        a.home();a.openAs("Play",b.net.me);
        tap(a,120,480);check(a.page.equals("Stone Paper Scissors"),"selected game");
        tap(a,180,570);check(hands(a).waiting,"host waiting");
        waitFor("actual invitation",()->!b.match.isEmpty(),b);
        b.home();b.open("Invitation");
    }
    static void join(Phone a,Phone b)throws Exception{
        invite(a,b);tap(b,92,440);
        waitFor("invite accepted",()->hands(a).remote()&&!hands(a).waiting,a,b);
        check(hands(b).remote()&&hands(a).match.equals(hands(b).match),"shared match");
    }
    static void playToLastReveal(Phone a,Phone b)throws Exception{
        for(int i=0;i<3;i++){
            tap(a,60,488);
            waitFor("choice reaches peer",()->hands(b).received==0,b);
            check(hands(b).them==-1,"opponent choice not drawn before both choose");
            tap(b,300,488);
            waitFor("both revealing",()->hands(a).reveal>0&&hands(b).reveal>0,a,b);
            advance(a);if(i<2)advance(b);
        }
        check(hands(a).done&&!hands(b).done,"peer final reveal delayed");
    }
    static void arcadeMatch(Phone a,Phone b)throws Exception{
        a.home();b.home();a.open("Arcade");b.open("Arcade");
        ArcadeHub x=a.arcade,y=b.arcade;
        x.selected=y.selected=7;
        x.invite(a,b.net.me);y.invite(b,a.net.me);
        waitFor("simultaneous Arcade invitations",()->x.round!=null&&y.round!=null,a,b);
        check(x.token.equals(y.token)&&x.round instanceof BuildGrid&&y.round instanceof BuildGrid,"same Arcade session");
        BuildGrid first=(BuildGrid)x.round,second=(BuildGrid)y.round;
        check(java.util.Arrays.equals(first.goal,second.goal),"identical build prompt");
        for(int i=0;i<195;i++){x.tick(a,.25);y.tick(b,.25);}
        waitFor("exchange both designs",()->first.theirs!=null&&second.theirs!=null&&x.other==0&&y.other==0,a,b);
        tap(a,94,495);tap(b,274,495);
        waitFor("both votes delivered",()->first.rating==5&&second.rating==2,a,b);
        for(int i=0;i<3;i++){x.tick(a,.02);y.tick(b,.02);}
        check(x.recorded&&y.recorded&&first.score==50&&second.score==20&&first.won&&!second.won,"count votes once");
        String previous=x.token;
        tap(a,240,382);tap(b,240,382);
        waitFor("simultaneous Arcade rematch",()->x.round!=null&&y.round!=null,a,b);
        check(x.token.equals(y.token)&&!previous.equals(x.token),"new Arcade rematch ID");
        a.home();check(x.round!=null&&x.minimized,"Home keeps multiplayer active");x.leave(a);waitFor("Arcade cancellation",()->y.round==null&&y.friend.isEmpty(),a,b);
        b.home();
    }
    static void arcadeWatch(Phone a,Phone b)throws Exception{
        a.open("Game Center");b.open("Game Center");tap(b,130,445);tap(b,100,156);
        waitFor("spectator request",()->queued(a,"GC"));
        a.tick(0,true);tap(a,264,341);check(a.center.viewer().equals(b.net.me),"watch granted");
        a.open("Arcade");a.render();check(!queued(b,"GC"),"no menu frames");
        a.arcade.selected=0;a.arcade.start(a);a.render();
        waitFor("first Arcade frame",()->b.net.events.stream().anyMatch(e->e.text().startsWith("GC:F")));
        b.tick(0,true);tap(a,289,583);
        check(a.center.viewer().isEmpty(),"broadcast stop button");
        waitFor("stop delivered",()->queued(b,"GC"));
        a.home();b.home();a.tick(0,true);b.tick(0,true);
    }
    public static void main(String[] args)throws Exception{
        Path dir=Files.createTempDirectory(Path.of("build"),"game-relay-");
        String alice=Relay.provision(dir,"Alex"),bob=Relay.provision(dir,"Taylor");
        try(Relay r=new Relay(dir,InetAddress.getByName("127.0.0.1"),0,null);
            Phone a=new Phone(dir.resolve("a"),"Alex");Phone b=new Phone(dir.resolve("b"),"Taylor")){
            Thread.startVirtualThread(r::run);
            a.net.connect("127.0.0.1",r.port(),alice);b.net.connect("127.0.0.1",r.port(),bob);
            waitFor("both online",()->a.net.online&&b.net.online,a,b);
            a.net.request("Taylor");waitFor("friend request",()->b.net.requests.contains("Alex"),a,b);
            b.net.accept("Alex");waitFor("contacts",()->a.net.contacts.contains("Taylor")&&b.net.contacts.contains("Alex")
                &&a.net.present.contains("Taylor")&&b.net.present.contains("Alex"),a,b);
            a.tick(0,true);b.tick(0,true);
            arcadeMatch(a,b);arcadeWatch(a,b);
            join(a,b);
            playToLastReveal(a,b);
            String first=hands(a).match;
            tap(a,235,356);
            waitFor("early rematch offer delivered",()->!hands(b).theirReplay.isEmpty(),b);
            advance(b);
            check(hands(b).done&&hands(b).other==3,"original result retained");
            a.home();tap(b,235,356);
            waitFor("background acceptance",()->!hands(a).done&&hands(a).match.equals(hands(b).match),a,b);
            check(a.page.equals("Home")&&hands(a).local==-1&&hands(b).local==1,"no forced app switch on rematch");
            a.open("Stone Paper Scissors");
            String second=hands(a).match;
            check(!first.equals(second),"fresh rematch key");
            b.net.game("Alex","QUIT:"+first);b.net.game("Alex","HAND:"+first+":0:2");
            waitFor("old traffic reached transport",()->queued(a,"HAND"));
            a.tick(0,true);check(hands(a).received==-1&&hands(a).match.equals(second),"old round packets ignored");
            playToLastReveal(a,b);advance(b);
            // A taps Leave while B's response is on the wire. B has already started the new round.
            tap(a,235,356);waitFor("offer arrived",()->!hands(b).theirReplay.isEmpty(),b);
            tap(b,235,356);check(!hands(b).done,"B accepted");
            waitFor("delay A's UI queue",()->queued(a,"REPLAY"));
            tap(a,98,356);check(!hands(a).remote(),"local exit while acceptance is queued");
            waitFor("remote round cancelled",()->!hands(b).remote(),a,b);
            a.tick(0,true);check(!hands(a).remote(),"queued acceptance cannot resurrect exited match");
            join(a,b);playToLastReveal(a,b);
            tap(a,98,356);
            waitFor("exit before reveal",()->hands(b).leavingAfterAnimation,b);
            advance(b);check(hands(b).done&&!hands(b).remote()&&hands(b).other==3,"preserved delayed final score");
            invite(a,b);tap(b,250,440);
            waitFor("dismissal clears waiting state",()->!hands(a).remote(),a,b);
            invite(a,b);tap(a,150,570);
            waitFor("withdrawal clears invitation",()->b.match.isEmpty(),a,b);
            join(a,b);b.net.disconnect();
            waitFor("peer disconnect clears pending game",()->!hands(a).remote(),a);
        }
        System.out.println("Game relay PASS "+checks+" checks on two loopback phones");
    }
}
