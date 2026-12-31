package dev.pocket;

import java.awt.*;
import java.awt.geom.*;
import java.util.*;
import java.util.function.Consumer;

/** Phone arcade. All positions are in logical display coordinates. */
public final class Games {
    public static final String[] TITLES = {"Shipwrecked","8 Block Pool","Rail Runners","Craftle",
            "Flappy Cluck","Checkers","Slime Trail","Pixel Paddle","Stone Paper Scissors","Chess","Fence Wars"};
    public static boolean wide(String title) { return TITLES[0].equals(title)||TITLES[1].equals(title); }
    public Consumer<String> publish,share;
    public interface Finish { void accept(String game,int score,boolean won,String opponent); }
    public Finish finished;
    public java.util.function.ToIntFunction<String> readStat;
    public java.util.function.ObjIntConsumer<String> writeStat;
    private final Map<String,Integer> stats=new HashMap<>();
    int stat(String name){return readStat==null?stats.getOrDefault(name,0):readStat.applyAsInt(name);}
    void stat(String name,int value){if(writeStat==null)stats.put(name,value);else writeStat.accept(name,value);}
    final Game[] games = new Game[TITLES.length];
    Game current;
    int sound;
    boolean paused, ask;

    public Games() { open(TITLES[0]); }
    public void open(String title) {
        int id = Arrays.asList(TITLES).indexOf(title);
        if(id<0) return;
        current=game(id);
        paused=ask=false;
    }
    Game game(int id){
        if(games[id]==null){
            games[id]=switch(id){
                case 0 -> new Harbor();
                case 1 -> new Pool();
                case 2 -> new Runner();
                case 3 -> new Craft();
                case 4 -> new Bird();
                case 5 -> new Draughts();
                case 6 -> new Slime();
                case 7 -> new Paddle();
                case 8 -> new Hands();
                case 9 -> new Chess();
                default -> new Fences();
            };
            Game o=games[id];o.id=id;o.w=id<2?640:360;o.h=id<2?360:640;o.reset();
        }
        return games[id];
    }
    public void draw(Graphics2D src,int w,int h,double timeSeconds) {
        Graphics2D g=(Graphics2D)src.create();
        Game p=current;
        try {
            g.scale(w/(double)p.w,h/(double)p.h);
            g.clipRect(0,0,p.w,p.h);
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING,RenderingHints.VALUE_ANTIALIAS_ON);
            g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING,RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            gradient(g,0,0,p.w,p.h,0x142742,0x070f20);
            p.header(g);
            p.draw(g);
            if(paused||ask){
                fog(g,p.w,p.h);
                int x=p.w/2,y=p.h/2;
                card(g,x-141,y-80,282,152,0x192e48,20);
                text(g,ask?"Start over?":"Game paused",x,y-35,21,WHITE);
                text(g,ask?"This will end the current round.":"Your round is saved here.",x,y-8,13,DIM);
                if(ask){
                    button(g,x-118,y+14,111,38,"Cancel",SLATE);
                    button(g,x+7,y+14,111,38,"Restart",CORAL);
                } else button(g,x-93,y+14,186,38,"Continue",p.accent);
            }
        }finally{g.dispose();}
    }
    public void click(int x,int y,int button) {
        Game p=current;
        if(ask||paused){
            if(ask&&inside(x,y,p.w/2+7,p.h/2+14,111,38))p.restart();
            ask=paused=false;ping(1);return;
        }
        if(p.done&&p instanceof Versus v&&v.remote()){
            if(inside(x,y,p.w/2-131,p.h/2+19,92,45))v.restart();
            else if(inside(x,y,p.w/2-29,p.h/2+19,160,45))v.requestReplay();
            return;
        }
        if(y<45){
            if(p instanceof Versus versus&&versus.inviteHit(x,y))return;
            if(x>=p.w-45){ask=true;ping(1);}
            else if(x>=p.w-85){paused=true;ping(1);}
            return;
        }
        if(y>=p.h-20)return;
        if(p.done&&p instanceof Craft c&&inside(x,y,80,409,200,40)){
            if(share!=null)share.accept(c.summary());ping(1);return;
        }
        if(p.done && p.endHit(x,y)){p.restart();ping(1);return;}
        if(!p.done)p.click(x,y,button);
    }
    public void drag(int x,int y){if(!paused&&!ask&&!current.done)current.drag(x,y);}
    public void release(int x,int y){if(!paused&&!ask&&!current.done)current.release(x,y);}
    public void key(int key){
        if(current.done&&current instanceof Versus v&&v.remote()){
            if(key==257||key==32)v.requestReplay();
            return;
        }
        if(key==80){paused=!paused;ask=false;return;}
        if(ask||paused){if(key==32||key==257){if(ask)current.restart();paused=ask=false;}return;}
        if(current.done){if(key==32||key==257)current.restart();return;}
        current.key(key);
    }
    public void tick(double dt) {
        if(current instanceof Versus b&&b.remote()&&!b.leavingAfterAnimation&&!b.peer.equals(friend)){
            b.reset();b.message="Friend changed. Local game ready.";
        }
        if(paused||ask||current.done||!(dt>0))return;
        dt=Math.min(dt,.25);
        for(int i=0,n=(int)Math.ceil(dt*120);i<n&&!current.done;i++){
            current.age+=dt/n;current.step(dt/n);
        }
        if(current instanceof Versus v&&v.leavingAfterAnimation&&(v.done||!v.finalAnimation()))v.peerLeft();
    }
    public int pollSound(){int result=sound;sound=0;return result;}
    void ping(int cue){sound=Math.max(cue,sound);}
    static final int WHITE=0xf7fbff,DIM=0xb4c7df,SLATE=0x364e69,INK=0x0b1a2e,BLUE=0x3982f7,
            MINT=0x50e6ba,GOLD=0xffc850,CORAL=0xff726c,CYAN=0x63d7ff,PURPLE=0xafa1ff;
    static int clamp(int n,int lo,int hi){return Math.max(lo,Math.min(hi,n));}
    static double clamp(double n,double lo,double hi){return Math.max(lo,Math.min(hi,n));}
    static int round(double d){return (int)Math.round(d);}
    static boolean inside(int x,int y,int a,int b,int w,int h){return x>=a&&x<a+w&&y>=b&&y<b+h;}
    static void color(Graphics2D g,int rgb){g.setColor(new Color(rgb));}
    static void rect(Graphics2D g,int x,int y,int w,int h,int rgb){color(g,rgb);g.fillRect(x,y,w,h);}
    static void card(Graphics2D g,int x,int y,int w,int h,int rgb,int r){color(g,rgb);g.fillRoundRect(x,y,w,h,r,r);}
    static void dot(Graphics2D g,int x,int y,int r,int rgb){color(g,rgb);g.fillOval(x-r,y-r,r*2,r*2);}
    static void line(Graphics2D g,int x,int y,int a,int b,int s,int rgb){g.setStroke(new BasicStroke(s,BasicStroke.CAP_ROUND,BasicStroke.JOIN_ROUND));color(g,rgb);g.drawLine(x,y,a,b);}
    static void poly(Graphics2D g,int rgb,int...coord){Polygon p=new Polygon();for(int i=0;i<coord.length;i+=2)p.addPoint(coord[i],coord[i+1]);color(g,rgb);g.fillPolygon(p);}
    static void gradient(Graphics2D g,int x,int y,int w,int h,int c1,int c2){g.setPaint(new GradientPaint(x,y,new Color(c1),x,y+h,new Color(c2)));g.fillRect(x,y,w,h);}
    static void fog(Graphics2D g,int w,int h){g.setColor(new Color(3,10,24,172));g.fillRect(0,0,w,h);}
    static final Font[] FONTS=new Font[64];
    static void font(Graphics2D g,int size){size=clamp(size,7,63);if(FONTS[size]==null)FONTS[size]=new Font("Dialog",Font.BOLD,size);g.setFont(FONTS[size]);}
    static void text(Graphics2D g,String s,int x,int y,int size,int rgb){font(g,size);color(g,rgb);g.drawString(s,x-g.getFontMetrics().stringWidth(s)/2,y);}
    static void tag(Graphics2D g,String s,int x,int y,int size,int rgb){font(g,size);color(g,rgb);g.drawString(s,x,y);}
    static void boundedText(Graphics2D g,String value,int x,int y,int size,int width,int color){
        font(g,size);
        while(size>11&&g.getFontMetrics().stringWidth(value)>width)font(g,--size);
        if(g.getFontMetrics().stringWidth(value)>width){
            while(!value.isEmpty()&&g.getFontMetrics().stringWidth(value+"…")>width)
                value=value.substring(0,value.offsetByCodePoints(value.length(),-1));
            value+="…";
        }
        text(g,value,x,y,size,color);
    }
    static void button(Graphics2D g,int x,int y,int w,int h,String s,int rgb){
        card(g,x,y+3,w,h,0x07111f,16);card(g,x,y,w,h,rgb,16);int sz=h<32?11:14;
        font(g,sz);while(g.getFontMetrics().stringWidth(s)>w-10&&sz>8)font(g,--sz);
        text(g,s,x+w/2,y+h/2+sz/3,sz,rgb==SLATE||rgb==BLUE?WHITE:INK);
    }
    static void star(Graphics2D g,int x,int y,int r,int col){rect(g,x-r,y-1,2*r+1,3,col);rect(g,x-1,y-r,3,2*r+1,col);}
    static void cloud(Graphics2D g,int x,int y,int u){rect(g,x,y,9*u,2*u,0xfff6df);rect(g,x+2*u,y-2*u,4*u,3*u,0xfff6df);rect(g,x+u,y+2*u,7*u,u,0xe1eef3);}
    static void coin(Graphics2D g,int x,int y,int r){dot(g,x,y+2,r,0xae5424);dot(g,x,y,r,GOLD);dot(g,x,y,r*2/3,0xe8952b);rect(g,x-r/6,y-r/2,Math.max(r/3,2),r,0xffffa4);}
    final Random rnd=new Random();
    abstract class Game{
        int id,w,h,accent=MINT,score,best;
        boolean done,playing;
        double age;
        String result;
        void reset(){age=0;done=playing=false;score=0;result="";}
        void restart(){reset();}
        void step(double dt){}
        void click(int x,int y,int b){}
        void drag(int x,int y){}
        void release(int x,int y){}
        void key(int k){}
        abstract void draw(Graphics2D g);
        void finish(String msg,boolean win){
            if(done)return;
            done=true;playing=false;best=Math.max(best,score);result=msg;ping(win?2:3);
            if(finished!=null)finished.accept(TITLES[id],score,win,this instanceof Versus v?v.peer:"");
        }
        void header(Graphics2D g){
            rect(g,0,0,w,45,0x0c192d);
            rect(g,14,14,6,16,accent);rect(g,22,10,6,12,accent);rect(g,22,24,6,6,WHITE);
            tag(g,TITLES[id],37,29,id==8?17:19,WHITE);
            card(g,w-81,6,34,32,0x1e334e,13);card(g,w-41,6,34,32,0x1e334e,13);
            rect(g,w-70,15,4,14,WHITE);rect(g,w-62,15,4,14,WHITE);
            g.setStroke(new BasicStroke(2.4f));color(g,WHITE);g.drawArc(w-32,14,16,16,140,290);
            poly(g,WHITE,w-34,12,w-33,20,w-26,18);
        }
        boolean endHit(int x,int y){return inside(x,y,w/2-103,h/2+19,206,45);}
        void ending(Graphics2D g,String subtitle){
            if(!done)return;
            fog(g,w,h);int x=w/2,y=h/2;
            card(g,x-148,y-81,296,162,0x192f49,24);text(g,result,x,y-37,22,WHITE);
            text(g,subtitle,x,y-9,14,DIM);button(g,x-103,y+19,206,42,"Play again",accent);
        }
        void hint(Graphics2D g,String title,String sub){
            int y=switch(id){case 2,4->112;case 6->142;default->220;};
            card(g,28,y+4,304,114,0x09172a,24);
            card(g,28,y,304,114,0x172d49,24);
            text(g,title,180,y+34,23,accent);
            text(g,sub,180,y+60,13,WHITE);
            card(g,119,y+74,122,28,accent,15);
            text(g,"Tap to start",180,y+93,13,INK);
        }
    }

    public String friend="";
    Runnable chooseRival;
    Versus versus(String title){
        int id=Arrays.asList(TITLES).indexOf(title);
        return id>=0&&games[id] instanceof Versus v?v:null;
    }
    boolean expireInvites(long now,java.util.function.BiConsumer<String,String> send){
        boolean expired=false;
        for(Game item:games)if(item instanceof Versus v&&v.waiting&&v.until>0&&now>=v.until){
            send.accept(v.peer,"QUIT:"+v.match);v.reset();expired=true;
        }
        return expired;
    }
    private long networkEpoch=Long.MIN_VALUE;
    /** A game is scoped to the current relay and online peer, even while its app is in the background. */
    void checkPeers(boolean online,Set<String> present,long accountEpoch){
        boolean changed=networkEpoch!=Long.MIN_VALUE&&networkEpoch!=accountEpoch;
        networkEpoch=accountEpoch;
        for(Game game:games)if(game instanceof Versus v&&v.remote()){
            if(changed)v.reset();
            else if(!online||!present.contains(v.peer))v.peerLeft();
        }
        if(changed||!online||!present.contains(friend))friend="";
    }
    public void receive(String data){dispatch(data);}

    abstract class Versus extends Game{
        int local,turn;
        String match,peer,message,myReplay,theirReplay,parentRound,parentOffer;
        boolean waiting,leavingAfterAnimation;
        long until;
        void reset(){
            super.reset();turn=local=1;match=peer=message=myReplay=theirReplay=parentRound=parentOffer="";
            waiting=leavingAfterAnimation=false;until=0;
        }
        // Both players explicitly approve. A fresh ID for each round rejects late shots and moves.
        // A slow client may still be animating the final shot when the first request arrives.
        boolean finalAnimation(){return false;}
        void requestReplay(){
            if(!done||!remote()||publish==null||!peer.equals(friend)||!myReplay.isEmpty())return;
            myReplay=Long.toUnsignedString(rnd.nextLong(),36);
            publish.accept("REPLAY:"+match+":"+myReplay);
            startReplay();
        }
        void offeredReplay(String token){
            if(waiting||(!done&&!finalAnimation())||!theirReplay.isEmpty()||!token.matches("[a-z0-9]{1,13}"))return;
            theirReplay=token;ping(1);startReplay();
        }
        private void startReplay(){
            if(!done||myReplay.isEmpty()||theirReplay.isEmpty())return;
            String id=local==1?myReplay+"-"+theirReplay:theirReplay+"-"+myReplay;
            String opponent=peer,old=match,offer=theirReplay;int side=-local;
            reset();local=side;peer=opponent;match=id;parentRound=old;parentOffer=offer;setupMatch();ping(2);
        }
        void peerLeft(){
            // A result can be in flight on a slower client when its opponent presses Leave.
            if(!done&&finalAnimation()){leavingAfterAnimation=true;return;}
            if(!done){reset();message="Friend left. Local game ready.";return;}
            match=peer=myReplay=theirReplay=parentRound=parentOffer="";waiting=leavingAfterAnimation=false;
            message="Friend left";
        }
        @Override void ending(Graphics2D g,String subtitle){
            if(!done)return;
            if(!remote()){super.ending(g,message.equals("Friend left")?subtitle+" · Friend left":subtitle);return;}
            int x=w/2,y=h/2;
            fog(g,w,h);card(g,x-148,y-92,296,176,0x192f49,24);
            text(g,result,x,y-54,22,WHITE);text(g,subtitle,x,y-29,14,DIM);
            boolean asked=!myReplay.isEmpty(),offered=!theirReplay.isEmpty();
            boundedText(g,asked?"Waiting for "+peer:offered?"Request from "+peer:"Play "+peer+" again?",x,y-3,13,270,offered?MINT:WHITE);
            button(g,x-131,y+19,92,42,"Leave",SLATE);
            button(g,x-29,y+19,160,42,asked?"Sent":offered?"Accept rematch":"Rematch",asked?SLATE:accent);
        }
        void restart(){leave();reset();}
        void leave(){
            if(!remote()||!peer.equals(friend)||publish==null)return;
            // A pending offer may already be accepted remotely. Cancel that exact child match
            // without treating an ordinary late QUIT for an earlier round as a fresh exit.
            if(!myReplay.isEmpty())publish.accept("CANCELREPLAY:"+match+":"+myReplay);
            publish.accept("QUIT:"+match);
        }
        boolean remote(){return !match.isEmpty();}
        boolean ready(){return !remote()||(!waiting&&turn==local&&peer.equals(friend));}
        void setupMatch(){}
        void invite(){
            if(remote()){leave();reset();return;}
            if(friend==null||friend.isBlank()||publish==null){message="Pick a contact to play together";if(chooseRival!=null)chooseRival.run();return;}
            reset();peer=friend;match=Long.toUnsignedString(rnd.nextLong(),36);waiting=true;until=System.currentTimeMillis()+60000;
            setupMatch();publish.accept("INVITE:"+TITLES[id]+":"+match);
        }
        String status(){return waiting?"Waiting for friend":turn==local?"Your turn":"Friend’s turn";}
        void matchButton(Graphics2D g){button(g,505,7,49,29,waiting?"Cancel":remote()?"Leave":"Invite",SLATE);}
        boolean inviteHit(int x,int y){
            if(w==640&&inside(x,y,505,7,49,29)){invite();ping(1);return true;}return false;
        }
    }
    final class Harbor extends Versus {
        final int[][] fleet=new int[2][100], shots=new int[2][100];
        final int[] lengths={5,4,3,3,2};
        int yours,theirs,last=-1,moves,aim,held,offset,original,drop,along;
        double wait,outAt,inAt;
        static final double TURN_SECONDS=30;
        static final String[] SIGNALS={"Nice!","Ouch!","GG"};
        double clock,reacted,received;
        int cursor,pings,scan;
        boolean sonar;
        boolean scanned(int i){return scan>=0&&Math.abs(scan/10-i/10)<=1&&Math.abs(scan%10-i%10)<=1;}
        boolean inviteHit(int x,int y){
            if(!remote()&&inside(x,y,269,7,97,30)){
                if(wait<=0&&pings>0){
                    sonar=!sonar;message="";note=sonar?"Tap a target to scan a 3 × 3 area":"Tap to fire";ping(1);
                }
                return true;
            }
            return super.inviteHit(x,y);
        }
        String note,signal;
        void reset(){
            super.reset();accent=CYAN;wait=0;last=aim=-1;yours=theirs=17;moves=held=0;outAt=inAt=-1;
            note="Choose a target on the right";
            cursor=44;pings=2;scan=-1;sonar=false;clock=TURN_SECONDS;reacted=received=-10;signal="";
            for(int k=0;k<2;k++){Arrays.fill(shots[k],0);scatter(fleet[k],rnd);}
        }
        void setupMatch(){
            Random layout=new Random(match.hashCode());
            scatter(fleet[local==1?0:1],layout);scatter(fleet[local==1?1:0],layout);
            note="Select target";
        }
        void scatter(int[] sea,Random source){
            Arrays.fill(sea,0);
            for(int id=1;id<=5;id++){
                int len=lengths[id-1];
                for(;;){
                    int dx=source.nextBoolean()?1:10;
                    int start=dx==1?source.nextInt(10)*10+source.nextInt(11-len):source.nextInt(11-len)*10+source.nextInt(10);
                    boolean ok=true;
                    for(int j=0;j<len;j++)if(sea[start+j*dx]!=0)ok=false;
                    if(ok){for(int j=0;j<len;j++)sea[start+j*dx]=id;break;}
                }
            }
        }
        boolean sunk(int side,int ship){
            if(ship==0)return false;
            for(int i=0;i<100;i++)if(fleet[side][i]==ship&&shots[side][i]!=2)return false;
            return true;
        }
        int cellAt(int x,int y){
            return inside(x,y,51,68,220,220)?(x-51)/22+10*((y-68)/22):-1;
        }
        int start(int side,int ship){
            for(int n=0;n<100;n++)if(fleet[side][n]==ship)return n;
            return -1;
        }
        int orientation(int side,int first){
            return first%10<9&&fleet[side][first]==fleet[side][first+1]?1:10;
        }
        boolean fits(int from,int step){
            if(from<0||from>=100)return false;
            int size=lengths[held-1];
            if((step==1?from%10:from/10)+size>10)return false;
            for(int i=0;i<size;i++){
                int other=fleet[0][from+step*i];
                if(other!=0&&other!=held)return false;
            }
            return true;
        }
        void drag(int x,int y){
            if(held==0)return;
            int to=cellAt(x,y);
            drop=to<0||along==1&&to%10<offset?-1:to-offset*along;
        }
        void release(int x,int y){
            if(held==0)return;
            drag(x,y);
            if(drop==original){
                int pivot=original+offset*along;
                along=11-along;
                int n=lengths[held-1];
                int p=along==1?pivot%10:pivot/10;
                drop=pivot-(p-clamp(p-offset,0,10-n))*along;
            }
            if(fits(drop,along)){
                for(int i=0;i<100;i++)if(fleet[0][i]==held)fleet[0][i]=0;
                for(int i=0;i<lengths[held-1];i++)fleet[0][drop+along*i]=held;
                note="Fleet ready. Tap the right grid to fire.";ping(1);
            }else{note="Blocked. Try another position.";ping(3);}
            held=0;
        }
        void key(int key){
            if(!ready()||wait>0||held!=0)return;
            int x=cursor%10,y=cursor/10;
            switch(key){
                case 263 -> x--;
                case 262 -> x++;
                case 265 -> y--;
                case 264 -> y++;
                case 257,32 -> {click(384+x*22,79+y*22,0);return;}
                default -> {return;}
            }
            cursor=clamp(x,0,9)+10*clamp(y,0,9);
        }
        void reaction(int code){
            if(waiting||done||code<0||code>=SIGNALS.length||age-received<.75)return;
            received=age;signal=SIGNALS[code];ping(1);
        }
        void click(int x,int y,int b){
            if(remote()&&!waiting&&peer.equals(friend)&&inside(x,y,450,297,180,33)){
                if(age-reacted>=.75){
                    int code=(x-450)/60;
                    reacted=age;publish.accept("CHEER:"+match+":"+code);ping(1);
                }
                return;
            }
            if(!ready())return;
            message="";held=0;
            if(!remote()&&!playing&&inside(x,y,13,296,123,32)){scatter(fleet[0],rnd);ping(1);return;}
            if(!remote()&&!playing&&cellAt(x,y)>=0){
                int at=cellAt(x,y);held=fleet[0][at];if(held==0)return;
                drop=original=start(0,held);along=orientation(0,original);offset=(at-original)/along;
                note="Drag to move. Tap to rotate.";return;
            }
            if(wait>0||!inside(x,y,373,68,220,220))return;
            int i=(x-373)/22+10*((y-68)/22);
            if(!remote()&&sonar){
                sonar=false;pings--;cursor=scan=i;int found=0;
                for(int j=0;j<100;j++)if(scanned(j)&&shots[1][j]==0&&fleet[1][j]!=0)found++;
                note="Sonar • "+found+" unhit hull tiles in gold";ping(2);return;
            }
            if(shots[1][i]!=0){note="Already targeted";return;}
            scan=-1;playing=true;moves++;aim=cursor=i;outAt=age;clock=TURN_SECONDS;
            boolean hit=fleet[1][i]!=0;shots[1][i]=hit?2:1;
            if(hit)theirs--;
            note=hit?(sunk(1,fleet[1][i])?"Ship sunk!":"Direct hit!"):"Splash!";
            if(remote()){
                turn=-turn;publish.accept("FIRE:"+match+":"+i);
                if(theirs==0)finish("Fleet defeated",true);
                else ping(hit?2:1);
                return;
            }
            if(theirs==0){finish("Fleet defeated",true);return;}
            wait=.62;ping(hit?2:1);
        }
        void incoming(int i){
            if(i<0||i>=100||shots[0][i]!=0||waiting||done||turn==local)return;
            last=i;playing=true;inAt=age;clock=TURN_SECONDS;
            boolean hit=fleet[0][i]!=0;shots[0][i]=hit?2:1;
            if(hit)yours--;
            note=(hit?"They hit ":"They missed at ")+(char)('A'+i%10)+(i/10+1);
            turn=-turn;if(yours==0)finish("Fleet lost",false);else ping(hit?3:1);
        }
        void step(double dt){
            // The local timer is advisory. No move is emitted until the player fires.
            if(remote()){
                if(ready())clock=Math.max(0,clock-dt);
                return;
            }
            if(wait<=0)return;
            wait-=dt;if(wait>0)return;
            int target=-1,best=-1;
            for(int i=0;i<100;i++)if(shots[0][i]==0){
                int value=rnd.nextInt(25);
                // Count placements of remaining hull lengths consistent with known misses and hits.
                for(int ship=1;ship<=5;ship++)if(!sunk(0,ship)){
                    int len=lengths[ship-1];
                    for(int stride:new int[]{1,10})for(int offset=0;offset<len;offset++){
                        int start=i-offset*stride,end=start+(len-1)*stride;
                        if(start<0||end>=100||stride==1&&start/10!=end/10)continue;
                        int possible=3;
                        for(int n=start;n<=end;n+=stride){
                            if(shots[0][n]==1||shots[0][n]==2&&sunk(0,fleet[0][n])){possible=0;break;}
                            if(shots[0][n]==2)possible*=6;
                        }
                        value+=possible;
                    }
                }
                for(int d:new int[]{-10,10,-1,1}){
                    int j=i+d;
                    if(j<0||j>=100||(Math.abs(d)==1&&j/10!=i/10))continue;
                    if(shots[0][j]==2&&!sunk(0,fleet[0][j]))value+=200;
                }
                if(value>best){best=value;target=i;}
            }
            if(target<0)return;
            last=target;inAt=age;
            boolean hit=fleet[0][target]!=0;shots[0][target]=hit?2:1;
            if(hit)yours--;
            if(yours==0){finish("Fleet lost",false);return;}
            note=(hit?"They hit ":"They missed at ")+(char)('A'+target%10)+(target/10+1)+"   /   Your turn";
            ping(hit?3:1);
        }
        void vessel(Graphics2D g,int x,int side,int ship){
            boolean down=sunk(side,ship);
            if(side==1&&!down)return;
            int cell=start(side,ship);
            if(cell<0)return;
            int length=lengths[ship-1]*22-4;
            Graphics2D q=(Graphics2D)g.create();
            q.translate(x+cell%10*22+10,78+cell/10*22);
            if(orientation(side,cell)==10)q.rotate(Math.PI*.5);
            int hull=down?0x994339:0x92c1cf;
            int edge=down?0xff8061:0xe6f8ff;
            card(q,-8,-7,length,18,0x122d3c,9);
            poly(q,hull,-8,-6,-4,-9,length-16,-9,length-7,-3,length-7,3,length-16,9,-4,9,-8,6);
            rect(q,-2,-8,length-15,2,edge);
            for(int i=0;i<lengths[ship-1];i++){
                int a=i*22;
                if(i==1&&length>45){
                    rect(q,a-6,-5,12,10,0x315168);rect(q,a-4,-3,8,5,edge);
                }else{
                    dot(q,a,0,5,0x416476);dot(q,a,0,3,edge);rect(q,a+2,-1,5,2,0x345261);
                }
            }
            q.dispose();
        }
        void wake(Graphics2D g,int side,int x,int cell,double elapsed){
            if(cell<0||elapsed<0||elapsed>2.4)return;
            int ship=fleet[side][cell];
            boolean sinking=ship!=0&&sunk(side,ship);
            int cx=x+cell%10*22+10,cy=78+cell/10*22;
            Graphics2D q=(Graphics2D)g.create();
            q.clipRect(x-18,46,258,249);
            if(sinking){
                int head=start(side,ship),stride=orientation(side,head);
                for(int i=0;i<lengths[ship-1];i++){
                    int pos=head+i*stride,a=x+pos%10*22+10,b=78+pos/10*22;
                    double t=elapsed-0.06*i;
                    if(t<0)continue;
                    for(int j=0;j<4;j++){
                        double rise=(t*1.25+j*.22)%1;
                        if(rise>t*1.25||t-rise*.8>1.45)continue;
                        int r=round(4+rise*7);
                        q.setColor(new Color(25,31,47,(int)(184*(1-rise))));
                        q.fillRoundRect(a-r+round(Math.sin(i*2+j+rise)*5+rise*6),b-round(rise*43)-r,2*r,2*r,5,5);
                    }
                    int fire=round(Math.min(1,Math.max(0,1.65-t)*2)*(14+5*Math.sin(26*t+i*3)));
                    if(fire>0){
                        int dx=round(3*Math.cos(19*t+i));
                        poly(q,0xff5223,a-6,b+4,a-3,b-8,a,b-4,a+dx,b-fire,a+7,b+4);
                        poly(q,0xffdf54,a-3,b+4,a-dx,b-fire/2,a+4,b+4);
                    }
                }
            }
            if(elapsed<.85){
                String label=ship==0?"MISS":sinking?"SUNK":"HIT";
                int left=clamp(cx-21,x-8,x+188),top=Math.max(47,cy-29-round(elapsed*18));
                q.setComposite(AlphaComposite.SrcOver.derive((float)Math.min(1,(.85-elapsed)*5)));
                card(q,left,top,42,17,0x0d1c33,8);
                text(q,label,left+21,top+12,10,ship==0?CYAN:GOLD);
            }
            q.dispose();
        }
        void splash(Graphics2D g,int side,int x,int i,double t){
            if(i<0||t<0||t>.6)return;
            int a=x+10+i%10*22,b=78+i/10*22;
            boolean hit=shots[side][i]==2;
            int r=round(4+22*t/.6);
            if(hit){
                for(int n=0;n<4;n++){
                    int u=round(a+Math.sin(n*2.3)*t*26),v=round(b-t*(33+9*n));
                    dot(g,u,v,round((.65-t)*13),t<.18?0xff8a31:0x556e80);
                }
                if(t<.25)star(g,a,b,round(17-42*t),0xffeb93);
            }
            g.setStroke(new BasicStroke((float)(2.5-3.5*t)));
            color(g,hit?CORAL:CYAN);g.drawOval(a-r,b-r,2*r,2*r);
            for(int k=0;k<7;k++){
                int u=round(a+Math.cos(k*2.69)*r);
                int v=round(b+Math.sin(k*2.69)*r-12*Math.sin(t*5.2));
                rect(g,u,v,t<.4?4:2,t<.4?4:2,hit?GOLD:WHITE);
            }
        }
        void draw(Graphics2D g){
            for(int k=0;k<2;k++){
                int x=k==0?51:373;
                card(g,x-31,49,277,244,0x183550,12);
                for(int a=0;a<10;a++){
                    text(g,""+(char)('A'+a),x+11+a*22,63,10,DIM);
                    text(g,""+(1+a),x-13,83+a*22,10,DIM);
                }
                for(int i=0;i<100;i++){
                    int xx=x+i%10*22,yy=68+i/10*22;
                    card(g,xx,yy,21,21,(i/10+i)%2==0?0x215574:0x1d4d6d,5);
                    if((i+(int)(age*1.3))%7==0||Math.sin(i%10*.8+i/10-age*2)>.94){
                        int a=xx+7+round(3*Math.sin(age*2+i));
                        rect(g,a,yy+10,8,2,0x326584);rect(g,a-2,yy+8,3,2,0x397393);
                    }
                }
                for(int ship=1;ship<=5;ship++)vessel(g,x,k,ship);
                if(k==0&&held!=0&&drop>=0){
                    boolean ok=fits(drop,along);
                    for(int n=0;n<lengths[held-1];n++){
                        int cell=drop+n*along;if(cell>=100||along==1&&cell/10!=drop/10)break;
                        color(g,ok?MINT:CORAL);g.setStroke(new BasicStroke(2));
                        g.drawRect(x+1+cell%10*22,69+cell/10*22,18,18);
                    }
                }
                for(int i=0;i<100;i++){
                    int xx=x+i%10*22,yy=68+i/10*22,v=shots[k][i];
                    if(v==1){dot(g,xx+10,yy+10,4,0xa3d1e5);dot(g,xx+10,yy+10,2,0x26536e);}
                    if(v==2){dot(g,xx+10,yy+10,8,0xbd4030);line(g,xx+6,yy+6,xx+15,yy+15,3,GOLD);line(g,xx+15,yy+6,xx+6,yy+15,3,GOLD);}
                    if(k==1&&scanned(i)){color(g,GOLD);g.setStroke(new BasicStroke(1));g.drawRect(xx,yy,20,20);}
                    if(i==(k==0?last:aim)){color(g,WHITE);g.setStroke(new BasicStroke(2));g.drawRect(xx+1,yy+1,19,19);}
                }
                splash(g,k,x,k==0?last:aim,age-(k==0?inAt:outAt));
                wake(g,k,x,k==0?last:aim,age-(k==0?inAt:outAt));
            }
            if(!done&&ready()&&wait<=0&&held==0){
                int a=384+22*(cursor%10),b=79+22*(cursor/10);
                int ink=shots[1][cursor]==0?GOLD:CORAL;
                g.setStroke(new BasicStroke(2));color(g,ink);g.drawOval(a-8,b-8,15,15);
                line(g,a-10,b,a-5,b,2,ink);line(g,a+5,b,a+10,b,2,ink);
                line(g,a,b-10,a,b-5,2,ink);line(g,a,b+5,a,b+10,2,ink);
            }
            text(g,"YOUR FLEET   "+yours,211,23,12,MINT);
            text(g,"ENEMY   "+theirs,424,23,12,CORAL);
            for(int side=0;side<2;side++){
                int x=side==0?164:377;
                card(g,x,30,94,4,SLATE,4);
                card(g,x,30,round(94*(side==0?yours:theirs)/17.),4,side==0?MINT:CORAL,4);
            }
            if(!remote()&&!done)button(g,269,7,97,30,sonar?"Cancel":"Sonar  × "+pings,sonar?GOLD:pings>0?CYAN:SLATE);
            if(remote()&&!waiting&&!done){
                boolean shooter=turn==local;
                int color=shooter&&clock<=5?CORAL:CYAN;
                card(g,269,7,97,30,0x1c354e,14);
                text(g,!shooter?"Aiming…":clock<=0?"Take a shot":(int)Math.ceil(clock)+"s",317,26,12,color);
                for(int i=0;i<3;i++){
                    int x=450+60*i;
                    card(g,x,297,56,32,age-reacted<.75?0x1c354e:SLATE,15);
                    text(g,SIGNALS[i],x+28,317,12,WHITE);
                }
                if(age-received<1.65){
                    int top=180-round((age-received)*20);
                    card(g,284,top,52,24,GOLD,18);text(g,signal,310,top+16,12,INK);
                }
            }
            matchButton(g);
            if(remote())tag(g,status(),16,317,14,accent);
            else if(!playing&&!done)button(g,13,297,123,30,"Shuffle fleet",SLATE);
            else tag(g,"Shots   "+moves,26,317,13,DIM);
            if(!remote()&&!playing&&note.startsWith("Choose")&&message.isEmpty()){
                text(g,"Move your ships • Tap a target or use arrows + Enter",380,318,14,WHITE);
            }else text(g,message.isEmpty()?note:message,remote()?296:350,318,remote()?12:14,WHITE);
            ending(g,moves+" shots   /   "+yours+" hull left");
        }
    }
    final class Pool extends Versus {
        static final double R=8.5;
        final int[] colors={0xfbf6e2,0xffc12a,0x2a64d8,0xe84944,0x9353dd,0xff8327,0x148f51,0xa4324a,0x191a24};
        final double[] x=new double[16],y=new double[16],vx=new double[16],vy=new double[16];
        final boolean[] on=new boolean[16];
        final int[][] holes={{46,70},{320,70},{594,70},{46,291},{320,291},{594,291}};
        int strokes,left,drill;
        final int[][] racks={{186,180,452,145},{130,96,375,220},{520,244,268,106},{423,180,170,217}};
        double mx,my;
        boolean aiming,moving,scratch,eight,legal;
        String note;
        double owed;
        int queuedX,queuedY,queuedTurn,qs,qf,qx,qy,side,follow,first,group,firstPot,cue;
        boolean rail,hand,placed,ownPot,bank,trick;
        double english,roll;
        final int[] woods={0xffcf84,0x87deff,0xff6777,0xabe959};
        int type(int i){return i==8||i==0?0:i<8?1:-1;}
        int remaining(int side){int n=0;for(int i=1;i<16;i++)if(on[i]&&type(i)==side)n++;return n;}
        boolean clear(int a,int b){
            if(a<55||a>585||b<79||b>282)return false;
            for(int[] h:holes)if(Math.hypot(h[0]-a,h[1]-b)<17)return false;
            for(int i=1;i<16;i++)if(on[i]&&Math.hypot(x[i]-a,y[i]-b)<17.2)return false;
            return true;
        }
        boolean inviteHit(int a,int b){
            if(!remote()&&a>=421&&a<500){
                int next=trick?(drill+1)%racks.length:0;
                reset();trick=true;drill=next;left=1;Arrays.fill(on,false);on[0]=on[8]=true;
                x[0]=racks[drill][0];y[0]=racks[drill][1];x[8]=racks[drill][2];y[8]=racks[drill][3];
                note="Bank challenge • hit a rail before sinking the 8";return true;
            }
            return super.inviteHit(a,b);
        }
        final double[] pocketAt=new double[16],sinkX=new double[16],sinkY=new double[16];
        double hitAt,restAt,hitX,hitY;
        int shotStart;
        boolean myStroke;
        void reset(){
            super.reset();accent=GOLD;strokes=0;left=15;aiming=moving=scratch=eight=false;owed=0;queuedTurn=0;
            side=follow=first=group=0;hand=placed=trick=false;
            note="Drag back from the cue ball and release";
            Arrays.fill(pocketAt,-10);restAt=hitAt=-10;myStroke=false;shotStart=15;
            Arrays.fill(on,true);Arrays.fill(vx,0);Arrays.fill(vy,0);
            x[0]=186;y[0]=180;int k=0;
            int[] order={1,10,2,3,8,9,11,4,13,5,6,14,7,12,15};
            for(int row=0;row<5;row++)for(int col=0;col<=row;col++){
                int id=order[k++];x[id]=401+row*15.25;y[id]=180+(col-row/2.0)*17.6;
            }
        }
        void click(int a,int b,int btn){
            if(moving||!ready())return;
            if(b>=313){
                if(a<78)cue=(cue+1)%woods.length;
                else if(a>=501){side=clamp((a-568)/12,-4,4);follow=clamp((327-b)/3,-3,3);}
                return;
            }
            if(b<48)return;
            if(hand&&Math.hypot(x[0]-a,y[0]-b)>15&&clear(a,b)){
                x[0]=a;y[0]=b;placed=true;note="Cue set • drag from the white ball";return;
            }
            message="";
            aiming=true;mx=a;my=b;
        }
        void drag(int a,int b){if(aiming){mx=a;my=b;}}
        void release(int a,int b){
            if(!aiming||!ready())return;aiming=false;
            shoot(a,b,true);
        }
        void shoot(int a,int b,boolean send){
            a=clamp(a,-200,840);b=clamp(b,-200,560);
            double dx=x[0]-a,dy=y[0]-b,dist=Math.hypot(dx,dy);
            if(dist<5)return;
            double speed=Math.min(975,dist*8.5);
            vx[0]=dx/dist*speed;vy[0]=dy/dist*speed;
            english=side*.06;roll=follow*.11;
            moving=playing=true;strokes++;legal=remote()?group!=0&&remaining(group*turn)==0:left==1;
            first=firstPot=0;rail=ownPot=bank=false;scratch=eight=false;ping(1);owed=0;
            shotStart=left;myStroke=turn==local;hitAt=-10;
            if(send&&remote())publish.accept("CUE:"+match+":"+strokes+":"+a+":"+b+":"+side+":"+follow+":"+(placed?round(x[0]):-1)+":"+(placed?round(y[0]):-1));
            placed=hand=false;side=follow=0;
        }
        boolean finalAnimation(){return moving;}
        void incoming(int shot,int a,int b){incoming(shot,a,b,0,0,-1,-1);}
        void incoming(int shot,int a,int b,int s,int f,int px,int py){
            if(s< -4||s>4||f< -3||f>3||a< -200||a>840||b< -200||b>560)return;
            if(waiting||done||shot!=strokes+1)return;
            if(moving){if(queuedTurn==0){queuedX=a;queuedY=b;queuedTurn=shot;qs=s;qf=f;qx=px;qy=py;}return;}
            if(turn!=local){
                if(px!=-1||py!=-1){
                    if(!hand||!clear(px,py)||Math.hypot(px-a,py-b)<5)return;
                    x[0]=px;y[0]=py;
                }
                side=s;follow=f;shoot(a,b,false);
            }
        }
        void step(double dt){
            owed+=dt;
            while(owed>=1d/180&&moving){owed-=1d/180;physics(1d/180);}
            if(!moving&&!done&&queuedTurn>0){
                int next=queuedTurn;queuedTurn=0;incoming(next,queuedX,queuedY,qs,qf,qx,qy);
            }
        }
        void physics(double dt){
            if(!moving)return;
            boolean rolling=false;
            for(int i=0;i<16;i++)if(on[i]){
                x[i]+=dt*vx[i];y[i]+=dt*vy[i];
                for(int[] hole:holes)if(Math.hypot(x[i]-hole[0],y[i]-hole[1])<15){
                    on[i]=false;pocketAt[i]=age;sinkX[i]=hole[0];sinkY[i]=hole[1];
                    if(i==0)scratch=true;
                    else{left--;if(i==8)eight=true;else{
                        if(firstPot==0)firstPot=type(i);
                        if(group*turn==type(i))ownPot=true;
                    }}
                    ping(i==0?3:2);break;
                }
                if(!on[i])continue;
                if(x[i]<54.5||x[i]>585.5||y[i]<78.5||y[i]>282.5){
                    if(first>0)rail=true;
                    if(i==0&&first==0||i==8)bank=true;
                    if(i==0){
                        if(x[i]<54.5||x[i]>585.5)vy[i]+=english*vx[i];else vx[i]-=english*vy[i];
                        english*=.4;
                    }
                }
                if(x[i]<54.5||x[i]>585.5){vx[i]*=-.89;x[i]=clamp(x[i],54.5,585.5);}
                if(y[i]<78.5||y[i]>282.5){vy[i]*=-.89;y[i]=clamp(y[i],78.5,282.5);}
                double speed=Math.hypot(vx[i],vy[i]);
                if(speed>3){
                    double fall=Math.max(0,1-dt*(.72+47/speed));
                    vx[i]*=fall;vy[i]*=fall;rolling=true;
                } else vx[i]=vy[i]=0;
            }
            for(int i=0;i<16;i++)if(on[i])for(int j=i+1;j<16;j++)if(on[j]){
                double dx=x[j]-x[i],dy=y[j]-y[i],d=Math.hypot(dx,dy);
                if(d>=2*R||d<.0001)continue;
                double nx=dx/d,ny=dy/d,v=(vx[i]-vx[j])*nx+(vy[i]-vy[j])*ny,sep=(2*R-d)/2;
                x[j]+=nx*sep;y[j]+=ny*sep;x[i]-=nx*sep;y[i]-=ny*sep;
                if(v>0){
                    v*=.986;vx[i]-=v*nx;vy[i]-=v*ny;vx[j]+=v*nx;vy[j]+=v*ny;
                    if(i==0&&first==0){first=j;vx[i]+=v*roll*nx;vy[i]+=v*roll*ny;}
                    if(v>125){
                        ping(1);
                        if(hitAt<0){hitAt=age;hitX=(x[i]+x[j])*.5;hitY=(y[i]+y[j])*.5;}
                    }
                }
            }
            if(!rolling){
                moving=false;restAt=age;
                if(!eight)theirReplay="";
                String foul=scratch?"Scratch":first==0?"Missed all balls":
                    (legal?first!=8:first==8||group!=0&&type(first)!=group*turn)?"Wrong ball":
                    left==shotStart&&!rail?"No rail":"";
                boolean clean=foul.isEmpty();
                if(eight){
                    boolean legalWin=legal&&clean&&(!trick||bank);
                    boolean won=remote()?legalWin==(turn==local):legalWin;
                    String result=remote()?(won?"You won!":"Match lost"):legalWin?(trick?"Bank cleared!":"Table cleared"):trick&&!bank?"No bank":(scratch?"Scratch on the 8":"8 ball too early");
                    finish(result,won);return;
                }
                if(remote()){
                    if(clean&&group==0&&firstPot!=0){group=firstPot*turn;ownPot=true;}
                    if(!clean||!ownPot)turn=-turn;
                }
                hand=!clean;
                if(scratch){
                    on[0]=true;vx[0]=vy[0]=0;
                    search:for(int j=0;j<120;j++){
                        int ax=186-(j%6)*21,ay=84+j/6*10;
                        if(j==0)ay=180;
                        boolean empty=true;
                        for(int i=1;i<16;i++)if(on[i]&&Math.hypot(x[i]-ax,y[i]-ay)<18)empty=false;
                        if(empty){x[0]=ax;y[0]=ay;break search;}
                    }
                     }
                String team=group==0?"Open table":remaining(group*local)==0?"You need the 8":group*local>0?"Your solids":"Your stripes";
                note=hand?foul+" • "+(ready()?"Tap to place cue":"Rival has cue"):
                    remote()?team+" • "+status():left==1?"Finish on the black 8":"Clear colors then sink the 8";
                if(myStroke&&clean)score+=shotStart-left;
            }
        }
        // The aiming guide is purely visual. It ends at the first ball or the nearest cushion.
        double guide(double dx,double dy){
            double dist=600;
            if(dx!=0)dist=Math.min(dist,((dx>0?585.5:54.5)-x[0])/dx);
            if(dy!=0)dist=Math.min(dist,((dy>0?282.5:78.5)-y[0])/dy);
            for(int i=1;i<16;i++)if(on[i]){
                double ax=x[i]-x[0],ay=y[i]-y[0];
                double front=ax*dx+ay*dy,side=ax*dy-ay*dx;
                if(front>0&&Math.abs(side)<2*R)dist=Math.min(dist,front-Math.sqrt(4*R*R-side*side));
            }
            return Math.max(0,dist);
        }
        void shotEffects(Graphics2D g){
            for(int i=0;i<16;i++){
                double t=(age-pocketAt[i])/.55;
                if(t>=0&&t<1){
                    int a=round(sinkX[i]),b=round(sinkY[i]),r=round(10+13*t);
                    Graphics2D q=(Graphics2D)g.create();
                    q.setComposite(AlphaComposite.SrcOver.derive((float)(1-t*t)));
                    q.setStroke(new BasicStroke(2f));color(q,i==0?CORAL:GOLD);q.drawOval(a-r,b-r,2*r,2*r);
                    int lift=round(t*24);
                    text(q,i==0?"Scratch":"#"+i,clamp(a,76,564),b<180?b+40-lift:b-14-lift,13,WHITE);
                    q.dispose();
                }
            }
            double t=(age-hitAt)/.20;
            if(t>=0&&t<1){
                for(int k=0;k<5;k++){
                    double theta=k*Math.PI*.4;
                    int r=round(5+t*13);
                    line(g,round(hitX+Math.cos(theta)*r),round(hitY+Math.sin(theta)*r),
                        round(hitX+Math.cos(theta)*(r+4)),round(hitY+Math.sin(theta)*(r+4)),1,GOLD);
                }
            }
        }
        void draw(Graphics2D g){
            String phase=remote()?(moving?(myStroke?"Your shot":"Their shot"):status()):trick?"BANK "+(drill+1)+"/4":"PRACTICE";
            text(g,phase+"     "+strokes+" shots     "+left+" left",remote()?327:300,29,12,GOLD);if(!remote())button(g,421,7,74,29,trick?"Next bank":"Bank",SLATE);
            matchButton(g);
            card(g,25,49,590,263,0x513127,30);card(g,29,52,582,254,0xa4653f,24);
            card(g,37,61,566,239,0x095242,18);rect(g,46,70,548,221,0x0b8364);
            for(int a=1;a<8;a++)for(int b:new int[]{57,303})dot(g,46+548*a/8,b,2,0xefd0a1);
            for(int[] hole:holes){dot(g,hole[0],hole[1],17,0x51362a);dot(g,hole[0],hole[1],14,0x06191f);}
            if(aiming&&!moving){
                double dx=x[0]-mx,dy=y[0]-my,d=Math.max(1,Math.hypot(dx,dy));dx/=d;dy/=d;
                double distance=d>=5?guide(dx,dy):0;
                for(int l=18;l<distance-R;l+=11)dot(g,round(x[0]+l*dx),round(y[0]+l*dy),2,0xbbe9ce);
                if(distance>0){
                    color(g,WHITE);g.setStroke(new BasicStroke(1.35f));
                    g.drawOval(round(x[0]+distance*dx-R),round(y[0]+distance*dy-R),17,17);
                }
                double r=Math.min(68,d*.55)+13;
                line(g,round(x[0]-dx*r),round(y[0]-dy*r),round(x[0]-dx*(r+100)),round(y[0]-dy*(r+100)),5,woods[cue]);
            }
            for(int i=0;i<16;i++)if(on[i]){
                int a=round(x[i]),b=round(y[i]);
                if(moving&&vx[i]*vx[i]+vy[i]*vy[i]>70_000){
                    g.setColor(new Color(255,255,255,48));g.setStroke(new BasicStroke(7,BasicStroke.CAP_ROUND,BasicStroke.JOIN_ROUND));
                    g.drawLine(a,b,round(x[i]-.025*vx[i]),round(y[i]-.025*vy[i]));
                }
                dot(g,a,b+2,9,0x065944);dot(g,a,b,9,colors[i<=8?i:i-8]);
                if(i>8){rect(g,a-6,b-7,12,3,WHITE);rect(g,a-6,b+4,12,3,WHITE);}
                if(i>0){dot(g,a,b,5,WHITE);text(g,""+i,a,b+3,7,INK);}
                dot(g,a-4,b-4,2,WHITE);
            }
            shotEffects(g);
            if(!aiming&&!moving&&!done&&strokes==0&&ready()){
                int tip=157-round(5*Math.sin(age*3));
                line(g,tip,180,tip-36,180,2,WHITE);
                line(g,tip-36,180,tip-28,173,2,WHITE);
                line(g,tip-36,180,tip-28,187,2,WHITE);
            }
            if(aiming){card(g,181,322,278,8,SLATE,8);card(g,181,322,round(Math.min(1,Math.hypot(x[0]-mx,y[0]-my)/115)*278),8,GOLD,8);}
            else{
                int pocketed=shotStart-left;
                String feedback=note;
                if(moving)feedback=(remote()&&!myStroke?peer+" shooting":"Rolling")+(pocketed>0?"   ·   "+pocketed+" pocketed":"…");
                else if(hand)feedback=note;
                else if(scratch&&age-restAt<2)feedback="Scratch   ·   Cue ball replaced";
                else if(pocketed>0&&age-restAt<2)feedback=(myStroke?"You":peer)+" pocketed "+pocketed;
                else if(remote()&&!ready())feedback=waiting?"Waiting for "+peer+" to join":peer+" is choosing a shot";
                boundedText(g,message.isEmpty()?feedback:message,283,330,13,410,WHITE);
            }
            card(g,4,314,70,24,woods[cue],10);text(g,"Cue  ›",39,331,12,INK);
            card(g,504,314,128,24,SLATE,12);
            text(g,"Spin",522,330,11,WHITE);line(g,542,327,620,327,1,DIM);line(g,568,317,568,335,1,DIM);
            dot(g,568+side*12,327-follow*3,5,GOLD);
            ending(g,strokes+" shots   /   "+(15-left)+" pocketed");
        }
    }


    abstract class Arcade extends Versus{
        @Override boolean inviteHit(int x,int y){
            if(id!=2&&inside(x,y,204,5,69,35)){invite();ping(1);return true;}
            return false;
        }
        void playButton(Graphics2D g){
            button(g,204,6,68,32,waiting?"Cancel":remote()?"Leave":"Invite",SLATE);
        }
        void hud(Graphics2D g){playButton(g);text(g,"BEST "+Math.max(score,best),58,81,12,accent);card(g,115,60,130,35,0x101f35,16);text(g,""+score,180,85,23,WHITE);}
        void over(Graphics2D g){ending(g,"Score "+score+"     /     Best "+best);}
        void sky(Graphics2D g,int ground){
            int biome=(score/5)%3;
            gradient(g,0,45,360,ground-45,biome==0?0x4385be:biome==1?0x8b425d:0x243560,biome==0?0xffd89a:biome==1?0xffb442:0xaadbef);
            if(biome==2)for(int i=0;i<70;i++)dot(g,(i*73)%360,48+(int)((i*97+age*42)%500),2,WHITE);
            dot(g,258,154,36,0xffdd98);dot(g,258,154,29,0xfff2c6);
            for(int j=0;j<5;j++)cloud(g,round((j*105+800-age*7%600+600)%600)-90,124+j%3*54,5);
            for(int i=-2;i<10;i++){
                int y=ground-25-Math.floorMod(i*39,82),x=i*55;
                rect(g,x,y,56,ground-y,0x627da3);rect(g,x+4,y-10,29,14,0x627da3);
                for(int j=y+7;j<ground;j+=13)for(int k=5;k<50;k+=10)rect(g,x+k,j,5,5,0xa6b3bf);
            }
        }
    }
    /** Distances are in track blocks, measured forward from the runner.
     * All surfaces and the shadow share the same ground-plane projection. */
    final class Runner extends Arcade {
        static final int TOKEN=0,GATE=1,TRAIN=2,MAGNET=3,BEAM=4,RAMP=5,ROOF=6,ROCKET=7,AIR=8;
        static final double WIDTH=2.52,TRUCK=8.4,SLOPE=4.8,DECK=3.0;
        static final int CHARGE=24;
        record Prop(int kind,int lane,double position,int color){}
        final ArrayList<Prop> props=new ArrayList<>();
        final int[] reds={0xe1483a,0x148bc1,0x8362d3};
        final int[] shades={0x872535,0x19496a,0x433b71};
        double lane,velocity,jump,dist,speed,nextWave,retry,grace,pop,landed,buffer,camera,bob;
        int target,collected,wave,multiplier,bonus;
        boolean used,swiping;
        double magnet,duck,deck,lift,flight,board,notice,chainTime,shake;
        int skin,mission,biome,charge,chain,peak,points,touchX,touchY,route;
        String toast,reason;
        final String[] missions={"Collect 10 coins","Run 100 m","Collect 40 coins","Run 250 m","Collect 80 coins","Run 500 m","Missions cleared"};
        final String[] zones={"Copper City","Mesa Junction","Ice Harbor"};
        final int[] jackets={0x359c96,0xe85745,0xe59427,0x8567cf};
        final String[] outfits={"Jade","Red","Honey","Lilac"};
        double distance(Prop p){
            double base=p.position-dist;
            return p.kind==TRAIN&&p.position>48&&p.color==0?base-clamp((34-base)*.20,0,6):base;
        }
        void finish(String title,boolean win){
            if(done)return;
            stat("railBank",stat("railBank")+collected+mission*10);
            super.finish(title,win);
        }
        void reset(){
            super.reset();accent=GOLD;skin=clamp(stat("railSkin"),0,3);
            mission=biome=target=collected=wave=bonus=charge=chain=peak=points=route=0;
            multiplier=1;toast=reason="";
            lane=jump=velocity=dist=retry=grace=pop=landed=buffer=camera=bob=0;
            magnet=duck=deck=lift=flight=board=notice=chainTime=shake=0;
            speed=9;used=swiping=false;nextWave=17;props.clear();
            for(int n=0;n<5;n++)props.add(new Prop(TOKEN,0,4+2.55*n,0));
            stock();
        }
        void add(int type,int track,double offset,int style){
            props.add(new Prop(type,track,nextWave+offset,style));
        }
        // Routes move at most one lane each beat. A red express can only enter
        // on a side track, and never on the previous beat's exit lane.
        void stock(){
            while(nextWave<dist+66){
                int previous=route;
                if(wave>4){
                    if(route!=0)route=0;
                    else route=rnd.nextBoolean()?1:-1;
                }
                int a=route==1?0:1,b=route==-1?0:-1,c=1+wave%2;
                if(rnd.nextBoolean()){int swap=a;a=b;b=swap;}
                int pattern=wave<6?new int[]{0,1,2,3,4,0}[wave]:
                        wave%7==6?3:wave%7==0?4:new int[]{0,1,2,5}[rnd.nextInt(4)];
                if(pattern==4){route=previous;b=route==0?-1:0;a=-route-b;}
                if(pattern==3){
                    add(RAMP,route,0,c);
                    add(TRAIN,a,1,1);add(TRAIN,b,1,2);
                    for(int i=0;i<6;i++)add(ROOF,route,1+i*2.16,i<2?i+1:0);
                }else if(pattern==4){
                    // A second rooftop across a jumpable gap. The ground route is open.
                    add(TRAIN,route,0,c);add(GATE,a,2,0);
                    for(int i=0;i<4;i++)add(ROOF,route,.6+i*2.15,0);
                    for(int i=0;i<4;i++)add(TOKEN,b,1+i*2.5,0);
                    route=b;
                }else{
                    if(pattern==0||pattern==5||wave==2){
                        add(TRAIN,a,0,a==previous||wave<4?1:0);
                        add(TRAIN,b,0,2);
                    }else{
                        add(TRAIN,a,0,a==previous||wave<4?c:0);
                        add(wave%2==0?GATE:BEAM,b,0,0);
                    }
                    int hurdle=pattern==2||pattern==5&&wave%3==0?BEAM:GATE;
                    if(pattern!=0)add(hurdle,route,0,0);
                    if(wave==1||wave%11==9)add(MAGNET,route,wave==1?4:-5.8,0);
                    else if(wave>5&&wave%11==8)add(ROCKET,route,4,0);
                    for(int i=0;i<6;i++)if(i!=3||wave!=1&&wave%11!=8)add(TOKEN,route,-3+i*2.52,
                            pattern!=0&&hurdle==GATE&&i<3?i+1:0);
                }
                nextWave+=wave==0?17:wave==1?16:wave==2?16:pattern==3?16.8:Math.max(15.7,18-wave*.06);
                wave++;
            }
        }
        void cue(String s){toast=s;notice=1.12;}
        void move(int k){
            if(retry>0)return;
            if(!playing){playing=true;ping(1);return;}
            if(k==0){if(flight<=0){buffer=.14;duck=0;}}
            else if(k==2){
                if(flight>0)return;
                if(duck>.40&&charge>=CHARGE){boost();return;}
                buffer=0;duck=.69;if(jump>deck)velocity=-16;ping(1);
            }else{
                int prev=target;target=clamp(target+k,-1,1);
                if(prev!=target)ping(1);
            }
        }
        void boost(){
            if(charge<CHARGE||board>0||flight>0||!playing||retry>0)return;
            charge=0;board=9;cue("Flux board  •  2× points");ping(2);
        }
        void recover(boolean spend){
            swiping=false;
            if(spend&&collected>=5){
                retry=0;grace=2.2;used=true;collected-=5;ping(2);
            }else{retry=0;finish("Run complete",false);}
        }
        void key(int k){
            if(retry>0){if(k==32||k==257)recover(true);else if(k==83||k==264)recover(false);return;}
            switch(k){
                case 263,65 ->move(-1);case 262,68 ->move(1);
                case 32,265,87,257 ->move(0);case 83,264 ->move(2);case 66 ->boost();
            }
        }
        void click(int x,int y,int b){
            swiping=false;
            if(retry>0){
                if(inside(x,y,75,297,210,46))recover(true);
                else if(inside(x,y,75,358,210,39))recover(false);
                return;
            }
            if(!playing&&inside(x,y,20,473,320,53)){
                int pick=(x-20)/80,cost=pick*15;
                if(pick>0&&stat("outfit"+pick)==0){
                    if(stat("railBank")<cost){ping(3);return;}
                    stat("railBank",stat("railBank")-cost);stat("outfit"+pick,1);
                }
                skin=pick;stat("railSkin",skin);ping(2);return;
            }
            if(!playing){move(0);return;}
            if(b==1){move(2);return;}
            if(y>=555){
                if(x<72)move(-1);else if(x<144)move(0);else if(x<216)boost();
                else if(x<288)move(2);else move(1);
                return;
            }
            touchX=x;touchY=y;swiping=true;
        }
        void drag(int x,int y){
            if(!swiping)return;
            int dx=x-touchX,dy=y-touchY;
            if(Math.max(Math.abs(dx),Math.abs(dy))<19)return;
            swiping=false;
            move(Math.abs(dx)>Math.abs(dy)?(dx<0?-1:1):(dy<0?0:2));
        }
        void release(int x,int y){
            drag(x,y);
            if(swiping)move(touchX<120?-1:touchX>=240?1:0);
            swiping=false;
        }
        void reward(int value){
            points=value*multiplier*(board>0?2:1);
            bonus+=points;pop=.30;ping(2);
        }
        void take(){
            collected++;chain++;chainTime=1.3;peak=Math.max(peak,chain);
            if(charge<CHARGE&&++charge==CHARGE)cue("Board ready  •  B");
            reward(chain%10==0?30:5);
        }
        void hit(int type){
            if(grace>0||flight>0)return;
            shake=.22;chain=0;swiping=false;
            if(board>0){board=0;grace=1.35;cue("Board saved you!");ping(3);return;}
            reason=type==GATE?"Jump over red stripes":type==BEAM?"Roll under blue signs":"Dodge trains or take a ramp";
            if(!used&&collected>=5){retry=4;ping(3);}else finish("Run complete",false);
        }
        double height(Prop p,double z){
            if(p.kind==AIR)return 5.6;
            if(p.kind==ROOF)return p.color==1?1.48:p.color==2?2.84:DECK+.85;
            return switch(p.color){case 1->1.36;case 2->2.14;case 3->1.78;default->.91;};
        }
        void step(double dt){
            if(!playing)return;
            if(retry>0){retry-=dt;if(retry<=0)recover(false);return;}
            pop=Math.max(0,pop-dt);landed=Math.max(0,landed-dt);grace=Math.max(0,grace-dt);
            duck=Math.max(0,duck-dt);magnet=Math.max(0,magnet-dt);board=Math.max(0,board-dt);
            notice=Math.max(0,notice-dt);shake=Math.max(0,shake-dt);
            if((chainTime-=dt)<=0)chain=0;
            lane+=clamp((target-lane)*25,-9,9)*dt;
            camera+=(lane*.61-camera)*Math.min(1,dt*10);
            speed=Math.min(19,9+dist*.016);dist+=dt*speed;
            multiplier=Math.min(5,1+(int)(dist/100));biome=((int)dist/160)%3;
            stock();
            double floor=0;
            for(Prop p:props){
                if(Math.abs(lane-p.lane)>.54)continue;
                double z=distance(p);
                if(p.kind==RAMP&&z<=0&&z>=-SLOPE-TRUCK){
                    double surface=DECK*Math.min(1,-z/SLOPE);
                    if(jump>=surface-.33)floor=Math.max(floor,surface);
                }
                if(p.kind==TRAIN&&z<=.32&&z>=-TRUCK&&jump>=DECK-.22)floor=DECK;
            }
            boolean grounded=jump<=deck+.001&&velocity==0;
            deck=floor;
            if(flight>0){
                flight=Math.max(0,flight-dt);jump=Math.min(4.75,jump+dt*15);velocity=0;
                if(flight==0)grace=Math.max(grace,1.5);
            }else{
                if(buffer>0&&grounded){velocity=8.7;buffer=0;ping(1);}
                buffer=Math.max(0,buffer-dt);
                velocity-=22*dt;jump+=dt*velocity;
                if(jump<=deck){
                    if(velocity< -3)landed=.14;
                    jump=deck;velocity=0;
                }
            }
            lift+=(Math.min(jump,Math.max(deck,flight>0?4.75:jump-1.5))-lift)*Math.min(1,dt*8);
            bob=.025*Math.sin(dist*3.4)+jump*.18+lift*.65;
            if(mission==0&&collected>=10||mission==1&&dist>=100||mission==2&&collected>=40||
                    mission==3&&dist>=250||mission==4&&collected>=80||mission==5&&dist>=500){
                mission++;if(mission%3==0)grace=Math.max(grace,5);ping(2);
            }
            boolean launch=false;
            for(var it=props.iterator();it.hasNext();){
                Prop p=it.next();double z=distance(p);
                if(z<(p.kind==TRAIN?-TRUCK-2:p.kind==RAMP?-SLOPE-TRUCK-2:-2)){it.remove();continue;}
                boolean same=Math.abs(lane-p.lane)<.51;
                if(p.kind==TOKEN||p.kind==ROOF||p.kind==AIR){
                    if(z>-.45&&((same&&z<.46&&Math.abs(height(p,z)-jump-.9)<1.65)
                            ||magnet>0&&z<3.3&&p.kind!=AIR&&flight==0)){
                        it.remove();take();
                    }
                    continue;
                }
                if(!same||z>.36||flight>0)continue;
                if(p.kind==MAGNET||p.kind==ROCKET){
                    if(z<-.44||jump>2.3)continue;
                    it.remove();ping(2);
                    if(p.kind==MAGNET){magnet=6;cue("Coin magnet");}
                    else{launch=true;flight=5;duck=buffer=0;cue("Sky rush!");}
                    continue;
                }
                if(p.kind==GATE||p.kind==BEAM){
                    if(z<-.35)continue;
                    if(p.kind==GATE?jump<.79:duck<=0||jump>.25){
                        hit(p.kind);if(done||retry>0)return;
                    }else if(z<=0){
                        it.remove();reward(15);
                    }
                }else if(p.kind==TRAIN&&z>=-TRUCK&&jump<DECK-.22||
                        p.kind==RAMP&&z>=-SLOPE-TRUCK&&jump<Math.min(DECK,-z*DECK/SLOPE)-.33){
                    hit(TRAIN);if(done||retry>0)return;
                }
            }
            if(launch){
                double path=speed*4.65;
                for(int n=0;6+n*1.84<path;n++){
                    int track=n<4?target:new int[]{1,0,-1,0}[(n/4)%4];
                    props.add(new Prop(AIR,track,dist+6+n*1.84,0));
                }
            }
            score=(int)dist+bonus;
        }
        // Pinhole projection, with a small amount of camera follow and vertical spring.
        double scale(double z){return 346/Math.max(3,8.1+z);}
        int sx(double x,double z){return round(180+(x-camera*WIDTH)*scale(z));}
        int sy(double y,double z){return round(180+(7.9+bob-y)*scale(z));}
        void surface(Graphics2D g,double x,double y,double z,double width,double depth,int c){
            int near=sy(y,z),far=sy(y,z+depth);
            poly(g,c,sx(x,z),near,sx(x+width,z),near,sx(x+width,z+depth),far,sx(x,z+depth),far);
        }
        void panel(Graphics2D g,double x,double y,double z,double w,double h,int c){
            int a=sx(x,z),b=sy(y+h,z);
            rect(g,a,b,Math.max(1,sx(x+w,z)-a),Math.max(1,sy(y,z)-b),c);
        }
        void box(Graphics2D g,double x,double y,double z,double w,double h,double d,int face,int side,int top){
            double edge=x<camera*WIDTH?x+w:x,far=z+d;
            if(x>camera*WIDTH||x+w<camera*WIDTH)
                poly(g,side,sx(edge,z),sy(y,z),sx(edge,far),sy(y,far),
                        sx(edge,far),sy(y+h,far),sx(edge,z),sy(y+h,z));
            surface(g,x,y+h,z,w,d,top);panel(g,x,y,z,w,h,face);
        }
        int mix(int rgb,int to,double t){
            int r=round((rgb>>16)*(1-t)+(to>>16)*t);
            int green=round((rgb>>8&255)*(1-t)+(to>>8&255)*t);
            int b=round((rgb&255)*(1-t)+(to&255)*t);
            return r<<16|green<<8|b;
        }
        void landscape(Graphics2D g){
            int sky=biome==0?0x389fe9:biome==1?0x9c5586:0x263e82;
            int sand=biome==0?0xffefbf:biome==1?0xffb066:0x64d0eb;
            gradient(g,0,45,360,175,sky,sand);
            rect(g,266,128,35,35,0xffdc81);rect(g,270,132,27,27,0xfff4bc);
            for(int i=0;i<4;i++)cloud(g,round((i*139+640-age*3%640)%640)-115,124+i%3*19,3);
            for(int k=0;k<2;k++)for(int i=-2;i<20;i++){
                int x=i*22-round(camera*(k+1)*8);
                int y=154+20*k+round(13*Math.sin(i*.76+k*2))+Math.floorMod(7*i,15);
                int wall=mix(sky,sand,k==0?.53:.30);
                rect(g,x,y,23,239-y,wall);
                rect(g,x+3,y-5,13,6,wall);
                for(int v=0;v<4;v++)rect(g,x+4,y+5+v*8,12,3,sand);
            }
            gradient(g,0,211,360,440,biome==1?0xec9958:0x6697ac,0x263755);
            for(int s=-1;s<=1;s+=2){
                surface(g,s<0?-12:3.88,0,-3,8.12,92,biome==2?0xcce6fa:0x9e9aaa);
                surface(g,s<0?-4.17:3.88,.14,-3,.29,92,0xffd162);
            }
            surface(g,-3.89,0,-3,7.78,92,0x787277);
            for(int l=-1;l<=1;l++)surface(g,l*WIDTH-1.12,.01,-3,2.24,92,0x4e4955);
            for(int j=42;j>=-3;j--){
                int n=(int)dist+j;double z=n-dist;
                if(z< -2.5)continue;
                for(int l=-1;l<=1;l++){
                    double a=l*WIDTH;
                    surface(g,a-1,.025,z,2,.48,0x3a3035);
                    surface(g,a-1,.048,z+.06,2,.31,(n&1)==0?0x9d7459:0x8d6454);
                    if(j<12)surface(g,a-.32+(n%4)*.13,.05,z+.12,.3,.14,0x614841);
                }
            }
            for(int l=-1;l<=1;l++)for(int side=-1;side<=1;side+=2){
                double a=l*WIDTH+side*.68;
                surface(g,a-.1,.065,-3,.2,92,0x252437);
                surface(g,a-.066,.12,-3,.132,92,0xb1b3b9);
                surface(g,a-.064,.13,-3,.045,92,0xf7e7c6);
            }
            // Distant blocks, lit shopfronts and platforms pass at different depths.
            for(int side=-1;side<=1;side+=2)for(int n=9;n>=0;n--){
                int j=(int)(dist/7)+n;
                double z=j*7-dist+(side==1?3:0);
                if(z< -4)continue;
                int index=Math.floorMod(j+side+biome,4);
                int base=switch(index){case 0->0xb95c41;case 1->0x388898;case 2->0xe59649;default->0x735394;};
                if(biome==2)base=mix(base,0x284585,.49);
                int dark=mix(base,0x171731,.49),trim=biome==2?0xa4f6ff:0xffedc0;
                double x=side<0?-9.35:5.35,h=4.6+index*1.25,edge=side*5.35;
                if(j%5!=1){
                    box(g,x,0,z,4,h,5.8,base,dark,trim);
                    box(g,x-.06,h-.1,z-.12,4.12,.21,6,trim,trim,trim);
                    for(int k=0;k<index+1;k++){
                        double y=2.84+k*1.25;
                        for(int v=0;v<3;v++){
                            double a=z+.55+v*1.79;
                            int pane=(j+k+v)%3==0?0xffce68:0x244368;
                            panel(g,x+.34+v*1.17,y,z,.82,.84,pane);
                            panel(g,x+.34+v*1.17,y+.64,z,.82,.2,trim);
                            poly(g,pane,sx(edge,a),sy(y,a),sx(edge,a+1.25),sy(y,a+1.25),
                                sx(edge,a+1.25),sy(y+.83,a+1.25),sx(edge,a),sy(y+.83,a));
                        }
                    }
                    box(g,x,0,z-.1,4,2.23,5.9,dark,0x1c3546,base);
                    for(int k=0;k<6;k++)
                        box(g,side<0?edge-.06:edge-.82,2.22,z+k*.94,.88,.29,.94,k%2==0?trim:base,k%2==0?trim:base,k%2==0?trim:base);
                }else{
                    box(g,edge-.2,0,z,.4,3,.4,0x774431,0x50332a,0xc4813b);
                    box(g,edge-1.05,2.1,z-1,2.1,1.8,2.1,0x4ba267,0x227267,biome==2?WHITE:0x91cc55);
                    box(g,edge-.73,3.65,z-.7,1.46,1.1,1.55,0x69b34a,0x359160,biome==2?WHITE:0xaedf65);
                }
                double p=side*4.27;
                box(g,p-.09,0,z,.18,3.8,.2,0x314153,0x142638,0x96bad0);
                box(g,p-.23,3.43,z-.1,.46,.59,.48,0xffac39,0xa97136,0x464253);
                panel(g,p-.15,3.5,z-.11,.3,.41,0xfff7be);
                if(j%3==0){
                    panel(g,p-.27,1,z,.54,1.27,0x173347);
                    panel(g,p-.17,1.17,z,.34,.38,0x25ffd1);
                    panel(g,p-.17,1.75,z,.34,.38,0xaf545a);
                }
            }
        }
        void train(Graphics2D g,Prop p,double z){
            double x=p.lane*WIDTH;
            int base=reds[p.color],shade=shades[p.color];
            box(g,x-1.04,.24,z,2.08,2.74,TRUCK,base,shade,0x96a5ae);
            for(int i=0;i<6;i++){
                double a=z+.32+i*1.24,edge=x+(x>camera*WIDTH?-1.04:1.04);
                poly(g,0x5c9aba,sx(edge,a),sy(2.45,a),sx(edge,a+.9),sy(2.45,a+.9),
                    sx(edge,a+.9),sy(1.78,a+.9),sx(edge,a),sy(1.78,a));
                surface(g,x-.88,3,a,1.76,.2,0x5e6471);
            }
            surface(g,x-.57,3,z+.72,1.14,1.78,0x596679);
            for(int i=0;i<4;i++)surface(g,x-.5,3,z+.8+.41*i,1,.22,0x8993a1);
            panel(g,x-.91,1.51,z,1.82,1.16,0x14283d);
            panel(g,x-.82,1.71,z,1.64,.79,0x4695bd);
            panel(g,x-.82,2.25,z,1.64,.25,0x9ad9df);
            panel(g,x-.07,1.51,z,.14,1.16,0x14283d);
            panel(g,x-.39,2.72,z,.78,.18,0x263844);
            panel(g,x-.29,2.76,z,.58,.09,GOLD);
            for(int i=0;i<3;i++)panel(g,x-.3,.85+i*.13,z,.6,.075,shade);
            panel(g,x-.96,.2,z,1.92,.48,0x232936);
            panel(g,x-.32,-.03,z,.64,.38,0x101927);
            for(int s:new int[]{-1,1}){
                panel(g,x+s*.65-.2,.85,z,.4,.4,0xffaa45);
                panel(g,x+s*.65-.14,.91,z,.28,.28,0xffface);
                for(int n=0;n<3;n++)panel(g,x+s*(.14+.3*n)-.11,.37,z,.22,.21,GOLD);
            }
        }
        void ramp(Graphics2D g,Prop p,double z){
            double x=p.lane*WIDTH;
            train(g,p,z+SLOPE);
            for(int side=-1;side<=1;side+=2){
                double a=x+side*1.01;
                poly(g,0x563944,sx(a,z),sy(0,z),sx(a,z+SLOPE),sy(0,z+SLOPE),
                    sx(a,z+SLOPE),sy(DECK,z+SLOPE));
            }
            for(int i=11;i>=0;i--){
                double u=z+i*.4,v=u+.4;
                int y1=sy(i*.25,u),y2=sy((i+1)*.25,v);
                poly(g,i%2==0?0x187765:0x20977c,sx(x-1,u),y1,sx(x+1,u),y1,sx(x+1,v),y2,sx(x-1,v),y2);
                for(int s=-1;s<=1;s+=2){
                    poly(g,MINT,sx(x+s,u),y1,sx(x+s*.85,u),y1,sx(x+s*.85,v),y2,sx(x+s,v),y2);
                    if(i%3==1)poly(g,0xffef93,sx(x+s*.68,u),y1,sx(x+s*.68,v),y2,
                            sx(x,v+.42),sy((i+2)*.25,v+.42),sx(x,v),y2);
                }
            }
        }
        void prop(Graphics2D g,Prop p){
            double z=distance(p),x=WIDTH*p.lane;
            if(z>48)return;
            if(p.kind==RAMP){ramp(g,p,z);return;}
            if(p.kind==TRAIN){train(g,p,z);return;}
            if(z< -1.85||z<-.38&&(p.kind==GATE||p.kind==BEAM))return;
            if(p.kind==MAGNET||p.kind==ROCKET){
                int a=sx(x,z),b=sy(1.19+.11*Math.sin(age*5),z),s=Math.max(5,round(scale(z)*.52));
                dot(g,a,b,s+2,INK);dot(g,a,b,s,p.kind==MAGNET?0x813ada:0x018888);
                if(p.kind==MAGNET){
                    line(g,a-s/3,b-s/3,a-s/3,b+s/3,s/3+1,WHITE);
                    line(g,a+s/3,b-s/3,a+s/3,b+s/3,s/3+1,WHITE);
                    line(g,a-s/3,b+s/3,a+s/3,b+s/3,s/3+1,WHITE);
                    rect(g,a-s/2,b-s/2,s/3,s/3,GOLD);rect(g,a+s/6,b-s/2,s/3,s/3,GOLD);
                }else{
                    poly(g,WHITE,a,b-s*3/4,a+s/2,b+s/3,a,b,a-s/2,b+s/3);
                    rect(g,a-s/6,b+s/5,s/3,s/2,GOLD);
                }
                star(g,a+s,b-s,Math.max(2,s/4),WHITE);return;
            }
            if(p.kind==BEAM||p.kind==GATE){
                boolean low=p.kind==GATE;
                double top=low?.96:2.63,bottom=low?.32:1.14;
                for(int s=-1;s<=1;s+=2){
                    box(g,x+s*.91-.09,0,z,.18,top,.25,0x384050,INK,0x8598a7);
                    box(g,x+s*.91-.15,0,z-.06,.3,.18,.38,INK,SLATE,0xffbe45);
                }
                box(g,x-1.06,bottom,z-.06,2.12,top-bottom,.27,low?0xe02d35:0x176de9,0x202e50,WHITE);
                if(low){
                    for(int i=0;i<4;i++)panel(g,x-.96+i*.5,.32,z-.06,.23,.64,0xfff1e6);
                }else{
                    for(int n=-1;n<=1;n++){
                        double a=x+n*.64;
                        for(int s=-1;s<=1;s+=2)
                            poly(g,WHITE,sx(a+s*.26,z),sy(2.31,z),sx(a,z),sy(1.88,z),sx(a,z),sy(1.49,z),sx(a+s*.26,z),sy(1.92,z));
                    }
                    panel(g,x-1.06,1.14,z,2.12,.11,CYAN);
                }
                return;
            }
            double y=height(p,z)+.075*Math.sin(age*6+p.position);
            if(magnet>0&&z>0&&z<6&&p.kind!=AIR&&flight<=0){
                double pull=clamp((6-z)/2.8,0,1);
                x+=(lane*WIDTH-x)*pull;y+=(jump+1-y)*pull;
            }
            double r=scale(z)*.33;
            int a=sx(x,z),b=sy(y,z);
            int h=round(r),w=Math.max(2,round(r*(.38+.62*Math.abs(Math.cos(age*4+p.position*.3)))));
            rect(g,a-w,b-h/2,2*w,round(r*1.4),0xb64f22);
            rect(g,a-w,b-h*2/3,2*w,4*h/3,GOLD);
            rect(g,a-w/2,b-h,w,2*h,0xffdf49);
            rect(g,a-w/3,b-h*2/3,Math.max(1,w/2),h,0xffffba);
        }
        void runner(Graphics2D g){
            boolean airborne=jump>deck+.02;
            double x=lane*WIDTH,run=airborne?.84:Math.sin(dist*1.64),swing=playing&&board==0?run:0;
            double y=.09+jump+(board>0?.24+.04*Math.sin(age*12):playing?.073*Math.abs(run):.05*Math.sin(age*3))-landed*.62;
            int ground=sy(deck+.09,0),l=sx(x,0),width=round(33-(jump-deck)*3);
            g.setColor(new Color(15,13,24,143));g.fillOval(l-width,ground-9,2*width,16);
            if(landed>0||playing&&!airborne){
                for(int k=0;k<8;k++){
                    double t=(dist*.52+k/8.0)%1;
                    int q=round(t*8)+1;
                    rect(g,l+(k%2==0?-1:1)*round(12+33*t),ground+round(24*t)-q,q,q,board>0?MINT:0xcca687);
                }
            }
            if(flight>0||board>0){
                for(int s=-1;s<=1;s+=2)for(int i=0;i<9;i++){
                    double t=(i/9.0+age*2)%1;
                    int a=l+s*(flight>0?15:20),b=sy(y,0)+round(t*(flight>0?83:47));
                    int r=round(7-5*t);
                    rect(g,a-r,b,2*r,r*2,flight>0?(i%2==0?GOLD:0xff7030):(i%2==0?MINT:WHITE));
                }
                if(board>0&&flight<=0){
                    box(g,x-.64,y-.18,-.47,1.28,.16,1.16,0x167b93,INK,0x213359);
                    box(g,x-.68,y-.08,-.52,1.36,.09,.2,0x60ffdf,0x1cb59d,MINT);
                    panel(g,x-.21,y-.15,-.54,.42,.09,WHITE);
                }
            }
            if(grace>0&&((int)(age*9)&1)==0){
                color(g,0x83fff2);g.setStroke(new BasicStroke(3));g.drawOval(l-51,sy(y+2.2,0),102,122);
            }
            if(duck>0&&!airborne){
                int cy=sy(y,0)-19;
                double pose=Math.min(1,Math.min(duck,.69-duck)*11);
                g.translate(l,cy);g.scale(1,.95-.47*pose);g.rotate(Math.PI*2*(1-duck/.69));
                g.translate(-l,-cy-24*pose);
            }else if(Math.abs(lane-target)>.02)g.rotate((target-lane)*.19,l,sy(y,0));
            for(int s:new int[]{-1,1}){
                double a=x+s*.197-.166,b=y+.22*Math.max(0,s*swing),z=s*.26*swing-.12;
                box(g,a,b,z,.33,.72,.34,0x203853,0x122540,0x6288a4);
                box(g,a-.02,b,z-.025,.37,.24,.45,0x9b3030,0x712929,0xff6750);
                panel(g,a-.02,b,z-.04,.37,.075,0xffdbac);
            }
            double torso=x+(target-lane)*.23;
            box(g,torso-.394,y+.59,-.23,.788,.7,.51,jackets[skin],0x102f46,0x4facca);
            for(int s:new int[]{-1,1}){
                double a=torso+s*(.548+(airborne?.15:0))-.155,b=y+.64+Math.abs(swing)*.07+(airborne?.14:0),z=-s*.29*swing-.17;
                box(g,a,b,z,.31,.64,.34,jackets[skin],0x1b716c,0x82e3ba);
                panel(g,a,b+.18,z,.31,.08,0xffbd51);
                box(g,a-.01,b-.07,z-.01,.33,.21,.37,0x643b34,0x462638,0xbf7454);
            }
            // Travel pack, brass clasp, fluttering red neckerchief and a striped mining cap.
            box(g,torso-.3,y+.64,-.39,.6,.55,.18,0x80402d,0x632b28,0xcd7f3d);
            panel(g,torso-.26,y+.79,-.4,.52,.31,0xc57638);
            panel(g,torso-.06,y+.8,-.4,.12,.13,GOLD);
            panel(g,torso-.4,y+1.18,-.34,.8,.18,0xcc3e39);
            for(int i=0;i<5;i++)panel(g,torso-.39-.06*i+.05*Math.cos(dist*2+i),y+1.09-i*.078,-.4-i*.02,.2,.1,i%2==0?0xf75336:0xbe342c);
            box(g,torso-.435,y+1.34,-.41,.87,.77,.84,0x2b253b,0x191c33,0x504555);
            for(int i=0;i<5;i++)panel(g,torso-.434+i*.17,y+1.36+(i%3)*.04,-.42,.144,.15,0x493443);
            box(g,torso-.48,y+1.73,-.46,.96,.38,.94,0xe77423,0xc65328,0xffc73a);
            box(g,torso-.17,y+2.09,-.41,.34,.08,.84,0xffb02a,0xea8126,0xffdf74);
            panel(g,torso-.48,y+1.77,-.48,.96,.14,0x5b342d);
            panel(g,torso-.1,y+1.74,-.49,.2,.2,0xffc94e);
        }
        void logo(Graphics2D g,String s,int y,int size,int face,int shade){
            for(int i=7;i>=0;i--)text(g,s,180,y+i,size,i>3?0x0e1c33:i>0?shade:face);
        }
        void title(Graphics2D g){
            int dy=round(3*Math.sin(age*3));
            Graphics2D t=(Graphics2D)g.create();t.rotate(-.075,180,149);
            logo(t,"RAIL",139+dy,62,0xffdd4c,0xc55026);
            logo(t,"RUNNERS",190+dy,49,0x90f399,0x188455);t.dispose();
            star(g,79,101+dy,6,0xfff8d0);star(g,274,129+dy,4,0xfff8d0);
            card(g,110,214,140,29,INK,12);text(g,"BEST    "+best,180,234,14,WHITE);
            card(g,20,445,320,80,INK,18);
            text(g,"Outfits   •   "+stat("railBank")+" coins",180,466,14,GOLD);
            for(int i=0;i<4;i++)button(g,24+79*i,475,75,41,i==0||stat("outfit"+i)!=0?outfits[i]:15*i+" c",i==skin?GOLD:jackets[i]);
            card(g,36,534,288,75,INK,21);text(g,"Tap to play",180,565,23,GOLD);
            text(g,"Swipe to dodge, jump and roll",180,590,14,WHITE);
        }
        void draw(Graphics2D g){
            Graphics2D world=(Graphics2D)g.create();
            world.clipRect(0,45,360,595);
            world.setRenderingHint(RenderingHints.KEY_ANTIALIASING,RenderingHints.VALUE_ANTIALIAS_OFF);
            if(shake>0&&retry==0)world.translate(round(14*shake*Math.sin(age*80)),0);
            landscape(world);
            if(biome==2)for(int i=0;i<70;i++)rect(world,i*73%359,45+(int)((i*517+age*115)%540),2,2,WHITE);
            // Draw the trains first so collectible trails stay visible above roofs.
            for(int layer=0;layer<2;layer++)for(int i=props.size()-1;i>=0;i--){
                Prop p=props.get(i);
                if((layer==0)!=(p.kind==TRAIN||p.kind==RAMP))continue;
                if(!playing&&!done&&p.kind==TRAIN&&p.position==17)train(world,p,p.lane<0?5:8);
                else prop(world,p);
            }
            if((board>0||flight>0||speed>15)&&playing){
                world.setColor(new Color(232,252,255,140));
                for(int i=0;i<18;i++){
                    double t=(i*.317+dist*.056)%1;
                    int s=i%2==0?1:-1,a=180+s*round(110+86*t),b=218+round(t*306);
                    world.drawLine(a,b,a+s*7,b+round(16+t*34));
                }
            }
            if(!playing&&!done)world.translate(0,-88);
            runner(world);world.dispose();
            if(!playing&&!done){title(g);return;}
            card(g,10,54,340,43,INK,14);
            text(g,""+score,61,82,20,WHITE);
            text(g,(int)dist+" m",151,81,15,DIM);
            coin(g,225,75,pop>.2?12:9);tag(g,""+collected,242,81,16,GOLD);
            text(g,"×"+multiplier*(board>0?2:1),320,82,18,MINT);
            card(g,19,93,322,4,0x294262,3);card(g,19,93,round((dist%100)*3.22),4,MINT,3);
            String guide=dist<10?"Swipe or use the arrows":dist>26&&dist<34?"Jump the red barrier":dist>=42&&dist<50?"Roll under blue  •  ↓":dist>=55&&dist<66?"Ride the green ramp":dist>75&&dist<82.8?"Jump to the next roof":null;
            String status=flight>0?"Sky rush  "+(int)Math.ceil(flight)+"s":grace>0?"Shield  "+(int)Math.ceil(grace)+"s":
                    magnet>0?"Magnet  "+(int)Math.ceil(magnet)+"s":board>0?"Flux board  "+(int)Math.ceil(board)+"s":missions[mission];
            String msg=guide!=null?guide:notice>0?toast:zones[biome]+"   /   "+status;
            card(g,41,105,278,29,INK,12);boundedText(g,msg,180,125,14,262,guide!=null?GOLD:WHITE);
            if(!done&&retry<=0){
                Prop next=null;
                for(Prop p:props)if((p.kind==GATE||p.kind==BEAM||p.kind==TRAIN)&&p.lane==target&&distance(p)>.35&&distance(p)<speed*.57
                        &&(next==null||distance(p)<distance(next)))next=p;
                if(next!=null&&jump<.45&&flight==0&&grace==0&&(next.kind!=BEAM||duck<=0)){
                    int cx=sx(next.lane*WIDTH,distance(next)),cy=sy(next.kind==GATE?1.95:3.55,distance(next));
                    card(g,cx-32,cy-13,64,23,INK,11);
                    text(g,next.kind==GATE?"JUMP":next.kind==BEAM?"ROLL":"DODGE",cx,cy+3,12,next.kind==BEAM?CYAN:GOLD);
                }
            }
            if(chain>=5){
                card(g,12,143,91,25,INK,10);text(g,chain+" chain",57,160,13,GOLD);
                rect(g,21,166,round(72*chainTime/1.3),2,GOLD);
            }
            if(pop>0){
                int l=sx(lane*WIDTH,0),y=sy(jump+2.35,0),q=round(37-75*pop);
                text(g,"+"+points,l,y-q,17,INK);text(g,"+"+points,l,y-q-2,17,GOLD);
                for(int i=-1;i<=1;i+=2)star(g,l+i*(q+12),y-q+8,round(pop*12),0xfff390);
            }
            if(!done&&retry==0){
                for(int i=0;i<5;i++){
                    int a=6+i*72;
                    boolean hot=switch(i){case 0->target<0;case 1->jump>deck;case 2->charge>=CHARGE||board>0;case 3->duck>0;default->target>0;};
                    int ink=hot?INK:WHITE;
                    card(g,a,559,60,50,hot?(i==2?MINT:GOLD):INK,15);
                    if(i!=2){
                        int dx=i==0?-1:i==4?1:0,dy=i==1?-1:i==3?1:0;
                        for(int s=-1;s<=1;s+=2)line(g,a+30+dx*5,574+dy*5,a+30-dx*3+s*dy*7,574-dy*3+s*dx*7,3,ink);
                    }else{
                        card(g,a+8,569,44,8,0x37546b,6);
                        card(g,a+8,569,round(44*(board>0?board/9:charge/(double)CHARGE)),8,hot?INK:MINT,6);
                    }
                    text(g,switch(i){case 0->"Left";case 1->"Jump";case 2->board>0?(int)Math.ceil(board)+"s":"Board";case 3->"Roll";default->"Right";},a+30,599,13,ink);
                }
            }else if(retry>0){
                fog(g,w,h);card(g,48,191,264,253,0x16324d,26);
                text(g,"Back on track?",180,236,23,WHITE);
                text(g,reason,180,267,14,DIM);
                button(g,75,297,210,46,"Use 5 coins",GOLD);coin(g,107,320,10);
                button(g,75,358,210,39,"End run",SLATE);
                card(g,75,416,210,6,INK,4);card(g,75,416,round(210*retry/4),6,MINT,4);
            }else{
                fog(g,w,h);card(g,42,155,276,268,0x14304b,24);
                text(g,reason,180,197,16,WHITE);
                text(g,""+score,180,244,37,GOLD);
                text(g,"BEST   "+best,180,269,13,MINT);
                text(g,(int)dist+" m     /     "+collected+" coins",180,309,15,WHITE);
                text(g,"Best chain  "+peak+"    •    Bonus  +"+mission*10,180,330,13,MINT);button(g,77,339,206,43,"Play again",accent);
            }
        }
    }
    // Same course, separate collision lanes. Progress reports never change the local character.
    abstract class Race extends Arcade{
        Random course=new Random();
        boolean armed,otherArmed,out,otherOut,started;
        int theirScore,ghost;
        double nextReport,countIn;
        void reset(){
            super.reset();armed=otherArmed=out=otherOut=started=false;theirScore=0;ghost=-1;
            nextReport=countIn=0;
        }
        void setupMatch(){course.setSeed(match.hashCode());}
        boolean raceReady(){
            if(!remote()||started)return !out;
            if(!waiting&&!armed){
                armed=true;publish.accept("LINE:"+match);beginRace();
            }
            return false;
        }
        void beginRace(){if(otherArmed&&armed&&!started&&countIn==0)countIn=2;}
        void packet(String[] t){
            if(waiting||done||otherOut)return;
            if(t.length==2&&t[0].equals("LINE")){otherArmed=true;beginRace();return;}
            if(!armed||!otherArmed||t.length!=5||!t[0].equals("RACE"))return;
            int value=Integer.parseInt(t[2]),pos=Integer.parseInt(t[3]);
            if(value<theirScore||value>(id==6?251:100000)||pos<0||pos>(id==6?255:640))return;
            theirScore=value;ghost=pos;
            if(t[4].equals("1")){otherOut=true;settle();}
        }
        abstract int position();
        void report(){publish.accept("RACE:"+match+":"+score+":"+position()+":"+(out?1:0));}
        boolean running(double dt){
            if(!remote())return playing;
            if(countIn>0&&(countIn=Math.max(0,countIn-dt))==0){
                started=playing=true;if(this instanceof Bird b)b.v=-315;ping(2);
            }
            if(!started||out)return false;
            if(age>=nextReport){nextReport=age+.14;report();}
            return true;
        }
        @Override void finish(String msg,boolean win){
            if(!remote()){super.finish(msg,win);return;}
            if(!out){out=true;playing=false;report();settle();}
        }
        void settle(){
            if(!out||!otherOut)return;
            super.finish(score==theirScore?"Dead heat":score>theirScore?"Race won!":"Race lost",score>theirScore);
        }
        void raceHUD(Graphics2D g){
            if(!remote())return;
            boundedText(g,(otherOut?"Final ":"Rival ")+theirScore,298,81,13,99,CORAL);
            if((!started||out)&&!done)boundedText(g,waiting?"Invitation sent":out?"Finished • waiting for "+peer:
                countIn>0?"Starting in "+(int)Math.ceil(countIn):armed?"Ready • waiting for "+peer:"Tap to ready up",180,376,17,325,WHITE);
        }
        @Override void over(Graphics2D g){if(remote())ending(g,score+"    –    "+theirScore);else super.over(g);}
    }
    final class Bird extends Race{
        int position(){return clamp(round(y),0,640);}
        int skin;
        final int[] feathers={WHITE,0xffbd53,0xa7dcff,0xef98be};
        double y,v,x,gap;
        int perfect;
        double flash,wing,pop;
        int nextGap;
        boolean shield,protectedPipe;
        void reset(){super.reset();accent=GOLD;perfect=nextGap=0;flash=wing=pop=0;shield=protectedPipe=false;y=302;v=0;x=321;gap=285;}
        void click(int a,int b,int k){
            if(!playing&&!armed&&inside(a,b,84,576,192,38)){skin=(skin+1)%4;ping(1);return;}
            if(!raceReady())return;
            playing=true;v=-315;wing=.24;ping(1);
        }
        void key(int k){if(k==32||k==265||k==257)click(0,0,0);}
        void step(double dt){
            if(!running(dt))return;
            v+=935*dt;y+=v*dt;double old=x;x-=dt*Math.min(213,135+4*score);
            if(x<110&&nextGap==0)nextGap=185+course.nextInt(241);
            if(x<-59){x=370;gap=nextGap;nextGap=0;protectedPipe=false;}
            wing=Math.max(0,wing-dt);pop=Math.max(0,pop-dt);flash=Math.max(0,flash-dt);
            if(y<62||y>555){finish("Back to the nest",false);return;}
            if(x<109&&x+52>76&&Math.abs(y-gap)>67&&!protectedPipe){
                if(!shield){finish("Back to the nest",false);return;}
                protectedPipe=true;shield=false;pop=.85;flash=0;perfect=0;ping(1);
            }
            if(x+26<92&&old+26>=92){
                if(!protectedPipe&&Math.abs(y-gap)<=20){perfect++;flash=.75;if(perfect>=2)shield=true;}
                else perfect=0;
            }
            if(x+52<92&&old+52>=92){score+=1+Math.min(2,perfect);ping(2);}
        }
        void draw(Graphics2D g){
            sky(g,570);rect(g,0,570,360,70,0x584338);rect(g,0,570,360,12,0x6fc569);
            for(int i=round(x)%20-20;i<360;i+=20)rect(g,i,583,11,13,0xa17d50);
            if(nextGap>0){
                card(g,321,nextGap-15,42,30,0x22574a,12);
                poly(g,MINT,327,nextGap,334,nextGap-6,334,nextGap+6);
                star(g,346,nextGap,7,GOLD);
            }
            int a=round(x),b=round(gap);
            for(int d:new int[]{-1,1}){
                int top=d<0?45:b+80,h=d<0?b-125:490-b;
                rect(g,a,top,52,h,0x166e61);rect(g,a+6,top,34,h,0x43ad6a);rect(g,a+10,top,7,h,0xa9e286);
                rect(g,a-4,b+d*89-9,60,18,0x22574a);rect(g,a-2,b+d*89-7,56,10,0x95d95a);
            }
            if(x+26>=92){dot(g,a+26,b,11,0xb9712e);star(g,a+26,b,8,GOLD);}
            if(playing){
                String caption=pop>0?"Bubble saved you!":flash>0?"Perfect × "+perfect+"    +"+(1+Math.min(2,perfect)):
                    shield?"Bubble ready":perfect>0?"One more star for a bubble":"Chain two stars for a bubble";
                text(g,caption,remote()?149:180,617,14,shield||pop>0?CYAN:flash>0?GOLD:WHITE);
                for(int i=0;i<9&&flash>0;i++){
                    double angle=i*2.4,r=28+(.75-flash)*85;
                    star(g,92+round(Math.cos(angle)*r),b+round(Math.sin(angle)*r),2+round(4*flash),GOLD);
                }
            }
            if(!playing&&!done){for(int i=0;i<4;i++)star(g,154+i*39,round(280+12*Math.cos(i+age*3)),3,GOLD);}
            if(remote()&&ghost>=0&&!otherOut){rect(g,40,ghost-10,25,20,CORAL);rect(g,57,ghost-6,4,5,INK);rect(g,62,ghost,9,5,GOLD);}
            int by=round(y);
            if(shield||pop>.55){
                int r=shield?29:29+round((.85-pop)*70);
                g.setColor(new Color(103,235,255,75));g.fillOval(92-r,by-r,r*2,r*2);
                g.setColor(new Color(CYAN));g.drawOval(92-r,by-r,r*2,r*2);dot(g,92-r/2,by-r+8,3,WHITE);
            }
            for(int i=1;i<=4&&wing>0;i++)dot(g,69-i*9,by+round(i*wing*25),5-i,WHITE);
            rect(g,73,by-14,34,28,feathers[skin]);rect(g,77,by-21,14,8,CORAL);
            rect(g,97,by-9,5,6,INK);rect(g,104,by,13,7,GOLD);
            int wy=by-4-round(Math.sin(wing*13)*11);
            card(g,64,wy,22,13,0xe98e3b,7);rect(g,65,wy,19,9,0xffcc5a);
            if(!playing&&!done&&!armed)button(g,84,576,192,38,new String[]{"Snow","Amber","Frost","Rose"}[skin]+" chicken  ›",SLATE);
            hud(g);if(!playing&&!done&&!remote())hint(g,"Mind the gap","Tap anywhere to flap.");
            raceHUD(g);over(g);
        }
    }
    final class Slime extends Race{
        int skin,arena;
        final int[] tints={MINT,GOLD,CYAN,PURPLE};
        int position(){return cells.getFirst();}
        void setupMatch(){super.setupMatch();arena=1+Math.floorMod(match.hashCode(),2);}
        boolean rock(int n){
            int x=n%16,y=n/16;
            return arena==1?(x==4||x==11)&&(y<5&&y>1||y>10&&y<14):
                arena==2?(y==4||y==11)&&(x<6&&x>1||x>9&&x<14):
                arena==3?(x==3||x==12)&&(y<6||y>9):
                arena==4&&(y==3||y==12)&&(x<7||x>8);
        }
        final Deque<Integer> cells=new ArrayDeque<>();
        int dir,next,berry,queued,startX,startY,oldNext,oldQueue;
        boolean swiping,pendingTap;
        double stepIn,slow;
        void reset(){super.reset();accent=MINT;cells.clear();for(int i=7;i>=3;i--)cells.add(i+128);dir=next=1;stepIn=.18;berry=139;queued=0;slow=0;swiping=pendingTap=false;}
        void go(int d){
            if(!raceReady())return;
            playing=true;
            if(next==dir){if(d!=-dir)next=d;}
            else if(d!=next&&d!=-next)queued=d;
        }
        void drag(int x,int y){
            if(!swiping)return;
            int dx=x-startX,dy=y-startY;
            if(Math.max(Math.abs(dx),Math.abs(dy))<14)return;
            if(pendingTap){next=oldNext;queued=oldQueue;pendingTap=false;}
            startX=x;startY=y;go(Math.abs(dx)>Math.abs(dy)?(dx>0?1:-1):(dy>0?16:-16));
        }
        void release(int x,int y){drag(x,y);swiping=pendingTap=false;}
        boolean blocked(int c,int d){
            int n=c+d;return n<0||n>=256||rock(n)||(Math.abs(d)==1&&n/16!=c/16)||(cells.contains(n)&&n!=cells.getLast());
        }
        void key(int k){switch(k){case 263,65 ->go(-1);case 262,68,32 ->go(1);case 265,87 ->go(-16);case 264,83 ->go(16);}}
        void click(int x,int y,int b){
            if(y>=568&&!playing&&!armed){if(x<180)skin=(skin+1)%4;else if(!remote())arena=(arena+1)%5;ping(1);return;}
            if(y>=470){go(new int[]{-1,-16,16,1}[clamp(x/90,0,3)]);return;}
            swiping=pendingTap=true;startX=x;startY=y;oldNext=next;oldQueue=queued;
            int c=cells.getFirst();int dx=x-30-c%16*20,dy=y-127-c/16*20;
            go(Math.abs(dx)>Math.abs(dy)?(dx>0?1:-1):(dy>0?16:-16));
        }
        void step(double dt){
            if(!running(dt))return;
            slow=Math.max(0,slow-dt);stepIn-=dt*(slow>0?.7:1);if(stepIn>0)return;
            stepIn+=Math.max(.078,.18-.004*score);dir=next;int c=cells.getFirst(),n=c+dir;
            pendingTap=false;if(queued!=0){next=queued;queued=0;}
            if(blocked(c,dir)){finish("Trail tangled",false);return;}
            if(n==berry){
                score++;if(score%4==0)slow=3;ping(2);cells.addFirst(n);if(cells.size()==256-new int[]{0,12,16,24,28}[arena]){finish("Grid filled!",true);return;}
                do{berry=course.nextInt(256);}while(rock(berry)||cells.contains(berry));
            }else{cells.removeLast();cells.addFirst(n);}
        }
        void draw(Graphics2D g){
            hud(g);
            for(int i=0;i<256;i++)rect(g,20+i%16*20,117+i/16*20,20,20,(i+i/16)%2==0?0x17394a:0x153347);
            for(int i=0;i<256;i++)if(rock(i)){int x=21+i%16*20,y=118+i/16*20;card(g,x,y,18,18,0x69809e,5);rect(g,x+3,y+2,11,3,DIM);}
            if(ghost>=0&&!otherOut)card(g,21+ghost%16*20,118+ghost/16*20,18,18,PURPLE,6);
            int bx=30+berry%16*20,by=127+berry/16*20;
            boolean gold=score%4==3;
            if(gold)star(g,bx,by,12+round(2*Math.cos(age*7)),0xd88821);
            dot(g,bx,by,8,gold?GOLD:CORAL);rect(g,bx,by-10,6,4,MINT);dot(g,bx-3,by-3,2,WHITE);
            boolean danger=playing&&blocked(cells.getFirst(),next);
            int n=0;for(int c:cells){
                int x=21+c%16*20,y=118+c/16*20;card(g,x,y,18,18,n==0?WHITE:((n&1)==0?tints[skin]:new Color(tints[skin]).darker().getRGB()),6);
                if(n++==0){
                    if(danger)card(g,x,y,18,18,CORAL,6);
                    int dx=next%16*3,dy=next/16*3;
                    rect(g,x+4+dx,y+6+dy,3,5,INK);rect(g,x+11+dx,y+6+dy,3,5,INK);
                }
            }
            for(int i=0;i<4;i++)card(g,80+51*i,450,47,5,i<score%4?MINT:i==3?GOLD:SLATE,5);
            text(g,danger?"Turn now!":slow>0?"Slow motion   "+(int)Math.ceil(slow)+" s":gold?"Gold berry • 3 seconds of slow motion":"Swipe, tap or use the arrow keys",180,478,13,danger?CORAL:gold?GOLD:slow>0?CYAN:DIM);
            for(int i=0;i<4;i++){
                int d=new int[]{-1,-16,16,1}[i];
                button(g,9+87*i,503,80,55,new String[]{"Left","Up","Down","Right"}[i],playing&&d==next?tints[skin]:d==queued?GOLD:SLATE);
            }
            if(!playing&&!done&&!armed){
                button(g,14,570,157,34,"Trail color  ›",tints[skin]);
                button(g,187,570,157,34,new String[]{"Open","Pillars","Bridges","Canyon","Gates"}[arena]+(remote()?"":"  ›"),SLATE);
            }
            if(!playing&&!done&&!remote())hint(g,"Collect the berries","Avoid rocks and your own trail.");
            raceHUD(g);over(g);
        }
    }
    final class Paddle extends Arcade{
        int pace=1,rally,longest;
        final int[] speeds={108,163,227};
        double x,y,vx,vy,bot,player;int cpu;
        int lastPaddle,seq,lastSeq,trail;
        double sendAt,wide,otherWide,sampleAt,tx,ty,tbot;
        final double[] tailX=new double[12],tailY=new double[12];
        boolean pickup,guestReady;
        double spin,botSpin,impact=-1,impactX,impactY;
        int impactColor;
        double reflected(double n){
            // Fold the unfolded path back between the two rebound lines.
            double d=((n-24)%624+624)%624;
            return 24+Math.min(d,624-d);
        }
        double returnSpeed(double where,double center,double flick){
            return clamp((where-center)*6+flick,-375,375);
        }
        void sparks(double px,double py,int color){
            impact=age;impactX=px;impactY=py;impactColor=color;
        }
        void packet(String[] t){
            if(done||waiting)return;
            if(local==1&&t.length==4&&t[0].equals("PAD")){
                int id=Integer.parseInt(t[2]),where=Integer.parseInt(t[3]);
                if(id<=lastSeq||where<57||where>303)return;
                lastSeq=id;if(playing)botSpin=clamp(botSpin+(where-bot)*2.7,-135,135);
                bot=where;guestReady=true;
            }else if(local==-1&&t.length==11&&t[0].equals("BALL")){
                int[] n=new int[9];for(int i=0;i<9;i++)n[i]=Integer.parseInt(t[i+2]);
                if(n[0]<=lastSeq||n[1]<20||n[1]>340||n[2]<50||n[2]>595||n[3]<57||n[3]>303||
                    n[4]<cpu||n[4]>5||n[5]<score||n[5]>5||n[4]+n[5]>score+cpu+1||
                    n[6]<0||n[6]>3||n[7]<0||n[7]>60||n[8]<0||n[8]>60)return;
                if(playing&&(n[6]&1)!=0){
                    double dx=n[1]-tx,dy=644-n[2]-ty;
                    if(dy*vy<0&&(ty>480||ty<164)){
                        sparks(tx,ty>322?536:108,ty>322?MINT:CORAL);ping(1);
                    }
                    if(Math.abs(dy)>1){vx=dx/.09;vy=dy/.09;}
                }else if(!playing){vx=0;vy=-220;}
                lastSeq=n[0];tx=n[1];ty=644-n[2];tbot=n[3];cpu=n[4];score=n[5];
                playing=(n[6]&1)!=0;pickup=(n[6]&2)!=0;wide=n[8]*.1;otherWide=n[7]*.1;
                if(!playing){x=tx;y=ty;trail=0;guestReady=false;lastPaddle=-1;}
                if(score==5||cpu==5)finish(score==5?"You won":"Match over",score==5);
            }
        }
        void sendBall(){
            if(!remote()||local!=1||waiting)return;
            sendAt=age+.09;
            publish.accept("BALL:"+match+":"+(++seq)+":"+round(x)+":"+round(y)+":"+round(player)+":"+score+":"+cpu+":"+
                ((playing?1:0)+(pickup?2:0))+":"+round(wide*10)+":"+round(otherWide*10));
        }
        void reset(){super.reset();accent=PURPLE;longest=0;cpu=seq=lastSeq=0;sendAt=0;lastPaddle=-1;bot=player=tbot=180;serve();}
        void serve(){spin=botSpin=0;impact=-1;rally=0;x=180;y=322;vx=rnd.nextBoolean()?121:-121;vy=220;playing=false;pickup=guestReady=false;wide=otherWide=0;trail=0;tx=x;ty=y;}
        void click(int x,int y,int b){
            if(waiting)return;
            if(!remote()&&!playing&&score+cpu==0&&inside(x,y,95,371,170,39)){pace=(pace+1)%3;ping(1);return;}
            drag(x,y);
            if(remote()&&local==-1){guestReady=true;return;}
            if(remote()&&!guestReady)return;
            playing=true;
        }
        void drag(int x,int y){
            double target=clamp(x,57,303);
            if(playing)spin=clamp(spin+(target-player)*2.7,-135,135);
            player=target;
        }
        void key(int k){if(k==32||k==257)click(round(player),0,0);if(k==263||k==65)drag((int)player-24,0);if(k==262||k==68)drag((int)player+24,0);}
        void step(double dt){
            if(waiting)return;
            spin*=Math.exp(-dt*6);botSpin*=Math.exp(-dt*6);
            if(playing&&age>=sampleAt){
                sampleAt=age+.019;tailX[trail%12]=x;tailY[trail%12]=y;trail++;
            }
            if(remote()&&local==-1){
                if(guestReady&&lastPaddle!=round(player)&&age>=sendAt){
                    sendAt=age+.09;lastPaddle=round(player);publish.accept("PAD:"+match+":"+(++seq)+":"+lastPaddle);
                }
                double s=1-Math.exp(-dt*27);
                x+=s*(tx-x);y+=s*(ty-y);bot+=s*(tbot-bot);
                return;
            }
            if(!playing)return;
            wide=Math.max(0,wide-dt);otherWide=Math.max(0,otherWide-dt);
            if(!remote()){
                double goal=x;
                if(pace==2){
                    double offset=player<180?-28:28;
                    goal=vy<0?reflected(x+vx*(109-y)/vy)+offset:180;
                }else if(pace==1&&vy<0)goal=reflected(x+vx*Math.min(.17,Math.max(0,(109-y)/vy)));
                double diff=clamp(goal-bot,-dt*speeds[pace],dt*speeds[pace]);
                bot=clamp(bot+diff,57,303);
            }
            if(pickup&&Math.hypot(x-180,y-322)<31){
                if(vy<0)wide=6;else otherWide=6;pickup=false;sparks(180,322,GOLD);ping(2);
            }
            x+=dt*vx;y+=dt*vy;
            if(x<24||x>336){x=clamp(x,24,336);vx=-vx;ping(1);}
            if((vy>0&&y>=535&&y<=546&&Math.abs(x-player)<(wide>0?68:48))||(vy<0&&y<=109&&y>=98&&Math.abs(x-bot)<(otherWide>0?68:48))){
                rally++;longest=Math.max(longest,rally);
                boolean lower=vy>0;
                sparks(x,y,lower?MINT:CORAL);
                vx=returnSpeed(x,lower?player:bot,lower?spin:botSpin);
                vy=-Math.copySign(Math.min(440,Math.abs(vy)*1.06),vy);
                ping(1);if(wide+otherWide<=0)pickup=true;
            }
            if(y<65||y>580){if(y<65){score++;ping(2);}else{cpu++;ping(3);}if(score==5||cpu==5)finish(score==5?"You won":"Match over",score==5);else serve();sendBall();}
            else if(age>=sendAt)sendBall();
        }
        void draw(Graphics2D g){
            playButton(g);
            card(g,12,60,336,529,0x1d3553,25);card(g,17,65,326,519,0x101b36,19);
            for(int i=23;i<335;i+=23)rect(g,i,321,12,3,SLATE);
            text(g,""+cpu,180,217,49,0x754762);text(g,""+score,180,452,49,0x38665d);
            int a=otherWide>0?61:41,b=wide>0?61:41;
            card(g,round(bot)-a,89,a*2,12,otherWide>0?GOLD:CORAL,8);card(g,round(player)-b,544,b*2,12,wide>0?GOLD:MINT,8);
            if(otherWide>0)card(g,round(bot)-a,106,round(a*otherWide/3),3,GOLD,3);
            if(wide>0)card(g,round(player)-b,561,round(b*wide/3),3,GOLD,3);
            if(pickup){
                dot(g,180,322,18+round(2*Math.sin(age*6)),0x664a37);
                dot(g,180,322,15,GOLD);text(g,"↔",180,327,17,INK);
            }
            if(playing&&vy>0&&y<535&&(!remote()||local==1||ty<535)){
                double hit=reflected(x+vx*(535-y)/vy);
                boolean safe=Math.abs(hit-player)<b+7;
                int hx=round(hit),shade=safe?MINT:CORAL;
                poly(g,shade,hx,540,hx-5,532,hx+5,532);
                if(safe&&y>355){
                    double speed=returnSpeed(hit,player,spin),rise=Math.min(440,vy*1.06);
                    for(int i=1;i<=5;i++)dot(g,round(reflected(hit+i*12*speed/rise)),535-12*i,2,MINT);
                }
            }
            double t=(age-impact)/.31;
            if(t<1)for(int i=0;i<9;i++){
                double r=9+28*t;
                dot(g,round(impactX+r*Math.cos(i*.7)),round(impactY+r*Math.sin(i*.7)),3-round(t*2),impactColor);
            }
            for(int i=0;i<Math.min(trail,12);i++){
                int j=(trail-1-i)%12;
                dot(g,round(tailX[j]),round(tailY[j]),6-i/2,i<5?PURPLE:SLATE);
            }
            dot(g,round(x),round(y),8,WHITE);
            boolean matchPoint=score==4||cpu==4;
            text(g,matchPoint?"Match point  •  First to five":playing?"Flick on contact to add spin":"Drag to move  •  First to five",remote()?150:180,610,13,matchPoint?GOLD:DIM);
            if(!playing&&!done){
                String title=waiting?"Invitation sent":!remote()?"Serve":local==1?(guestReady?"Serve":"Waiting for rival"):guestReady?"Waiting for serve":"Ready up";
                if(!remote()&&score+cpu==0)button(g,95,371,170,39,"CPU • "+new String[]{"Easy","Club","Pro"}[pace]+"  ›",SLATE);
                hint(g,title,remote()?"Drag to play • gold widens your paddle":"Tap to serve • gold widens paddles");
            }
            if(!remote()&&playing)text(g,"Rally  "+rally+"    /    Best  "+longest,180,140,13,rally>4?GOLD:DIM);
            ending(g,score+"    –    "+cpu+(remote()?"":"     •     Best rally  "+longest));
        }
    }


    final class Craft extends Game {
        final String[] names={"Crafting Table","Furnace","Chest","Iron Pickaxe","Iron Shovel","Wooden Axe","Torch","Ladder","Rail","Wooden Door","Campfire","Bookshelf","Iron Sword","Stone Pickaxe","Wooden Hoe","Stone Axe","Iron Boots","Iron Helmet","Iron Chestplate","Iron Leggings","Bucket","Minecart","Wooden Slab","Stone Sword","Iron Axe","Wooden Shovel","Shield","Fence","Wooden Pickaxe","Iron Hoe","Wooden Stairs","Iron Bars","Iron Door","Iron Trapdoor","Block of Iron","Block of Coal","Wooden Sword","Stone Hoe","Stone Shovel","Fence Gate","Sign","Wooden Button","Wooden Trapdoor","Iron Pressure Plate"};
        final String[] recipes={"110110000","222202222","111101111","333040040","030040040","110140040","050040000","404444404","303343303","110110110","040454777","111666111","030030040","222040040","110040040","220240040","000303303","333303000","303333333","333303303","303030000","303333000","111000000","020020040","330340040","010040040","131111010","141141000","111040040","330040040","100110111","333333000","330330330","330330000","333333333","555555555","010010040","220040040","020040040","414414000","111111040","100000000","111111000","330000000"};
        final String[] materials={"Erase","Plank","Cobble","Iron","Stick","Coal","Book","Log"};
        final int[] shades={0x314056,0xc99753,0x8e9ca6,0xbad1d9,0xbc803e,0x45485b,0x873831,0x835331};
        java.util.List<String> variants(String recipe){
            int minx=3,miny=3,maxx=-1,maxy=-1;
            for(int i=0;i<9;i++)if(recipe.charAt(i)!='0'){
                minx=Math.min(minx,i%3);maxx=Math.max(maxx,i%3);
                miny=Math.min(miny,i/3);maxy=Math.max(maxy,i/3);
            }
            int width=maxx-minx+1,height=maxy-miny+1;
            LinkedHashSet<String> all=new LinkedHashSet<>();all.add(recipe);
            for(int y=0;y<=3-height;y++)for(int x=0;x<=3-width;x++)for(int mirror=0;mirror<2;mirror++){
                char[] result="000000000".toCharArray();
                for(int j=0;j<height;j++)for(int i=0;i<width;i++)
                    result[(y+j)*3+x+(mirror==0?i:width-1-i)]=recipe.charAt((miny+j)*3+minx+i);
                all.add(new String(result));
            }
            return new ArrayList<>(all);
        }
        String closest(String guess){
            String best=recipes[target];int score=-1;
            for(String candidate:variants(recipes[target])){
                int n=0;for(int i=0;i<9;i++)if(candidate.charAt(i)==guess.charAt(i))n++;
                if(n>score){score=n;best=candidate;}
            }
            return best;
        }
        final int[] pattern=new int[9];
        final ArrayList<String> guesses=new ArrayList<>();
        boolean daily=true,passed;
        int target,select,mark=-1,day,brush=-1,lastPaint;
        int[] undo;
        int undoMark,clue=-1;
        double noticeUntil;
        String notice="";
        void notifyPlayer(String s){notice=s;noticeUntil=age+1.7;ping(1);}
        String recipe(){
            StringBuilder s=new StringBuilder();for(int n:pattern)s.append(n);return s.toString();
        }
        void rememberEdit(){undo=pattern.clone();undoMark=mark;mark=-1;}
        void restore(int index){
            rememberEdit();
            for(int i=0;i<9;i++)pattern[i]=guesses.get(index).charAt(i)-'0';
            mark=index;notifyPlayer("Restored guess "+(index+1));
        }
        // Reserve exact matches before assigning the remaining material counts.
        int[] feedback(String guess){
            String targetShape=closest(guess);
            int[] left=new int[8],colors=new int[9];
            for(int i=0;i<9;i++){
                int want=targetShape.charAt(i)-'0';
                if(guess.charAt(i)-'0'==want)colors[i]=MINT;
                else left[want]++;
            }
            for(int i=0;i<9;i++)if(colors[i]!=MINT){
                int type=guess.charAt(i)-'0';
                if(type!=0&&left[type]>0){left[type]--;colors[i]=GOLD;}else colors[i]=CORAL;
            }
            return colors;
        }
        int slot(int x,int y){return (y-161)/66*3+(x-28)/66;}
        void drag(int x,int y){
            if(brush<0||!inside(x,y,28,161,198,198))return;
            int n=slot(x,y),a=lastPaint,dx=n%3-a%3,dy=n/3-a/3;
            if(Math.max(Math.abs(dx),Math.abs(dy))==2)
                pattern[(a/3+round(dy*.5))*3+a%3+round(dx*.5)]=brush;
            pattern[n]=brush;lastPaint=n;
        }
        void release(int x,int y){drag(x,y);brush=-1;}
        String summary(){
            return "Craftle "+(daily?java.time.LocalDate.ofEpochDay(day).toString():"practice")+" • "+
                (passed?guesses.size():"X")+"/10 • "+stat("craftStreak")+" day streak";
        }
        void finish(String msg,boolean win){
            if(done)return;
            score=win?11-guesses.size():0;
            if(!daily||stat("craftDay")<day){
                stat("craftGames",stat("craftGames")+1);
                if(win)stat("craftWins",stat("craftWins")+1);
                if(daily){
                    int streak=win?(stat("craftDay")==day-1?stat("craftStreak")+1:1):0;
                    stat("craftStreak",streak);stat("craftDay",day);
                }
            }
            super.finish(msg,win);
        }
        void reset(){
            super.reset();accent=GOLD;select=1;mark=clue=brush=-1;undo=null;noticeUntil=0;passed=false;
            day=(int)java.time.LocalDate.now().toEpochDay();
            target=daily?Math.floorMod(day,names.length):rnd.nextInt(names.length);
            Arrays.fill(pattern,0);guesses.clear();
        }
        void item(Graphics2D g,int id,int x,int y,int u){
            int c=shades[id];
            if(id==0){line(g,x-u/2,y-u/2,x+u/2,y+u/2,2,DIM);line(g,x-u/2,y+u/2,x+u/2,y-u/2,2,DIM);}
            else if(id==1){
                for(int i=-1;i<=1;i++){rect(g,x-u,y+i*u*2/3-u/4,2*u,u/2,c);rect(g,x+((i&1)==0?-u/2:u/3),y+i*u*2/3-u/4,u/5,u/2,0x87592e);}
            }else if(id==4){line(g,x-u/2,y+u*3/4,x+u/2,y-u*3/4,5,c);line(g,x-u/2-1,y+u*3/4,x+u/2-1,y-u*3/4,2,GOLD);}
            else if(id==3){poly(g,c,x-u,y,x,y-u*2/3,x+u,y-u/2,x+u/2,y+u/2,x-u/2,y+u*2/3);line(g,x-u*2/3,y,x+u/2,y,2,WHITE);}
            else if(id==6){rect(g,x-u+2,y-u,2*u-3,2*u,c);rect(g,x-u+6,y-u+5,2*u-10,u/3,0xffe1aa);rect(g,x-u+5,y+u/2,2*u-6,3,0xf6c891);}
            else if(id==7){rect(g,x-u,y-u,2*u,2*u,c);for(int k=-1;k<=1;k++)rect(g,x+k*u/2,y-u,3,2*u,0x553b28);rect(g,x-u/2,y-u+2,u,u/2,0xd6a46d);}
            else{rect(g,x-u+2,y-u+1,2*u-4,2*u-2,c);rect(g,x-u+3,y-u+3,u,u/2,id==2?0xc1ccd3:0x687389);rect(g,x,y,u-2,u-4,id==2?0x626b75:0x212331);}
        }
        void click(int x,int y,int b){
            brush=-1;noticeUntil=0;
            if(inside(x,y,20,61,320,35)){daily=x<180;reset();ping(1);return;}
            if(inside(x,y,18,536,33*guesses.size(),60)){restore((x-18)/33);return;}
            if(inside(x,y,28,161,198,198)){
                rememberEdit();lastPaint=slot(x,y);
                brush=(b==1||pattern[lastPaint]==select)?0:select;
                pattern[lastPaint]=brush;ping(1);return;
            }
            if(inside(x,y,28,358,94,27)){
                if(undo!=null){
                    int[] previous=undo;int previousMark=undoMark;
                    rememberEdit();System.arraycopy(previous,0,pattern,0,9);mark=previousMark;ping(1);
                }
                return;
            }
            if(!daily&&inside(x,y,133,358,93,27)&&clue<0){
                String solution=closest(recipe());
                for(int i=0;i<9;i++)if(solution.charAt(i)!='0'&&pattern[i]!=solution.charAt(i)-'0'){
                    rememberEdit();clue=i;pattern[i]=solution.charAt(i)-'0';
                    notifyPlayer("Hint placed • "+materials[pattern[i]]);return;
                }
                notifyPlayer("All materials placed • remove extras");return;
            }
            if(inside(x,y,240,275,97,35)){rememberEdit();Arrays.fill(pattern,0);ping(1);return;}
            if(inside(x,y,240,316,97,35)){
                String str=recipe();
                if(str.equals("000000000")){notifyPlayer("Place a material first");return;}
                int previous=guesses.indexOf(str);
                if(previous>=0){mark=previous;notifyPlayer("Already checked • no turn used");return;}
                guesses.add(str);mark=guesses.size()-1;
                passed=closest(str).equals(str);
                if(passed||guesses.size()>=10)finish(passed?"Recipe solved!":"No guesses left",passed);
                else ping(1);
                return;
            }
            if(inside(x,y,13,389,336,58)){select=clamp((x-13)/42,0,7);ping(1);}
        }
        void draw(Graphics2D g){
            button(g,20,61,158,33,"Daily",daily?GOLD:SLATE);
            button(g,182,61,158,33,"Random",daily?SLATE:GOLD);
            text(g,"Make a "+names[target],180,125,21,WHITE);
            text(g,"Guess "+Math.min(guesses.size()+1,10)+" of 10",180,147,13,DIM);
            int[] feedback=mark>=0?feedback(guesses.get(mark)):null;
            for(int n=0;n<9;n++){
                int x=28+n%3*66,y=161+n/3*66;
                int bg=0x304459;
                if(feedback!=null)bg=feedback[n]==MINT?0x25745d:feedback[n]==GOLD?0x906621:0x813f45;
                card(g,x,y,61,61,bg,14);
                if(feedback!=null)dot(g,x+50,y+10,3,feedback[n]);
                if(pattern[n]>0)item(g,pattern[n],x+30,y+30,17);
            }
            card(g,240,162,96,98,0x243a50,20);
            text(g,"Selected",288,185,12,DIM);item(g,select,288,211,15);text(g,materials[select],288,247,13,WHITE);
            button(g,240,275,96,33,"Clear",SLATE);button(g,240,316,96,33,"Check",GOLD);
            card(g,28,358,94,26,undo==null?0x182d43:SLATE,10);
            text(g,"Undo",75,376,13,undo==null?DIM:WHITE);
            if(!daily){
                card(g,133,358,93,26,SLATE,10);text(g,clue<0?"Hint":"Hint used",180,376,13,clue<0?GOLD:DIM);
            }
            text(g,"Drag to paint",daily?230:288,376,12,DIM);
            for(int i=0;i<8;i++){card(g,13+i*42,389,38,46,i==select?0x617c9a:0x23374c,12);item(g,i,34+i*42,412,12);text(g,materials[i],34+i*42,455,10,i==select?GOLD:WHITE);}
            text(g,stat("craftWins")+" / "+stat("craftGames")+" solved    •    "+(stat("craftDay")<day-1?0:stat("craftStreak"))+" day streak",180,488,14,DIM);
            text(g,"Fits",60,511,13,MINT);text(g,"Wrong slot",168,511,13,GOLD);text(g,"Wrong",290,511,13,CORAL);
            if(age<noticeUntil||!guesses.isEmpty())text(g,age<noticeUntil?notice:"Tap a guess to restore it",180,532,12,age<noticeUntil?GOLD:WHITE);
            for(int n=0;n<guesses.size();n++){
                int left=18+33*n;int[] colors=feedback(guesses.get(n));
                for(int i=0;i<9;i++)rect(g,left+i%3*9,545+i/3*9,8,8,colors[i]);
                text(g,""+(n+1),left+13,589,11,mark==n?GOLD:DIM);
            }
            ending(g,names[target]+"    /    "+guesses.size()+" guesses");
            if(done&&share!=null)button(g,80,409,200,40,"Share result",SLATE);
            if(done&&!passed){
                card(g,109,458,142,153,0x192f49,18);text(g,"Solution",180,480,14,GOLD);
                for(int i=0;i<9;i++){
                    int x=140+i%3*40,y=503+i/3*40,id=recipes[target].charAt(i)-'0';
                    card(g,x-18,y-18,36,36,SLATE,7);if(id>0)item(g,id,x,y,11);
                }
            }
        }
    }
    final class Hands extends Versus{
        boolean adaptive;
        final int[] frequency=new int[3],sequence=new int[9];
        final int[] recent=new int[7];
        int prior=-1;
        void key(int k){if(k>=49&&k<=51)click(60+120*(k-49),480,0);}
        int predict(){
            if(!adaptive||rounds==0||rnd.nextInt(4)==0)return rnd.nextInt(3);
            int most=rnd.nextInt(3);
            for(int i=0;i<3;i++)if(likelihood(i)>likelihood(most))most=i;
            return (most+1)%3;
        }
        int likelihood(int n){
            return frequency[n]+(prior<0?0:3*sequence[prior*3+n]);
        }
        int you,them,other,rounds,received,queued,goal=3;
        String reaction="";
        double reacted=-10;
        final String[] replies={"Nice!","Wow!","GG!"};
        void setupMatch(){if(local==-1&&parentRound.isEmpty())goal=3;}
        void react(int n){
            if(n<0||n>=3||age-reacted<.7||waiting)return;
            reaction=replies[n];reacted=age;ping(1);
        }
        boolean locked;
        double reveal,resultAt;
        int winner;
        final String[] kinds={"Stone","Paper","Scissors"};
        void reset(){
            super.reset();Arrays.fill(frequency,0);Arrays.fill(sequence,0);prior=-1;accent=CORAL;you=them=received=queued=-1;
            reaction="";reacted=-10;locked=false;other=rounds=0;reveal=0;winner=-1;resultAt=-1;message="Choose your hand";
        }
        void click(int x,int y,int b){
            if(inside(x,y,25,557,310,44)){invite();ping(1);return;}
            if(!remote()&&y>=54&&y<=113&&rounds==0&&!locked){goal=goal==3?5:goal==5?1:3;ping(1);return;}
            if(!remote()&&rounds==0&&!locked&&y>=399&&y<=429){adaptive=!adaptive;ping(1);return;}
            if(remote()&&y>=399&&y<=429&&!waiting&&age-reacted>.7){
                int n=clamp(x/120,0,2);react(n);publish.accept("EMOTE:"+match+":"+n);return;
            }
            if(y<435||y>537||locked||waiting||remote()&&!peer.equals(friend))return;
            you=clamp(x/120,0,2);them=-1;locked=true;ping(1);
            if(remote()){
                message="Waiting for friend";
                publish.accept("HAND:"+match+":"+rounds+":"+you);
            }else{
                received=predict();frequency[you]++;
                if(prior>=0)sequence[prior*3+you]++;
                prior=you;
            }
            startReveal();
        }
        boolean finalAnimation(){return reveal>0&&(score==goal-1||other==goal-1);}
        void incoming(int n,int hand){
            if(waiting||done||hand<0||hand>2)return;
            if(n==rounds+1&&reveal>0&&queued<0){queued=hand;return;}
            if(n!=rounds||received!=-1)return;
            received=hand;
            if(!locked){
                // A previous hand is no longer current after the next choice arrives.
                you=them=winner=-1;
                message="Friend is ready";
            }
            startReveal();
        }
        void startReveal(){
            if(locked&&received!=-1&&reveal<=0){them=received;reveal=.45;message="Ready...";}
        }
        void step(double dt){
            if(reveal<=0)return;
            reveal-=dt;
            if(reveal<=0){
                reveal=0;locked=false;rounds++;received=queued;queued=-1;
                int win=(you-them+3)%3;
                winner=win==0?-1:win==1?0:1;resultAt=age;
                recent[(rounds-1)%recent.length]=you*3+them;
                if(win==0){message="Draw";ping(1);}
                else if(win==1){message="Point for you";score++;ping(2);}
                else{message=remote()?"Point for friend":"Point for CPU";other++;ping(3);}
                if(score==goal||other==goal){
                    stat("handStreak",score==goal?stat("handStreak")+1:0);
                    finish(score==goal?"You won!":remote()?"Match lost":"Try again",score==goal);
                }
                else{
                    theirReplay="";
                    if(received!=-1)you=them=winner=-1;
                }
            }
        }
        void symbol(Graphics2D g,int k,int x,int y){
            if(k==0){poly(g,0x91a5be,x-28,y+10,x-16,y-18,x+7,y-23,x+25,y-10,x+29,y+18,x-12,y+22);poly(g,0xd8e6fb,x-28,y+10,x-16,y-18,x+7,y-23,x-1,y+3);rect(g,x+4,y+3,8,7,SLATE);}
            else if(k==1){rect(g,x-19,y-24,38,48,WHITE);for(int i=-1;i<=1;i++)rect(g,x-13,y+i*9,26,3,0x6ca8ce);rect(g,x+7,y-24,12,8,0xa0cfed);}
            else if(k==2){
                for(int d:new int[]{-1,1}){line(g,x+d*17,y-23,x-d*10,y+13,5,WHITE);dot(g,x+d*12,y+17,11,CORAL);dot(g,x+d*12,y+17,5,INK);}dot(g,x,y,4,GOLD);
            }else text(g,"?",x,y+12,38,DIM);
        }
        void draw(Graphics2D g){
            text(g,"First to "+goal+(!remote()&&rounds==0?"  ›":"")+"    •    Round "+(done?rounds:rounds+1)+"    •    Streak "+stat("handStreak"),180,87,15,CORAL);
            for(int j=0;j<2;j++){
                int x=95+170*j,count=j==0?score:other,shade=j==0?MINT:CORAL;
                boolean won=!locked&&winner==j;
                double pulse=won?Math.sin(Math.PI*clamp((age-resultAt)/.35,0,1)):0;
                for(int i=0;i<goal;i++)card(g,x-goal*12+i*24,104,20,5,i<count?shade:SLATE,5);
                if(won)card(g,x-73,130,146,220,shade,28);
                card(g,x-71,132,142,216,0x213c56,26);
                String label=j==0?"You":remote()?peer:"CPU";
                boundedText(g,label,x,170,17,126,WHITE);
                Graphics2D q=(Graphics2D)g.create();
                double shake=reveal>0?Math.sin((.45-reveal)*Math.PI*12)*.14:0;
                q.translate(x,224-Math.abs(shake)*84);q.rotate(j==0?shake:-shake);
                q.scale(1+pulse*.23,1+pulse*.23);
                int hand=j==0?you:reveal>0?-1:them;
                if(hand<0&&reveal<=0)symbol(q,-1,0,0);
                else{
                    rect(q,-15,10,30,26,shade);rect(q,-22,-10,44,29,0xffbe88);
                    for(int i=0;i<4;i++){
                        int len=hand==1?28-i*2:hand==2&&i<2?31:10;
                        rect(q,-22+11*i,-8-len,10,len+2,0xffd6a9);
                    }
                    rect(q,-28,0,11,15,0xe7a479);
                    text(q,reveal>0?"":kinds[hand],0,56,13,WHITE);
                }
                q.dispose();
                text(g,""+count,x,321,42+round(pulse*7),shade);
            }
            if((score==goal-1||other==goal-1)&&!done)text(g,"MATCH POINT",180,64,11,GOLD);
            int shown=Math.min(rounds,recent.length);
            for(int i=0;i<shown;i++){
                int pair=recent[(rounds-shown+i)%recent.length],left=pair/3,right=pair%3;
                int x=180+44*i-22*(shown-1),v=(left-right+3)%3;
                card(g,x-20,352,40,16,v==1?0x23614e:v==2?0x824652:SLATE,7);
                text(g,""+"RPS".charAt(left)+" : "+"RPS".charAt(right),x,364,10,WHITE);
            }
            String status=waiting?"Invitation sent":locked&&reveal==0?"Choice locked   ·   Waiting":received>=0&&!locked?"Friend is ready":message.isEmpty()?"Choose your hand":message;
            text(g,age-reacted<1.5?reaction:status,180,386,status.length()>21?15:20,WHITE);
            if(remote())for(int i=0;i<3;i++)button(g,10+i*120,399,100,28,replies[i],SLATE);
            else if(rounds==0&&!locked)button(g,75,399,210,28,adaptive?"Adaptive CPU  ›":"Random CPU  ›",SLATE);
            else if(adaptive)text(g,"Your picks   •   "+frequency[0]+" stone   "+frequency[1]+" paper   "+frequency[2]+" scissors",180,418,12,DIM);
            for(int j=0;j<3;j++){
                if(locked&&j==you)card(g,6+j*120,432,108,108,MINT,21);
                card(g,9+j*120,435,102,102,locked&&j!=you?0x162c43:0x2c4662,19);
                symbol(g,j,60+j*120,474);text(g,kinds[j],60+j*120,522,13,WHITE);
                dot(g,24+j*120,450,10,INK);text(g,""+(j+1),24+j*120,454,11,DIM);
            }
            button(g,25,557,310,43,remote()?(waiting?"Cancel invite":"Leave match"):"Invite a friend",SLATE);
            ending(g,score+"    –    "+other);
        }
    }


    // A recipient accepts a match before the relay passes the invitation here.
    void dispatch(String data){
        if(data==null||data.length()>160||friend==null||friend.isBlank()||publish==null)return;
        String[] t=data.split(":",-1);
        if(t.length<2)return;
        try{
            if(t.length==3&&t[0].equals("INVITE")){
                int id=Arrays.asList(TITLES).indexOf(t[1]);
                if(id<0||id==2||!(game(id) instanceof Versus b)||!t[2].matches("[A-Za-z0-9-]{1,32}"))return;
                open(t[1]);b.reset();b.peer=friend;b.match=t[2];b.local=-1;
                b.setupMatch();publish.accept("OK:"+b.match);ping(2);return;
            }
            if(t.length==3&&t[0].equals("CANCELREPLAY")&&!t[1].isEmpty()&&!t[2].isEmpty()){
                for(Game game:games)if(game instanceof Versus v&&v.peer.equals(friend)&&v.remote()&&
                        v.parentRound.equals(t[1])&&v.parentOffer.equals(t[2]))v.peerLeft();
                return;
            }
            for(Game game:games)if(game instanceof Versus v&&v.peer.equals(friend)&&v.match.equals(t[1])&&!v.match.isEmpty()){
                if(t.length==2&&t[0].equals("OK")&&v.waiting){v.waiting=false;if(v instanceof Hands h)publish.accept("GOAL:"+h.match+":"+h.goal);ping(2);}
                else if(t.length==2&&t[0].equals("QUIT"))v.peerLeft();
                else if(t.length==3&&t[0].equals("REPLAY"))v.offeredReplay(t[2]);
                else if(v instanceof Race r)r.packet(t);
                else if(v instanceof Paddle p)p.packet(t);
                else if(v instanceof Harbor h&&t.length==3&&t[0].equals("FIRE"))h.incoming(Integer.parseInt(t[2]));
                else if(v instanceof Harbor h&&t.length==3&&t[0].equals("CHEER"))h.reaction(Integer.parseInt(t[2]));
                else if(v instanceof Pool p&&t.length==9&&t[0].equals("CUE"))p.incoming(Integer.parseInt(t[2]),Integer.parseInt(t[3]),Integer.parseInt(t[4]),Integer.parseInt(t[5]),Integer.parseInt(t[6]),Integer.parseInt(t[7]),Integer.parseInt(t[8]));
                else if(v instanceof Pool p&&t.length==5&&t[0].equals("CUE"))p.incoming(Integer.parseInt(t[2]),Integer.parseInt(t[3]),Integer.parseInt(t[4]));
                else if(v instanceof Hands h&&t.length==3&&t[0].equals("EMOTE"))h.react(Integer.parseInt(t[2]));
                else if(v instanceof Hands h&&t.length==3&&t[0].equals("GOAL")&&h.local==-1&&h.rounds==0&&h.received==-1&&t[2].matches("[135]"))h.goal=Integer.parseInt(t[2]);
                else if(v instanceof Hands h&&t.length==4&&t[0].equals("HAND"))h.incoming(Integer.parseInt(t[2]),Integer.parseInt(t[3]));
                else if(v instanceof Board b&&(t.length==5||t.length==6)&&t[0].equals("MOVE")&&!b.waiting&&!b.done&&b.turn==-b.local){
                    int n=Integer.parseInt(t[2]),a=Integer.parseInt(t[3]),d=Integer.parseInt(t[4]);
                    if(n==b.moves&&a>=0&&a<64&&d>=0&&d<64&&b.valid(a,d)){
                        if(t.length==6){
                            int promote=Integer.parseInt(t[5]);
                            if(!(b instanceof Chess c)||promote<2||promote>5||Math.abs(c.cells[a])!=1||row(d)!=0&&row(d)!=7)return;
                            c.promotion=promote;
                        }
                        b.commit(a,d,false);
                    }
                }
                return;
            }
        }catch(NumberFormatException ignored){}
    }
    static int col(int i){return i%8;}
    static int row(int i){return i/8;}
    static boolean board(int x,int y){return x>=0&&x<8&&y>=0&&y<8;}
    abstract class Board extends Versus{
        int moves,sel,difficulty=1,clockChoice;
        int held=-1,hover=-1,dragX,dragY;
        boolean shared;
        void drag(int x,int y){
            if(held<0||!myTurn()||!ready())return;
            dragX=x;dragY=y;
            int i=inside(x,y,12,123,336,336)?visible((x-12)/42+8*((y-123)/42)):-1;
            hover=i==held?-1:i;
            if(hover>=0)sel=held;
        }
        void release(int x,int y){
            if(held<0)return;
            drag(x,y);
            int origin=held,destination=hover;held=hover=-1;
            if(destination>=0&&myTurn()&&ready()&&valid(origin,destination)){
                sel=origin;click(x,y,0);
            }
        }
        void preview(Graphics2D g){
            if(held<0||hover<0)return;
            int x=33+col(visible(hover))*42,y=144+row(visible(hover))*42;
            color(g,valid(held,hover)?MINT:CORAL);g.setStroke(new BasicStroke(3));
            g.drawRoundRect(x-19,y-19,38,38,9,9);
            if(this instanceof Chess c)c.piece(g,cells[held],dragX-21,dragY-21,5);
            if(this instanceof Draughts d)d.disk(g,dragX,dragY,cells[held],5);
        }
        void balance(Graphics2D g){
            if(this instanceof Fences f){
                int remaining=f.size*f.size-f.light-f.dark;
                text(g,remaining+" pens left",180,478,11,DIM);
                return;
            }
            int light=0,dark=0;
            for(int p:cells){
                int points=this instanceof Chess?switch(Math.abs(p)){case 1->1;case 2,3->3;case 4->5;case 5->9;default->0;}:Math.abs(p);
                if(p>0)light+=points;else dark+=points;
            }
            int split=round(166.*light/Math.max(1,dark+light));
            text(g,"Light  "+light,54,475,12,WHITE);text(g,"Dark  "+dark,306,475,12,DIM);
            card(g,97,466,166,7,SLATE,6);
            if(split>0)card(g,97,466,split,7,WHITE,6);
        }
        boolean myTurn(){return shared||turn==local;}
        String sideName(int side){return this instanceof Fences?(side>0?"Green":"Red"):(side>0?"Light":"Dark");}
        final int[] seconds={0,60,180,300,600,30};
        final String[] levels={"Easy","Club","Expert"};
        double lightTime,darkTime;
        String timer(double n){int t=(int)Math.ceil(n);return (t/60)+":"+(t%60<10?"0":"")+t%60;}
        double think,playedAt;
        final int[] cells=new int[64];
        final ArrayList<Integer> legal=new ArrayList<>();
        void reset(){
            super.reset();shared=false;Arrays.fill(cells,0);moves=0;held=hover=sel=-1;think=0;lightTime=darkTime=seconds[clockChoice];playedAt=-10;
            legal.clear();
        }
        abstract boolean valid(int a,int b);
        abstract void apply(int a,int b);
        abstract String rules();
        abstract void drawBoard(Graphics2D g);
        int evaluate(int a,int d){return Math.abs(cells[d])*80+rnd.nextInt(25);}
        void commit(int a,int b,boolean send){
            held=hover=sel=-1;message="";moves++;playing=true;playedAt=age;apply(a,b);
            if(send&&remote()&&publish!=null&&peer.equals(friend))publish.accept("MOVE:"+match+":"+(moves-1)+":"+a+":"+b+(this instanceof Chess c&&c.promotion!=5?":"+c.promotion:""));
            if(this instanceof Chess c)c.promotion=5;
            if(!done){think=.44;ping(1);}
        }
        void compute(){
            legal.clear();
            for(int i=0;i<64;i++)if(cells[i]*turn>0)for(int j=0;j<64;j++)if(valid(i,j))legal.add(i*64+j);
        }
        void step(double dt){
            if(remote())return;
            if(clockChoice>0&&moves>0&&!(this instanceof Fences)){
                if(turn==1)lightTime=Math.max(0,lightTime-dt);else darkTime=Math.max(0,darkTime-dt);
                if(lightTime<=0||darkTime<=0){victory(-turn);if(!shared)result=turn==local?"Time expired":"Won on time";return;}
            }
            if(shared||turn==1)return;think-=dt;if(think>0)return;
            compute();int best=-999999,choice=-1;
            for(int m:legal){int rating=difficulty==0?rnd.nextInt(1000):evaluate(m/64,m%64);if(rating>best){best=rating;choice=m;}}
            if(choice<0){finish("You won!",true);return;}commit(choice/64,choice%64,false);
        }
        void click(int x,int y,int b){
            held=hover=-1;
            if(inside(x,y,25,547,310,44)){
                if(!remote()&&moves==0&&x>=195){shared=!shared;message="";}
                else invite();
                ping(1);return;
            }
            if(!remote()&&moves==0&&inside(x,y,14,503,332,38)){
                if(x<180&&shared)return;
                if(x<180)difficulty=(difficulty+1)%3;
                else if(this instanceof Fences f)f.size=f.size==5?7:f.size==7?3:5;
                else{clockChoice=(clockChoice+1)%seconds.length;lightTime=darkTime=seconds[clockChoice];}
                ping(1);return;
            }
            if(!inside(x,y,12,123,336,336)||!ready()||!myTurn())return;
            int i=visible((x-12)/42+8*((y-123)/42));
            if(sel>=0&&valid(sel,i)){
                if(this instanceof Chess c&&Math.abs(cells[sel])==1&&(row(i)==0||row(i)==7))c.pending=i;
                else commit(sel,i,true);
            }
            else if(selectable(i)){held=i;sel=i==sel?-1:i;message="";ping(1);}
            else sel=-1;
        }
        boolean selectable(int i){return cells[i]*turn>0;}
        int visible(int i){return local>0?i:63-i;}
        int squareColor(int i){return (col(i)+row(i))%2==1?0x4c7891:0xcde0df;}
        void draw(Graphics2D g){
            String who=shared?sideName(turn)+" to move":waiting?"Invitation sent":turn==local?"Your turn":remote()?peer+"’s turn":"CPU thinking";
            boundedText(g,who,180,79,20,284,turn==local&&!waiting?WHITE:DIM);
            if(!done&&!waiting){
                int r=round(4+1.7*Math.sin(age*5));
                dot(g,20,72,r,turn==local?MINT:accent);
                dot(g,340,72,r,turn==local?MINT:accent);
            }
            String side=shared?"Pass & play":this instanceof Fences?(local==1?"You play green":"You play red"):(local==1?"You play light":"You play dark");
            text(g,side+"    /    Move "+(moves+1),180,104,13,accent);
            drawBoard(g);preview(g);balance(g);
            boundedText(g,message.isEmpty()?rules():message,180,494,13,334,DIM);
            if(remote())boundedText(g,"Playing with "+peer,180,524,13,315,MINT);
            else if(moves==0){
                button(g,16,505,156,33,shared?"Two players":"CPU • "+levels[difficulty]+"  ›",SLATE);
                button(g,184,505,160,33,this instanceof Fences f?f.size+" × "+f.size+"  ›":clockChoice==0?"No clock  ›":timer(seconds[clockChoice])+" each  ›",SLATE);
            }else text(g,(shared?"Local":levels[difficulty]+" CPU")+(clockChoice>0&&!(this instanceof Fences)?"    "+timer(lightTime)+"  /  "+timer(darkTime):""),180,525,14,MINT);
            if(!remote()&&moves==0){
                button(g,25,547,165,43,"Invite a friend",SLATE);
                button(g,195,547,140,43,shared?"Switch to CPU":"Pass & play",accent);
            }else button(g,25,547,310,43,remote()?(waiting?"Cancel invite":"Leave match"):"Invite a friend",SLATE);
            ending(g,moves+" moves");
        }
        void squares(Graphics2D g){
            for(int i=0;i<64;i++){
                int x=12+col(visible(i))*42,y=123+row(visible(i))*42;
                rect(g,x,y,42,42,sel==i?GOLD:squareColor(i));
                if(sel>=0&&myTurn()&&valid(sel,i)){
                    boolean unsafe=this instanceof Chess c&&!remote()&&!shared&&c.underAttack(sel,i);
                    if(cells[i]==0){
                        dot(g,x+21,y+21,7+round(1.5*Math.sin(age*6)),unsafe?0x8a461b:0x126555);
                        dot(g,x+21,y+21,4,unsafe?GOLD:0x74f4b6);
                    }
                    else{color(g,unsafe?GOLD:CORAL);g.setStroke(new BasicStroke(3));g.drawOval(x+2,y+2,38,38);}
                }
            }
        }
        void victory(int side){finish(shared&&side!=0?sideName(side)+" wins!":side==local?"You won!":side==0?"Draw":"Match lost",side==local);}
    }
    final class Draughts extends Board{
        int forced,stale,from,to,jumped,pieceBefore,chain;
        final Map<String,Integer> repetitions=new HashMap<>();
        void reset(){
            super.reset();accent=CORAL;forced=from=to=-1;chain=stale=jumped=pieceBefore=0;
            for(int i=0;i<64;i++)if((row(i)+col(i))%2==1)cells[i]=i<24?-1:i>=40?1:0;
            repetitions.clear();remember();
        }
        int remember(){return repetitions.merge(Arrays.toString(cells)+"/"+turn,1,Integer::sum);}
        boolean captureRequired(){
            for(int i=0;i<64;i++)if(canJump(i))return true;
            return false;
        }
        String rules(){
            if(forced>=0)return myTurn()?"Jump × "+chain+"    •    Keep going with this piece!":"Opponent continues the jump.";
            if(chain>1&&age-playedAt<1.7)return chain+" captures in one turn!";
            if(!myTurn())return captureRequired()?"Opponent must capture.":"Waiting for a move.";
            return captureRequired()?"Capture required. Tap a marked piece.":"Tap or drag to move. Kings are worth two.";
        }
        boolean selectable(int i){
            if(cells[i]*turn<=0)return false;
            if(forced>=0)return i==forced;
            if(captureRequired())return canJump(i);
            for(int j=0;j<64;j++)if(valid(i,j))return true;
            return false;
        }
        void click(int x,int y,int b){
            if(forced>=0&&inside(x,y,12,123,336,336)&&ready()&&myTurn()){
                int i=visible((x-12)/42+8*((y-123)/42));
                sel=forced;held=i==forced?forced:-1;hover=-1;
                if(valid(forced,i))commit(forced,i,true);
                return; // A mis-tap cannot cancel or switch a mandatory continuation.
            }
            super.click(x,y,b);
        }
        boolean jump(int a,int d){
            return cells[a]*turn>0&&cells[d]==0&&Math.abs(row(a)-row(d))==2&&Math.abs(col(a)-col(d))==2
                    &&(Math.abs(cells[a])==2||row(a)-row(d)==turn*2)&&cells[(a+d)/2]*turn<0;
        }
        boolean canJump(int a){
            if(cells[a]*turn<=0)return false;
            for(int d:new int[]{-18,-14,14,18})if(a+d>=0&&a+d<64&&jump(a,a+d))return true;
            return false;
        }
        boolean valid(int a,int b){
            if(a<0||a>=64||b<0||b>=64||cells[a]*turn<=0||cells[b]!=0)return false;
            if(forced>=0)return a==forced&&jump(a,b);
            if(jump(a,b))return true;
            if(Math.abs(row(a)-row(b))!=1||Math.abs(col(a)-col(b))!=1||Math.abs(cells[a])==1&&row(a)-row(b)!=turn)return false;
            return !captureRequired();
        }
        int evaluate(int a,int d){
            int old=cells[a],mid=(a+d)/2,cap=cells[mid];
            boolean jump=jump(a,d),crown=Math.abs(old)==1&&row(d)==7;
            int z=rnd.nextInt(12)+(jump?80:0)+(crown?45:0);
            if(difficulty<2)return z;
            cells[a]=0;cells[d]=crown?-2:old;if(jump)cells[mid]=0;
            if(jump&&!crown&&canJump(d))z+=90;
            else{
                turn=1;
                for(int i=0;i<64;i++)if(cells[i]>0&&canJump(i)){z-=76;break;}
                turn=-1;
            }
            cells[d]=0;cells[a]=old;cells[mid]=cap;
            return z+row(d)*2+(col(d)==0||col(d)==7?9:0);
        }
        void apply(int a,int b){
            boolean take=jump(a,b),man=Math.abs(cells[a])==1,king=(turn==1?row(b)==0:row(b)==7)&&man;
            chain=take?(forced>=0?chain+1:1):0;
            from=a;to=b;pieceBefore=cells[a];jumped=take?cells[(a+b)/2]:0;
            cells[b]=king?turn*2:cells[a];cells[a]=0;forced=-1;
            if(take||man){stale=0;repetitions.clear();}else stale++;
            if(take){
                cells[(a+b)/2]=0;ping(2);
                if(!king&&canJump(b)){forced=sel=b;compute();return;}
            }
            turn=-turn;compute();
            if(legal.isEmpty())victory(-turn);
            else if(stale>=80||remember()>=3)victory(0);
        }
        void drawBoard(Graphics2D g){
            squares(g);
            boolean mark=sel<0&&myTurn()&&ready()&&captureRequired();
            double t=done||to<0?1:clamp((age-playedAt)/(jumped!=0?.255:.175),0,1);
            for(int i=0;i<64;i++)if(cells[i]!=0){
                int x=px(i),y=py(i);
                if(mark&&canJump(i)){color(g,GOLD);g.setStroke(new BasicStroke(2.6f));g.drawOval(x-19,y-19,38,38);}
                if((held!=i||hover<0)&&(i!=to||t>=1))disk(g,x,y,cells[i],i==sel?3:0);
            }
            if(to<0)return;
            if(t<1){
                if(jumped!=0&&t<.7){
                    int mid=(from+to)/2;
                    Graphics2D q=(Graphics2D)g.create();
                    q.setComposite(AlphaComposite.SrcOver.derive((float)clamp((.7-t)*4,0,1)));
                    disk(q,px(mid),py(mid),jumped,0);q.dispose();
                }
                double u=t*t*(3-2*t);
                disk(g,round(px(from)+(px(to)-px(from))*u),round(py(from)+(py(to)-py(from))*u),
                    pieceBefore,round(Math.sin(Math.PI*t)*(jumped==0?5:16)));
            }
            if(Math.abs(pieceBefore)==1&&Math.abs(cells[to])==2&&t>=1&&age-playedAt<.62){
                int rise=round((age-playedAt)*22);
                for(int k=-1;k<=1;k++)star(g,px(to)+k*13,py(to)-10-rise+5*k*k,3,GOLD);
            }
        }
        int px(int i){return 33+col(visible(i))*42;}
        int py(int i){return 144+row(visible(i))*42;}
        int squareColor(int i){return i==to?0x428b8f:i==from?0x688a9c:super.squareColor(i);}
        void disk(Graphics2D g,int x,int y,int value,int lift){
            boolean light=value>0;
            dot(g,x,y+2,16,0x183346);y-=lift;
            dot(g,x,y-1,16,light?WHITE:0x172439);dot(g,x,y-1,12,light?0xd5e5ee:0x394f67);
            if(Math.abs(value)==2)poly(g,GOLD,x-8,y-7,x-3,y-3,x,y-9,x+4,y-3,x+8,y-7,x+6,y+5,x-6,y+5);
        }
    }
    final class Fences extends Board {
        int size=5;
        void setupMatch(){size=5;}
        int half(){return size*(size+1);}
        int stride(){return 300/size;}
        final int[] edges=new int[112],claim=new int[49];
        int light,dark,lastEdge,closedNow;
        final double[] claimedAt=new double[49];
        void reset(){super.reset();light=dark=closedNow=0;lastEdge=-1;Arrays.fill(edges,0);Arrays.fill(claim,0);Arrays.fill(claimedAt,-10);accent=GOLD;}
        String rules(){
            if(closedNow>0&&age-playedAt<2)return (closedNow==2?"Double pen!  ":"Pen closed!  ")+(myTurn()?"Take another turn.":"Opponent plays again.");
            return "Tap a fence. Close a pen for another turn.";
        }
        boolean valid(int a,int b){return a==b&&a>=0&&a<half()*2&&edges[a]==0;}
        int count(int i){
            int x=i%size,y=i/size,z=half()+x+y*(size+1);
            return Math.abs(edges[i])+Math.abs(edges[i+size])+Math.abs(edges[z])+Math.abs(edges[z+1]);
        }
        // In the last eleven moves each subset of open fences is a complete
        // position. Captures keep the turn; all other moves swap perspectives.
        final int[] bit=new int[112],missing=new int[49];
        final int[] margin=new int[2048];
        int openMask;
        void compute(){
            legal.clear();openMask=0;
            for(int i=0;i<half()*2;i++)if(edges[i]==0)legal.add(i*64+i%64);
            if(difficulty<2||legal.size()>11)return;
            Arrays.fill(bit,0);
            for(int i=0;i<legal.size();i++)bit[legal.get(i)/64]=1<<i;
            openMask=(1<<legal.size())-1;
            for(int i=0;i<size*size;i++){
                int side=half()+i%size+i/size*(size+1);
                missing[i]=bit[i]|bit[i+size]|bit[side]|bit[side+1];
            }
            Arrays.fill(margin,-99);margin[0]=0;
        }
        int outcome(int mask,int chosen){
            int take=0;
            for(int i=0;i<size*size;i++)if((mask&missing[i])==chosen)take++;
            int next=mask^chosen;
            if(margin[next]==-99){
                int best=-99;
                for(int m=next;m!=0;m&=m-1)best=Math.max(best,outcome(next,Integer.lowestOneBit(m)));
                margin[next]=best;
            }
            return take>0?take+margin[next]:-margin[next];
        }
        int evaluate(int a,int b){
            if(difficulty==2&&openMask!=0&&bit[a]!=0)return 100*outcome(openMask,bit[a])+rnd.nextInt(5);
            int total=rnd.nextInt(20);edges[a]=turn;
            for(int i=0;i<size*size;i++)if(claim[i]==0){int z=count(i);if(z==4)total+=100;if(z==3)total-=difficulty==2?69:27;if(z==2&&difficulty==2)total-=12;}
            edges[a]=0;return total;
        }
        void apply(int a,int b){
            edges[a]=turn;closedNow=0;lastEdge=a;
            for(int i=0;i<size*size;i++)if(claim[i]==0&&count(i)==4){
                claim[i]=turn;closedNow++;claimedAt[i]=age;if(turn==1)light++;else dark++;ping(2);
            }
            if(closedNow==0)turn=-turn;
            if(light+dark==size*size)victory(light>dark?1:-1);
        }
        void click(int x,int y,int b){
            if(y>490){super.click(x,y,b);return;}
            if(!ready()||!myTurn())return;
            int hit=-1;double dist=19;
            int s=stride();
            for(int i=0;i<2*half();i++)if(edges[i]==0){
                boolean h=i<half();int a=h?i%size:(i-half())%(size+1),d=h?i/size:(i-half())/(size+1);
                double r=Line2D.ptSegDist(30+s*a+(h?6:0),145+s*d+(h?0:6),30+s*a+(h?s-6:0),145+s*d+(h?0:s-6),x,y);
                if(r<dist){hit=i;dist=r;}
            }
            if(hit>=0)commit(hit,hit,true);
        }
        void drawBoard(Graphics2D g){
            card(g,14,125,332,340,0x183e46,22);
            for(int i=0;i<size*size;i++)if(claim[i]!=0){
                int x=30+stride()/2+i%size*stride(),y=145+stride()/2+i/size*stride(),c=claim[i]==1?MINT:CORAL;
                double t=done?1:clamp((age-claimedAt[i])/.35,0,1);
                int size=round((stride()/2-5)*(1-Math.pow(1-t,3)));
                card(g,x-size,y-size,size*2,size*2,claim[i]==1?0x256553:0x824652,11);
                y-=round(8*Math.sin(Math.PI*t));
                rect(g,x-14,y-10,28,22,c);rect(g,x-12,y-14,6,6,c);rect(g,x+6,y-14,6,6,c);
                rect(g,x-9,y-5,4,4,INK);rect(g,x+5,y-5,4,4,INK);rect(g,x-6,y+2,12,6,WHITE);
            }
            int s=stride();
            for(int i=0;i<size*size;i++)if(claim[i]==0&&count(i)==3){
                int x=30+s/2+i%size*s,y=145+s/2+i/size*s;
                dot(g,x,y,12+round(Math.sin(age*5)),0x926626);text(g,"+1",x,y+4,12,GOLD);
            }
            for(int i=0;i<half()*2;i++){
                boolean h=i<half();int a=30+s*(h?i%size:(i-half())%(size+1)),d=145+s*(h?i/size:(i-half())/(size+1));
                int span=i==lastEdge&&!done?round(s*(1-Math.pow(1-clamp((age-playedAt)/.22,0,1),3))):s;
                if(span<s)line(g,a,d,a+(h?s:0),d+(h?0:s),2,0x3e6570);
                line(g,a,d,a+(h?span:0),d+(h?0:span),edges[i]==0?2:6,edges[i]==0?0x3e6570:edges[i]==1?MINT:CORAL);
            }
            for(int i=0;i<(size+1)*(size+1);i++)dot(g,30+i%(size+1)*s,145+i/(size+1)*s,6,WHITE);
            card(g,188,10,35,24,0x256553,11);text(g,""+light,205,28,15,WHITE);
            card(g,230,10,35,24,0x824652,11);text(g,""+dark,247,28,15,WHITE);
        }
    }


    final class Chess extends Board{
        // 1 pawn, 2 knight, 3 bishop, 4 rook, 5 queen, 6 king.
        final int[] start={4,2,3,5,6,3,2,4};
        final int[] values={0,10,31,32,50,90,999};
        int ep,rights,quiet,lastTo,lastFrom,lastPiece,captured,captureAt,rookFrom,rookTo;
        double moveTime;
        String notation;
        int promotion=5,pending=-1,historyPage=-1;
        final ArrayList<String> history=new ArrayList<>();
        void click(int x,int y,int b){
            if(pending>=0){
                if(y>=284&&y<348){promotion=5-clamp(x/90,0,3);int dst=pending;pending=-1;commit(sel,dst,true);}
                else pending=-1;
                return;
            }
            if(historyPage>=0){
                if(y<416)historyPage=-1;
                else if(x<180)historyPage=Math.max(0,historyPage-1);
                else historyPage=Math.min((history.size()-1)/8,historyPage+1);
                return;
            }
            if(y<115&&!history.isEmpty()){historyPage=(history.size()-1)/8;return;}
            super.click(x,y,b);
        }
        void draw(Graphics2D g){
            super.draw(g);
            if(done)return;
            if(!history.isEmpty())text(g,"Log",315,105,12,GOLD);
            if(pending>=0){
                fog(g,w,h);text(g,"Promote pawn",180,262,20,WHITE);
                for(int i=0;i<4;i++)button(g,4+i*90,284,82,62,pieceNames[5-i],GOLD);
            }else if(historyPage>=0){
                fog(g,w,h);card(g,14,117,332,356,SLATE,20);
                text(g,"Move log • tap to close",180,151,16,GOLD);
                for(int i=0;i<8&&historyPage*8+i<history.size();i++){
                    int n=historyPage*8+i;boundedText(g,(n+1)+"   "+history.get(n),180,185+30*i,14,307,WHITE);
                }
                text(g,"‹  Earlier             Later  ›",180,447,15,MINT);
            }
        }
        final String[] pieceNames={"","Pawn","Knight","Bishop","Rook","Queen","King"};
        boolean check;
        final Map<String,Integer> repeats=new HashMap<>();
        void reset(){
            super.reset();history.clear();pending=historyPage=-1;promotion=5;accent=GOLD;ep=-1;rights=15;quiet=0;lastTo=lastFrom=rookTo=rookFrom=-1;check=false;
            moveTime=-2;notation="";lastPiece=captured=0;
            for(int i=0;i<8;i++){cells[i]=-start[i];cells[i+8]=-1;cells[i+48]=1;cells[i+56]=start[i];}
            repeats.clear();remember();
        }
        String squareName(int i){return ""+(char)('a'+col(i))+(8-row(i));}
        int squareColor(int i){
            if(i==lastFrom)return 0xc7b58a;
            if(i==lastTo)return 0xe8d785;
            return super.squareColor(i);
        }
        String rules(){
            if(sel>=0){
                int n=0;boolean warn=false;
                for(int i=0;i<64;i++)if(valid(sel,i)){
                    n++;if(!remote()&&!shared&&underAttack(sel,i))warn=true;
                }
                return pieceNames[Math.abs(cells[sel])]+" "+squareName(sel)+"   /   "+
                        (n==0?"No legal moves":n+(n==1?" legal move":" legal moves"))+(warn?"   •   Gold = attacked":"");
            }
            if(check)return myTurn()?"Check. Protect your king.":"Check!";
            return notation.isEmpty()?"Tap or drag a piece to see legal moves.":notation;
        }
        boolean ray(int a,int b){
            int dx=Integer.signum(col(b)-col(a)),dy=Integer.signum(row(b)-row(a));
            for(int j=a+dx+8*dy;j!=b;j+=dx+8*dy)if(cells[j]!=0)return false;
            return true;
        }
        boolean reaches(int a,int b){
            if(a==b)return false;
            int x=Math.abs(col(a)-col(b)),y=Math.abs(row(a)-row(b));
            return switch(Math.abs(cells[a])){
                case 1 -> x==1&&row(a)-row(b)==Integer.signum(cells[a]);
                case 2 -> x*y==2;
                case 3 -> x==y&&ray(a,b);
                case 4 -> (x==0||y==0)&&ray(a,b);
                case 5 -> (x==0||y==0||x==y)&&ray(a,b);
                case 6 -> Math.max(x,y)==1;
                default -> false;
            };
        }
        boolean attacked(int sq,int by){
            for(int a=0;a<64;a++)if(cells[a]*by>0&&reaches(a,sq))return true;
            return false;
        }
        boolean underAttack(int a,int b){
            // Called only for legal moves. Vacating a file can expose a new attack.
            if(Math.abs(cells[a])==6)return false;
            int cap=Math.abs(cells[a])==1&&b==ep?b+8*turn:b;
            int old=cells[a],victim=cells[cap];
            cells[a]=cells[cap]=0;cells[b]=old;
            boolean threat=attacked(b,-turn);
            cells[a]=old;cells[b]=0;cells[cap]=victim;
            return threat;
        }
        int king(int side){for(int i=0;i<64;i++)if(cells[i]==6*side)return i;return -1;}
        boolean valid(int a,int b){
            if(a==b||cells[a]*turn<=0||cells[b]*turn>0||Math.abs(cells[b])==6)return false;
            int piece=Math.abs(cells[a]),dx=col(b)-col(a),dy=row(b)-row(a),cap=b;
            if(piece==1){
                if(dx==0){
                    if(cells[b]!=0)return false;
                    if(dy!=-turn&&(dy!=-2*turn||row(a)!=(turn==1?6:1)||cells[a-8*turn]!=0))return false;
                }else{
                    if(!reaches(a,b))return false;
                    if(cells[b]==0){if(b!=ep)return false;cap=b+8*turn;}
                }
            }else if(piece==6&&Math.abs(dx)==2&&dy==0){
                if(a!=(turn==1?60:4))return false;
                int dir=Integer.signum(dx),rook=a+(dir>0?3:-4);
                if((rights&rookBit(rook))==0||cells[rook]!=turn*4||!ray(a,rook)||attacked(a,-turn)||attacked(a+dir,-turn))return false;
            }else if(!reaches(a,b))return false;
            int from=cells[a],captured=cells[cap];
            cells[a]=0;cells[cap]=0;cells[b]=from;
            boolean ok=!attacked(king(turn),-turn);
            cells[a]=from;cells[b]=0;cells[cap]=captured;
            return ok;
        }
        int rookBit(int p){return switch(p){case 0->1;case 7->2;case 56->4;case 63->8;default->0;};}
        int remember(){
            int eligible=-1;
            if(ep>=0)for(int i=0;i<64;i++)if(cells[i]==turn&&valid(i,ep)){eligible=ep;break;}
            return repeats.merge(Arrays.toString(cells)+"/"+turn+"/"+rights+"/"+eligible,1,Integer::sum);
        }
        void apply(int a,int b){
            int piece=Math.abs(cells[a]);
            lastFrom=a;lastPiece=cells[a];moveTime=age;rookFrom=rookTo=-1;
            captureAt=piece==1&&b==ep?b+8*turn:b;captured=cells[captureAt];
            notation=(turn>0?"Light":"Dark")+"    /    "+pieceNames[piece]+"  "+squareName(a)+
                    (captured!=0?" × ":" → ")+squareName(b);
            if(captured!=0)ping(2);
            quiet=piece==1||cells[b]!=0?0:quiet+1;
            if(piece==1&&b==ep)cells[b+turn*8]=0;
            if(piece==6){
                rights&=turn==1?3:12;
                if(Math.abs(a-b)==2){
                    int dir=Integer.signum(b-a);rookFrom=a+(dir>0?3:-4);rookTo=a+dir;
                    cells[rookTo]=4*turn;cells[rookFrom]=0;notation=dir>0?"Kingside castle":"Queenside castle";
                }
            }
            rights&=~(rookBit(a)|rookBit(b));
            ep=piece==1&&Math.abs(a-b)==16?(a+b)/2:-1;
            cells[b]=(piece==1&&(row(b)==0||row(b)==7))?promotion*turn:cells[a];cells[a]=0;
            if(Math.abs(cells[b])!=piece)notation+=" = "+pieceNames[promotion];
            history.add(notation);
            lastTo=b;turn=-turn;check=attacked(king(turn),-turn);
            compute();
            if(legal.isEmpty()){
                if(check){victory(-turn);if(!shared)result=turn==local?"Checkmate. You lost":"Checkmate!";}
                else{victory(0);result="Stalemate";}
            }else if(deadMaterial()||quiet>=100||remember()>=3)victory(0);
        }
        boolean deadMaterial(){
            int minors=0,knights=0,bishopColor=-1;
            for(int i=0;i<64;i++){
                int p=Math.abs(cells[i]);
                if(p==0||p==6)continue;
                if(p!=2&&p!=3)return false;
                minors++;
                if(p==2)knights++;
                else{
                    int color=(row(i)+col(i))%2;
                    if(bishopColor>=0&&bishopColor!=color)return false;
                    bishopColor=color;
                }
            }
            return minors<=1||knights==0;
        }
        int evaluate(int a,int b){
            int from=cells[a],to=cells[b];
            int gain=values[Math.abs(to)]*7+rnd.nextInt(16);
            cells[a]=0;cells[b]=from;
            if(attacked(b,-turn))gain-=values[Math.abs(from)]*5;
            if(attacked(king(-turn),turn))gain+=21;
            if(Math.abs(from)==1&&row(b)==7)gain+=600;
            if(difficulty==2){
                int oldEp=ep;ep=Math.abs(from)==1&&Math.abs(a-b)==16?(a+b)/2:-1;
                int threat=0;turn=1;boolean reply=false;
                for(int i=0;i<64;i++)if(cells[i]>0)for(int j=0;j<64;j++)if(valid(i,j)){
                    reply=true;
                    int cost=values[Math.abs(cells[j])]*7;
                    if(attacked(j,-1))cost-=values[cells[i]]*5;
                    threat=Math.max(threat,cost);
                }
                if(!reply)gain=attacked(king(1),-1)?50000:0;
                else gain+=18-Math.abs(7-col(b)*2)-Math.abs(7-row(b)*2)-threat;
                turn=-1;ep=oldEp;
            }
            cells[a]=from;cells[b]=to;return gain;
        }
        // Purpose-drawn nine-column silhouettes keep the pieces readable at 42px.
        final int[][] pieces={
                {},
                {56,124,124,56,56,124,56,124,254},
                {72,248,508,446,31,63,126,254,511},
                {16,56,108,118,126,60,56,124,254},
                {341,511,511,254,124,124,124,254,511},
                {273,341,511,254,124,56,124,254,511},
                {16,56,16,238,511,254,124,254,511}
        };
        final java.awt.image.BufferedImage[] sprites=new java.awt.image.BufferedImage[13];
        void piece(Graphics2D g,int p,int x,int y,int lift){
            if(sprites[p+6]==null){
                var sprite=new java.awt.image.BufferedImage(31,31,java.awt.image.BufferedImage.TYPE_INT_ARGB);
                Graphics2D q=sprite.createGraphics();
                int[] bitmap=pieces[Math.abs(p)];boolean light=p>0;
                for(int pass=1;pass>=0;pass--)for(int j=0;j<9;j++)for(int k=0;k<9;k++)if((bitmap[j]&(1<<k))!=0){
                    int rgb=pass==1?(light?0x536478:0x7890a1):(light?0xfffae7:0x111f32);
                    if(pass==0&&j==8)rgb=light?0xe0d2aa:0x2e4156;
                    rect(q,2+3*k-pass,2+3*j-pass,3+2*pass,3+2*pass,rgb);
                }
                q.dispose();sprites[p+6]=sprite;
            }
            g.setColor(new Color(0,16,31,75));g.fillOval(x+6,y+31,30,6);
            g.drawImage(sprites[p+6],x+6,y+5-lift,null);
        }
        int cx(int i){return 12+42*col(visible(i));}
        int cy(int i){return 123+42*row(visible(i));}
        void movingPiece(Graphics2D g,int p,int from,int to,double t){
            double s=t*t*(3-2*t);
            int x=round(cx(from)*(1-s)+cx(to)*s),y=round(cy(from)*(1-s)+cy(to)*s);
            piece(g,p,x,y,round(Math.sin(Math.PI*t)*(Math.abs(p)==2?16:8)));
        }
        void drawBoard(Graphics2D g){
            squares(g);
            double t=done?1:clamp((age-moveTime)/.225,0,1);
            for(int i=0;i<64;i++){
                int x=cx(i),y=cy(i);
                int labelColor=(col(i)+row(i))%2==0?0x3e5767:WHITE;
                if(x==12)tag(g,""+(8-row(i)),x+1,y+8,8,labelColor);
                if(y==417)tag(g,""+(char)('a'+col(i)),x+35,y+40,8,labelColor);
                if(cells[i]==0||t<1&&(i==lastTo||i==rookTo)||held==i&&hover>=0)continue;
                if(check&&cells[i]==turn*6)dot(g,x+21,y+21,18+round(Math.sin(age*8)),CORAL);
                int lift=i==sel?3+round(Math.sin(age*6)):0;
                piece(g,cells[i],x,y,lift);
            }
            if(t<1){
                if(captured!=0&&t<.72)piece(g,captured,cx(captureAt),cy(captureAt),0);
                if(rookTo>=0)movingPiece(g,cells[rookTo],rookFrom,rookTo,t);
                movingPiece(g,lastPiece,lastFrom,lastTo,t);
            }
            if(captured!=0&&age-moveTime>.16&&age-moveTime<.43){
                int d=round((age-moveTime-.16)*90);
                for(int s:new int[]{-1,1})star(g,cx(captureAt)+21+s*(d+6),cy(captureAt)+15-d,5-d/6,0xffb832);
            }
        }
    }

}

