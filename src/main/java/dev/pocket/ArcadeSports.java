package dev.pocket;
import static dev.pocket.ArcadeHub.*;
import static java.lang.Math.*;
final class PinLane extends ArcadeHub.Round{
    double[] x=new double[11],y=new double[11],u=new double[11],v=new double[11];
    int frame=1,roll=1,sx,sy,aim,aimY;
    boolean drag;
    double spin,t;
    final String[] marks={"–","–","–"};
    int frameStart,rollStart;
    boolean gutter;
    final double[] hit=new double[11];
    void init(Phone p){
        int i=0;
        for(int j=0;j<4;j++)for(int k=0;k<=j;k++){i++;x[i]=180+(frame==2?-42:frame==3?42:0)+(k-j*.5)*26;y[i]=229-j*24;}
        reset();
    }
    void reset(){x[0]=180;y[0]=508;t=spin=0;gutter=drag=false;rollStart=score;java.util.Arrays.fill(u,0);java.util.Arrays.fill(v,0);}
    String hud(){return "Frame "+frame+" / 3    Roll "+roll+"     "+String.join("   ",marks);}
    String guide(){return t>0?"Strike +50   •   Spare +20":"Swipe up to bowl  •  Curve for spin";}
    void down(Phone p,int a,int b){if(t==0){drag=true;sx=aim=a;sy=aimY=b;spin=0;x[0]=clamp(a,83,277);}}
    void move(Phone p,int a,int b){if(drag){spin=spin*.7+(a-aim)*9;aim=a;aimY=b;}}
    void up(Phone p,int a,int b){
        if(!drag)return;drag=false;if(sy-b<12||b<30)return;
        v[0]=-clamp(210+(sy-b)*2,250,780);u[0]=clamp((a-sx)*1.25,-220,220);spin=clamp(spin,-120,120);t=.001;
    }
    void step(Phone p,double dt){
        if(time>=100){finish(false,"Time up");return;}
        if(t==0)return;
        t+=dt;
        if(!gutter)u[0]+=spin*dt;
        if(!gutter&&(x[0]<65||x[0]>295)){
            gutter=true;x[0]=x[0]<65?48:312;u[0]=0;
        }
        for(int i=0;i<=10;i++){
            if(i>0&&u[i]==0&&v[i]==0)continue;
            x[i]+=u[i]*dt;y[i]+=v[i]*dt;
            if(i>0){u[i]*=exp(-3*dt);v[i]*=exp(-3*dt);}
            if(i==0&&gutter)continue;
            for(int j=1;j<=10;j++){
                if(y[j]<0||u[j]!=0||v[j]!=0)continue;
                double a=x[j]-x[i],b=y[j]-y[i],d=max(.1,hypot(a,b));
                if(d>(i==0?26:21))continue;
                a/=d;b/=d;double f=(u[i]*a+v[i]*b)*(i==0?1.3:.85);
                if(f<15)continue;
                u[j]=a*f;v[j]=b*f;u[i]-=a*f*(i==0?.19:1);v[i]-=b*f*(i==0?.19:1);
                hit[j]=t;score+=10;if(score-rollStart==10)p.ping(1);
            }
        }
        if(t>2){
            boolean clear=true;
            for(int i=1;i<=10;i++)if(u[i]!=0||v[i]!=0)y[i]=-500;else if(y[i]>0)clear=false;
            if(clear){score+=roll==1?50:20;p.ping(2);}
            if(clear||roll==2){
                marks[frame-1]=clear?(roll==1?"X":"/"):""+(score-frameStart)/10;frameStart=score;
                if(frame==3){finish(score>=220,"Series complete");return;}
                frame++;roll=1;init(p);
            }else{roll++;reset();}
        }
    }
    void paint(Phone p){
        p.rect(26,117,308,447,16,0x342842);
        p.rect(30,121,300,439,13,0x8662a2);
        p.rect(35,121,290,439,10,0x463454);
        for(int i=0;i<12;i++)p.rect(60+i*20,122,20,437,1,i%2==0?0xeebb84:0xe3aa70);
        for(int k=0;k<12;k++)for(int j=0;j<4;j++)
            p.tint(60+k*20,127+(k*41%105)+j*106,20,2,0,0x803c21,47);
        for(int i=-3;i<=3;i++){
            int a=180+i*25,b=342+abs(i)*8;
            for(int j=0;j<5;j++)p.rect(a-j,b+j*2,2*j+1,2,0,0x9e613d);
            p.dot(a,443,2,0x9e613d);
        }
        for(int j=0;j<16;j++)for(int side=0;side<2;side++)
            p.dot(31+side*298,136+j*27,2,j==(int)(time*11)%16?WHITE:0xd5a4ff);
        p.rect(60,464,240,4,1,0xb76949);
        for(int i=10;i>0;i--)if(y[i]>111){
            int a=r(x[i]),b=r(y[i]);
            p.tint(a-9,b-3,18,12,7,0x762c1a,92);
            var old=p.g.getTransform();
            if(v[i]!=0||u[i]!=0)p.g.rotate(copySign(min(PI*1.5,(t-hit[i])*12),u[i]),a,b);
            ArcadeArt.pin(p,a,b);p.g.setTransform(old);
        }
        if(drag){
            double speed=clamp(210+(sy-aimY)*2,250,780);
            for(int i=1;i<13;i++){
                double dt=i*21/speed;
                int a=r(x[0]+clamp((aim-sx)*1.25,-220,220)*dt+.5*clamp(spin,-120,120)*dt*dt);
                if(a<65||a>295){p.dot(clamp(a,65,295),508-i*21,6,0xe65441);break;}
                p.dot(a,508-i*21,3,0x653c87);
            }
            bar(p,83,541,194,speed/780,0x673896);
        }
        if(y[0]>103){
            int a=r(x[0]),b=r(y[0]);
            if(t>0)for(int k=1;k<6;k++)p.tint(a-12-r(u[0]*k*.014),b-10-r(v[0]*k*.014),24,24,12,0x764ada,90-k*16);
            p.tint(a-17,b-8,34,30,15,0x4a192e,90);
            var old=p.g.getTransform();p.g.rotate((508-y[0])*.048,a,b);
            ArcadeArt.ball(p,a,b,16);p.g.setTransform(old);
        }
        if(t>1.05&&!done){
            boolean clear=score-frameStart==100;
            String msg=clear?(roll==1?"STRIKE!  +50":"SPARE!  +20"):score>rollStart?(score-rollStart)/10+" pins   +"+(score-rollStart):gutter?"Gutter ball":"Miss";
            p.rect(89,370,182,44,15,BG);p.mid(msg,180,392,-18,clear?GOLD:WHITE);
        }else if(!drag&&t==0){
            p.tint(106,386,148,32,12,BG,202);
            p.mid("Swipe up to roll",180,402,-15,WHITE);
        }
    }
}
final class MineCourse extends ArcadeHub.Round{
    double x=180,y=474,u,v,cool;
    int hole=1,shots,dx,dy,sx,sy,startShots;
    boolean lava,warped;
    String notice="";
    double until;
    void announce(String text){notice=text;until=time+1.25;}
    boolean drag;
    int goal(){return hole==4?73:hole==5?241:100+40*hole;}
    int wall(){return hole>=4?115+r(84*sin(time*(hole==4?1.1:1.65))):hole==2?140:30;}
    String hud(){return "Hole "+hole+" / 5     Shots "+shots+" / 18";}
    String guide(){return drag?"Release to shoot   •   "+r(min(100,hypot(dx,dy)*100/130))+"% power":time<until?notice:"Pull back anywhere and release to shoot";}
    void down(Phone p,int a,int b){if(u==0&&v==0&&!done&&shots<18){drag=true;sx=a;sy=b;dx=dy=0;}}
    void move(Phone p,int a,int b){if(drag){dx=clamp(sx-a,-130,130);dy=clamp(sy-b,-130,130);}}
    void up(Phone p,int a,int b){if(!drag)return;move(p,a,b);drag=false;if(hypot(dx,dy)>3&&b>30){shots++;u=dx*4;v=dy*4;lava=warped=false;}}
    void reset(){u=v=0;x=180;y=474;cool=0;}
    void step(Phone p,double dt){
        if(time>120){finish(false,"Time up");return;}
        if(u==0&&v==0){if(shots>=18)finish(false,"Out of shots");return;}
        x+=u*dt;y+=v*dt;cool-=dt;
        double speed=hypot(u,v);
        if(hypot(x-goal(),y-169)<16&&speed<375){
            int strokes=shots-startShots;
            int bonus=(strokes==1?50:strokes==2?20:0)+(warped?10:0);
            score+=100+bonus;
            announce((strokes==1?"Hole in one!":strokes==2?"Birdie!":"Sunk!")+"   +"+(100+bonus));
            startShots=shots;
            if(p!=null)p.ping(2);
            reset();if(hole==5){score+=20*(18-shots);finish(true,"Course clear");}else hole++;return;
        }
        if(x<37||x>323){u*=-.8;x=clamp(x,37,323);}
        if(y<135||y>540){v*=-.8;y=clamp(y,135,540);}
        if(x>wall()-6&&x<wall()+136&&y>278&&y<312){
            if(hole==3||hole==5){lava=true;reset();announce("Lava!   Back to the tee");if(p!=null)p.ping(3);return;}
            y=y<295?277:313;v=copySign(min(550,abs(v)*1.25),y-295);
        }
        if(hole>=2&&hole!=4&&cool<=0)for(int i=0;i<2;i++)if(hypot(x-(76+i*206),y-(393-i*178))<18){x=282-i*206;y=215+i*178;cool=.65;warped=true;announce("Portal!   Sink this shot for +10");break;}
        if(y>336&&y<378)u+=(hole==2?-1:1)*85*dt;
        double f=max(0,1-186*dt/max(speed,.01));u*=f;v*=f;
    }
    // Simulate the same shot, including future wall positions, without scoring or audio on the real course.
    MineCourse prediction(Phone p){
        var path=new MineCourse();
        path.hole=hole;path.x=x;path.y=y;path.time=time;path.cool=cool;
        path.u=dx*4;path.v=dy*4;path.shots=1;
        double px=x,py=y;
        for(int i=0;i<165;i++){
            path.time+=.01;path.step(null,.01);
            if(path.done||path.score>0||path.lava||path.u==0&&path.v==0)break;
            if(hypot(px-path.x,py-path.y)>=13){
                px=path.x;py=path.y;
                if(p!=null)p.dot(r(px),r(py),3,path.warped?0x8bffff:GOLD);
            }
        }
        if(p!=null&&path.score==0&&!path.lava)p.dot(r(path.x),r(path.y),5,GOLD);
        return path;
    }
    void paint(Phone p){
        p.rect(19,119,322,438,18,0x785540);p.rect(29,128,302,420,11,0x23885a);
        for(int i=0;i<7;i++)p.tint(30,132+i*59,300,29,3,WHITE,12);
        for(int j=0;j<11;j++){
            p.tint(20,138+j*37,8,3,1,BG,85);
            p.tint(332,138+j*37,8,3,1,BG,85);
        }
        p.dot(goal(),169,17,0x85d4a7);p.dot(goal(),169,13,BG);p.rect(goal(),137,3,32,1,WHITE);p.rect(goal()+2,137,22,12,1,0xff5341);
        p.rect(wall(),285,130,20,5,hole==3||hole==5?0xff6426:0x9fff50);
        for(int j=0;j<8;j++)p.tint(wall()+5+j*15,288,12,7,2,WHITE,75+(int)(57*sin(time*6+j)));
        for(int i=0;i<6;i++)p.mid(hole==2?"‹":"›",65+i*45,355,-22,0x85d4a7);
        if(hole>=2&&hole!=4)for(int i=0;i<2;i++){p.dot(76+i*206,393-i*178,19,0x60d6ff);p.dot(76+i*206,393-i*178,13,0x22439e);
            p.dot(76+i*206+r(16*cos(time*5)),393-i*178+r(16*sin(time*5)),3,WHITE);}
        if(drag&&hypot(dx,dy)>3){
            MineCourse path=prediction(p);
            bar(p,84,551,192,min(1,hypot(dx,dy)/130),path.lava?0xff6246:path.score>0?0x75fccc:GOLD);
            if(path.lava||path.score>0){
                int labelY=y>445?196:490;
                p.tint(120,labelY,120,31,14,BG,221);
                p.mid(path.lava?"Lava ahead":"On target",180,labelY+15,-14,path.lava?0xff8a66:0x75fccc);
            }
        }
        p.dot(r(x),r(y)+3,9,0x206542);p.dot(r(x),r(y),8,WHITE);
    }
}
