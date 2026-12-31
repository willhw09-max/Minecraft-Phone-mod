package dev.pocket;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.ThreadLocalRandom;
import static dev.pocket.ArcadeHub.*;

/**
 * Two turns, with one writer per turn. The author alone reveals the solution,
 * after a guess or expiry. The other device only receives the public clue.
 */
abstract class CreativeRound extends ArcadeHub.Round {
    static final int MINT=0x62e5c0, CORAL=0xff958a, LILAC=0xc8b2ff;
    static final int MAKE=0, PASS=1, GUESS=2, REVEAL=3, READY=4;
    int turn,phase,answer=-1,guess=-1,hits;
    boolean remote,author,first;
    double remaining,sendDelay;
    String error="";
    final ArrayDeque<String> pending=new ArrayDeque<>();
    final String[] choices;
    final String[] deck;
    CreativeRound(String... words){
        deck=words;
        choices=new String[words.length==0?3:6];
    }
    boolean privateRound(){return true;}
    boolean keepResult(){return true;}
    abstract void edit(Phone p);
    abstract void clue(Phone p);
    abstract void reset(Phone p);
    abstract boolean valid();
    abstract void publish(Phone p);
    abstract void packet(Phone p,String data);
    abstract String activity();
    abstract String instructions();
    void flush(Phone p){}
    void clearDraft(Phone p){}
    void beginEditing(Phone p){}
    void init(Phone p){
        remote=!p.arcade.friend.isEmpty();
        first=!remote||p.arcade.host(p);
        if(deck.length>0)Collections.shuffle(Arrays.asList(deck),rng);
        startTurn(p);
    }
    boolean swapped,extraReady,extraUsed;
    String[] extra(){return new String[0];}
    void applyExtra(){
        String[] bonus=extra();
        Collections.shuffle(Arrays.asList(bonus),new Random(Arrays.hashCode(deck)));
        System.arraycopy(bonus,turn*6,choices,0,6);
        extraUsed=true;
    }
    void prompt(Phone p,String action,Runnable onTap){
        p.mid(p.fit(choices[answer],184,-17),180,136,-17,WHITE);
        p.rect(14,119,70,33,10,LILAC);p.mid(action,49,135,-14,BG);
        tap(p,14,119,70,33,onTap);
        p.rect(276,119,70,33,10,swapped?CARD:MINT);
        p.mid(swapped?"Swapped":"Swap",311,135,-13,swapped?DIM:BG);
        if(!swapped)tap(p,276,119,70,33,()->{
            if(swapped)return;
            swapped=true;
            // Old peers never advertise support. Their original six choices remain in sync.
            if(extraReady)applyExtra();
            answer=(answer+ThreadLocalRandom.current().nextInt(1,6))%6;
        });
    }
    void key(Phone p,int k){
        if(phase==GUESS&&interactive(p)&&k>=49&&k<=54)choose(p,k-49);
    }
    void startTurn(Phone p){
        swapped=extraUsed=false;extraReady=!remote;
        phase=remote?MAKE:READY;remaining=90;error="";guess=answer=-1;
        author=!remote||first==(turn==0);
        if(deck.length>0){
            System.arraycopy(deck,turn*6,choices,0,6);
            // Never derive the secret from a shared match seed.
            if(author)answer=ThreadLocalRandom.current().nextInt(6);
            else enqueue("H");
        }
        reset(p);p.ready=false;
    }
    boolean interactive(Phone p){
        return p.arcade.round==this&&p.arcade.active()&&!p.sideChat.active()
            &&p.page.equals("Arcade")&&!p.alarm&&!p.net.incoming;
    }
    void tap(Phone p,int x,int y,int w,int h,Runnable run){
        int t=turn,s=phase;
        p.hit(x,y,w,h,()->{if(t==turn&&s==phase&&interactive(p))run.run();});
    }
    void button(Phone p,String label,int x,int y,int w,int color,Runnable run){
        p.rect(x,y,w,39,13,color);p.mid(label,x+w/2,y+19,-14,BG);tap(p,x,y,w,39,run);
    }
    void enqueue(String payload){
        if(remote&&payload.length()<=124)pending.add(turn+payload);
    }
    void submit(Phone p){
        if(!author||phase!=MAKE||!valid())return;
        clearDraft(p);error="";
        if(remote){publish(p);if(extraUsed)enqueue("N");enqueue("L");phase=GUESS;remaining=36;}
        else phase=PASS;
        p.ready=false;
    }
    void choose(Phone p,int n){
        if(phase!=GUESS||guess>=0||n<0||n>=choices.length||remote&&author)return;
        guess=n;p.ready=false;
        if(remote)enqueue("G"+n);else reveal(p,answer,n);
    }
    void reveal(Phone p,int solution,int pick){
        if(phase==REVEAL)return;
        clearDraft(p);phase=REVEAL;remaining=4;answer=solution;guess=pick;
        if(solution>=0&&pick==solution){hits++;score+=100;}
        if(author)enqueue("R"+(solution+1)+(pick+1));
        p.ready=false;
    }
    void step(Phone p,double dt){
        if(remote){
            if(author&&phase==MAKE)flush(p);
            sendDelay-=dt;
            if(!pending.isEmpty()&&sendDelay<=0){
                p.arcade.send(p,"D:"+pending.remove());sendDelay=.11;
            }
        }
        if(phase==REVEAL){
            remaining-=dt;
            if(remaining<=0&&pending.isEmpty()){
                if(turn==0){turn=1;startTurn(p);}
                else finish(hits>0,hits==2?"Perfect pair":hits==1?"One solved":"Try again");
            }
        }else if(remote){
            remaining=Math.max(0,remaining-dt);
            if(remaining==0&&author){
                if(phase==MAKE&&deck.length>0&&valid())submit(p);
                else reveal(p,phase==MAKE?-1:answer,-1);
            }
        }
    }
    void receive(Phone p,String data){
        if(!remote||done||data==null||data.length()<2||data.length()>125)return;
        int t=data.charAt(0)-'0';
        if(t==1&&turn==0&&phase==REVEAL&&!first)return;
        if(t==1&&turn==0&&phase==REVEAL&&first){turn=1;startTurn(p);}
        if(t!=turn||phase==REVEAL)return;
        String msg=data.substring(1);
        if(author){
            if(phase==MAKE&&deck.length>0&&msg.equals("H"))extraReady=true;
            if(phase==GUESS&&msg.matches("G[0-5]")){
                int idx=msg.charAt(1)-'0';
                if(idx<choices.length)reveal(p,answer,idx);
            }
        }else if(msg.matches("R[0-6][0-6]")){
            int solution=msg.charAt(1)-'1',pick=msg.charAt(2)-'1';
            if(solution>=choices.length||pick>=choices.length)return;
            if(phase==MAKE&&solution==-1&&pick==-1||phase==GUESS&&solution>=0&&(pick==-1||pick==guess))
                reveal(p,solution,pick);
        }else if(phase==MAKE){
            if(deck.length>0&&msg.equals("N"))applyExtra();
            else if(msg.equals("L")){
                if(valid()){phase=GUESS;remaining=36;p.ready=false;}
            }else packet(p,msg);
        }
    }
    void stop(Phone p){clearDraft(p);pending.clear();}
    String hud(){
        String part=phase==READY?"Player "+(turn+1):phase==REVEAL?"Reveal":phase==PASS?"Pass the phone":phase==MAKE?(author?"Your clue":"Their clue"):author&&remote?"Their guess":"Your guess";
        return "Turn "+(turn+1)+"/2   ·   "+part+(remote&&phase!=REVEAL?"   ·   "+(int)Math.ceil(remaining)+"s":"");
    }
    String guide(){
        if(phase==READY)return "Two players  ·  One phone  ·  Two turns";
        if(phase==PASS)return "Keep the answer secret.";
        if(phase==REVEAL)return turn==0?"Swap roles in "+(int)Math.ceil(remaining)+"s":"Results in "+(int)Math.ceil(remaining)+"s";
        if(phase==MAKE)return author?instructions():"Your partner is "+activity()+".";
        return remote&&author?"Waiting for their guess":guess>=0?"Guess sent":"One guess  ·  100 points for a match";
    }
    String submitLabel(){return remote?"Send clue":"Pass phone";}
    void paint(Phone p){
        if(phase==READY){
            p.rect(18,178,324,304,24,CARD);EmojiArt.drawBlock(p.g,turn==0?3:13,180,236,68);
            p.mid("Player "+(turn+1)+" goes "+(turn==0?"first":"next"),180,305,-23,WHITE);
            p.mid("Ask player "+(turn==0?2:1)+" to look away.",180,343,15,DIM);
            button(p,"Create clue",51,402,258,MINT,()->{
                phase=MAKE;
                beginEditing(p);
                p.ready=false;
            });return;
        }
        if(phase==PASS){
            p.rect(18,178,324,304,24,CARD);EmojiArt.drawBlock(p.g,17,180,236,68);
            p.mid("Pass to player "+(turn==0?2:1),180,305,-23,WHITE);
            p.mid("Take the phone before you tap.",180,343,15,DIM);
            button(p,"Show clue",51,402,258,MINT,()->{phase=GUESS;p.ready=false;});return;
        }
        if(phase==MAKE&&author){edit(p);return;}
        if(phase==REVEAL){
            boolean hit=answer>=0&&guess==answer;
            p.rect(16,169,328,323,23,CARD);
            EmojiArt.drawBlock(p.g,hit?18:guess<0?10:7,180,229,72);
            p.mid(hit?"Matched!  +100":guess<0?"Time's up":"So close!",180,300,-26,hit?MINT:CORAL);
            if(answer>=0){
                p.mid(deck.length==0?"THE LIE":"THE ANSWER",180,350,-12,DIM);
                lines(p,choices[answer],180,397,290,17,WHITE);
                if(!hit&&guess>=0)p.mid(p.fit("Guessed  ·  "+choices[guess],291,14),180,443,14,CORAL);
            }else p.mid("No clue this turn",180,370,16,DIM);
            bar(p,42,464,276,remaining/4,hit?MINT:CORAL);return;
        }
        clue(p);
        if(phase==GUESS&&deck.length!=0){
            for(int i=0;i<6;i++){
                int x=14+i%2*169,y=408+i/2*51,n=i;
                boolean mark=i==guess||author&&remote&&answer==i;
                p.rect(x,y,163,44,13,mark?MINT:CARD);
                p.mid(p.fit(choices[i],153,-15),x+81,y+22,-15,mark?BG:WHITE);
                tap(p,x,y,163,44,()->choose(p,n));
            }
        }else if(phase==MAKE){
            p.mid("Your partner is "+activity()+"…",180,480,-16,DIM);
            bar(p,41,516,278,remaining/90,LILAC);
        }
    }
    static List<String> wrap(Phone p,String s,int width,int size){
        var lines=new ArrayList<String>();
        for(int i=0;i<s.length();){
            int j=i;
            while(j<s.length()){
                int k=EmojiArt.next(s,j);
                if(j!=i&&p.width(s.substring(i,k),size)>width)break;
                j=k;
            }
            lines.add(s.substring(i,j));i=j;
        }
        return lines;
    }
    static void lines(Phone p,String s,int cx,int cy,int width,int size,int color){
        var rows=wrap(p,s,width,size);
        int pitch=size+5,yy=cy-(rows.size()-1)*pitch/2;
        for(String row:rows){p.mid(row,cx,yy,size,color);yy+=pitch;}
    }
}

final class DrawGuess extends CreativeRound {
    static final int[] INK={0x222741,0xe7495f,0xfa9e28,0x27b883,0x326af2,0x9b51cd,0xfffdf7};
    static final int W=320,H=228;
    final BufferedImage paper=Display.canvas(W,H);
    int color,weight,px,py,count;
    boolean drawing,inked;
    // Both peers keep a bounded stack at stroke boundaries, including eraser strokes.
    final int[][] undoPixels=new int[6][];
    final int[] undoCount=new int[6];
    final boolean[] undoInk=new boolean[6];
    int head,depth;
    void saveStroke(){
        undoPixels[head]=paper.getRGB(0,0,W,H,undoPixels[head],0,W);
        undoInk[head]=inked;undoCount[head]=count;
        head=(head+1)%6;depth=Math.min(6,depth+1);
    }
    void rewind(){
        if(depth==0)return;
        head=(head+5)%6;depth--;
        paper.setRGB(0,0,W,H,undoPixels[head],0,W);
        count=undoCount[head];inked=undoInk[head];drawing=false;
    }
    void undo(Phone p){
        if(!author||phase!=MAKE||depth==0||pending.size()>6)return;
        if(remote){publish(p);enqueue("U");}
        rewind();
    }
    void key(Phone p,int k){
        super.key(p,k);
        if(!author||phase!=MAKE||!interactive(p)||drawing)return;
        if(k==90||k==259)undo(p);
        if(k>=49&&k<=52)tool=k-49;
    }
    static final String[] TOOLS={"Pen  ›","Line  ›","Box  ›","Oval  ›"};
    int tool,ax,ay,bx,by;
    String[] extra(){return new String[]{"Underwater base","Firefly","Sandcastle","Panda","Water wheel","Sky island",
        "Snow fort","Tree swing","Parachute","Secret door","Shark","Rainbow bridge","Raft","Beehive","Lava lake",
        "Mine tunnel","Crystal cave","Flying pig","Space suit","Snow globe","Black cat","Diving board","Bow and arrow","Tent"};}
    final java.io.ByteArrayOutputStream points=new java.io.ByteArrayOutputStream();
    DrawGuess(){
        super("Snowman","Treasure","Pickaxe","Rocket","Lighthouse","Castle","Cactus","Dragon","Hot air balloon","Volcano",
            "Ice cream","Rain cloud","Pirate ship","Campfire","Dinosaur","Mushroom","Tree house","Bicycle","Pineapple","Octopus",
            "Waterfall","Diamond","Butterfly","Crown","Fishing rod","Sunflower","Cake","Moon","Jellyfish","Watermelon","Penguin",
            "Windmill","Train","Guitar","Bee","Robot","Camera","Torch","Compass","Witch hat","Spider","Rainbow");
    }
    String activity(){return "sketching";}
    String instructions(){return "Tap Pen for shapes. Drag to draw. Z to undo.";}
    void reset(Phone p){tool=color=weight=0;points.reset();clear();}
    void clear(){
        drawing=inked=false;count=head=depth=0;px=py=0;
        var g=paper.createGraphics();g.setColor(new Color(INK[6]));g.fillRect(0,0,W,H);g.dispose();
    }
    boolean valid(){return inked;}
    void stroke(int x,int y,int pen,boolean bold,boolean start){
        if(start)saveStroke();
        int a=x*2,b=y*2;
        var g=paper.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING,RenderingHints.VALUE_ANTIALIAS_ON);
        g.setColor(new Color(INK[pen]));
        g.setStroke(new BasicStroke(pen==6?20:bold?12:5,BasicStroke.CAP_ROUND,BasicStroke.JOIN_ROUND));
        g.drawLine(start?a:px,start?b:py,a,b);g.dispose();
        px=a;py=b;count++;if(pen!=6)inked=true;
    }
    void point(Phone p,int x,int y,boolean start){
        if(!author||phase!=MAKE||!interactive(p)||!drawing||count>=6000)return;
        x=Math.clamp(x-20,0,W-1)/2;y=Math.clamp(y-163,0,H-1)/2;
        if(!start&&x*2==px&&y*2==py)return;
        if(remote){
            if(pending.size()>6){drawing=false;return;}
            points.write(x);points.write(y);points.write(color+weight*8+(start?16:0));
            if(points.size()>=87)flush(p);
        }
        stroke(x,y,color,weight==1,start);
    }
    void down(Phone p,int x,int y){
        if(x<20||x>=340||y<163||y>=391)return;
        if(!author||phase!=MAKE||!interactive(p))return;
        drawing=true;ax=bx=x;ay=by=y;
        if(tool==0)point(p,x,y,true);
    }
    void move(Phone p,int x,int y){
        if(!drawing)return;
        if(tool==0)point(p,x,y,false);
        else {bx=Math.clamp(x,20,339);by=Math.clamp(y,163,390);}
    }
    void up(Phone p,int x,int y){
        // Send ordinary strokes. Remote replay and undo need no shape-specific packets.
        if(drawing&&tool!=0&&y>=30&&count<=5975&&pending.size()<6){
            move(p,x,y);
            if(tool==3){
                for(int i=0;i<=24;i++){
                    double angle=i*Math.PI/12;
                    point(p,(int)Math.round((ax+bx+(bx-ax)*Math.cos(angle))/2),
                        (int)Math.round((ay+by+(by-ay)*Math.sin(angle))/2),i==0);
                }
            }else{
                point(p,ax,ay,true);
                if(tool==2)point(p,bx,ay,false);
                point(p,bx,by,false);
                if(tool==2){point(p,ax,by,false);point(p,ax,ay,false);}
            }
        }
        drawing=false;
    }
    void flush(Phone p){
        if(points.size()>0&&(pending.isEmpty()||points.size()>=87||phase!=MAKE)){
            enqueue("P"+Base64.getUrlEncoder().withoutPadding().encodeToString(points.toByteArray()));points.reset();
        }
    }
    void publish(Phone p){
        drawing=false;
        if(points.size()>0){enqueue("P"+Base64.getUrlEncoder().withoutPadding().encodeToString(points.toByteArray()));points.reset();}
    }
    void packet(Phone p,String data){
        if(data.equals("C")){clear();return;}
        if(data.equals("U")){rewind();return;}
        if(!data.startsWith("P"))return;
        byte[] a;
        try{a=Base64.getUrlDecoder().decode(data.substring(1));}catch(IllegalArgumentException e){return;}
        if(a.length%3!=0||a.length>87||count+a.length/3>6000)return;
        for(int i=0;i<a.length;i+=3){
            int cmd=a[i+2];
            if((a[i]&255)>=W/2||(a[i+1]&255)>=H/2||cmd<0||cmd>30||(cmd&7)>6)return;
        }
        for(int i=0;i<a.length;i+=3){
            int cmd=a[i+2];
            stroke(a[i]&255,a[i+1]&255,cmd&7,(cmd&8)!=0,(cmd&16)!=0);
        }
    }
    void canvas(Phone p,String label){
        p.mid(label,180,137,-19,WHITE);
        p.rect(14,157,332,240,8,CARD);p.g.drawImage(paper,20,163,null);
    }
    void clue(Phone p){canvas(p,phase==MAKE?"Live sketch":author&&remote?"Your drawing":"What is it?");}
    void edit(Phone p){
        canvas(p,"");
        prompt(p,TOOLS[tool],()->{if(!drawing)tool=(tool+1)%TOOLS.length;});
        if(drawing&&tool!=0){
            var g=(java.awt.Graphics2D)p.g.create();
            g.clipRect(20,163,W,H);g.setColor(new Color(INK[color]));
            g.setStroke(new BasicStroke(color==6?20:weight==1?12:5,BasicStroke.CAP_ROUND,BasicStroke.JOIN_ROUND));
            int x=Math.min(ax,bx),y=Math.min(ay,by),w=Math.abs(bx-ax),h=Math.abs(by-ay);
            if(tool==1)g.drawLine(ax,ay,bx,by);
            if(tool==2)g.drawRect(x,y,w,h);
            if(tool==3)g.drawOval(x,y,w,h);
            g.dispose();
        }
        for(int i=0;i<INK.length;i++){
            int x=37+48*i,n=i;
            p.dot(x,427,21,i==color?WHITE:CARD);p.dot(x,427,18,BG);p.dot(x,427,15,INK[i]);
            if(i==6)p.mid("Erase",x,427,-10,BG);
            tap(p,x-22,405,44,44,()->color=n);
        }
        button(p,"Fine",15,460,77,weight==0?MINT:DIM,()->weight=0);
        button(p,"Bold",99,460,77,weight==1?MINT:DIM,()->weight=1);
        button(p,"Undo",183,460,77,depth>0?MINT:DIM,()->undo(p));
        button(p,"Clear",267,460,77,CORAL,()->{points.reset();pending.clear();clear();enqueue("C");});
        button(p,inked?submitLabel():"Start drawing",15,515,329,inked?MINT:DIM,()->submit(p));
    }
}

final class EmojiCharades extends CreativeRound {
    static final String KEYS="0123456789ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz_-!"+pixelKeys();
    static String pixelKeys(){StringBuilder b=new StringBuilder();for(int i=0;i<64;i++)b.append((char)(0xe000+i));return b.toString();}
    String clue="";
    int tab;
    EmojiCharades(){
        super("Movie night","Birthday party","Gold rush","First kiss","Game over","Sweet dreams","Shooting star","Treasure hunt",
            "Hot potato","Cool shades","Best friends","Crying laughing","Fireworks","World champion","Angry bird","Rock star",
            "Lucky duck","Broken heart","Sleepy head","Apple pie","Photo finish","Dance party","Diamond mine","Love at first sight",
            "Night sky","Strong arms","Mind blown","High five","Surprise gift","Snow day","Fire alarm","Victory dance",
            "Zombie attack","Last life","Feeling blue","Rocket launch","Perfect aim","Moon landing","Epic loot","New record");
    }
    int selected=-1;
    String[] extra(){return new String[]{"Monster party","Rain dance","Treasure map","Sleepover","Lucky day","Fire ball",
        "Chicken dinner","First place","Falling in love","Gift shop","Magic potion","Diamond sword","Angry cat","Sunrise",
        "Team spirit","Star player","Full moon","Ghost town","Nightmare","Sad music","Secret admirer","Game night","Gold medal","Food fight"};}
    void reset(Phone p){tab=0;clue="";selected=-1;}
    String activity(){return "picking emoji";}
    String instructions(){return selected<0?"Tap a clue emoji to edit it.":"Pick a replacement or use arrows to move."; }
    boolean valid(){return !clue.isEmpty();}
    void publish(Phone p){
        byte[] ids=new byte[clue.length()];
        for(int i=0;i<ids.length;i++)ids[i]=(byte)KEYS.indexOf(clue.charAt(i));
        enqueue("E"+Base64.getUrlEncoder().withoutPadding().encodeToString(ids));
    }
    void packet(Phone p,String data){
        if(!data.matches("E[0-9A-Za-z_-]{2,8}"))return;
        try{
            byte[] bytes=Base64.getUrlDecoder().decode(data.substring(1));
            StringBuilder value=new StringBuilder();
            for(byte id:bytes){
                if((id&255)>=KEYS.length())return;
                value.append(KEYS.charAt(id&255));
            }
            if(!value.isEmpty())clue=value.toString();
        }catch(IllegalArgumentException ignored){}
    }
    void draw(Phone p,int code,int x,int y,int size){
        if(code<40)EmojiArt.draw(p.g,EmojiArt.CODES[code],x,y,size);
        else EmojiArt.drawBlock(p.g,code-40,x,y,size);
    }
    void strip(Phone p,int y,int size){
        p.rect(14,y-37,332,74,18,CARD);
        if(clue.isEmpty())p.mid(author?"Tap an emoji below":"Waiting for a clue",180,y,16,DIM);
        int spacing=Math.min(size+6,52);
        for(int i=0;i<clue.length();i++){
            int n=i,x=180-spacing*(clue.length()-1)/2+spacing*i;
            if(author&&phase==MAKE){
                if(selected==i)p.rect(x-24,y-27,48,54,11,LILAC);
                tap(p,x-24,y-28,49,56,()->{if(n<clue.length())selected=selected==n?-1:n;});
            }
            draw(p,KEYS.indexOf(clue.charAt(i)),x,y,size);
        }
    }
    void clue(Phone p){
        p.mid(phase==MAKE?"Emoji only":author&&remote?"Your clue":"Name the phrase",180,183,-22,WHITE);
        strip(p,270,Math.min(60,302/Math.max(1,clue.length())));
    }
    void edit(Phone p){
        prompt(p,"Clear",()->{clue="";selected=-1;});strip(p,193,44);
        button(p,"Blocks",15,240,77,tab==0?MINT:DIM,()->tab=0);
        button(p,"Classic",97,240,78,tab==1?MINT:DIM,()->tab=1);
        button(p,tab==2?"Pixels 1/2":tab==3?"Pixels 2/2":"Pixels",180,240,93,tab>=2?MINT:DIM,()->tab=tab==2?3:2);
        button(p,selected<0?"Undo":"Delete",278,240,67,CORAL,this::undo);
        int columns=tab==0?5:8,cell=tab==0?63:41,rows=tab<2?5:4;
        p.rect(14,288,332,213,18,CARD);
        for(int i=0;i<columns*rows;i++){
            int code=tab==0?i+40:tab==1?i:65+(tab-2)*32+i,x=180-cell*columns/2+cell/2+i%columns*cell;
            int pitch=tab>=2?51:41,y=292+pitch/2+i/columns*pitch;
            draw(p,code,x,y,tab==0?38:tab==1?34:32);
            tap(p,x-cell/2,y-pitch/2,cell,pitch,()->pick(code));
        }
        button(p,submitLabel()+"   ·   "+clue.length()+"/6",15,514,330,clue.isEmpty()?DIM:MINT,()->submit(p));
    }
    void pick(int code){
        char symbol=KEYS.charAt(code);
        if(selected>=0){clue=clue.substring(0,selected)+symbol+clue.substring(selected+1);selected=-1;}
        else if(clue.length()<6)clue+=symbol;
    }
    void undo(){
        if(clue.isEmpty())return;
        int index=selected<0?clue.length()-1:selected;
        clue=clue.substring(0,index)+clue.substring(index+1);
        selected=-1;
    }
    void key(Phone p,int key){
        super.key(p,key);
        if(!interactive(p)||!author||phase!=MAKE)return;
        if(selected>=0&&(key==263||key==262)){
            int to=selected+(key==263?-1:1);
            if(to<0||to>=clue.length())return;
            StringBuilder next=new StringBuilder(clue);
            next.setCharAt(to,clue.charAt(selected));next.setCharAt(selected,clue.charAt(to));
            clue=next.toString();selected=to;
        }
        if(key==259)undo();
        if(key==257)submit(p);
    }
}

final class TwoTruths extends CreativeRound {
    static final String PREFIX="party.truth.";
    String activity(){return "writing";}
    String instructions(){return remote?"Only shared statements go to your friend.":"Keep your screen hidden until you pass.";}
    void reset(Phone p){
        Arrays.fill(choices,"");clearDraft(p);
        if(author&&phase==MAKE)beginEditing(p);
    }
    void beginEditing(Phone p){
        if(p.page.equals("Arcade")&&!p.sideChat.active())p.input=PREFIX+0;
    }
    void clearDraft(Phone p){
        for(int i=0;i<3;i++)p.inputs.remove(PREFIX+i);
        if(p.input.startsWith(PREFIX)){p.input="";p.select=false;}
    }
    static boolean clean(String s){
        return !s.isBlank()&&s.length()<=54&&s.getBytes(StandardCharsets.UTF_8).length<=84
            &&s.codePoints().noneMatch(c->Character.isISOControl(c)||Character.getType(c)==Character.FORMAT);
    }
    boolean valid(){
        for(int i=0;i<3;i++){
            if(!clean(choices[i]))return false;
            for(int j=0;j<i;j++)if(choices[i].equalsIgnoreCase(choices[j]))return false;
        }
        return !author||answer>=0;
    }
    void commit(Phone p){
        if(phase!=MAKE||!author)return;
        for(int j=0;j<3;j++){
            choices[j]=p.get(PREFIX+j).strip();
            if(!clean(choices[j])){error="Use 1–54 characters, up to 84 bytes per line.";return;}
        }
        if(answer<0){error="Tap the circle by your lie.";return;}
        if(!valid()){error="Make all three statements different.";return;}
        submit(p);
    }
    void publish(Phone p){
        for(int i=0;i<3;i++)enqueue("T"+i+Base64.getUrlEncoder().withoutPadding()
            .encodeToString(choices[i].getBytes(StandardCharsets.UTF_8)));
    }
    void packet(Phone p,String data){
        if(data.length()<4||data.charAt(0)!='T')return;
        int n=data.charAt(1)-'0';
        if(n<0||n>2)return;
        try{
            byte[] b=Base64.getUrlDecoder().decode(data.substring(2));
            String s=new String(b,StandardCharsets.UTF_8);
            if(clean(s)&&Arrays.equals(b,s.getBytes(StandardCharsets.UTF_8)))choices[n]=s.strip();
        }catch(IllegalArgumentException ignored){}
    }
    void key(Phone p,int k){
        super.key(p,k);
        if(k!=257||!author||phase!=MAKE||!interactive(p))return;
        for(int i=0;i<2;i++)if(p.input.equals(PREFIX+i)){
            p.input=PREFIX+(i+1);p.select=false;return;
        }
        commit(p);
    }
    int topic=ThreadLocalRandom.current().nextInt(10);
    static final String[] TOPICS={"Builds","Pet stories","First night","Close calls","Travel","Hidden skills",
        "Bad trades","Food","Speedruns","Old worlds"};
    void rotate(Phone p){
        String last=p.get(PREFIX+2);
        for(int i=2;i>0;i--)p.inputs.put(PREFIX+i,p.get(PREFIX+(i-1)));
        p.inputs.put(PREFIX+0,last);
        if(answer>=0)answer=(answer+1)%3;
        for(int i=0;i<3;i++)if(p.input.equals(PREFIX+i)){p.input=PREFIX+((i+1)%3);break;}
        p.select=false;
    }
    void edit(Phone p){
        p.mid("Write two truths and a lie",180,132,-19,WHITE);
        button(p,"Idea  ·  "+TOPICS[topic]+"  ›",18,149,212,LILAC,()->topic=(topic+1)%TOPICS.length);
        button(p,"Rotate",239,149,103,MINT,()->rotate(p));
        for(int i=0;i<3;i++){
            int n=i,y=202+i*89;
            boolean lie=answer==i;
            p.text(lie?"LIE":"STATEMENT "+(i+1),65,y,-12,lie?CORAL:DIM);
            p.right(p.get(PREFIX+i).length()+"/54",337,y,12,DIM);
            p.dot(35,y+36,19,lie?CORAL:CARD);p.mid(lie?"×":Integer.toString(i+1),35,y+36,-18,lie?BG:WHITE);
            tap(p,9,y+11,51,49,()->{answer=n;error="";});
            p.field(PREFIX+i,"Type a statement",64,y+15,277);
            // Replace the ordinary field hit with a phase-guarded one.
            p.hits.remove(p.hits.size()-1);
            tap(p,64,y+15,277,42,()->{p.input=PREFIX+n;p.select=false;error="";});
        }
        p.mid(error.isEmpty()?"Tap the circle beside the lie.":error,180,476,14,error.isEmpty()?DIM:CORAL);
        button(p,remote?"Share all three":"Pass phone",15,510,330,MINT,()->commit(p));
    }
    void clue(Phone p){
        if(phase==MAKE){
            EmojiArt.drawBlock(p.g,6,180,263,94);
            p.mid("Which one will be the lie?",180,360,-19,WHITE);return;
        }
        p.mid(author&&remote?"Your statements":"Which one is the lie?",180,147,-21,WHITE);
        for(int i=0;i<3;i++){
            int n=i,y=175+i*126;
            boolean mark=guess==i||remote&&author&&answer==i;
            p.rect(15,y,330,118,16,mark?MINT:CARD);
            p.mid(""+(i+1),39,y+59,-18,mark?BG:MINT);
            lines(p,choices[i],193,y+59,266,15,mark?BG:WHITE);
            tap(p,15,y,330,118,()->choose(p,n));
        }
    }
}
