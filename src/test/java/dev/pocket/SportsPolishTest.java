package dev.pocket;
import java.nio.file.Files;
import static java.lang.Math.abs;

/** Validate previews against actual shots and ensure new controls cannot spend a bonus twice. */
public final class SportsPolishTest {
    static int checks;
    static void check(boolean ok,String label){
        if(!ok)throw new AssertionError(label);
        checks++;
    }
    static void advance(Phone p, ArcadeHub.Round game,int steps){
        for(int i=0;i<steps&&!game.done;i++){
            game.time+=.01;
            game.step(p,.01);
        }
    }
    static void golf(Phone p){
        boolean lava=false,portal=false,sunk=false;
        for(int hole=1;hole<=5;hole++)for(int dx=-130;dx<=130;dx+=5)for(int dy=-130;dy<=-40;dy+=10){
            MineCourse g=new MineCourse();
            g.hole=hole;
            g.down(p,170,250);g.move(p,170-dx,250-dy);
            MineCourse path=g.prediction(null);
            check(g.score==0&&g.shots==0&&g.x==180&&g.y==474&&g.time==0,"preview is isolated");
            g.up(p,170-dx,250-dy);
            advance(null,g,165);
            check(g.score==path.score&&g.lava==path.lava&&g.warped==path.warped
                &&abs(g.x-path.x)<.001&&abs(g.y-path.y)<.001,"shot and preview agree on hole "+hole);
            lava|=g.lava;portal|=g.warped;sunk|=g.score>=150;
        }
        check(lava&&portal&&sunk,"preview coverage");
    }
    public static void main(String[] args)throws Exception{
        var dir=Files.createTempDirectory("pocket-sports");
        try(Phone p=new Phone(dir,"Taylor")){
            PinLane lane=new PinLane();lane.init(p);
            lane.down(p,260,460);lane.move(p,346,350);lane.up(p,346,350);
            advance(p,lane,145);
            check(lane.gutter&&lane.score==0,"gutter cannot hit pins");
            advance(p,lane,60);
            check(!lane.gutter&&lane.roll==2,"gutter recovery");
            lane.down(p,180,460);lane.up(p,180,125);
            advance(p,lane,201);
            check(lane.frame==2&&lane.score>0,"pins reset");
            golf(p);
            DriftLoop race=new DriftLoop();race.init(p);
            race.down(p,180,367);race.up(p,180,367);
            check(race.dash>1&&race.nitro==0&&race.steer==0,"burst touch");
            advance(p,race,10);double old=race.dash;race.key(p,32);
            check(race.dash==old,"cannot reuse empty boost");
            advance(p,race,98);
            check(race.passed==2&&race.score==40&&race.boost>=0,"nitro breaks hazard");
            race.key(p,65);advance(p,race,25);
            check(race.offset<0&&race.steer==0,"keyboard steering releases");
            race.ghost("2600,55");
            race.ghost("3100,65");advance(p,race,4);
            check(race.shownGhost>2.6&&race.shownGhost<3.1,"ghost interpolation");
            advance(p,race,6000);
            check(race.done&&race.passed==24,"all three laps");
        }
        System.out.println("Sports polish PASS "+checks+" checks");
    }
}
