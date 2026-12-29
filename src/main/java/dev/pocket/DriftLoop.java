package dev.pocket;
import static java.lang.Math.*;
import static dev.pocket.ArcadeHub.*;
final class DriftLoop extends ArcadeHub.Round {
    double angle,offset,drift,boost,server,ghost=-1,lane;
    int steer,passed;
    String hud(){return "Lap "+min(3,1+(int)(angle/6.2832))+" / 3    "+(boost>0?"Boost":boost<0?"Slow":(int)(60-time)+"s");}
    String guide(){return "Hold left for inner lane  •  Right for outer";}
    void down(Phone p,int x,int y){steer=x<180?-1:1;}
    void move(Phone p,int x,int y){down(p,x,y);}
    void up(Phone p,int x,int y){steer=0;}
    void ghost(String s){String[] a=s.split(",");ghost=min(19,Integer.parseInt(a[0])/1000.);lane=clamp(Integer.parseInt(a[1])-50,-34,34);}
    double item(int n){return ((n-1)%8%3-1)*25;}
    boolean gold(int n){return n%2==1;}
    void step(Phone p,double dt){
        drift+=(steer*128-drift)*dt*5;offset+=drift*dt;
        if(abs(offset)>34){offset=copySign(34,offset);drift*=-.32;}
        angle+=dt*(boost>0?1.22:boost<0?.33:.77)*(1-offset*.003)*(abs(offset)>32?.73:1);
        boost=copySign(max(0,abs(boost)-dt),boost);
        if(angle>=(passed+1)*PI/4){
            passed++;score+=10;
            if(abs(offset-item(passed))<16){boost=gold(passed)?1.45:-1.2;score+=gold(passed)?25:-5;p.ping(1);}
        }
        if((server-=dt)<=0){server=.16;p.arcade.send(p,"K:"+r(angle*1000)+","+r(offset+50));}
        if(angle>=6*PI){score+=max(0,r((60-time)*10));finish(time<24,"Finish line");}
        else if(time>=60)finish(false,"Time up");
    }
    int x(double a,double l){return r(180+(111+l)*sin(a));}
    int y(double a,double l){return r(314-(146+l)*cos(a));}
    void car(Phone p,double a,double l,int c){ArcadeArt.kart(p,x(a,l),y(a,l),a,c,1);}
    void paint(Phone p){
        p.rect(8,115,344,401,20,0x248060);
        for(int i=0;i<4;i++){
            int d=new int[]{48,43,-43,-48}[i];p.g.setColor(new java.awt.Color(new int[]{WHITE,0x444b64,WHITE,0x22684c}[i]));
            p.g.fillOval(69-d,168-d,222+2*d,292+2*d);
        }
        for(int i=0;i<52;i++){double a=i*PI/26;p.dot(x(a,0),y(a,0),2,DIM);}
        for(int i=1;i<=8;i++){
            double a=i*PI/4,l=item(i);int x=x(a,l),y=y(a,l);
            if(gold(i))ArcadeArt.gem(p,x,y,9,GOLD);else p.rect(x-8,y-8,16,16,3,0xe94b54);
        }
        p.mid("LAP",180,293,-13,WHITE);p.mid(""+min(3,1+(int)(angle/6.2832)),180,333,-40,WHITE);
        if(ghost>=0)car(p,ghost,lane,0x55edff);else car(p,time*.793,12*sin(time),0xff685c);
        car(p,angle,offset,0xffdf46);
        for(int i=0;i<2;i++){p.rect(10+174*i,522,166,41,13,steer==i*2-1?0x646fa0:CARD);p.mid(i==0?"‹   INNER":"OUTER   ›",93+174*i,542,-15,WHITE);}
    }
}
