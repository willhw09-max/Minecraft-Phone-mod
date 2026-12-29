package dev.pocket;

import java.awt.*;
import java.awt.image.BufferedImage;
import java.util.Random;

/** Local arcade. Only accepted matches exchange game data. */
final class ArcadeHub {
    static final String[] NAMES={"Bedrock Bowling","Mine Golf","Creeper Defense","Block Kart","Skyfall","Ore Merge","Fishing Legends","Build Battle"};
    static final String[][] HELP={
        {"Clear the pins in three frames.","Drag to aim. Swipe up to roll.","Curve your swipe to add spin."},
        {"Sink three holes in twelve shots.","Pull back from the ball, then release.","Blue gates warp. Lime pads bounce."},
        {"Protect the gate for five waves.","Tap a pad to hire a guardian.","Tap again to upgrade range and damage."},
        {"Race three laps. Beat the clock.","Hold left or right to drift into turns.","Grab golden boosts. Avoid red crates."},
        {"Stay above the void the longest.","Tap neighboring tiles to escape.","Cracking platforms disappear."},
        {"Forge a diamond before time runs out.","Swipe to fuse matching minerals.","Chain larger gems for more points."},
        {"Land the most valuable catch.","Tap when the float dives, then hold","and release to keep tension in green."},
        {"Rebuild the pattern in 45 seconds.","Choose a color and paint the tiles.","Friends vote on each other's designs."}
    };
    static final int[] COLORS={0xff8276,0x5fefb0,0xc0eb6a,0xffbc50,0x95caff,0xd1a0ff,0x5fe3ed,0xff8eb5};
    static final int BG=0x101329, CARD=0x212643, DIM=0xabb4d4, WHITE=0xfafaff, GOLD=0xffcf63;
    int selected=-1,offset;
    Round round;
    String friend="",token="",inviter="",offer="";
    int inviteGame,other=-1;
    long account,offeredAccount,expiration,deadline;
    boolean paused,recorded;
    double ready;
    static BufferedImage icon(){
        BufferedImage b=Display.canvas(128,128);Graphics2D g=b.createGraphics();
        g.setPaint(new GradientPaint(0,0,new Color(0x8042ff),95,128,new Color(0xe0387d)));
        g.fillRoundRect(0,0,128,128,28,28);g.setColor(Color.white);
        g.fillRoundRect(14,33,100,61,32,32);g.setColor(new Color(0x61275b));
        g.fillRect(27,58,31,10);g.fillRect(37,48,11,31);
        g.fillOval(73,62,14,14);g.fillOval(89,47,14,14);g.dispose();return b;
    }
    static Round create(int i){
        return switch(i){
            case 0 -> new PinLane();
            case 1 -> new MineCourse();
            case 2 -> new GuardPath();
            case 3 -> new DriftLoop();
            case 4 -> new SkyTiles();
            case 5 -> new OreGrid();
            case 6 -> new Angler();
            default -> new BuildGrid();
        };
    }
    abstract static class Round{
        int score;boolean done,won;String message="";
        double time;
        Random rng;
        void init(Phone p){}
        abstract void paint(Phone p);
        abstract String hud();
        abstract String guide();
        void step(Phone p,double dt){}
        void down(Phone p,int x,int y){}
        void move(Phone p,int x,int y){}
        void up(Phone p,int x,int y){}
        void key(Phone p,int k){}
        void finish(boolean win,String caption){done=true;won=win;message=caption;}
        static int r(double x){return (int)Math.round(x);}
        static void bar(Phone p,int x,int y,int w,double fraction,int color){
            p.rect(x,y,w,7,3,0x353c5d);p.rect(x,y,r(w*Math.clamp(fraction,0,1)),7,3,color);
        }
    }
    static boolean online(Phone p,String name){
        return p.net.online&&p.net.contacts.contains(name)&&p.net.present.contains(name)&&!p.net.blocked.contains(name);
    }
    boolean live(Phone p){return !friend.isEmpty()&&p.net.accountEpoch==account&&online(p,friend);}
    boolean pending(Phone p){return !inviter.isEmpty()&&offeredAccount==p.net.accountEpoch&&online(p,inviter)&&p.now<expiration;}
    void send(Phone p,String data){if(live(p))p.net.game(friend,"ARCADE:"+token+":"+data);}
    void invite(Phone p,String name){
        if(selected<0||round!=null||pending(p)||!friend.isEmpty()||!online(p,name))return;
        friend=name;account=p.net.accountEpoch;token=Long.toString(java.util.concurrent.ThreadLocalRandom.current().nextLong(1,Long.MAX_VALUE),36);
        deadline=p.now+45000;send(p,"I:"+selected);
    }
    void clearInvite(Phone p){
        if(p.target.equals("Arcade")&&p.sender.equals(inviter))p.noteUntil=0;
        inviter=offer="";
    }
    void accept(Phone p,String id){
        if(!id.equals(offer)||!pending(p)||!friend.isEmpty()||round!=null)return;
        friend=inviter;account=offeredAccount;token=offer;selected=inviteGame;
        clearInvite(p);send(p,"A");start(p);
    }
    void receive(Phone p,String from,String data){
        if(!online(p,from)||data==null||data.length()>200)return;
        String[] f=data.split(":",3);
        if(f.length<2||!f[0].matches("[a-z0-9]{1,13}"))return;
        if(f[1].equals("I")){
            if(f.length!=3||!f[2].matches("[0-7]"))return;
            if(pending(p)){
                if(!from.equals(inviter)||!f[0].equals(offer))p.net.game(from,"ARCADE:"+f[0]+":X");
                return;
            }
            if(recorded&&from.equals(friend)&&account==p.net.accountEpoch)leave(p);
            // Both players pressed Rematch before either invite arrived. Keep
            // one invitation deterministically, only for the exact same game.
            if(round==null&&from.equals(friend)&&live(p)&&p.now<deadline&&p.page.equals("Arcade")&&selected==Integer.parseInt(f[2])){
                if(p.net.me.compareTo(from)>0){
                    token=f[0];send(p,"A");start(p);p.ready=false;
                }
                return;
            }
            if(round!=null||!friend.isEmpty()){p.net.game(from,"ARCADE:"+f[0]+":X");return;}
            inviter=from;offer=f[0];offeredAccount=p.net.accountEpoch;expiration=p.now+45000;
            inviteGame=Integer.parseInt(f[2]);if(p.page.equals("Arcade"))p.ready=false;
            p.notify(from,"Arcade invitation","Arcade");return;
        }
        if(f[1].equals("X")&&from.equals(inviter)&&f[0].equals(offer)){clearInvite(p);return;}
        if(!live(p)||!friend.equals(from)||!token.equals(f[0]))return;
        if(f[1].equals("X")){disconnected(p);return;}
        if(round==null){
            if(f[1].equals("A")&&p.now<deadline&&p.page.equals("Arcade")){start(p);p.ready=false;}
            return;
        }
        if(recorded||f.length!=3)return;
        String v=f[2];
        switch(f[1]){
            case "F" -> {if(other<0&&v.matches("[0-9]{1,7}"))other=Integer.parseInt(v);}
            case "K" -> {if(round instanceof DriftLoop kart&&v.matches("[0-9]{1,5},[0-9]{1,3}"))kart.ghost(v);}
            case "B" -> {if(round instanceof BuildGrid build&&build.theirs==null&&v.matches("[0-5]{64}"))build.theirs=v;}
            case "V" -> {if(round instanceof BuildGrid build&&build.done&&build.rating==0&&v.matches("[1-5]"))build.rating=Integer.parseInt(v);}
        }
    }
    void start(Phone p){
        round=create(selected);round.rng=new Random(friend.isEmpty()?System.nanoTime():token.hashCode());
        sent=paused=recorded=false;other=-1;ready=friend.isEmpty()?0:2.5;deadline=p.now+180000;round.init(p);
    }
    void disconnected(Phone p){
        friend=token="";
        if(!recorded){if(round!=null)p.center.endRound(p);round=null;p.info("Arcade match ended");}
        if(p.page.equals("Arcade"))p.ready=false;
    }
    void leave(Phone p){
        if(!friend.isEmpty()&&!recorded)send(p,"X");
        if(round!=null||p.page.equals("Arcade"))p.center.endRound(p);
        friend=token="";selected=-1;round=null;offset=0;paused=recorded=false;
    }
    boolean back(Phone p){
        if(round!=null&&!round.done&&friend.isEmpty()&&!paused){paused=true;round.up(p,0,0);return true;}
        if(selected>=0||round!=null){leave(p);return true;}
        return false;
    }
    void tick(Phone p,double dt){
        if(!inviter.isEmpty()&&!pending(p))clearInvite(p);
        if(!friend.isEmpty()&&!recorded&&(!live(p)||p.now>=deadline)){send(p,"X");disconnected(p);return;}
        if(round==null||paused||recorded||dt<=0)return;
        if(ready>0){ready=Math.max(0,ready-dt);return;}
        for(double left=Math.min(dt,.25);left>0&&!round.done;){
            double step=Math.min(left,1./100);left-=step;round.time+=step;round.step(p,step);
        }
        if(round.done){
            if(!p.center.viewer().isEmpty())p.center.stop(p);
            if(!friend.isEmpty()){
                if(!sent){
                    if(round instanceof BuildGrid b)send(p,"B:"+b.encode());
                    send(p,"F:"+round.score);sent=true;
                }
                if(other<0)return;
                if(round instanceof BuildGrid b){
                    if(b.rating==0||b.vote==0)return;
                    round.score+=b.rating*10;other+=b.vote*10;
                }
                round.won=round.score>other;
                round.message=round.score==other?"Draw":round.won?"Victory":"Runner-up";
            }
            recorded=true;String game=NAMES[selected];int best=p.number("best."+game,0);
            if(round.score>best)p.album.set("best."+game,round.score);
            p.center.record(p,game,round.score,round.won,friend);p.ping(round.won?2:3);
        }
    }
    boolean sent;
    boolean active(){return round!=null&&!round.done&&ready<=0&&!paused;}
    void click(Phone p,int x,int y,int button){if(active()&&y>=114&&y<568)round.down(p,x,y);}
    void drag(Phone p,int x,int y){if(active())round.move(p,x,y);}
    void release(Phone p,int x,int y){if(active())round.up(p,x,y);}
    void key(Phone p,int key){if(active())round.key(p,key);}
    static void pill(Phone p,String text,int x,int y,int w,int color,Runnable action){
        p.rect(x,y,w,38,15,color);p.mid(text,x+w/2,y+19,-14,BG);p.hit(x,y,w,38,action);
    }
    static void shield(Phone p){p.tint(0,32,360,585,0,BG,208);p.hit(0,32,360,585,()->{});}
    void draw(Phone p){
        p.rect(0,0,360,640,0,BG);
        if(selected<0)library(p);
        else{
            p.text("‹",18,57,-30,WHITE);p.hit(3,32,48,44,()->back(p));
            p.mid(NAMES[selected],180,56,-20,WHITE);
            if(round==null)details(p);
            else{
                if(friend.isEmpty()&&!round.done){for(int i=0;i<2;i++)p.rect(321+i*8,49,4,15,1,DIM);p.hit(300,32,55,44,()->back(p));}
                p.rect(14,81,332,29,11,CARD);p.text(round.hud(),25,95,-13,WHITE);p.right(""+round.score,332,95,-15,COLORS[selected]);
                Shape clip=p.g.getClip();p.g.clipRect(0,114,360,454);round.paint(p);p.g.setClip(clip);
                boolean sharing=!p.center.viewer().isEmpty();
                p.mid(p.fit(round.guide(),sharing?223:338,14),sharing?123:180,588,14,WHITE);
                // The board is opaque here. Never capture scoresheets,
                // invitation dialogs, notifications or the phone HUD.
                if(active())p.center.captureArcade(p,NAMES[selected]);
                if(ready>0){shield(p);p.mid(""+(int)Math.ceil(ready),180,320,-70,COLORS[selected]);}
                if(paused||round.done)result(p);
                if(sharing){
                    p.rect(244,572,105,32,15,0xb42a4a);p.mid("Stop live",296,588,-14,WHITE);
                    p.hit(240,568,117,41,()->p.center.stop(p));
                }
            }
        }
        if(pending(p)&&round==null&&friend.isEmpty()){
            String id=offer;shield(p);p.rect(18,212,324,197,24,CARD);
            p.mid(p.fit(inviter,200,-17)+" invited you",180,253,-17,DIM);
            p.mid(NAMES[inviteGame],180,294,-23,WHITE);
            pill(p,"Decline",35,343,132,DIM,()->{if(id.equals(offer)&&pending(p)){p.net.game(inviter,"ARCADE:"+offer+":X");clearInvite(p);}});
            pill(p,"Play",188,343,135,COLORS[inviteGame],()->accept(p,id));
        }
    }
    void result(Phone p){
        shield(p);
        if(!paused&&!friend.isEmpty()&&!recorded&&round instanceof BuildGrid b&&b.theirs!=null&&b.vote==0){
            p.mid("Rate their build",180,141,-23,WHITE);b.review(p);
            for(int i=1;i<=5;i++){int n=i;pill(p,""+n,60*i-26,477,52,GOLD,()->{if(round==b&&b.vote==0){b.vote=n;send(p,"V:"+n);}});}
            p.mid("1 to 5 stars  •  10 points each",180,543,14,DIM);return;
        }
        p.rect(24,205,312,224,24,CARD);
        p.mid(paused?"Paused":recorded?round.message:"Waiting for scores",180,252,-23,WHITE);
        String detail="Score  "+round.score;
        if(recorded)detail+=friend.isEmpty()?"   •   Best  "+p.number("best."+NAMES[selected],0):"   vs   "+other;
        p.mid(detail,180,296,-17,COLORS[selected]);
        if(!friend.isEmpty())p.mid(p.fit(friend,220,14),180,326,14,DIM);
        pill(p,"Arcade",40,363,123,DIM,()->leave(p));
        if(paused||recorded)pill(p,paused?"Resume":friend.isEmpty()?"Replay":"Rematch",182,363,138,COLORS[selected],()->{
            if(paused)paused=false;
            else if(friend.isEmpty())start(p);
            else{String peer=friend;int i=selected;leave(p);selected=i;invite(p,peer);}
        });
    }
    void details(Phone p){
        art(p,selected,18,85,324,124);
        for(int i=0;i<3;i++)p.mid(HELP[selected][i],180,236+23*i,i==0?-15:14,i==0?WHITE:DIM);
        if(!friend.isEmpty()){
            p.mid("Waiting for "+p.fit(friend,175,-16),180,365,-16,WHITE);
            pill(p,"Cancel",65,416,230,DIM,()->leave(p));return;
        }
        pill(p,"Play solo",20,314,320,COLORS[selected],()->start(p));
        p.text("Challenge a friend",21,388,-18,WHITE);
        var names=p.net.contacts.stream().filter(n->online(p,n)).sorted().toList();
        if(offset>=names.size())offset=0;
        if(names.isEmpty())p.mid("Online friends will appear here",180,466,15,DIM);
        else{
            for(int i=offset;i<Math.min(names.size(),offset+3);i++){
                String n=names.get(i);int y=411+47*(i-offset);
                p.rect(20,y,320,41,13,CARD);p.text(p.fit(n,210,-15),35,y+20,-15,WHITE);p.right("Invite",321,y+20,-14,COLORS[selected]);
                p.hit(20,y,320,41,()->invite(p,n));
            }
            if(names.size()>3)pill(p,"More friends",90,559,180,DIM,()->offset=(offset+3)%names.size());
        }
    }
    void library(Phone p){
        p.text("Arcade",17,60,-27,WHITE);p.right("8 GAMES",340,63,-12,DIM);
        for(int i=0;i<8;i++){
            int x=14+170*(i%2),y=91+130*(i/2),id=i;
            p.rect(x,y,162,122,17,CARD);art(p,i,x,y,162,68);
            p.text(NAMES[i],x+11,y+84,-15,WHITE);
            p.text("Best  "+p.number("best."+NAMES[i],0),x+11,y+105,12,DIM);
            p.right("›",x+146,y+95,-22,COLORS[i]);p.hit(x,y,162,122,()->selected=id);
        }
    }
    static void art(Phone p,int i,int x,int y,int w,int h){
        ArcadeArt.banner(p,i,x,y,w,h);
    }
}
