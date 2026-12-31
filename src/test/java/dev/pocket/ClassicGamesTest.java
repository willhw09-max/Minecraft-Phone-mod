package dev.pocket;

import java.nio.file.Files;
import java.util.Arrays;
import java.util.Random;

/** Deterministic input and physics probes. Does not require an external relay. */
public final class ClassicGamesTest {
    static int checks;
    static void check(boolean pass,String why){if(!pass)throw new AssertionError(why);checks++;}
    static <T extends ArcadeHub.Round> T create(Phone p,T game){
        game.rng=new Random(8424);game.init(p);return game;
    }
    static void advance(Phone p,ArcadeHub.Round g,int ticks){
        for(int i=0;i<ticks&&!g.done;i++){g.time+=.01;g.step(p,.01);}
    }
    static void basketball(Phone p){
        for(int dx:new int[]{50,65,-72}){
            var game=create(p,new BlockBasketball());
            game.down(p,172,465);game.move(p,172+dx,297);game.up(p,172+dx,297);
            advance(p,game,140);
            check(game.shots==1&&game.score==(dx==50?3:dx==65?4:5),"basket "+dx+" scored "+game.score);
        }
        var game=create(p,new BlockBasketball());game.down(p,80,480);game.up(p,0,0);
        check(!game.flying,"cancel paused swipe");
    }
    static void bingo(Phone p){
        var b=create(p,new TreasureBingo());var copy=create(p,new TreasureBingo());
        check(Arrays.equals(b.gem,copy.gem)&&Arrays.equals(b.need,copy.need),"shared objectives");
        for(int i=0;i<5;i++)if(copy.belt[i]<0){copy.down(p,copy.center(i),490);break;}
        check(copy.lock>0&&copy.score==0,"hazard penalty");
        for(int n=0;n<34&&!b.done;n++){
            for(int i=0;i<5&&!b.done;i++)if(b.belt[i]>=0)b.down(p,b.center(i),490);
            advance(p,b,181);
        }
        check(b.won&&b.lines==8&&b.complete==9,"full bingo");
    }
    static void tower(Phone p){
        var tower=create(p,new BlockStack());
        tower.x=180;tower.down(p,180,440);advance(p,tower,55);
        check(tower.score>=100&&tower.tower.size()==2,"first landing");
        tower.x=330;tower.down(p,330,400);advance(p,tower,170);
        check(tower.done&&!tower.won&&tower.score>=100,"overhang falls");
        tower=create(p,new BlockStack());
        for(int i=0;i<4;i++)tower.tower.add(new BlockStack.Block(180+32*i,100));
        check(!tower.stable()&&tower.failed==2,"load above an earlier seam");
    }
    static void versus(Phone p,Phone q,boolean ice){
        p.arcade.friend=q.net.me;q.arcade.friend=p.net.me;
        CourtMatch a=create(p,ice?new MineAirHockey():new PocketFootball());
        CourtMatch b=create(q,ice?new MineAirHockey():new PocketFootball());
        check(a.host&&!b.host,"one simulator");
        a.serve=b.serve=0;
        b.down(q,103,414);a.receive(p,b.packet());
        check(a.tx[1]==257&&a.ty[1]==2*a.mid-414,"mirrored opponent");
        a.receive(p,"I,42,999999,300,0");a.receive(p,"I,1,120,300,0");
        check(a.tx[1]==257,"invalid and stale inputs ignored");
        if(ice){
            a.down(p,50,155);check(a.ty[0]>a.mid,"mallet confined");
            a.x=35;a.vx=-320;a.y=a.mid;a.vy=5;advance(p,a,1);check(a.vx>0,"rail rebound");
        }else{
            a.x=a.px[0];a.y=a.py[0]-38;a.down(p,180,546);advance(p,a,1);
            check(a.vy< -390&&a.cool[0]>0,"kick impulse");
        }
        for(int n=1;n<=5;n++){
            a.serve=0;a.x=180;a.y=CourtMatch.TOP+11;a.vy=-200;a.vx=0;
            advance(p,a,14);String packet=a.packet();
            check(packet.length()<125,"wire length");b.receive(q,packet);
            check(a.score==n&&b.rival==n&&b.score==0,"score replicated "+n);
        }
        check(a.done&&b.done&&a.won&&!b.won,"both finished");
        p.arcade.friend=q.arcade.friend="";
    }
    static void waitFor(String msg,java.util.function.BooleanSupplier ready,Phone a,Phone b)throws Exception{
        long end=System.nanoTime()+6_000_000_000L;
        while(!ready.getAsBoolean()&&System.nanoTime()<end){a.tick(0,true);b.tick(0,true);Thread.sleep(8);}
        check(ready.getAsBoolean(),msg);
    }
    // Optional second argument "relay" exercises the production wire on a disposable loopback server.
    static void relay(Phone a,Phone b)throws Exception{
        var dir=Files.createTempDirectory("pocket-court");
        String first=Relay.provision(dir,a.net.me),second=Relay.provision(dir,b.net.me);
        try(Relay relay=new Relay(dir,java.net.InetAddress.getByName("127.0.0.1"),0,null)){
            var thread=new Thread(relay::run);thread.setDaemon(true);thread.start();
            a.net.connect("127.0.0.1",relay.port(),first);b.net.connect("127.0.0.1",relay.port(),second);
            waitFor("loopback online",()->a.net.online&&b.net.online,a,b);
            a.net.request(b.net.me);waitFor("friend request",()->b.net.requests.contains(a.net.me),a,b);b.net.accept(a.net.me);
            waitFor("paired",()->ArcadeHub.online(a,b.net.me)&&ArcadeHub.online(b,a.net.me),a,b);
            for(int i=15;i<=19;i++){
                a.open("Arcade");b.open("Arcade");var x=a.arcade;var y=b.arcade;
                x.selected=i;x.invite(a,b.net.me);
                waitFor("invite "+i,()->y.pending(b),a,b);y.accept(b,y.offer);
                waitFor("joined "+i,()->x.round!=null&&y.round!=null,a,b);
                x.ready=y.ready=0;
                if(x.round instanceof CourtMatch h){
                    var g=(CourtMatch)y.round;
                    y.click(b,100,440,0);y.tick(b,.02);waitFor("guest target",()->h.tx[1]==260,a,b);
                    h.score=4;h.serve=0;h.x=180;h.y=CourtMatch.TOP+11;h.vy=-200;x.tick(a,.15);
                    waitFor("final snapshot",()->g.done,a,b);y.tick(b,.02);
                    check(h.score==5&&g.rival==5,"network goal");
                }else{
                    var g=(ClassicRace)y.round;
                    x.round.score=9;x.tick(a,.02);waitFor("live race score",()->g.rival==9,a,b);
                    x.round.finish(true,"First");g.finish(false,"Second");x.tick(a,.02);y.tick(b,.02);
                }
                waitFor("both settled "+i,()->x.recorded&&y.recorded,a,b);
                check(x.round.won&&!y.round.won,"consistent winner");
                x.leave(a);y.leave(b);
            }
        }
    }
    public static void main(String[] args)throws Exception{
        var path=Files.createTempDirectory("pocket-classics");
        try(Phone p=new Phone(path.resolve("a"),"Ava");Phone q=new Phone(path.resolve("b"),"Sam")){
            basketball(p);bingo(p);tower(p);versus(p,q,true);versus(p,q,false);
            var sheet=Display.canvas(1080,1280);var canvas=sheet.createGraphics();
            for(int i=0;i<5;i++){
                var game=create(p,ArcadeHub.create(15+i));
                var img=Display.canvas(360,640);p.start(img,true,1);game.paint(p);
                p.mid(game.hud(),180,93,-14,0xffffff);p.mid(game.guide(),180,589,14,0xffffff);
                p.g.dispose();canvas.drawImage(img,i%3*360,i/3*640,null);
                advance(p,game,9200);check(game.done,"idle timeout "+i);
            }
            canvas.dispose();
            if(args.length>0)javax.imageio.ImageIO.write(sheet,"png",new java.io.File(args[0]));
            if(args.length>1&&args[1].equals("relay"))relay(p,q);
        }
        System.out.println("Five competitive classics passed "+checks+" checks");
    }
}
