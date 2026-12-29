package dev.pocket;
import static dev.pocket.ArcadeHub.*;
import static java.lang.Math.*;
final class PinLane extends ArcadeHub.Round{
    double[] x=new double[11],y=new double[11],u=new double[11],v=new double[11];
    int frame=1,roll=1,sx,sy,aim;
    boolean drag;
    double spin,t;
    void init(Phone p){
        int i=0;
        for(int j=0;j<4;j++)for(int k=0;k<=j;k++){i++;x[i]=180+(k-j*.5)*26;y[i]=229-j*24;}
        reset();
    }
    void reset(){x[0]=180;y[0]=508;t=spin=0;java.util.Arrays.fill(u,0);java.util.Arrays.fill(v,0);}
    String hud(){return "Frame "+frame+" / 3     Roll "+roll;}
    String guide(){return t>0?"Strike +50   •   Spare +20":"Swipe up to bowl  •  Curve for spin";}
    void down(Phone p,int a,int b){if(t==0){drag=true;sx=aim=a;sy=b;x[0]=clamp(a,83,277);}}
    void move(Phone p,int a,int b){if(drag){spin=spin*.7+(a-aim)*9;aim=a;}}
    void up(Phone p,int a,int b){
        if(!drag)return;drag=false;if(sy-b<12||b<30)return;
        v[0]=-clamp(210+(sy-b)*2,250,780);u[0]=clamp((a-sx)*1.25,-220,220);spin=clamp(spin,-120,120);t=.001;
    }
    void step(Phone p,double dt){
        if(time>=100){finish(false,"Time up");return;}
        if(t==0)return;
        t+=dt;u[0]+=spin*dt;
        for(int i=0;i<=10;i++){
            if(i>0&&u[i]==0&&v[i]==0)continue;
            x[i]+=u[i]*dt;y[i]+=v[i]*dt;
            if(i>0){u[i]*=exp(-3*dt);v[i]*=exp(-3*dt);}
            for(int j=1;j<=10;j++){
                if(y[j]<0||u[j]!=0||v[j]!=0)continue;
                double a=x[j]-x[i],b=y[j]-y[i],d=max(.1,hypot(a,b));
                if(d>(i==0?26:21))continue;
                a/=d;b/=d;double f=(u[i]*a+v[i]*b)*(i==0?1.3:.85);
                if(f<15)continue;
                u[j]=a*f;v[j]=b*f;u[i]-=a*f*(i==0?.19:1);v[i]-=b*f*(i==0?.19:1);
                score+=10;p.ping(1);
            }
        }
        if(t>2){
            boolean clear=true;
            for(int i=1;i<=10;i++)if(u[i]!=0||v[i]!=0)y[i]=-500;else if(y[i]>0)clear=false;
            if(clear)score+=roll==1?50:20;
            if(clear||roll==2){
                if(frame==3){finish(score>=220,"Series complete");return;}
                frame++;roll=1;init(p);
            }else{roll++;reset();}
        }
    }
    void paint(Phone p){
        p.rect(39,121,282,439,18,CARD);
        for(int i=0;i<12;i++)p.rect(60+i*20,122,20,437,1,i%2==0?0xeebb84:0xe3aa70);
        for(int i=-3;i<=3;i++)p.dot(180+i*25,342+abs(i)*8,3,0x9e613d);
        p.rect(60,464,240,4,1,0xb76949);
        for(int i=10;i>0;i--)if(y[i]>111){
            if(v[i]==0&&u[i]==0)ArcadeArt.pin(p,r(x[i]),r(y[i]));else p.rect(r(x[i])-11,r(y[i]),22,7,3,WHITE);
        }
        if(drag)for(int i=1;i<13;i++)p.dot(r(x[0]+(aim-sx)*i*.05),508-i*21,3,0x653c87);
        ArcadeArt.ball(p,r(x[0]),r(y[0]),16);
    }
}
final class MineCourse extends ArcadeHub.Round{
    double x=180,y=474,u,v,cool;
    int hole=1,shots,dx,dy,sx,sy;
    boolean drag;
    int goal(){return 100+40*hole;}
    int wall(){return hole==2?140:30;}
    String hud(){return "Hole "+hole+" / 3     Shots "+shots+" / 12";}
    String guide(){return "Pull back and release  •  Avoid lava";}
    void down(Phone p,int a,int b){if(u==0&&v==0){drag=true;sx=a;sy=b;dx=dy=0;}}
    void move(Phone p,int a,int b){if(drag){dx=clamp(sx-a,-130,130);dy=clamp(sy-b,-130,130);}}
    void up(Phone p,int a,int b){if(!drag)return;move(p,a,b);drag=false;if(hypot(dx,dy)>3&&b>30){shots++;u=dx*4;v=dy*4;}}
    void reset(){u=v=0;x=180;y=474;cool=0;}
    void step(Phone p,double dt){
        if(time>120){finish(false,"Time up");return;}
        if(u==0&&v==0){if(shots>=12)finish(false,"Out of shots");return;}
        x+=u*dt;y+=v*dt;cool-=dt;
        double speed=hypot(u,v);
        if(hypot(x-goal(),y-169)<16&&speed<375){
            score+=100;reset();if(hole==3){score+=20*(12-shots);finish(true,"Course clear");}else hole++;return;
        }
        if(x<37||x>323){u*=-.8;x=clamp(x,37,323);}
        if(y<135||y>540){v*=-.8;y=clamp(y,135,540);}
        if(x>wall()-6&&x<wall()+136&&y>278&&y<312){
            if(hole==3){reset();p.ping(3);return;}
            y=y<295?277:313;v=copySign(min(550,abs(v)*1.25),y-295);
        }
        if(hole>=2&&cool<=0)for(int i=0;i<2;i++)if(hypot(x-(76+i*206),y-(393-i*178))<18){x=282-i*206;y=215+i*178;cool=.65;break;}
        if(y>336&&y<378)u+=(hole==2?-1:1)*85*dt;
        double f=max(0,1-186*dt/max(speed,.01));u*=f;v*=f;
    }
    void paint(Phone p){
        p.rect(19,119,322,438,18,0x785540);p.rect(29,128,302,420,11,0x23885a);
        for(int i=0;i<7;i++)p.tint(30,132+i*59,300,29,3,WHITE,12);
        p.dot(goal(),169,13,BG);p.rect(goal(),137,3,32,1,WHITE);p.rect(goal()+2,137,22,12,1,0xff5341);
        p.rect(wall(),285,130,20,5,hole==3?0xff6426:0x9fff50);
        for(int i=0;i<6;i++)p.mid(hole==2?"‹":"›",65+i*45,355,-22,0x85d4a7);
        if(hole>=2)for(int i=0;i<2;i++){p.dot(76+i*206,393-i*178,19,0x60d6ff);p.dot(76+i*206,393-i*178,13,0x22439e);}
        if(drag)for(int i=1;i<=9;i++)p.dot(r(x+dx*i*.11),r(y+dy*i*.11),2,GOLD);
        p.dot(r(x),r(y)+3,9,0x206542);p.dot(r(x),r(y),8,WHITE);
    }
}
