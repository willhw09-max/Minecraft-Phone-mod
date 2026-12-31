package dev.pocket;

import java.nio.file.Files;
import java.util.Arrays;
import java.util.Random;
import static dev.pocket.CreativeRound.*;

public final class CreativeGamesTest {
    static void check(boolean ok,String label){if(!ok)throw new AssertionError(label);}
    static CreativeRound start(Phone p,int index,String friend){
        var hub=p.arcade;hub.friend=friend;hub.selected=index;
        var r=(CreativeRound)ArcadeHub.create(index);
        hub.round=r;hub.paused=false;hub.ready=0;
        r.rng=new Random(4316);r.init(p);
        check(r.privateRound()&&r.keepResult(),"private and cooperative");
        return r;
    }
    static java.awt.image.BufferedImage sheet;
    static void sample(Phone p,int col,int row){
        if(sheet==null)return;
        var canvas=Display.canvas(360,640);
        p.hits.clear();p.start(canvas,true,1);p.arcade.draw(p);p.g.dispose();
        var g=sheet.createGraphics();g.drawImage(canvas,col*360,row*640,null);g.dispose();
    }
    static void draw(Phone p){
        p.hits.clear();p.start(Display.canvas(360,640),true,1);p.arcade.round.paint(p);p.g.dispose();
    }
    static void tap(Phone p,int x,int y){
        draw(p);
        for(var h:p.hits.reversed())if(h.box().contains(x,y)){h.action().run();return;}
        throw new AssertionError("No hit at "+x+","+y);
    }
    static void deliver(CreativeRound from,Phone to){
        while(!from.pending.isEmpty()){
            String s=from.pending.remove();
            check(s.matches("[ -~]{2,125}"),"wire size/encoding");
            ((CreativeRound)to.arcade.round).receive(to,s);
        }
    }
    static void compose(Phone p,CreativeRound r){
        draw(p);
        if(r instanceof DrawGuess d){
            tap(p,85,427);d.down(p,40,180);
            for(int i=1;i<81;i++)d.move(p,40+i*3,180+i*2);
            d.up(p,280,340);check(d.inked&&d.count==81,"pen");
            int original=d.paper.getRGB(80,25);
            d.down(p,100,188);d.up(p,100,188);check(d.count==82,"second stroke");
            tap(p,220,480);check(d.count==81&&original==d.paper.getRGB(80,25),"stroke undo");
            tap(p,180,535);
        }else if(r instanceof EmojiCharades e){
            tap(p,45,315);tap(p,167,257);tap(p,35,310);
            check(e.clue.length()==2&&e.clue.equals("e0"),"both packs");
            tap(p,212,257);tap(p,35,315);tap(p,212,257);tap(p,323,466);
            check(e.clue.length()==4&&EmojiCharades.KEYS.indexOf(e.clue.charAt(2))==65&&EmojiCharades.KEYS.indexOf(e.clue.charAt(3))==128,"Pocket Pixels pages");
            tap(p,180,535);
        }else if(r instanceof TwoTruths t){
            tap(p,180,530);check(t.phase==MAKE,"blank rejection");
            tap(p,150,238);p.type("I speak français");t.key(p,257);
            p.type("I have 3 pets 💙");t.key(p,257);p.type("My bike is purple.");
            tap(p,34,328);check(t.pending.isEmpty(),"private until sent");
            tap(p,180,530);check(t.answer==1&&p.get("party.truth.1").isEmpty(),"lie and text cleanup");
        }
    }
    static void guess(Phone p,CreativeRound r,int i){
        if(r instanceof TwoTruths)tap(p,120,230+i*126);
        else tap(p,80+i%2*169,430+i/2*51);
    }
    public static void main(String[] args)throws Exception{
        var root=Files.createTempDirectory("creative-arcade");
        try(Phone a=new Phone(root.resolve("a"),"Ada");Phone b=new Phone(root.resolve("b"),"Ben")){
            a.home();b.home();a.open("Arcade");b.open("Arcade");
            if(args.length>0)sheet=Display.canvas(1080,1280);
            int col=0;
            for(int id:new int[]{8,12,14}){
                var local=start(a,id,"");
                for(int i=0;i<2;i++){
                    check(local.phase==READY,"private handover");tap(a,175,420);
                    if(i==0)sample(a,col,0);
                    compose(a,local);check(local.phase==PASS,"pass screen");tap(a,175,420);
                    check(local.phase==GUESS,"local guess");if(i==0)sample(a,col++,1);guess(a,local,local.answer);
                    draw(a);local.step(a,5);
                }
                check(local.done&&local.won&&local.score==200,"local completion "+id);
                local.stop(a);
                var left=start(a,id,"Ben");var right=start(b,id,"Ada");
                check(left.author&&!right.author,"host");
                for(int k=0;k<2;k++){
                    var writer=k==0?a:b;var reader=k==0?b:a;
                    var src=k==0?left:right;var dst=k==0?right:left;
                    draw(reader);dst.receive(reader,k+"R33");dst.receive(reader,k+"T1//");dst.receive(reader,k+"P!");
                    check(dst.phase==MAKE&&dst.answer==-1,"ignore malformed packet");
                    compose(writer,src);deliver(src,reader);draw(reader);draw(writer);
                    check(dst.phase==GUESS&&dst.answer==-1,"solution not sent");
                    check(Arrays.equals(src.choices,dst.choices),"matching options");
                    if(src instanceof DrawGuess d&&dst instanceof DrawGuess e)
                        check(e.count==d.count&&Arrays.equals(d.paper.getRGB(0,0,320,228,null,0,320),e.paper.getRGB(0,0,320,228,null,0,320)),"live ink");
                    if(src instanceof EmojiCharades e&&dst instanceof EmojiCharades f)check(e.clue.equals(f.clue),"emoji clue");
                    guess(reader,dst,(src.answer+k)%src.choices.length);
                    deliver(dst,writer);deliver(src,reader);
                    check(dst.phase==REVEAL&&src.phase==REVEAL,"reveal");
                    draw(writer);draw(reader);src.step(writer,5);dst.step(reader,5);
                }
                check(left.done&&right.done&&left.score==100&&right.score==100,"online completion "+id);
                left.stop(a);right.stop(b);
                left=start(a,id,"Ben");right=start(b,id,"Ada");
                for(int k=0;k<2;k++){
                    left.step(a,91);right.step(b,91);deliver(left,b);deliver(right,a);
                    left.step(a,5);right.step(b,5);
                }
                check(left.done&&right.done&&left.score==0&&right.score==0,"timeout "+id);
                left.stop(a);right.stop(b);
            }
            if(sheet!=null)javax.imageio.ImageIO.write(sheet,"png",new java.io.File(args[0]));
            a.arcade.friend=b.arcade.friend="";
            System.out.println("Creative games: 3 pass-and-play, 3 paired simulations and 3 timeouts passed");
        }
    }
}
