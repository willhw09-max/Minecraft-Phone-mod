package dev.pocket;

import java.net.InetAddress;
import java.nio.file.*;
import java.util.*;
import static dev.pocket.GameRelayTest.*;
import static dev.pocket.Impostor.*;

/** Play the party games on one phone and over the loopback Pocket Relay. */
public final class SocialGamesTest {
    static void start(Phone p,int game){
        p.home();p.open("Arcade");p.arcade.selected=game;p.arcade.start(p);
    }
    static void sendText(Phone p,String s){
        check(p.input.equals(FIELD),"focused clue field");p.type(s);p.key(257,false,"");
    }
    static Impostor group(Phone p){return (Impostor)p.arcade.round;}
    static void shared(Phone p){
        for(int n=3;n<=5;n++){
            start(p,9);Impostor g=group(p);
            tap(p,84+96*(n-3),336);tap(p,140,455);
            check(g.players==n&&g.phase==PASS,"shared setup");
            for(int i=0;i<n;i++){
                tap(p,130,430);check(g.me==i&&g.phase==ROLE&&g.hidden()==(i==g.spy),"private deal");
                tap(p,135,430);sendText(p,"clue "+i);
                check(g.phase==PASS&&p.get(FIELD).isEmpty(),"clean handoff");
            }
            for(int i=0;i<n;i++){
                tap(p,140,430);check(g.phase==VOTE&&g.me==i,"private ballot");
                tap(p,150,223+i*55);check(g.votes[i]==-1,"no self vote");
                int target=n==3||g.spy==i?(i+1)%n:g.spy;
                tap(p,150,223+target*55);
            }
            check(g.phase==RESULT&&g.impostorWins==(n==3),"tie favors impostor, majority finds spy");
            tap(p,150,520);p.arcade.tick(p,.03);check(p.arcade.recorded,"local result");
        }
        start(p,10);Rather r=(Rather)p.arcade.round;
        for(int i=0;i<5;i++){
            if(i>0)tap(p,150,400);
            tap(p,150,250);tap(p,150,250);check(r.stage==2,"hidden prediction");
            tap(p,150,400);tap(p,150,250);tap(p,150,400);
            check(r.stage==4&&r.matches==i+1,"both chose A");r.step(p,3.3);
        }
        check(r.done&&r.score==625&&r.otherScore==125,"prediction bonuses");
        start(p,11);Bluff b=(Bluff)p.arcade.round;
        b.step(p,16);check(b.pick==-2&&b.reveal>0&&b.score==0,"timeout");
        b.step(p,3);
        for(int i=1;i<8;i++){
            tap(p,75+166*b.answer,423);check(b.correct==i&&b.streak==i,"recipe streak");b.step(p,3);
        }
        check(b.done&&b.won&&b.score==1100,"recipe totals");
        start(p,13);SoundRound s=(SoundRound)p.arcade.round;
        Set<Integer> effects=new HashSet<>();
        for(int i=0;i<s.count();i++){
            byte[] PCM=SoundRound.pcm(i,1),mute=SoundRound.pcm(i,0);
            check(Arrays.equals(mute,new byte[66150])&&!Arrays.equals(PCM,mute)&&effects.add(Arrays.hashCode(PCM)),"unique foley "+i);
        }
        int old=p.volume;p.volume=0;tap(p,130,230);p.volume=old;
        check(s.status.contains("volume"),"mute hint");
        for(int i=0;i<8;i++){
            check(s.options[s.answer]==s.effect&&Arrays.stream(s.options).distinct().count()==4,"one correct option");
            tap(p,85+166*(s.answer%2),344+(s.answer/2)*84);s.step(p,2.5);
        }
        check(s.done&&s.won&&s.correct==8,"sound result");p.home();
    }
    static void relay(Phone a,Phone b,Phone c)throws Exception{
        Phone[] phones={a,b,c};
        for(var p:phones){p.tick(0,true);p.home();p.open("Arcade");}
        start(a,9);Impostor host=group(a);host.host(a);
        host.invite(a,"Taylor");host.invite(a,"Cora");
        waitFor("two invitations",()->b.arcade.pending(b)&&c.arcade.pending(c),phones);
        for(var p:List.of(b,c))p.arcade.accept(p,p.arcade.offer);
        waitFor("room",()->host.players==3&&group(b).players==3&&group(c).players==3,phones);
        tap(a,170,520);waitFor("deal",()->group(b).phase==ROLE&&group(c).phase==ROLE,phones);
        tap(a,180,632);check(a.arcade.minimized&&a.page.equals("Home"),"host minimizes room");
        a.open("Messages");a.tick(.05,true);a.home();tap(a,170,47);
        check(group(a)==host&&host.players==3,"host returns to room");
        boolean[] seats=new boolean[3];
        for(var p:phones){
            Impostor g=group(p);
            check(!seats[g.me]&&g.hidden()==(g.me==host.spy)&&(!g.guest||g.spy==-1),"private roles");
            check(g.word==(g.guest&&g.hidden()?-1:host.word),"conceal word");
            seats[g.me]=true;
            tap(p,145,430);
            if(p==b){
                p.type("hint ");tap(p,180,632);
                check(p.page.equals("Home")&&p.input.isEmpty()&&!p.recent.containsKey("Arcade"),"private clue hidden");
                p.open("Arcade");check(p.get(FIELD).equals("hint "),"draft survives home");
                sendText(p,""+g.me);
            }else sendText(p,"hint "+g.me);
        }
        waitFor("ballots",()->Arrays.stream(phones).allMatch(p->group(p).phase==VOTE),phones);
        tap(c,145,520);sendText(c,"I think seat 2 :heart:");tap(c,145,520);
        waitFor("room chat",()->Arrays.stream(phones).allMatch(p->group(p).chat.size()==1),phones);
        for(var p:phones){
            Impostor g=group(p);
            check(g.chat.equals(host.chat)&&Arrays.equals(g.clues,host.clues),"shared clues and comment");
            tap(p,150,223+55*((g.me+1)%3));
        }
        waitFor("same reveal",()->Arrays.stream(phones).allMatch(p->group(p).phase==RESULT),phones);
        for(var p:phones){
            Impostor g=group(p);
            check(g.spy==host.spy&&g.word==host.word&&g.impostorWins&&g.won==(g.me==g.spy),"settled roles");
            tap(p,150,520);p.arcade.tick(p,.02);check(p.arcade.recorded,"record online result");p.home();
        }
    }
    public static void main(String[] args)throws Exception{
        Path dir=Files.createTempDirectory(Path.of("build"),"social-games-");
        String alice=Relay.provision(dir,"Alex"),bob=Relay.provision(dir,"Taylor"),cora=Relay.provision(dir,"Cora");
        try(Relay r=new Relay(dir,InetAddress.getByName("127.0.0.1"),0,null);
            Phone a=new Phone(dir.resolve("a"),"Alex");Phone b=new Phone(dir.resolve("b"),"Taylor");Phone c=new Phone(dir.resolve("c"),"Cora")){
            shared(a);
            Thread.startVirtualThread(r::run);
            a.net.connect("127.0.0.1",r.port(),alice);b.net.connect("127.0.0.1",r.port(),bob);c.net.connect("127.0.0.1",r.port(),cora);
            waitFor("online",()->a.net.online&&b.net.online&&c.net.online,a,b,c);
            for(var guest:List.of(b,c)){
                a.net.request(guest.net.me);waitFor("friend request",()->guest.net.requests.contains("Alex"),a,b,c);
                guest.net.accept("Alex");waitFor("contacts",()->ArcadeHub.online(a,guest.net.me)&&ArcadeHub.online(guest,"Alex"),a,b,c);
            }
            relay(a,b,c);
        }
        System.out.println("Social games passed "+checks+" checks on one phone and on three via Pocket Relay.");
    }
}
