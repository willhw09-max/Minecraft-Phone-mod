package dev.pocket;

import java.nio.file.Files;
import java.util.Random;
import static dev.pocket.ClassicGamesTest.*;

/** Regression checks for precise assisted play, including host-owned smash contacts. */
public final class ClassicsPolishTest {
    static void towerZone(Phone p){
        Random random=new Random(590);
        for(int run=0;run<12;run++){
            var t=create(p,new BlockStack());
            for(int level=0;level<10&&t.low<t.high;level++){
                for(int center=80;center<280;center+=7){
                    t.x=center+.23;
                    t.tower.add(new BlockStack.Block(t.x,t.width));
                    check(t.safe()==t.stable(),"projected load at "+t.x);
                    t.failed=-1;t.tower.remove(t.tower.size()-1);
                }
                t.x=t.low+(.15+.7*random.nextDouble())*(t.high-t.low);
                t.land(p);check(t.failed==-1,"safe zone survives");
            }
        }
    }
    static void pin(Phone p){
        var game=create(p,new TreasureBingo());
        int target=0;
        while(game.need[target]<4)target++;
        int c=game.gem[target];
        game.down(p,70+target%3*108,145+target/3*97);
        check(game.priority==target,"pin alternate contract");
        game.belt[0]=game.belt[1]=c;game.belt[2]=-1;
        game.down(p,game.center(0),490);game.down(p,game.center(1),490);
        check(game.have[target]==2&&game.chain==2&&game.score==11,"pin and chain bonus");
        game.down(p,game.center(2),490);
        check(game.chain==0&&game.lock>0,"blast breaks chain");
    }
    static void smash(Phone p,Phone q){
        p.arcade.friend=q.net.me;q.arcade.friend=p.net.me;
        var host=create(p,new MineAirHockey());var guest=create(q,new MineAirHockey());
        host.serve=guest.serve=0;
        guest.down(q,70,127);host.receive(p,guest.packet());
        check(host.kick[1]>0&&host.cool[1]>0&&host.lastKick==1,"receive smash");
        guest.key(q,32);check(guest.kickId==1,"cooldown");
        host.x=host.px[1]+5;host.y=host.py[1]+32;
        advance(p,host,1);
        check(host.vy>540&&host.vx>60&&host.kick[1]==0,"aimed contact");
        p.arcade.friend=q.arcade.friend="";
    }
    static void preview(Phone p){
        var b=create(p,new BlockBasketball());
        b.down(p,172,465);b.move(p,237,297);
        var image=Display.canvas(360,640);p.start(image,true,1);b.paint(p);p.g.dispose();
        check(b.preview.bank&&!b.bank&&b.score==0,"bank preview does not change game");
        b.up(p,237,297);advance(p,b,150);
        check(b.shotPoints[0]==4&&b.made==1&&b.streak==1,"bank shot recorded");
    }
    public static void main(String[] args)throws Exception{
        var dir=Files.createTempDirectory("pocket-classics-focus");
        try(Phone p=new Phone(dir.resolve("a"),"Ava");Phone q=new Phone(dir.resolve("b"),"Sam")){
            pin(p);smash(p,q);preview(p);towerZone(p);
        }
        System.out.println("Arcade controls and landing zones passed "+checks+" checks");
    }
}
