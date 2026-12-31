package dev.pocket;

import java.util.*;
import javax.sound.sampled.*;
import static dev.pocket.ArcadeHub.*;

/** Simultaneous choices online, concealed hand-offs on a shared phone. */
final class Rather extends ArcadeHub.Round {
    static final String[][] DILEMMAS={
        {"Only travel by minecart","Only travel by boat"},
        {"Every sheep follows you","Every cow steals your bed"},
        {"Your base smells like fish","Your armor squeaks at night"},
        {"Dig with a spoon forever","Fight with a single carrot"},
        {"Live in a glass volcano","Live in an underwater barn"},
        {"Teleport every time you eat","Float every time you sneak"},
        {"Your diamonds turn to dirt","Your builds turn upside down"},
        {"Trade your boots for wings","Trade your sword for a jetpack"},
        {"Only mine in total darkness","Only build during thunderstorms"},
        {"A chicken picks your tools","A pig decides where you spawn"},
        {"Sleep on a cactus","Fish in a bucket of lava"},
        {"Hear every villager's thoughts","Have to sing to open a chest"},
        {"Carry a backpack full of bees","Wear a helmet full of slimes"},
        {"Dig straight down blindfolded","Bridge over lava backwards"},
        {"Get one indestructible pick","Get a fresh diamond every day"},
        {"Lose your entire inventory","Move ten thousand blocks away"}
    };
    static final String[][] BONUS={
        {"Hatch a dragon in your base","Tame a flying whale"},{"Have a pet that can talk","Talk to blocks you mine"},
        {"Your friends hear every step","Your enemies see every jump"},{"Only build above the clouds","Only build under the ocean"},
        {"Dig up a secret city","Find a lost floating island"},{"Build with jelly cubes","Drive a bouncy minecart"},
        {"Share a house with 20 cats","Share a helmet with one bee"},{"Live a day as a chicken","Spend a night as a bat"},
        {"Rain follows you everywhere","Snow falls indoors forever"},{"Every chest is a surprise","Every door is a portal"},
        {"Ride a snail with a rocket","Fly a kite in a thunderstorm"},{"Turn lava into cake","Turn sand into gold"}
    };
    final boolean[] matched=new boolean[5];
    final List<String[]> deck=new ArrayList<>(Arrays.asList(DILEMMAS));
    final int[] theirs={-1,-1,-1,-1,-1};
    boolean remote;int turn,stage,choice=-1,prediction=-1,matches,correct,theirGuess,otherScore;
    double reveal;
    void init(Phone p){remote=!p.arcade.friend.isEmpty();if(!remote)Collections.addAll(deck,BONUS);Collections.shuffle(deck,rng);}
    boolean privateRound(){return true;}
    boolean keepResult(){return true;}
    String hud(){return "Vote "+(turn+1)+" / 5     •     "+matches+" in common";}
    String guide(){return stage==4?"Matching picks earn a shared bonus":stage==2?"Keep your vote secret":"Your guess is worth 100 points";}
    void choose(Phone p,int n){
        if(stage==0){choice=n;stage=1;}
        else if(stage==1){
            prediction=n;stage=2;
            if(remote)p.arcade.send(p,"D:W"+turn+choice+prediction);
        }else if(stage==3){theirs[turn]=n;stage=5;}
        else if(stage==5){theirGuess=n;show();}
    }
    void receive(Phone p,String s){
        if(!remote||!s.matches("W[0-4][01][01]"))return;
        int t=s.charAt(1)-48;
        if(t<turn||t>turn+1||theirs[t]!=-1)return;
        theirs[t]=(s.charAt(2)-48)+2*(s.charAt(3)-48);
    }
    void show(){
        stage=4;reveal=3.2;
        matched[turn]=choice==theirs[turn];
        if(matched[turn]){matches++;score+=25;otherScore+=25;}
        if(prediction==theirs[turn]){correct++;score+=100;}
        if(theirGuess==choice)otherScore+=100;
    }
    void step(Phone p,double dt){
        if(remote&&stage==2&&theirs[turn]>=0){theirGuess=theirs[turn]/2;theirs[turn]%=2;show();}
        if(stage==4&&(reveal-=dt)<=0){
            if(turn==4){
                finish(remote?score>=otherScore:correct>=3,remote?correct+" / 5 predicted":score==otherScore?"Tie game":score>otherScore?"Player 1 wins":"Player 2 wins");
                return;
            }
            turn++;stage=remote?0:6;choice=prediction=-1;
        }
    }
    void key(Phone p,int k){
        if(k==49||k==50)choose(p,k-49);
        if(k==257&&(stage==6||stage==2&&!remote))down(p,180,400);
    }
    void down(Phone p,int x,int y){
        if(stage==2&&!remote||stage==6){if(y>=371&&y<=434)stage=stage==6?0:3;return;}
        if(x<20||x>=340)return;
        if(y>=211&&y<319)choose(p,0);else if(y>=340&&y<448)choose(p,1);
    }
    void paint(Phone p){
        if(stage==2||stage==6){
            ArcadeArt.gem(p,180,203,28,GOLD);
            p.mid(stage==2?"Picks locked":"New dilemma",180,280,-26,WHITE);
            p.mid(remote?"Waiting for your friend…":stage==6?"Pass to Player 1":"Pass to Player 2",180,323,17,DIM);
            if(!remote){p.rect(45,371,270,63,19,0x99ebdf);p.mid("I'm ready",180,402,-19,BG);}return;
        }
        String who=remote?"You":(stage==3||stage==5)?"Player 2":"Player 1";
        p.mid(stage==4?"The reveal":who,180,144,-16,GOLD);
        p.mid(stage==4?choice==theirs[turn]?"Same pick! +25":"Split vote":stage==1||stage==5?"What will they pick?":"Would you rather…",180,178,-22,WHITE);
        for(int n=0;n<2;n++){
            int y=211+129*n,c=n==0?0x89d6ff:0xffa386;
            p.rect(20,y,320,108,21,c);
            p.mid(n==0?"A":"B",180,y+23,-16,BG);
            p.mid(p.fit(deck.get(turn)[n],302,-17),180,y+54,-17,BG);
            if(stage==4){
                String tag=choice==n&&theirs[turn]==n?"Both":choice==n?(remote?"You":"Player 1"):theirs[turn]==n?(remote?"Friend":"Player 2"):"";
                p.mid(tag,180,y+84,-14,BG);
            }else if(stage==1&&choice==n||stage==5&&theirs[turn]==n)p.mid("Your pick",180,y+84,-14,BG);
        }
        if(stage==4){
            String a=remote?"You":"P1",b=remote?"Friend":"P2";
            p.mid(a+" guessed "+(prediction==0?"A":"B")+"    •    "+b+" guessed "+(theirGuess==0?"A":"B"),180,469,-14,DIM);
            p.mid(remote?(prediction==theirs[turn]?"You predicted it! +100":"Wrong prediction"):"P1  "+score+"     •     P2  "+otherScore,180,496,-18,WHITE);
            bar(p,44,534,272,reveal/3.2,GOLD);
        }else{
            p.mid("Tap a card or press 1 / 2",180,485,16,DIM);
            p.text("Same pick",38,526,14,DIM);
            for(int i=0;i<5;i++)p.dot(153+i*36,526,11,i>=turn?CARD:matched[i]?0x67e8cd:0xff947a);
        }
    }
}

/** Shared deck, independent answers and streaks. */
abstract class QuickQuiz extends ArcadeHub.Round {
    final List<Integer> order=new ArrayList<>();
    int index,streak,pick=-1,answer,correct,reward;
    int[] trail=new int[8];
    double left,reveal;
    boolean solo;
    void init(Phone p){
        // Both peers must shuffle the same pool when playing an older client.
        solo=p.arcade.friend.isEmpty();
        for(int i=0;i<count();i++)order.add(i);
        Collections.shuffle(order,rng);next(p);
    }
    abstract int count();
    abstract void question(Phone p,int id);
    abstract String solution();
    void next(Phone p){left=15;pick=-1;reveal=0;question(p,order.get(index));}
    void choose(int n){
        if(reveal>0||done)return;
        pick=n;reveal=2.4;
        reward=n==answer?100+Math.min(5,streak)*20:0;
        if(this instanceof SoundRound s&&s.assisted)reward/=2;
        trail[index]=reward>0?1:-1;
        if(n==answer){score+=reward;streak++;correct++;}else streak=0;
    }
    void step(Phone p,double dt){
        if(reveal>0){
            if((reveal-=dt)<=0){
                if(index==7){finish(correct>=5,correct+" / 8 correct");stop(p);}
                else{index++;next(p);}
            }
        }else if((left-=dt)<=0)choose(-2);
    }
    String hud(){return "Round "+(index+1)+" / 8     •     Streak "+streak;}
    String guide(){return this instanceof SoundRound?"Space to play   /   1-4 to answer":"1 Real    2 Bluff  •  Correct streaks earn extra";}
    void key(Phone p,int k){
        if(k>=49&&k<(this instanceof Bluff?51:53))choose(k-49);
        if(k==32&&this instanceof SoundRound sound)sound.play(p);
    }
    void timer(Phone p){
        for(int i=0;i<8;i++)p.rect(25+39*i,139,36,5,2,trail[i]>0?0x62e7ba:trail[i]<0?0xff897d:i==index?WHITE:CARD);
        bar(p,24,126,312,reveal>0?reveal/2.4:left/15,reveal>0?GOLD:left<4?0xff726e:0x67e8cd);
        if(reveal>0){
            p.mid(pick==answer?"Correct!   +"+reward:pick<0?"Time's up":"Not quite",180,505,-19,pick==answer?0x7dffcc:0xff9885);
            int size=p.width(solution(),14)>330?12:14;
            p.mid(p.fit(solution(),330,size),180,536,size,WHITE);
        }else if(this instanceof SoundRound s&&!s.usedHint){
            p.mid((int)Math.ceil(left)+" s",56,523,-16,DIM);
            p.rect(93,501,244,44,13,0xc8adff);
            p.mid("50 / 50   ·   Half points   [H]",215,523,-15,BG);
        }else p.mid((int)Math.ceil(left)+" seconds",180,526,14,DIM);
    }
}
final class Bluff extends QuickQuiz {
    // Output, correct inputs, plausible substitution. Shared vanilla recipes on all three targets.
    static final String[][] CARDS={
        {"Spyglass","1 amethyst shard + 2 copper ingots","1 glass pane + 2 copper ingots"},
        {"Scaffolding × 6","6 bamboo + 1 string","6 bamboo + 1 slimeball"},
        {"Daylight detector","3 glass + 3 quartz + 3 wooden slabs","3 glass + 3 redstone + 3 wooden slabs"},
        {"Hopper","5 iron ingots + 1 chest","5 iron ingots + 1 barrel"},
        {"Comparator","3 redstone torches + 1 quartz + 3 stone","3 redstone torches + 1 diamond + 3 stone"},
        {"Fermented spider eye","1 spider eye + 1 brown mushroom + 1 sugar","1 spider eye + 1 red mushroom + 1 sugar"},
        {"Target","4 redstone + 1 hay bale","4 redstone + 1 white wool"},
        {"Observer","6 cobblestone + 2 redstone + 1 quartz","6 cobblestone + 2 redstone + 1 glass"},
        {"Note block","8 planks + 1 redstone","8 planks + 1 diamond"},
        {"Lectern","4 wooden slabs + 1 bookshelf","4 wooden slabs + 1 book"},
        {"Clock","4 gold ingots + 1 redstone","4 gold ingots + 1 quartz"},
        {"Dispenser","7 cobblestone + 1 bow + 1 redstone","7 cobblestone + 1 crossbow + 1 redstone"},
        {"Armor stand","6 sticks + 1 smooth stone slab","6 sticks + 1 oak slab"},
        {"Ender chest","8 obsidian + 1 eye of ender","8 obsidian + 1 ender pearl"},
        {"Tripwire hooks × 2","1 iron ingot + 1 stick + 1 plank","1 iron ingot + 1 string + 1 plank"},
        {"Lightning rod","3 copper ingots","3 iron ingots"},
        {"Piston","3 planks + 4 cobblestone + 1 iron ingot + 1 redstone","3 planks + 4 stone + 1 iron ingot + 1 redstone"},
        {"Rails × 16","6 iron ingots + 1 stick","6 iron ingots + 1 redstone"},
        {"Golden apple","8 gold ingots + 1 apple","8 gold nuggets + 1 apple"},
        {"Book","3 paper + 1 leather","3 paper + 1 string"},
        {"Jukebox","8 planks + 1 diamond","8 planks + 1 emerald"},
        {"Beacon","5 glass + 3 obsidian + 1 nether star","5 glass + 3 obsidian + 1 end crystal"},
        {"Compass","4 iron ingots + 1 redstone","4 copper ingots + 1 redstone"},
        {"Cake","3 milk buckets + 2 sugar + 1 egg + 3 wheat","3 milk buckets + 2 sugar + 1 egg + 3 bread"},
        {"Painting","8 sticks + 1 wool","8 sticks + 1 paper"},
        {"End crystal","7 glass + 1 eye of ender + 1 ghast tear","7 glass + 1 eye of ender + 1 diamond"}
    };
    String[] card;
    int count(){return solo?CARDS.length:18;}
    void question(Phone p,int id){card=CARDS[id];answer=rng.nextInt(2);}
    String solution(){return card[1];}
    void paint(Phone p){
        timer(p);
        p.mid("CAN YOU CRAFT THIS?",180,164,-14,GOLD);
        p.mid(card[0],180,198,-23,WHITE);
        String[] parts=card[answer+1].split(" [+] ");
        int y=228;
        String[] recipe=card[1].split(" [+] ");
        for(int n=0;n<parts.length;n++){
            boolean changed=reveal>0&&!parts[n].equals(recipe[n]);
            int tint=reveal==0?GOLD:changed?0xff9885:0x62e7ba;
            p.rect(37,y,286,34,10,changed?0x692f47:CARD);p.rect(48,y+10,13,13,3,tint);
            String ingredient=changed?parts[n]+"  →  "+recipe[n]:parts[n];
            p.text(ingredient,74,y+17,p.width(ingredient,15)>239?12:15,WHITE);y+=39;
        }
        for(int i=0;i<2;i++){
            int x=19+i*166;
            p.rect(x,401,156,66,17,reveal>0?(i==answer?0x62e7ba:0x655575):i==0?0x86e8cd:0xff947a);
            p.mid(i==0?"Real":"Bluff",x+78,434,-19,BG);
        }
    }
    void down(Phone p,int x,int y){if(y>=401&&y<467&&x>=19&&x<341)choose(x<180?0:1);}
}

final class SoundRound extends QuickQuiz {
    static final String[] LABELS={"Glass shatter","Wood chopping","Lava bubbling","Iron anvil","Rain on leaves","Chest creak","Sand falling","Explosion","Ice cracking","Loose gravel","Arrow flying","Water splash","Minecart clatter","Magic portal","Thunder","Bouncing slime"};
    int[] peaks;
    boolean usedHint,assisted;
    int keep;
    void hint(){
        if(done||usedHint||reveal>0)return;
        assisted=usedHint=true;
        // Hints must not consume the shared deck's random stream.
        keep=(answer+1+java.util.concurrent.ThreadLocalRandom.current().nextInt(3))%4;
    }
    boolean removed(int n){return assisted&&n>=0&&n!=answer&&n!=keep;}
    void choose(int n){if(!removed(n))super.choose(n);}
    void key(Phone p,int k){if(k==72)hint();else super.key(p,k);}
    int[] options=new int[4];int effect;
    private volatile int sequence;
    private volatile SourceDataLine playing;
    volatile String status="";
    double played=-3;
    int count(){return solo?LABELS.length:12;}
    String solution(){return LABELS[effect];}
    void question(Phone p,int id){
        stop(p);status="";effect=id;peaks=null;assisted=false;answer=rng.nextInt(4);
        for(int i=0;i<4;i++){
            if(i==answer){options[i]=id;continue;}
            outer:while(true){
                int n=rng.nextInt(count());if(n==id)continue;
                for(int j=0;j<i;j++)if(options[j]==n)continue outer;
                options[i]=n;break;
            }
        }
        played=-3;
    }
    static double pulse(double t,double hz,double decay){
        return t<0?0:Math.sin(t*hz*6.283185307)*Math.exp(-t*decay);
    }
    /** Independent synthetic foley, deterministic per effect. 16-bit mono PCM. */
    static byte[] pcm(int kind,double volume){
        int rate=22050;byte[] out=new byte[rate*3];
        Random noise=new Random(813+kind);double lp=0,prev=0;
        for(int i=0;i<out.length/2;i++){
            double t=(double)i/rate,n=noise.nextDouble()*2-1;
            lp=.91*lp+.09*n;double high=n-prev;prev=n;
            double sample=0;
            switch(kind){
                case 0 -> {sample=high*Math.exp(-t*22);for(int k=0;k<12;k++)sample+=.35*pulse(t-k*k*.004,1660+(k*1123)%4800,8+k);}
                case 1 -> {double a=t%.43;sample=1.3*pulse(a,164,23)+n*.7*Math.exp(-a*55)+.3*pulse(a,411,36);}
                case 2 -> {for(int k=0;k<9;k++){double a=t-k*.15-.055*Math.sin(k*8);if(a>=0)sample+=Math.sin(a*(360+k*73+3900*a))*Math.exp(-a*20);}sample+=lp*.6;}
                case 3 -> sample=(pulse(t,977,2.8)+.5*pulse(t,2603,3.3)+.46*pulse(t,3809,4.5)+high*Math.exp(-t*80));
                case 4 -> sample=.25*n+lp*.8+(noise.nextDouble()<.004?1.6:0);
                case 5 -> sample=(Math.sin(900*t+410*t*t+3*Math.sin(59*t))+.36*Math.sin(2699*t+1170*t*t))*Math.max(0,Math.sin(3*t))*(.58+.34*Math.sin(76*t))+pulse(t-1.19,140,18);
                case 6 -> sample=(high*.23+lp)*Math.max(0,Math.sin(t*2.2))*(1+.2*Math.sin(13*t));
                case 7 -> sample=(lp*5+n*.5+Math.sin(640*t/(1+5*t))*.55)*Math.exp(-3.1*t);
                case 8 -> {for(int k=0;k<4;k++){double a=t-.15*k*k;if(a>=0)sample+=(high+Math.sin(a*(3900-18000*a)))*Math.exp(-a*55);}}
                case 9 -> sample=(n*.45+lp*1.1)*Math.pow(.5+.5*Math.sin(38*t+7*Math.sin(7*t)),4)+.4*pulse(t%.19,480,60);
                case 10 -> sample=(Math.sin(t*(8100-2600*t))*.36+high*.3)*Math.exp(-20*(t-.52)*(t-.52))+pulse(t-.88,92,26);
                case 11 -> sample=(lp*3+n*.35)*Math.exp(-4*t)+.42*pulse(t-.19,460,17)+.37*pulse(t-.32,721,22)+.35*pulse(t-.46,536,12);
                case 12 -> {double a=t%.23;sample=lp*.9+pulse(a,262,38)+.73*pulse(a-.064,415,45)+high*.29*Math.exp(-a*15);}
                case 13 -> sample=Math.sin(450*t+6*Math.sin(31*t))*.47+.28*Math.sin(944*t+36*t*t)+lp*(1+Math.sin(t*16));
                case 14 -> sample=(lp*4+n*.13)*(.27+Math.exp(-t*8)+.67*Math.exp(-Math.pow(t-.52,2)*31))+.65*pulse(t,49,1.2);
                case 15 -> {double a=t%.44;sample=Math.sin(a*(2500-4250*a))*Math.exp(-a*8)+lp*2*Math.exp(-a*25);}
            }
            int v=(int)(15000*Math.tanh(sample)*Math.clamp(volume,0,1)*Math.min(1,(1.5-t)*20));
            out[2*i]=(byte)v;out[2*i+1]=(byte)(v>>8);
        }
        return out;
    }
    void stop(Phone p){
        sequence++;SourceDataLine old=playing;playing=null;
        if(old!=null)Thread.startVirtualThread(()->{old.stop();old.flush();old.close();});
    }
    void play(Phone p){
        if(time-played<.35)return;
        stop(p);int ticket=sequence,id=effect;int level=p.volume;
        if(level<=0){status="Turn up Pocket volume";return;}
        played=time;status="";
        if(peaks==null){
            peaks=new int[37];
            byte[] wave=pcm(id,1);
            for(int i=0;i<wave.length;i+=2){
                int col=i*peaks.length/wave.length;
                int sample=(wave[i]&255)|(wave[i+1]<<8);
                peaks[col]=Math.max(peaks[col],Math.abs(sample));
            }
        }
        Thread.startVirtualThread(()->{
            try{
                var format=new AudioFormat(22050,16,1,true,false);
                byte[] audio=pcm(id,level/4.);
                try(SourceDataLine line=AudioSystem.getSourceDataLine(format)){
                    if(ticket!=sequence)return;
                    line.open(format,4096);playing=line;if(ticket!=sequence)return;
                    line.start();
                    for(int at=0;at<audio.length&&ticket==sequence;){
                        int n=line.write(audio,at,Math.min(2048,audio.length-at));if(n<=0)break;at+=n;
                    }
                    if(ticket==sequence)line.drain();
                }
            }catch(Exception e){if(ticket==sequence)status="No audio output available";}
            finally{if(ticket==sequence)playing=null;}
        });
    }
    void paint(Phone p){
        timer(p);
        p.rect(24,154,312,139,20,CARD);
        for(int j=0;j<37;j++){
            int h=peaks==null?4+(int)(7*Math.abs(Math.sin(time*3+j*.37))):3+peaks[j]/510;
            p.rect(53+j*7,201-h,4,h*2,2,peaks!=null&&j<(time-played)*37/1.5?0x75ebae:0x647793);
        }
        if(status.isEmpty()){
            String label=played<0?"Play sound":"Replay sound";
            int left=188-p.width(label,-17)/2-18;
            p.g.setColor(new java.awt.Color(0x75ebae));
            p.g.fillPolygon(new int[]{left,left+11,left},new int[]{257,264,271},3);
            p.mid(label,188,264,-17,WHITE);
        }else p.mid(status,180,264,-17,WHITE);
        for(int i=0;i<4;i++){
            int x=18+166*(i%2),y=313+i/2*84;
            if(removed(i)){p.mid("—",x+78,y+36,-18,DIM);continue;}
            p.rect(x,y,156,72,16,reveal>0&&answer==i?0x206653:reveal>0&&pick==i?0x913d56:CARD);
            p.mid(p.fit(LABELS[options[i]],144,-15),x+78,y+36,-15,WHITE);
        }
    }
    void down(Phone p,int x,int y){
        if(y>=501&&y<545&&x>=93&&x<337)hint();
        else if(y>=154&&y<293)play(p);
        else if(y>=313&&y<469&&x>=18&&x<340)choose((y>=397?2:0)+(x>=184?1:0));
    }
}
