package dev.pocket;

import java.awt.*;
import java.awt.image.BufferedImage;
import java.util.Random;

/** Local arcade. Only accepted matches exchange game data. */
final class ArcadeHub {
    static final String[] NAMES={"Bedrock Bowling","Mine Golf","Creeper Defense","Block Kart","Skyfall","Ore Merge","Fishing Legends","Build Battle",
        "Draw & Guess","Who's the Impostor?","Would You Rather","Build or Bluff","Emoji Charades","Guess the Sound","Two Truths & a Lie",
        "Block Basketball","Pocket Football","Mine Air Hockey","Treasure Bingo","Block Stack"};
    static final String[][] HELP={
        {"Clear the pins in three frames.","Drag to aim. Swipe up to roll.","Adjust for offset pins in frames 2 and 3."},
        {"Sink five holes in eighteen shots.","Pull back from the ball, then release.","Blue gates warp. Lime pads bounce."},
        {"Protect the gate for five waves.","Tap a pad to hire a guardian.","Tap the target mode to focus bosses."},
        {"Race three laps. Beat the clock.","Hold left or right to drift into turns.","Tap Nitro or press Space to smash blocks."},
        {"Stay above the void the longest.","Use WASD or tap a neighboring tile.","Tap two tiles away to vault once."},
        {"Forge a diamond before time runs out.","Swipe to fuse matching minerals.","Fuse on consecutive moves for combos."},
        {"Hook within 0.3s for a perfect catch.","Tap when the float dives, then hold","and release to keep tension in green."},
        {"Rebuild the pattern in 45 seconds.","Mirror copies a stroke to both sides.","Friends vote on each other's designs."},
        {"Sketch the secret word with colored pens.","Undo a stroke with Z. Swap after guessing.","Two turns, online or on one phone."},
        {"One player gets no secret word.","Give one clue each. Vote out the impostor.","3–5 players online or on one phone."},
        {"Choose between two absurd scenarios.","Try to predict the other player's vote.","Compare five choices with a friend."},
        {"Is the recipe real or made up?","Decide before the timer runs out.","Chain correct answers for a streak bonus."},
        {"Describe the phrase with up to six emoji.","Guess the phrase and switch roles.","Two turns, online or on one phone."},
        {"Listen for a mystery block sound.","Choose which action made the noise.","Turn up Pocket volume. Replay as needed."},
        {"Write three statements and mark one lie.","Your friend has to spot the lie.","Trade roles online or on one phone."},
        {"Swipe up and right to shoot ten balls.","Long shots earn three points.","Go for bank shots and wall tricks."},
        {"Drag to move. Tap Kick near the ball.","Defend your goal and aim past the keeper.","First to five or lead after 90 seconds."},
        {"Drag the mallet on your half.","Tap Smash just before contact.","First to five or lead after 90 seconds."},
        {"Tap moving treasure to fill the board.","Dodge the bombs and finish contracts.","Pin a goal and chain grabs for bonuses."},
        {"Tap to drop each block.","Keep the weight over the supports.","Build the tallest tower in 90 seconds."}
    };
    static final int[] COLORS={0xff8276,0x5fefb0,0xc0eb6a,0xffbc50,0x95caff,0xd1a0ff,0x5fe3ed,0xff8eb5,0x58e4da,0xac97ff,0xff906f,0xffca67,0x96daff,0x75ebae,0xf69ed6,0xffa161,0x78e6b1,0x76cdff,0xffdc75,0xd6a3ff};
    static final int BG=0x101329, CARD=0x212643, DIM=0xabb4d4, WHITE=0xfafaff, GOLD=0xffcf63;
    int selected=-1,offset,category;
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
            case 7 -> new BuildGrid();
            case 8 -> new DrawGuess();
            case 9 -> new Impostor();
            case 10 -> new Rather();
            case 11 -> new Bluff();
            case 12 -> new EmojiCharades();
            case 13 -> new SoundRound();
            case 14 -> new TwoTruths();
            case 15 -> new BlockBasketball();
            case 16 -> new PocketFootball();
            case 17 -> new MineAirHockey();
            case 18 -> new TreasureBingo();
            case 19 -> new BlockStack();
            default -> throw new IllegalArgumentException("Unknown Arcade game");
        };
    }
    abstract static class Round{
        int score;boolean done,won;String message="";
        double time;
        Random rng;
        void init(Phone p){}
        void receive(Phone p,String data){}
        void stop(Phone p){}
        boolean privateRound(){return false;}
        boolean keepResult(){return false;}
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
    boolean host(Phone p){return friend.isEmpty()||(p.net.cloudMode?p.net.number:p.net.me).compareTo(p.net.cloudMode?friend.substring(1):friend)<0;}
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
            if(f.length!=3||!f[2].matches("[0-9]|1[0-9]"))return;
            if(pending(p)){
                if(!from.equals(inviter)||!f[0].equals(offer))p.net.game(from,"ARCADE:"+f[0]+":X");
                return;
            }
            if(recorded&&from.equals(friend)&&account==p.net.accountEpoch)leave(p);
            // Both players pressed Rematch before either invite arrived. Keep
            // one invitation deterministically, only for the exact same game.
            if(round==null&&from.equals(friend)&&live(p)&&p.now<deadline&&(minimized||p.page.equals("Arcade"))&&selected==Integer.parseInt(f[2])){
                if((p.net.cloudMode?p.net.number:p.net.me).compareTo(p.net.cloudMode?from.substring(1):from)>0){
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
        if(round instanceof Impostor group&&group.hosting&&token.equals(f[0])&&account==p.net.accountEpoch){
            group.packet(p,from,f[1],f.length==3?f[2]:"");return;
        }
        if(!live(p)||!friend.equals(from)||!token.equals(f[0]))return;
        if(f[1].equals("X")){disconnected(p);return;}
        if(round==null){
            if(f[1].equals("A")&&p.now<deadline&&(minimized||p.page.equals("Arcade"))){start(p);p.ready=false;}
            return;
        }
        if(recorded||f.length!=3)return;
        String v=f[2];
        switch(f[1]){
            case "D" -> {if(v.length()<=150&&!round.done)round.receive(p,v);}
            case "F" -> {if(other<0&&v.matches("[0-9]{1,7}"))other=Integer.parseInt(v);}
            case "K" -> {if(round instanceof DriftLoop kart&&v.matches("[0-9]{1,5},[0-9]{1,3}"))kart.ghost(v);}
            case "B" -> {if(round instanceof BuildGrid build&&build.theirs==null&&v.matches("[0-5]{64}"))build.theirs=v;}
            case "V" -> {if(round instanceof BuildGrid build&&build.done&&build.rating==0&&v.matches("[1-5]"))build.rating=Integer.parseInt(v);}
        }
        // A rematch invitation can be the next packet in this tick.
        if(sent&&round.done)finishRound(p);
    }
    void start(Phone p){
        if(round!=null)round.stop(p);
        category=selected>=15?2:selected>=8?1:0;
        round=create(selected);round.rng=new Random(friend.isEmpty()?System.nanoTime():token.hashCode());
        sent=paused=recorded=false;other=-1;ready=friend.isEmpty()?0:2.5;deadline=p.now+300000;
        if(round.privateRound()&&!minimized)p.center.endRound(p);
        round.init(p);
    }
    boolean minimized;
    private long lastTick;
    private String draftField="";
    boolean networkMatch(){
        return !recorded&&(!friend.isEmpty()||round instanceof Impostor room&&room.hosting);
    }
    void switchAway(Phone p){
        if(!networkMatch()){leave(p);return;}
        // Home and app switches detach the UI only. Back and Cancel explicitly leave.
        minimized=true;lastTick=System.nanoTime();
        draftField=p.input.startsWith("party.")?p.input:"";
        if(round!=null){
            round.up(p,0,0);
            if(round instanceof SoundRound sound)sound.stop(p);
        }
        p.center.endRound(p);
    }
    void resume(Phone p){
        if(!minimized)return;
        minimized=false;lastTick=0;
        if(round instanceof TwoTruths r&&r.author&&r.phase==CreativeRound.MAKE)
            p.input=draftField.startsWith(TwoTruths.PREFIX)?draftField:TwoTruths.PREFIX+0;
        if(round instanceof Impostor r&&(r.chatting||r.phase==Impostor.CLUE&&!r.submitted))p.input=Impostor.FIELD;
        draftField="";
    }
    void service(Phone p,double dt){
        // Rendering advances the foreground game. Client ticks keep hidden matches in sync.
        long now=System.nanoTime();
        boolean hidden=networkMatch()&&(minimized||p.page.equals("Arcade")&&!p.plays(p.focused));
        double elapsed=dt>0?dt:lastTick==0?0:(now-lastTick)*1e-9;
        lastTick=hidden?now:0;
        tick(p,hidden?elapsed:0);
    }
    void resumeButton(Phone p){
        if(!minimized||selected<0)return;
        String title=recorded?"Results":round==null?"Invite":"Resume";
        p.tint(32,32,296,31,15,0x10162e,245);
        p.dot(49,47,5,recorded?GOLD:0x62efbe);
        p.text(p.fit(NAMES[selected],177,-14),61,47,-14,WHITE);
        p.right(title+"  ›",313,47,-14,recorded?GOLD:0x62efbe);
        p.hit(32,31,296,33,()->{if(minimized)p.open("Arcade");});
    }
    void clean(Phone p){
        if(p.page.equals("Arcade"))p.sideChat.close(p);
        minimized=false;lastTick=0;draftField="";
        if(round!=null)round.stop(p);
        p.inputs.keySet().removeIf(k->k.startsWith("party."));
        if(p.input.startsWith("party."))p.input="";
    }
    void disconnected(Phone p){
        clean(p);
        friend=token="";
        if(!recorded){
            if(round!=null&&p.page.equals("Arcade"))p.center.endRound(p);
            round=null;if(!p.page.equals("Arcade"))selected=-1;
            p.info("Arcade match ended");
        }
        if(p.page.equals("Arcade"))p.ready=false;
    }
    void leave(Phone p){
        clean(p);
        if(!friend.isEmpty()&&!recorded&&!(round instanceof Impostor imp&&imp.phase==Impostor.RESULT))send(p,"X");
        if(p.page.equals("Arcade"))p.center.endRound(p);
        friend=token="";selected=-1;round=null;offset=0;paused=recorded=false;
    }
    boolean back(Phone p){
        if(round!=null&&!round.done&&friend.isEmpty()&&!paused&&!(round instanceof Impostor group&&group.hosting)){if(round instanceof SoundRound)round.stop(p);paused=true;round.up(p,0,0);return true;}
        if(selected>=0||round!=null){leave(p);return true;}
        return false;
    }
    void tick(Phone p,double dt){
        if(!inviter.isEmpty()&&!pending(p))clearInvite(p);
        if(!friend.isEmpty()&&!recorded&&!(round instanceof Impostor imp&&imp.phase==Impostor.RESULT)&&(!live(p)||p.now>=deadline)){send(p,"X");disconnected(p);return;}
        if(round instanceof Impostor group&&group.hosting&&!recorded&&!group.validLobby(p)){leave(p);p.info("Room closed");return;}
        if(round==null||paused||recorded||dt<=0)return;
        if(ready>0){ready=Math.max(0,ready-dt);return;}
        for(double left=Math.min(dt,.25);left>0&&!round.done;){
            double step=Math.min(left,1./100);left-=step;round.time+=step;round.step(p,step);
        }
        finishRound(p);
    }
    private void finishRound(Phone p){
        if(!recorded&&round.done){
            if(!minimized&&!p.center.viewer().isEmpty())p.center.stop(p);
            if(!friend.isEmpty()&&!(round instanceof Impostor)){
                if(!sent){
                    if(round instanceof BuildGrid b)send(p,"B:"+b.encode());
                    send(p,"F:"+round.score);sent=true;
                }
                if(other<0)return;
                if(round instanceof BuildGrid b){
                    if(b.rating==0||b.vote==0)return;
                    round.score+=b.rating*10;other+=b.vote*10;
                }
                if(!round.keepResult()){
                    round.won=round.score>other;
                    round.message=round.score==other?"Draw":round.won?"Victory":"Runner-up";
                }
            }
            if(p.input.startsWith("party."))p.input="";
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
            if(networkMatch()&&round!=null){
                p.rect(10,42,55,30,13,0x582c49);p.mid("Leave",37,57,-13,0xffc2cf);
                p.hit(5,36,62,38,()->back(p));
            }else{p.text("‹",18,57,-30,WHITE);p.hit(3,32,48,44,()->back(p));}
            p.mid(p.fit(NAMES[selected],networkMatch()?206:213,-19),networkMatch()?175:168,56,-19,WHITE);
            if(round==null)details(p);
            else{
                if(friend.isEmpty()&&!round.done&&!(round instanceof Impostor group&&group.hosting)){for(int i=0;i<2;i++)p.rect(321+i*8,49,4,15,1,DIM);p.hit(300,32,55,44,()->back(p));}
                p.rect(14,81,332,29,11,CARD);p.text(p.fit(round.hud(),249,-13),25,95,-13,WHITE);p.right(""+round.score,332,95,-15,COLORS[selected]);
                Shape clip=p.g.getClip();p.g.clipRect(0,114,360,454);round.paint(p);p.g.setClip(clip);
                boolean sharing=!p.center.viewer().isEmpty();
                p.mid(p.fit(round.guide(),sharing?223:338,14),sharing?123:180,588,14,WHITE);
                // The board is opaque here. Never capture scoresheets,
                // invitation dialogs, notifications or the phone HUD.
                if(active()&&!round.privateRound())p.center.captureArcade(p,NAMES[selected]);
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
            p.mid(p.fit(p.displayPeer(inviter),200,-17)+" invited you",180,253,-17,DIM);
            p.mid(p.fit(NAMES[inviteGame],300,-22),180,294,-22,WHITE);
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
        p.mid(p.fit(paused?"Paused":recorded?round.message:"Waiting for scores",288,-20),180,252,-20,WHITE);
        String detail="Score  "+round.score;
        if(recorded)detail+=friend.isEmpty()||round instanceof Impostor?"   •   Best  "+p.number("best."+NAMES[selected],0):"   vs   "+other;
        p.mid(detail,180,296,-17,COLORS[selected]);
        if(!friend.isEmpty())p.mid(p.fit(p.displayPeer(friend),220,14),180,326,14,DIM);
        pill(p,"Arcade",40,363,123,DIM,()->leave(p));
        if(!paused&&recorded&&round instanceof Impostor){
            pill(p,"Play again",182,363,138,COLORS[selected],()->{leave(p);selected=9;});return;
        }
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
            p.mid("Waiting for "+p.fit(p.displayPeer(friend),175,-16),180,365,-16,WHITE);
            pill(p,"Cancel",65,416,230,DIM,()->leave(p));return;
        }
        if(selected==9){
            pill(p,"Pass & play",20,314,320,COLORS[selected],()->start(p));
            pill(p,"Host online room",20,368,320,0x73efc2,()->{
                if(!p.net.online){p.info("Connect to invite friends");return;}
                start(p);((Impostor)round).host(p);
            });
            p.mid("Invite 2–4 online friends to your room.",180,454,15,DIM);
            p.mid("Players share clues under seat numbers.",180,480,14,DIM);
            return;
        }
        pill(p,selected==8||selected==10||selected==12||selected==14?"Pass & play":"Play solo",20,314,320,COLORS[selected],()->start(p));
        p.text("Challenge a friend",21,388,-18,WHITE);
        var names=p.net.contacts.stream().filter(n->online(p,n)).sorted().toList();
        if(offset>=names.size())offset=0;
        if(names.isEmpty())p.mid("Online friends will appear here",180,466,15,DIM);
        else{
            for(int i=offset;i<Math.min(names.size(),offset+3);i++){
                String n=names.get(i);int y=411+47*(i-offset);
                p.rect(20,y,320,41,13,CARD);p.text(p.fit(p.displayPeer(n),210,-15),35,y+20,-15,WHITE);p.right("Invite",321,y+20,-14,COLORS[selected]);
                p.hit(20,y,320,41,()->invite(p,n));
            }
            if(names.size()>3)pill(p,"More friends",90,559,180,DIM,()->offset=(offset+3)%names.size());
        }
    }
    void library(Phone p){
        p.text("Arcade",17,55,-26,WHITE);p.right(NAMES.length+" GAMES",340,57,-12,DIM);
        String[] tabs={"Originals","Party","Classics"};
        for(int i=0;i<3;i++){
            int n=i,x=14+112*i;
            p.rect(x,80,107,33,13,i==category?0x9cf2dc:CARD);
            p.mid(tabs[i],x+53,96,-14,i==category?BG:WHITE);
            p.hit(x,77,107,39,()->category=n);
        }
        int first=category==0?0:category==1?8:15,end=category==0?8:category==1?15:NAMES.length;
        for(int i=first;i<end;i++){
            int k=i-first,x=14+170*(k%2),y=125+(category==2?161:122)*(k/2),id=i;
            int h=category==2?151:114,cover=h-49;
            boolean last=i==end-1&&(k%2==0);
            int w=last?332:162;
            p.rect(x,y,w,h,16,CARD);
            if(last){
                art(p,i,x,y,152,h);
                p.text(p.fit(NAMES[i],156,-15),x+163,y+h/2-12,-15,WHITE);
                p.text("Best  "+p.number("best."+NAMES[i],0),x+163,y+h/2+14,13,DIM);
            }else{
                art(p,i,x,y,w,cover);
                int fs=p.width(NAMES[i],-14)>145?-13:-14;
                p.text(p.fit(NAMES[i],148,fs),x+8,y+cover+15,fs,WHITE);
                p.text("Best  "+p.number("best."+NAMES[i],0),x+9,y+cover+34,12,DIM);
            }
            p.right("›",x+w-12,y+(last?h/2+12:cover+32),-20,COLORS[i]);
            p.hit(x,y,w,h,()->{selected=id;offset=0;});
        }
    }
    static void art(Phone p,int i,int x,int y,int w,int h){
        ArcadeArt.banner(p,i,x,y,w,h);
    }
}
