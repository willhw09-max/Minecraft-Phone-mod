package dev.pocket;
import java.awt.*;
import java.awt.image.BufferedImage;
import java.io.File;
import javax.imageio.ImageIO;
import static dev.pocket.Games.Runner.*;

public final class RailTest {
    static int checks;
    static void expect(boolean result,String msg){
        if(!result)throw new AssertionError(msg);
        checks++;
    }
    static Games games=new Games();
    static Games.Runner r;
    static BufferedImage sheet;
    static void frame(int index){
        if(sheet==null)return;
        Graphics2D q=sheet.createGraphics();
        q.translate(index%3*372,index/3*652);
        games.draw(q,360,640,r.age);q.dispose();
    }
    static void to(double z){
        while(r.dist<z){
            expect(r.retry==0&&!r.done,"Unexpected crash at "+r.dist+" lane "+r.lane+" "+r.reason);
            games.tick(1d/60);
        }
    }
    static void gesture(int dx,int dy){
        games.click(175,396,0);games.drag(175+dx,396+dy);games.release(175+dx,396+dy);
    }
    static void clear(){
        r.reset();games.key(32);r.props.clear();r.nextWave=500;
    }
    public static void main(String[] args)throws Exception{
        games.rnd.setSeed(17);games.open("Rail Runners");r=(Games.Runner)games.current;
        if(args.length>0)sheet=new BufferedImage(1104,1292,BufferedImage.TYPE_INT_RGB);
        frame(0);
        games.key(32);to(10);frame(1);to(30.9);gesture(0,-42);to(33.5);
        expect(r.jump>1.3,"Swipe up");
        to(43);expect(r.magnet>0,"Magnet");frame(2);to(47.9);gesture(0,55);to(50.9);
        expect(r.duck>0,"Low sign");to(60.5);frame(3);
        to(68);expect(r.deck>1&&r.jump==r.deck,"Ramp contact");to(72.1);
        expect(r.deck==DECK&&r.charge==CHARGE,"Roof and board");
        games.key(66);expect(r.board>0&&r.charge==0,"Board activation");
        to(77.6);games.key(265);to(80.6);frame(4);to(86.4);
        expect(r.deck==DECK&&r.board>0&&r.jump==DECK,"Roof gap");
        to(95);expect(r.jump<DECK,"Drop off rear of train");
        clear();gesture(50,1);to(2);expect(r.lane>.95,"Right swipe");
        games.click(15,359,0);games.release(15,359);to(4);expect(r.lane<.08,"Tap left");
        games.key(87);to(6);games.key(83);to(7.5);expect(r.jump==0&&r.duck>0,"Fast drop");
        clear();r.props.add(new Prop(BEAM,0,4,0));games.tick(.25);games.tick(.25);
        expect(r.done&&r.reason.contains("Roll"),"Blue sign needs a roll");
        clear();r.charge=CHARGE;games.click(181,580,0);
        r.props.add(new Prop(TRAIN,0,5,1));to(6);
        expect(r.board==0&&r.grace>0,"Board protection");
        clear();r.props.add(new Prop(ROCKET,0,4,0));r.props.add(new Prop(TRAIN,0,7,1));
        r.props.add(new Prop(BEAM,-1,18,0));r.props.add(new Prop(RAMP,1,13,1));
        to(12);frame(5);to(23);expect(r.flight>0&&r.jump>4&&r.collected>=3,"Sky route");
        to(60);expect(r.jump==0&&r.flight==0,"Return to rails");
        if(sheet!=null)ImageIO.write(sheet,"png",new File(args[0]));
        for(int i=0;i<20;i++){
            games.rnd.setSeed(i);r.reset();games.key(32);r.grace=300;
            for(int step=0;step<360;step++){
                games.tick(.25);
                expect(r.props.size()<130&&!r.done&&r.speed<=19,"Bounded long run");
                expect(r.jump>=r.deck&&r.jump<5.1,"Height bounds");
            }
            expect(r.dist>1200&&r.wave>70,"Distance progression");
        }
        System.out.println("Rail Runners PASS "+checks+" checks");
    }
}
