package dev.pocket;
import static java.lang.Math.*;
import static dev.pocket.ArcadeHub.*;
final class DriftLoop extends ArcadeHub.Round {
    double angle,offset,drift,boost,server,ghost=-1,lane;
    int steer,passed,chain;
    double nitro=1,dash,keyHold,flash,shownGhost=-1,shownLane;
    String event="";
    boolean online,held;
    void init(Phone p){online=!p.arcade.friend.isEmpty();}
    void notice(String text){event=text;flash=.72;}
    void burst(Phone p){
        if(nitro<1||dash>0||done)return;
        nitro=0;dash=1.25;boost=max(0,boost);notice("NITRO!");p.ping(2);
    }
    void key(Phone p,int key){
        if(key==32){burst(p);return;}
        if(key==65||key==263||key==68||key==262){
            steer=key==65||key==263?-1:1;keyHold=.19;
        }
    }
    int lap(){return min(3,1+(int)(angle/(PI*2)));}
    String hud(){return "Lap "+lap()+" / 3    "+max(0,(int)ceil(60-time))+"s    "+(chain>0?"Combo × "+chain:"");}
    String guide(){return dash>0?"Nitro active   •   Break through hazards":nitro>=1?"Tap Nitro or press Space   •   A / D steer":"Gems refill nitro   •   Dodge red blocks";}
    void down(Phone p,int x,int y){
        if(y>=355&&y<=405&&x>=127&&x<=233){burst(p);return;}
        held=true;keyHold=0;steer=x<180?-1:1;
    }
    void move(Phone p,int x,int y){if(held)steer=x<180?-1:1;}
    void up(Phone p,int x,int y){held=false;steer=0;keyHold=0;}
    void ghost(String s){
        String[] a=s.split(",");ghost=min(19,Integer.parseInt(a[0])/1000.);lane=clamp(Integer.parseInt(a[1])-50,-34,34);
        if(shownGhost<0){shownGhost=ghost;shownLane=lane;}
    }
    double item(int n){return (((n-1)%8+(n-1)/8)%3-1)*25;}
    boolean gold(int n){return n%2==1;}
    void step(Phone p,double dt){
        if(keyHold>0&&(keyHold-=dt)<=0)steer=0;
        if(ghost>=0){
            double f=1-exp(-17*dt);
            shownGhost+=(ghost-shownGhost)*f;shownLane+=(lane-shownLane)*f;
        }
        flash=max(0,flash-dt);dash=max(0,dash-dt);
        drift+=(steer*128-drift)*dt*5;offset+=drift*dt;
        if(abs(offset)>34){offset=copySign(34,offset);drift*=-.32;}
        angle+=dt*(dash>0?1.54:boost>0?1.22:boost<0?.33:.77)*(1-offset*.003)*(abs(offset)>32?.73:1);
        boost=copySign(max(0,abs(boost)-dt),boost);
        if(angle>=(passed+1)*PI/4){
            passed++;score+=10;
            double gap=abs(offset-item(passed));
            if(gap<16){
                if(gold(passed)){
                    chain=min(4,chain+1);score+=25*chain;boost=1.45;
                    nitro=min(1,nitro+.5);notice("+"+(25*chain)+" BOOST");
                }else if(dash>0){
                    score+=20;notice("+20 SMASH");
                }else{chain=0;score-=5;boost=-1.2;notice("SLOW!");}
                p.ping(1);
            }else if(gold(passed))chain=0;
            else if(gap<23){nitro=min(1,nitro+.25);score+=10;notice("+10 CLOSE");}
        }
        if((server-=dt)<=0){server=.16;p.arcade.send(p,"K:"+r(angle*1000)+","+r(offset+50));}
        if(angle>=6*PI){score+=max(0,r((60-time)*10));finish(time<24,"Finish line");}
        else if(time>=60)finish(false,"Time up");
    }
    int x(double a,double l){return r(180+(111+l)*sin(a));}
    int y(double a,double l){return r(314-(146+l)*cos(a));}
    void car(Phone p,double a,double l,int c){
        double heading=atan2((146+l)*sin(a),(111+l)*cos(a));
        ArcadeArt.kart(p,x(a,l),y(a,l),heading,c,1);
    }
    void paint(Phone p){
        p.rect(8,115,344,401,20,0x197351);
        for(int i=0;i<4;i++){
            int d=new int[]{48,43,-43,-48}[i];p.g.setColor(new java.awt.Color(new int[]{WHITE,0x3b4059,WHITE,0x17543f}[i]));
            p.g.fillOval(69-d,168-d,222+2*d,292+2*d);
        }
        for(int i=0;i<52;i++){
            double a=i*PI/26;p.dot(x(a,0),y(a,0),2,DIM);
            if(i%2==0)for(int l:new int[]{-46,46})p.dot(x(a,l),y(a,l),3,0xf66958);
        }
        for(int row=0;row<12;row++)for(int col=0;col<2;col++)
            p.rect(173+col*7,126+row*7,7,7,0,(col+row)%2==0?WHITE:0x17192d);
        for(int i=passed+1;i<=min(24,passed+8);i++){
            double a=i*PI/4,l=item(i);int x=x(a,l),y=y(a,l);
            if(i==passed+1)p.tint(x-15,y-15,30,30,15,gold(i)?GOLD:0xff5261,96+r(44*sin(16*time)));
            if(gold(i))ArcadeArt.gem(p,x,y,9,GOLD);
            else{p.rect(x-9,y-9,18,18,4,0xe24048);p.rect(x-6,y-2,12,4,1,WHITE);}
        }
        double rival=online?shownGhost:time*.793;
        p.mid(rival<0?"RIVAL":angle>=rival?"LEADING":"CHASING",180,252,-13,WHITE);
        p.mid(lap()+" / 3",180,289,-28,WHITE);
        p.mid(flash>0?event:boost<0?"SLOWED":boost>0?"BOOST":"LAPS",180,328,-14,boost<0?0xff9f91:GOLD);
        p.rect(134,357,92,43,14,nitro>=1?0x63f3e3:BG);
        p.mid("NITRO",180,374,-14,nitro>=1?BG:WHITE);
        bar(p,145,386,70,nitro,nitro>=1?0x257993:0x60fdd9);
        if(rival>=0)car(p,rival,online?shownLane:12*sin(time),online?0x55edff:0xff685c);
        if(dash>0||boost>0)for(int i=7;i>=1;i--){
            double a=angle-i*.041;
            int size=17-i*2;
            p.tint(x(a,offset)-size/2,y(a,offset)-size/2,size,size,8,dash>0?0x65fcff:GOLD,255-i*29);
        }
        car(p,angle,offset,0xffdf46);
        for(int i=0;i<2;i++){p.rect(10+174*i,522,166,41,13,steer==i*2-1?0x646fa0:CARD);p.mid(i==0?"‹   INNER":"OUTER   ›",93+174*i,542,-15,WHITE);}
    }
}
