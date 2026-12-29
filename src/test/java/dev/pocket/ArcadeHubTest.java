package dev.pocket;

import java.nio.file.Files;

public final class ArcadeHubTest {
    static void check(boolean ok,String message){if(!ok)throw new AssertionError(message);}
    static void tap(Phone p,int x,int y){
        p.transition=p.wake=p.noteUntil=0;p.render();p.click(x,y,0);p.release(x,y);
    }
    public static void main(String[] args)throws Exception{
        var dir=Files.createTempDirectory("pocket-arcade");
        try(var p=new Phone(dir,"Ada")){
            var hub=p.arcade;
            var sheet=Display.canvas(1080,1920);
            var g=sheet.createGraphics();
            for(int i=-1;i<8;i++){
                if(i>=0){p.tick(0,true);p.open("Arcade");hub.selected=i;hub.start(p);p.render();}
                var img=Display.canvas(360,640);p.start(img,true,1);hub.draw(p);p.g.dispose();
                g.drawImage(img,(i+1)%3*360,(i+1)/3*640,null);
                if(i<0)continue;
                ArcadeHub.Round game=hub.round;
                switch(game){
                    case PinLane pin->{
                        for(int j=0;j<6&&!pin.done;j++){
                            pin.down(p,180,470);pin.up(p,180,200);
                            for(int k=0;k<215&&!pin.done;k++){pin.time+=.01;pin.step(p,.01);}
                        }
                        check(pin.done&&pin.score>0&&pin.score<=450,"bowling");
                    }
                    case MineCourse golf->{
                        golf.down(p,100,350);golf.up(p,100,425);golf.step(p,.01);check(golf.y<474,"golf");
                        golf.hole=2;golf.x=76;golf.y=393;golf.step(p,.01);check(golf.x==282,"portal");
                    }
                    case GuardPath path->{path.down(p,75,245);path.down(p,75,245);check(path.level[0]==2,"upgrade");}
                    case DriftLoop kart->{kart.ghost("6100,80");check(kart.lane==30&&kart.ghost==6.1,"ghost");}
                    case OreGrid ore->{
                        ore.board=new int[16];java.util.Arrays.fill(ore.board,0,4,1);ore.slide(0);
                        check(ore.board[0]==2&&ore.board[1]==2&&ore.score==8,"pair fusion");
                    }
                    case BuildGrid build->{
                        for(int j=0;j<64;j++){build.brush=build.goal[j];build.move(p,44+j%8*35,220+j/8*35);}
                        check(build.encode().matches("[0-5]{64}")&&build.score>0,"paint");
                    }
                    case SkyTiles sky->{sky.down(p,40+46*2,198+46*3);check(sky.players[0]==23,"jump");}
                    case Angler angler->{angler.time=2.2;angler.down(p,180,300);check(angler.hooked,"hook");}
                    default -> throw new AssertionError("unknown game");
                }
                for(int n=0;n<530&&!hub.recorded;n++)hub.tick(p,.25);
                check(game.done&&hub.recorded,"finish "+i);
                p.open("Game Center");tap(p,306,103);tap(p,155,159);
                check(p.center.motion(),"round replay "+i);p.render();p.back();p.home();
            }
            g.dispose();
            if(args.length>0)javax.imageio.ImageIO.write(sheet,"png",new java.io.File(args[0]));
            System.out.println("Arcade 8/8 passed with replay checks");
        }
    }
}
