package dev.pocket;

import java.awt.*;
import java.util.ArrayList;
import java.util.Arrays;
import static dev.pocket.ArcadeHub.*;
import static java.lang.Math.*;

/** Both phones see their player in blue at the bottom. Only the host resolves contacts. */
abstract class CourtMatch extends ArcadeHub.Round {
    static final int BLUE=0x52e0ff, RED=0xff6477, TOP=138, LEFT=24, RIGHT=336;
    final boolean ice;
    final int bottom,mid,radius;
    final double[] px={180,180},py=new double[2],tx={180,180},ty=new double[2];
    final double[] dx=new double[2],dy=new double[2],kick=new double[2],cool=new double[2];
    double x=180,y,vx,vy,rest,serve=.8,next,clock=90;
    double aimX=180,aimY,updateAt,goalAt=-10;
    int rival,seq,received,kickId,lastKick;
    boolean multi,host,touch,goalForUs;
    // Sample at fixed simulation intervals. History follows wall rebounds on either phone.
    final double[] trailX=new double[8],trailY=new double[8];
    int samples;
    double nextSample;

    CourtMatch(boolean hockey){
        ice=hockey;bottom=ice?544:502;mid=(TOP+bottom)/2;radius=ice?20:15;
        lineUp();
    }
    void lineUp(){
        x=aimX=180;y=aimY=mid;vx=vy=rest=0;
        samples=0;nextSample=time;
        for(int i=0;i<2;i++){
            px[i]=tx[i]=180;py[i]=ty[i]=i==0?bottom-52:TOP+52;
            dx[i]=dy[i]=kick[i]=cool[i]=0;
        }
    }
    void init(Phone p){
        String friend=p.arcade.friend;
        multi=!friend.isEmpty();
        host=!multi||p.arcade.host(p);
    }
    String hud(){return "You  "+score+"    "+(multi?"Rival":"CPU")+"  "+rival+"     "+(int)ceil(clock)+"s";}
    String guide(){return ice?"Drag to defend  •  Space to smash":"Drag to move  •  Kick toward the top goal";}
    void target(int i,double a,double b){
        tx[i]=max(LEFT+radius,min(RIGHT-radius,a));
        ty[i]=max(ice&&i==0?mid+radius:TOP+radius,min(ice&&i==1?mid-radius:bottom-radius,b));
    }
    void shoot(int i){
        if(cool[i]<=0&&serve<=0){
            kick[i]=ice?.42:.24;cool[i]=ice?3.5:.78;
            if(i==0&&!host)kickId++;
        }
    }
    void down(Phone p,int a,int b){
        if(ice&&a>=26&&a<=116&&b>=114&&b<=138){shoot(0);return;}
        if(!ice&&b>bottom){
            if(a>=64&&a<296&&b>=521&&b<567)shoot(0);
            touch=false;return;
        }
        touch=true;target(0,a,b);
    }
    void move(Phone p,int a,int b){if(touch)target(0,a,b);}
    void up(Phone p,int a,int b){touch=false;}
    void key(Phone p,int k){
        switch(k){
            case 263,65->target(0,tx[0]-31,ty[0]);
            case 262,68->target(0,tx[0]+31,ty[0]);
            case 264,83->target(0,tx[0],ty[0]+31);
            case 265,87->target(0,tx[0],ty[0]-31);
            case 32,257->shoot(0);
        }
    }
    void travel(int i,double dt){
        double a=tx[i]-px[i],b=ty[i]-py[i],d=hypot(a,b);
        double speed=ice?625:255;
        if(i==1&&!multi){
            // Let a struggling player recover, but increase the pressure when ahead.
            int lead=max(-2,min(2,score-rival));
            speed=ice?222+lead*28:151+lead*19;
        }
        double m=d==0?0:min(1/dt,speed/d);
        dx[i]=a*m;dy[i]=b*m;px[i]+=dx[i]*dt;py[i]+=dy[i]*dt;
    }
    void separate(){
        if(ice)return;
        double a=px[0]-px[1],b=py[0]-py[1],d=hypot(a,b);
        if(d>=radius*2)return;
        if(d<.001){a=0;b=1;}else{a/=d;b/=d;}
        // Rotate the same correction on both devices, including at the touchlines.
        double cx=max(LEFT+radius+abs(a)*radius,min(RIGHT-radius-abs(a)*radius,(px[0]+px[1])*.5));
        double cy=max(TOP+radius+abs(b)*radius,min(bottom-radius-abs(b)*radius,(py[0]+py[1])*.5));
        px[0]=cx+a*radius;px[1]=cx-a*radius;
        py[0]=cy+b*radius;py[1]=cy-b*radius;
    }
    void bot(){
        if(ice){
            double lead=vy<0?min(.42,max(0,(y-205)/-vy)):0;
            double predicted=x+vx*lead;
            if(predicted<35)predicted=70-predicted;
            if(predicted>325)predicted=650-predicted;
            target(1,predicted+14*sin(3*time),y<mid&&vy>-115?y+13:198);
        }else{
            // Recover goal-side of the ball when beaten, then line up a shot.
            boolean beaten=y<py[1]-9;
            double aim=max(-22,min(22,(180-x)*.23));
            if(beaten)aim=x>px[1]?29:-29;
            target(1,x-aim+9*sin(time*2.5),y-(beaten?48:21));
            if(hypot(px[1]-x,py[1]-y)<44&&y>=py[1])shoot(1);
        }
    }
    double kickX(int i){return max(-300,min(300,(x-px[i])*8+(180-x)*.72));}
    void contact(Phone p,int i){
        double a=x-px[i],b=y-py[i],d=hypot(a,b);
        if(ice&&kick[i]>0&&d<radius+15&&(i==0?b<0:b>0)){
            // Contact window on the host; offsets select a straight or angled smash.
            kick[i]=0;
            vx=max(-425,min(425,a*14));vy=i==0?-560:560;
            p.ping(1);return;
        }
        if(!ice&&kick[i]>0&&d<53){
            kick[i]=0;
            vx=kickX(i);vy=i==0?-436:436;
            p.ping(1);return;
        }
        if(d>=radius+10)return;
        if(d<.01){a=0;b=i==0?-1:1;d=1;}
        a/=d;b/=d;
        x=px[i]+a*(radius+10);y=py[i]+b*(radius+10);
        double closing=(dx[i]-vx)*a+(dy[i]-vy)*b;
        if(closing<=0)return;
        double impulse=closing*(ice?1.92:1.34);
        vx+=a*impulse;vy+=b*impulse;
        if(closing>80)p.ping(1);
    }
    void goal(Phone p,boolean mine){
        if(mine)score++;else rival++;
        goalAt=time;goalForUs=mine;p.ping(mine?2:3);
        lineUp();serve=1.25;
    }
    void physics(Phone p,double dt){
        if(serve>0){
            serve=max(0,serve-dt);
            if(serve==0){vx=(rng.nextDouble()-.5)*150;vy=(score+rival)%2==0?168:-168;}
            return;
        }
        x+=vx*dt;y+=vy*dt;
        contact(p,0);contact(p,1);
        double speed=hypot(vx,vy),drag=min(exp(-(ice?.12:1.04)*dt),(ice?610:495)/max(1,speed));
        vx*=drag;vy*=drag;
        if(x<LEFT+10||x>RIGHT-10){
            x=max(LEFT+10,min(RIGHT-10,x));vx=copySign(abs(vx)*.95,180-x);
        }
        if(y<TOP+10||y>bottom-10){
            if(abs(x-180)<(ice?47:55)){goal(p,y<mid);return;}
            y=max(TOP+10,min(bottom-10,y));vy=copySign(abs(vy)*.9,mid-y);
        }
        rest=speed<28||ice&&abs(vy)<12?rest+dt:0;
        if(rest>1.35){
            vx=copySign(104,180-x);vy=copySign(156,mid-y);rest=0;
        }
    }
    // Packets contain integers only. Never accept remote scores or puck positions from a guest.
    String packet(){
        if(!host)return "I,"+(++seq)+","+r(tx[0])+","+r(ty[0])+","+kickId;
        return "S,"+(++seq)+","+r(px[0])+","+r(py[0])+","+r(px[1])+","+r(py[1])+","+
            r(x)+","+r(y)+","+r(vx)+","+r(vy)+","+score+","+rival+","+(int)ceil(clock*100)+","+r(serve*100);
    }
    void receive(Phone p,String s){
        if(!multi||done||s.length()>125||!s.startsWith(host?"I,":"S,"))return;
        String[] parts=s.split(",",-1);
        if(parts.length!=(host?5:14))return;
        int[] v=new int[parts.length];
        try{
            for(int i=1;i<v.length;i++)v[i]=Integer.parseInt(parts[i]);
        }catch(NumberFormatException bad){return;}
        if(v[1]<=received||v[1]>5000)return;
        for(int i=2;i<(host?4:8);i+=2)
            if(v[i]<LEFT||v[i]>RIGHT||v[i+1]<TOP||v[i+1]>bottom)return;
        if(host){
            if(v[4]<lastKick||v[4]>200)return;
            received=v[1];target(1,360-v[2],2*mid-v[3]);
            if(v[4]>lastKick){lastKick=v[4];shoot(1);}
            return;
        }
        if(v[8]<-620||v[8]>620||v[9]<-620||v[9]>620||
            v[10]<rival||v[11]<score||v[10]>5||v[11]>5||v[12]<0||v[12]>9000||v[13]<0||v[13]>130)return;
        received=v[1];
        if(v[10]!=rival||v[11]!=score)goal(p,v[11]>score);
        rival=v[10];score=v[11];clock=v[12]*.01;serve=v[13]*.01;
        target(1,360-v[2],2*mid-v[3]);
        aimX=360-v[6];aimY=2*mid-v[7];vx=-v[8];vy=-v[9];updateAt=time;
        if(score>=5||rival>=5||clock<=0)settle();
    }
    boolean keepResult(){return true;}
    void settle(){finish(score>rival,(score==rival?"Draw":score>rival?"Victory":"Defeat")+"   "+score+" – "+rival);}
    void step(Phone p,double dt){
        if(time>=nextSample&&serve<=0){
            trailX[samples%8]=x;trailY[samples%8]=y;samples++;nextSample=time+.022;
        }
        for(int i=0;i<2;i++){kick[i]=max(0,kick[i]-dt);cool[i]=max(0,cool[i]-dt);}
        if(host){
            if(score<5&&rival<5&&clock>0){
                if(!multi&&serve<=0)bot();
                travel(0,dt);travel(1,dt);separate();
                physics(p,dt);clock=max(0,clock-dt);
            }
            if(score>=5||rival>=5||clock<=0){
                if(!multi||time>=next){
                    if(multi)p.arcade.send(p,"D:"+packet());
                    settle();
                }
                return;
            }
        }else{
            travel(0,dt);travel(1,dt);separate();
            double lead=min(.09,time-updateAt),blend=1-exp(-dt*30);
            x+=(max(34,min(326,aimX+vx*lead))-x)*blend;
            y+=(max(TOP+10,min(bottom-10,aimY+vy*lead))-y)*blend;
        }
        if(multi&&time>=next){next=time+.10;p.arcade.send(p,"D:"+packet());}
    }
    void paint(Phone p){
        int mark=ice?0x6badd7:0x8cd3ae;
        p.rect(11,119,338,bottom-96,22,ice?0x367ea9:0x155248);
        p.rect(22,TOP-2,316,bottom-TOP+4,12,mark);
        p.rect(24,TOP,312,bottom-TOP,10,ice?0xdff6ff:0x28845d);
        if(!ice)for(int i=0;i<4;i++)p.tint(25,TOP+46*i*2,310,45,4,WHITE,16);
        Graphics2D g=(Graphics2D)p.g.create();
        g.setColor(new Color(mark));g.setStroke(new BasicStroke(2));
        g.drawOval(128,mid-52,104,104);g.drawLine(24,mid,336,mid);
        for(int i=0;i<2;i++){
            int y=i==0?bottom:TOP;
            if(ice){
                g.drawArc(114,y-66,132,132,i==0?0:180,180);
                for(int a:new int[]{84,276})g.drawOval(a-24,y+(i==0?-118:70),48,48);
            }else g.drawRect(92,i==0?bottom-68:TOP,176,68);
            int half=ice?52:60;
            p.rect(180-half,y-5,half*2,10,4,i==0?BLUE:RED);
            for(int j=-4;j<=4;j++)p.rect(179+j*11,y-4,2,8,0,WHITE);
        }
        g.dispose();p.dot(180,mid,4,mark);
        if(serve<=0){
            for(int n=min(samples,8);n>0;n--){
                int j=(samples-n)%8,size=18-n*2;
                p.tint(r(trailX[j])-size/2,r(trailY[j])-size/2,size,size,size,ice?0x2166a1:WHITE,110-n*11);
            }
            if(hypot(tx[0]-px[0],ty[0]-py[0])>14){
                p.tint(r(tx[0])-10,r(ty[0])-10,20,20,20,0x125796,90);
                p.dot(r(tx[0]),r(ty[0]),4,BLUE);
            }
            if(!ice&&cool[0]<=0&&hypot(x-px[0],y-py[0])<53){
                // Preview the angle of a Space kick, including one bank.
                double slope=kickX(0)/436;
                for(int j=21;j<=145&&y-j>TOP;j+=9){
                    double u=x+slope*j;
                    if(u<34)u=34+.95*(34-u);
                    if(u>326)u=326-.95*(u-326);
                    p.dot(r(u),r(y)-j,2,GOLD);
                }
            }
        }
        for(int i=1;i>=0;i--){
            int a=r(px[i]),b=r(py[i]),c=i==0?BLUE:RED;
            if(kick[i]>0)p.dot(a,b,24,GOLD);
            p.dot(a,b+3,radius+1,BG);p.dot(a,b,radius,c);p.dot(a,b,radius-5,BG);
            if(ice)p.dot(a,b-2,radius-9,c);else p.mid(i==0?"9":"7",a,b,-13,WHITE);
        }
        int a=r(x),b=r(y);
        p.dot(a,b+2,11,0x193547);p.dot(a,b,10,ice?BG:WHITE);p.dot(a,b,5,ice?0x456685:BG);
        if(!ice){
            for(int i=0;i<5;i++)p.dot(a+r(9*cos(i*1.257)),b+r(9*sin(i*1.257)),2,BG);
            p.rect(64,525,232,37,15,cool[0]>0?CARD:GOLD);
            if(cool[0]>0)p.rect(76,555,r(208*(1-cool[0]/.78)),3,1,GOLD);
            p.mid(cool[0]>0?"Charging…":serve>0?"Get ready":hypot(x-px[0],y-py[0])<53?"KICK NOW   •   Space":"KICK   •   Move closer",180,543,-15,cool[0]>0?DIM:BG);
        }
        if(!ice&&serve<=0&&cool[0]<=0&&hypot(x-px[0],y-py[0])<53){
            Graphics2D ring=(Graphics2D)p.g.create();
            ring.setStroke(new BasicStroke(2));ring.setColor(new Color(GOLD));
            ring.drawOval(a-15,b-15,30,30);ring.dispose();
        }
        if(ice){
            p.rect(26,115,90,21,9,cool[0]>0||serve>0?CARD:GOLD);
            p.mid(kick[0]>0?"Armed":cool[0]>0?"Smash  "+(int)ceil(cool[0])+"s":"SMASH",71,125,-12,cool[0]>0||serve>0?WHITE:BG);
        }
        if(serve>0){
            if(time-goalAt<1.4){
                int color=goalForUs?BLUE:RED;
                for(int i=0;i<24;i++){
                    double phase=time-goalAt,k=i*2.4,dist=36+phase*(66+i%5*13);
                    int cx=r(180+dist*cos(k)),cy=r(mid+dist*sin(k)+phase*phase*39);
                    if(cx>25&&cx<330&&cy>TOP&&cy<bottom)p.rect(cx,cy,4,7,1,i%3==0?GOLD:color);
                }
            }
            p.rect(87,mid-25,186,50,18,BG);
            p.mid(time-goalAt<1.4?(goalForUs?"Your goal!":"Rival scores"):"You are blue",180,mid,-18,WHITE);
            p.rect(107,mid+16,r(146*(1-serve/(time-goalAt<1.4?1.25:.8))),3,1,BLUE);
        }
    }
}
final class PocketFootball extends CourtMatch { PocketFootball(){super(false);} }
final class MineAirHockey extends CourtMatch { MineAirHockey(){super(true);} }

/** Shared seed gives both competitors the same order of challenges. */
abstract class ClassicRace extends ArcadeHub.Round {
    boolean multi;
    int rival,lastSent=-1;
    double next;
    void init(Phone p){multi=!p.arcade.friend.isEmpty();}
    void update(Phone p){
        if(multi&&score!=lastSent&&time>=next){
            next=time+.15;lastSent=score;p.arcade.send(p,"D:P"+score);
        }
    }
    void receive(Phone p,String data){
        if(multi&&!done&&data.matches("P[0-9]{1,6}"))rival=max(rival,Integer.parseInt(data.substring(1)));
    }
    String race(){return multi?"    Rival "+rival:"";}
}

final class BlockBasketball extends ClassicRace {
    static final int RIM=310,HOOP=273,BOARD=313;
    static final double G=760;
    int shots,sx,sy,spot=62,points;
    boolean aiming,flying,wall,bank,rattled;
    int made,streak;
    BlockBasketball preview;
    final int[] shotPoints=new int[10];
    double x=spot,y=470,vx,vy,launch,delay;
    String call="";
    String hud(){return "Shot "+min(10,shots+1)+" / 10    "+(int)ceil(max(0,90-time))+"s"+race();}
    String guide(){return "Swipe upward  •  Bank +1  •  Left wall +2";}
    void down(Phone p,int a,int b){
        if(!flying&&delay<=0){aiming=true;sx=a;sy=b;vx=vy=0;}
    }
    void move(Phone p,int a,int b){
        if(!aiming)return;
        vx=max(-455,min(455,(a-sx)*3.4));vy=max(-705,min(0,(b-sy)*3.6));
    }
    void up(Phone p,int a,int b){
        if(!aiming)return;
        move(p,a,b);aiming=false;
        if(b<45||vy>-210)return;
        flying=true;launch=time;wall=bank=rattled=false;call="";p.ping(1);
    }
    void result(Phone p,boolean made){
        points=made?((spot<125?3:2)+(bank?1:0)+(wall?2:0)):0;
        if(made){this.made++;streak++;}else streak=0;
        call=made?(wall?"Wall trick":bank?"Bank shot":rattled?"In off the rim":"Swish")+"  +"+points:
            rattled?"Rim out":x<HOOP-19?"Short  •  Aim farther":x>HOOP+19?"Long  •  Ease off":"Miss";
        shotPoints[shots]=points;
        shots++;score+=points;flying=false;delay=.72;p.ping(made?2:3);
    }
    void step(Phone p,double dt){
        update(p);
        if(time>=90||shots==10&&delay<=0){finish(score>=15,shots==0?"Final buzzer":(score>=15?"Sharp shooter":"Buzzer")+"  •  "+made+"/"+shots+" made");return;}
        if(delay>0){
            delay-=dt;
            if(delay<=0){spot=shots%3==2?151+rng.nextInt(30):49+rng.nextInt(55);x=spot;y=470;call="";}
            return;
        }
        if(!flying)return;
        if(flight(dt))result(p,true);
        else if(x>350||y>503||time-launch>=3.2)result(p,false);
    }
    // Shared by prediction and live play so a bank shot takes the same path as the dots.
    boolean flight(double dt){
        double before=y;
        x+=vx*dt;y+=vy*dt+.5*G*dt*dt;vy+=G*dt;
        if(x<27&&vx<0){x=54-x;vx*=-.91;wall=true;}
        if(x>BOARD-12&&x<BOARD+12&&y>=212&&y<=RIM&&vx>0){
            x=BOARD-12;vx*=-.74;bank=true;
        }
        if(before<RIM&&y>=RIM&&abs(x-HOOP)<19)return true;
        for(int side:new int[]{-1,1}){
            double a=x-HOOP-side*31,b=y-RIM,d=hypot(a,b);
            if(d<14&&d>.001){
                a/=d;b/=d;double dot=a*vx+b*vy;
                x+=a*(14-d);y+=b*(14-d);
                if(dot<0){vx-=1.69*dot*a;vy-=1.69*dot*b;rattled=true;}
            }
        }
        return false;
    }
    void paint(Phone p){
        p.rect(12,119,336,440,20,0x192949);
        for(int i=0;i<9;i++){
            int h=57+(i*127)%125;
            p.rect(18+i*36,450-h,35,h,4,0x263856);
            for(int j=0;j<h/18;j++)p.rect(24+i*36,456-h+j*18,8,6,1,0x42597c);
        }
        p.rect(14,450,332,104,14,0xab6046);
        for(int i=0;i<5;i++)p.rect(14,462+i*18,332,2,1,0xd4865b);
        p.rect(124,451,3,102,1,WHITE);p.mid("3 PT",67,526,-14,WHITE);p.mid("2 PT",179,526,-14,WHITE);
        p.rect(13,176,7,273,3,GOLD);
        p.rect(319,218,10,277,4,0x526689);p.rect(311,207,8,106,3,WHITE);
        p.rect(311,259,8,42,2,0xff896c);
        p.g.setColor(new Color(0xc9dfed));
        for(int i=-3;i<=3;i++){
            p.g.drawLine(HOOP+i*10,RIM,HOOP+i*6+5,RIM+42);
            p.g.drawLine(HOOP+i*10,RIM,HOOP+i*6-5,RIM+42);
        }
        p.rect(HOOP-34,RIM-3,76,7,3,0xff6935);
        if(aiming&&vy<0){
            if(preview==null)preview=new BlockBasketball();
            var v=preview;
            v.x=spot;v.y=470;v.vx=vx;v.vy=vy;v.wall=v.bank=v.rattled=false;
            for(int i=1;i<=176;i++){
                boolean hit=v.flight(.01);
                if(v.x>345||v.y>495)break;
                if(i%5==0&&v.y>=182)p.dot(r(v.x),r(v.y),i%15==0?3:2,vy>-210?DIM:v.bank||v.wall?0x78e6d0:GOLD);
                if(hit||v.rattled)break;
            }
        }
        if(delay<=0){
            int a=r(x),b=r(y);
            p.dot(a,b,13,BG);p.dot(a,b,11,0xff8735);
            p.g.setColor(new Color(0x743715));p.g.drawOval(a-5,b-11,10,22);
            p.g.drawLine(a-11,b,a+11,b);p.dot(a-5,b-5,2,0xffce91);
        }
        for(int i=0;i<10;i++)p.rect(63+24*i,166,18,5,2,i>=shots?0x456286:shotPoints[i]>=4?GOLD:shotPoints[i]>0?0x64e8be:0xff7575);
        if(delay>0&&points>0){
            double t=1-delay/.72;
            for(int j=0;j<14;j++){
                double a=2.4*j;
                p.tint(r(HOOP+cos(a)*(31+49*t)),r(RIM+sin(a)*(20+49*t)+40*t*t),5,5,2,j%2==0?GOLD:0x6dffd0,r(255*(1-t)));
            }
            if(streak>=2)p.mid("Streak × "+streak,180,198,-16,0x64e8be);
        }
        String text=delay>0?call:aiming?vy>-210?"Swipe higher":"Power  "+r(-vy/7.05)+"%":flying?"":spot<125?"Three-point shot":"Two-point shot";
        p.mid(text,180,149,-18,GOLD);
        if(!aiming&&!flying&&delay<=0&&shots==0){
            p.mid("Swipe up and right",132,375,-16,WHITE);
            p.mid("Try 85% power",132,396,-14,WHITE);
        }
    }
}

final class TreasureBingo extends ClassicRace {
    static final int[] HUES={0xff6064,0xffc548,0x5ee7a4,0x6ed9ff,0xdf94ff};
    static final String[] NAMES={"Ruby","Topaz","Jade","Ice","Amethyst"};
    static final int[][] LINES={{0,1,2},{3,4,5},{6,7,8},{0,3,6},{1,4,7},{2,5,8},{0,4,8},{2,4,6}};
    final int[] gem=new int[9],need=new int[9],have=new int[9];
    final boolean[] lit=new boolean[8];
    int lines,complete,wave=-1;
    double lock,chainUntil,flashUntil;
    int priority=-1,chain,flash=-1,gain,fresh;
    boolean useful(int color){
        for(int i=0;i<9;i++)if(gem[i]==color&&have[i]<need[i])return true;
        return false;
    }
    final int[] belt=new int[5];
    final boolean[] taken=new boolean[5];
    void init(Phone p){
        super.init(p);
        // Each resource is represented. No duplicate contract on the same card.
        for(int i=0;i<9;i++){gem[i]=i%5;need[i]=i<5?2+rng.nextInt(2):4+rng.nextInt(2);}
        for(int i=8;i>0;i--){
            int j=rng.nextInt(i+1),a=gem[i],b=need[i];
            gem[i]=gem[j];gem[j]=a;need[i]=need[j];need[j]=b;
        }
        refill();
    }
    void refill(){
        wave++;Arrays.fill(taken,false);
        for(int i=0;i<5;i++)belt[i]=rng.nextInt(5);
        belt[0]=wave%5;belt[1]=-1;
        for(int i=4;i>0;i--){int j=rng.nextInt(i+1),a=belt[i];belt[i]=belt[j];belt[j]=a;}
    }
    String hud(){return "Lines  "+lines+" / 8    "+(int)ceil(max(0,60-time))+"s"+race();}
    String guide(){return "Tap a tile to pin  •  Match gems  •  Avoid bombs";}
    int center(int i){return 52+i*64+r(12*sin((time-wave*1.8)*3.49+i));}
    void down(Phone p,int x,int y){
        if(time<lock||done)return;
        if(y<445){
            for(int i=0;i<9;i++){
                int a=x-20-i%3*108,b=y-119-i/3*97;
                if(a>=0&&a<101&&b>=0&&b<90&&have[i]<need[i]){
                    priority=priority==i?-1:i;flashUntil=0;return;
                }
            }
            return;
        }
        if(y>536)return;
        for(int j=0;j<5;j++)if(!taken[j]&&abs(center(j)-x)<=26){
            taken[j]=true;
            if(belt[j]<0){lock=time+1.5;chain=0;flashUntil=0;p.ping(3);return;}
            int best=-1;
            for(int i=0;i<9;i++)if(gem[i]==belt[j]&&have[i]<need[i]&&(best<0||need[i]<need[best]))best=i;
            if(priority>=0&&gem[priority]==belt[j])best=priority;
            if(best<0){chain=0;return;}
            int before=score,prior=lines;
            chain=time<=chainUntil?min(5,chain+1):1;chainUntil=time+1.9;
            score+=4+chain;
            if(++have[best]==need[best]){
                if(priority==best)priority=-1;
                score+=20;complete++;
                for(int k=0;k<8;k++)if(!lit[k]){
                    boolean full=true;for(int n:LINES[k])if(have[n]<need[n])full=false;
                    if(full){lit[k]=true;lines++;score+=50;}
                }
                if(complete==9){score+=2*(int)max(0,60-time);finish(true,"Full card!");}
                p.ping(2);
            }else p.ping(1);
            gain=score-before;flash=best;flashUntil=time+.65;fresh=lines-prior;
            return;
        }
    }
    void step(Phone p,double dt){
        update(p);
        if(time>=60)finish(lines>0,lines>0?"Bingo!":"Time up");
        else if(time>=(wave+1)*1.8)refill();
    }
    void paint(Phone p){
        for(int i=0;i<9;i++){
            int x=20+i%3*108,y=119+i/3*97,c=gem[i];boolean full=have[i]==need[i];
            if(i==priority||i==flash&&time<flashUntil)
                p.rect(x-2,y-2,105,94,16,i==priority?GOLD:0x88ffd2);
            p.rect(x,y,101,90,14,full?0x21634f:i==priority?0x434161:CARD);
            if(i==priority)p.dot(x+12,y+12,4,GOLD);
            ArcadeArt.gem(p,x+50,y+23,15,HUES[c]);
            p.mid(NAMES[c],x+50,y+50,-13,WHITE);
            p.mid(full?"Complete":have[i]+" / "+need[i],x+50,y+70,-13,full?GOLD:DIM);
            bar(p,x+10,y+79,81,have[i]/(double)need[i],HUES[c]);
        }
        String prompt=lock>time?"Blast!  "+(int)ceil(lock-time)+"s":
            flashUntil>time?(fresh>0?(fresh==1?"Bingo!":fresh+" lines!"):"Chain ×"+chain)+"   +"+gain:
            priority>=0?"Pinned   •   "+NAMES[gem[priority]]:"Collect the gems on your card";
        p.mid(prompt,180,426,-15,lock>time?0xff7b62:flashUntil>time?0x83f4c2:priority>=0?GOLD:WHITE);
        if(time<chainUntil&&chain>0)p.rect(51,440,r(258*(chainUntil-time)/1.9),3,2,0x83f4c2);
        p.rect(10,451,340,77,15,CARD);
        for(int i=0;i<5;i++)if(!taken[i]){
            int a=center(i);
            if(belt[i]<0){p.dot(a,491,18,BG);p.rect(a-3,468,6,10,2,0xefb046);p.dot(a+2,468,4,0xff6855);p.mid("!",a,492,-20,WHITE);}
            else{
                if(priority>=0&&belt[i]==gem[priority]){
                    p.dot(a,490,26,GOLD);p.dot(a,490,23,CARD);
                }
                ArcadeArt.gem(p,a,490,20,HUES[belt[i]]);
                if(!useful(belt[i]))p.tint(a-24,466,48,48,19,CARD,195);
            }
        }
        bar(p,20,542,320,1-(time-wave*1.8)/1.8,lock>time?0xff7b62:GOLD);
    }
}

final class BlockStack extends ClassicRace {
    static final int[] COLORS={0x59c7fb,0x9d96ff,0xff858b,0xffce58,0x62e5ad};
    record Block(double x,int width){}
    final ArrayList<Block> tower=new ArrayList<>();
    double x=85,velocity=125,drop,fall,rest,tilt,margin=60,pivot;
    int width=104,failed=-1,direction,combo;
    boolean dropping;
    double placed=-1,low,high;
    void init(Phone p){super.init(p);tower.add(new Block(180,142));landingZone();}
    // Project each load-bearing seam back onto the moving block's allowed center.
    // An apparently centered drop can still topple a stack that leans farther down.
    void landingZone(){
        Block cap=tower.get(tower.size()-1);
        low=max(24+width*.5,cap.x-cap.width*.5);
        high=min(336-width*.5,cap.x+cap.width*.5);
        double mass=width,moment=0;
        for(int i=tower.size()-1;i>0;i--){
            Block a=tower.get(i),b=tower.get(i-1);
            double lo=max(a.x-a.width*.5,b.x-b.width*.5);
            double hi=min(a.x+a.width*.5,b.x+b.width*.5);
            mass+=a.width;moment+=a.x*a.width;
            low=max(low,(lo*mass-moment)/width);
            high=min(high,(hi*mass-moment)/width);
        }
    }
    boolean safe(){return x>=low&&x<=high;}
    String hud(){int n=tower.size()-1-(failed>=0?1:0);return n+(n==1?" floor    ":" floors    ")+(int)ceil(max(0,90-time))+"s"+race();}
    String guide(){return "Drop over green  •  Center for a combo";}
    void down(Phone p,int a,int b){
        if(failed<0&&!dropping&&rest<=0){dropping=true;drop=fall=0;}
    }
    void key(Phone p,int k){if(k==32||k==257)down(p,0,0);}
    // Each contact supports the entire assembly above it. Mass scales with block width.
    boolean stable(){
        double total=0,moment=0; margin=Double.MAX_VALUE;
        for(int i=tower.size()-1;i>0;i--){
            Block a=tower.get(i),b=tower.get(i-1);
            total+=a.width;moment+=a.x*a.width;
            double center=moment/total;
            double lo=max(a.x-a.width*.5,b.x-b.width*.5),hi=min(a.x+a.width*.5,b.x+b.width*.5);
            double gap=min(center-lo,hi-center);
            margin=min(margin,gap);
            if(gap<0){failed=i;direction=center<lo?-1:1;pivot=direction<0?lo:hi;return false;}
        }
        return true;
    }
    void land(Phone p){
        dropping=false;double offset=abs(x-tower.get(tower.size()-1).x);
        tower.add(new Block(x,width));
        if(!stable()){p.ping(3);return;}
        combo=offset<6?min(5,combo+1):0;
        // One full level always outweighs the precision tiebreaker.
        score=(tower.size()-1)*100+max(0,min(99,r(margin)+combo*6));
        placed=time;
        p.ping(combo>0?2:1);rest=.19;
        width=72+rng.nextInt(40);velocity=min(325,125+9*tower.size())*(tower.size()%2==0?-1:1);
        x=velocity>0?24+width*.5:336-width*.5;
        landingZone();
    }
    void step(Phone p,double dt){
        update(p);
        if(failed>=0){
            tilt+=dt;
            if(tilt>=1.12)finish(false,(tower.size()-2)+" floors stood");
            return;
        }
        if(time>=90){finish(tower.size()>=11,(tower.size()-1)+" floors built");return;}
        rest=max(0,rest-dt);
        if(dropping){fall+=1350*dt;drop+=fall*dt;if(drop>=80)land(p);}
        else{
            x+=velocity*dt;
            double l=24+width*.5,h=336-width*.5;
            if(x<l||x>h){x=max(l,min(h,x));velocity=-velocity;}
        }
    }
    void block(Phone p,int i,double center,int y,int w){
        int a=r(center-w*.5),hue=COLORS[i%COLORS.length];
        p.rect(a,y,w,22,4,i==0?0x63779c:hue);p.tint(a,y+15,w,7,2,BG,63);
        p.tint(a+3,y+2,w-6,3,1,WHITE,94);
        for(int j=13;j<w;j+=23)p.tint(a+j,y+6,4,6,1,BG,42);
    }
    void paint(Phone p){
        p.rect(12,119,336,438,18,0x192e4e);
        p.dot(270,207,33,0xffde95);
        for(int i=0;i<8;i++){
            int a=19+i*41,b=460-(i*55)%131;
            p.rect(a,b,35,544-b,4,0x263f63);
            for(int j=0;j<4;j++)p.rect(a+5,b+10+19*j,10,7,2,0x47658b);
        }
        int base=518+max(0,tower.size()-11)*23;
        var saved=p.g.getTransform();
        for(int i=0;i<tower.size();i++){
            int y=base-i*23;
            if(i==failed){
                p.g.translate(direction*80*tilt*tilt,330*tilt*tilt);
                p.g.rotate(direction*min(1.6,tilt*tilt*2.8),pivot,y+22);
            }
            Block a=tower.get(i);if(y<610||failed>=0)block(p,i,a.x,y,a.width);
        }
        p.g.setTransform(saved);
        if(failed<0){
            int top=base-tower.size()*23;
            int y=top-80+(dropping?r(drop):0);
            int guide=safe()?0x68f4bb:0xff8078;
            int last=r(tower.get(tower.size()-1).x);
            if(high>low){
                p.tint(r(low),top-40,max(1,r(high-low)),39,4,0x75f2bd,41);
                p.rect(r(low),top+17,max(1,r(high-low)),5,2,0x68f4bb);
                if(last>=low&&last<=high)p.rect(last-2,top+14,4,9,1,GOLD);
            }
            for(int j=y+26;j<top+16;j+=9)p.dot(r(x),j,2,guide);
            block(p,tower.size(),x,y,width);
            p.dot(r(x),y+10,5,BG);p.dot(r(x),y+10,3,guide);
            if(time-placed<.45){
                double elapsed=(time-placed)/.45;
                for(int j=0;j<12;j++){
                    double vx=(j%2==0?-1:1)*(j+25);
                    int left=r(last+vx*(1.3+elapsed)),up=r(top+39-(j%4+2)*9*sin(PI*elapsed));
                    p.tint(left,up,4,4,1,combo>0?GOLD:WHITE,r(225*(1-elapsed)));
                }
            }
            p.mid(combo>0?"Perfect × "+combo+"   +"+combo*6:tower.size()==1?"Tap to drop":"Balance margin  "+r(margin)+" px",180,141,-16,combo>0?GOLD:WHITE);
            bar(p,66,161,228,margin/60,margin<10?0xff7469:0x5be9a9);
        }else p.mid("Off balance!",180,151,-21,GOLD);
    }
}
