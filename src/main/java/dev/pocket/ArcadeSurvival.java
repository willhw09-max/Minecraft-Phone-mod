package dev.pocket;
import static java.lang.Math.*;
import static dev.pocket.ArcadeHub.*;
final class Angler extends ArcadeHub.Round{
    String[] names={"Minnow","Perch","Golden carp","Azure ray","Sunfin"};
    int[] hue={0x9bf1ed,0xb6e971,GOLD,0x7692fb,0xff81b3};
    int level,coins,catchId,collection,streak,bounty;
    double bite=2,progress,tension;
    boolean hooked,held,perfect;
    String status="Watching the float";
    void init(Phone p){
        level=clamp(p.number("angler.rod",1),1,4);coins=clamp(p.number("angler.coins",0),0,99999);
        collection=p.number("angler.collection",0);bounty=rng.nextInt(3);
    }
    String hud(){return "Rod "+level+"    "+coins+" coins    "+(int)ceil(60-time)+"s";}
    String guide(){return hooked?"Hold to reel  •  Release to ease tension":"Tap when the float dives";}
    void down(Phone p,int x,int y){
        if(y>=504&&!hooked){
            if(level<4&&coins>=level*30){coins-=level*30;level++;save(p);}return;
        }
        if(!hooked&&time>=bite){
            int n=rng.nextInt(100);catchId=n<34?0:n<66?1:n<84?2:n<96?3:4;
            perfect=time-bite<=.30;
            hooked=true;tension=.42;progress=perfect?.17:0;
            status=(perfect?"Perfect hook  +10  /  ":"")+names[catchId];
        }
        held=hooked;
    }
    void save(Phone p){p.album.set("angler.rod",level);p.album.set("angler.collection",collection);p.album.set("angler.coins",coins);}
    void up(Phone p,int x,int y){held=false;}
    void reset(String s){status=s;hooked=held=false;bite=time+1.6+rng.nextDouble()*2;}
    void step(Phone p,double dt){
        if(time>=60){finish(score>=100,"Day complete");return;}
        if(!hooked){if(time>bite+1.15){streak=0;reset("Missed bite");}return;}
        tension+=dt*((held?.48:-.42)+.19*sin(time*5)+catchId*.03);
        if(tension>.25&&tension<.75)progress+=dt*(.47+.08*level-.045*catchId);
        if(tension<=0||tension>=1){streak=0;reset("Line slipped");}
        else if(progress>=1){
            int value=10*(catchId+1)+5*min(streak++,4)+(perfect?10:0);
            if(catchId==bounty){value+=30;bounty=(bounty+1+rng.nextInt(2))%3;}
            score+=value;coins+=value;collection|=1<<catchId;
            save(p);reset(names[catchId]+"   +"+value);p.ping(2);
        }
    }
    void paint(Phone p){
        p.rect(14,120,332,322,17,0x267797);
        for(int i=0;i<12;i++)p.tint(17,i*25+141,326,12,4,BG,10+i*7);
        for(int i=0;i<5;i++)ArcadeArt.fish(p,60+60*i,328+r(23*sin(time+i)),11,(collection&(1<<i))!=0?hue[i]:0x18425a);
        int y=hooked?246:time>=bite?260:209+r(4*sin(time*5));
        p.rect(179,120,2,y-120,0,WHITE);p.dot(180,y,11,WHITE);p.rect(169,y,22,11,5,0xf44230);
        p.mid(time>=bite&&!hooked?"BITE!  Tap now":status,180,158,-17,WHITE);
        if(!hooked&&time>=bite){
            bar(p,56,183,248,(bite+1.15-time)/1.15,time-bite<=.30?GOLD:WHITE);
            for(int j=0;j<2;j++){
                int radius=12+(int)(32*((time-bite+j*.5)%1));
                p.g.setColor(new java.awt.Color(180,245,255,145));
                p.g.drawOval(180-radius,y-radius/3,2*radius,2*radius/3);
            }
        }
        if(hooked){
            boolean sweet=tension>.25&&tension<.75;
            p.mid(sweet?"Steady":tension>=.75?"Release!":"Reel in!",180,357,-15,sweet?0x89ffe6:0xffca79);
            ArcadeArt.fish(p,180,265,20,hue[catchId]);p.rect(40,378,280,20,10,0xeb655d);p.rect(110,378,140,20,6,0x3ddb89);
            p.rect(36+r(tension*280),372,8,32,4,WHITE);bar(p,40,418,280,progress,GOLD);
        }
        p.mid("Bounty   •   "+names[bounty]+"   +30",180,458,-15,GOLD);
        p.mid("Caught "+Integer.bitCount(collection)+" / 5     •     Streak "+streak,180,484,-14,WHITE);
        p.rect(34,506,292,44,17,CARD);p.mid(level>=4?"Max rod":"Upgrade rod   •   "+level*30+" coins",180,528,-15,GOLD);
    }
}
final class GuardPath extends ArcadeHub.Round{
    int[] level=new int[8],target=new int[8],hp=new int[30];
    double[] cooldown=new double[8],pos=new double[30];
    int cash=90,health=6,count;
    double next=3,frozen;
    int freezes=2,chosen=-1;
    boolean strongest;
    double ringEnd;
    void key(Phone p,int k){
        if(k==32)down(p,250,534);
        if(k>=49&&k<=56)down(p,tx(k-49),ty(k-49));
        if(k==84)strongest=!strongest;
    }
    int maxHp(int i){return (4+i/6*5)*(i%6==5?2:1);}
    int tx(int i){return 75+i%4*70;}
    int ty(int i){return 245+i/4*128;}
    int x(double d){return r(d<=260?50+d:d<=388?310:d<=648?698-d:d<=776?50:d-726);}
    int y(double d){return r(d<=260?181:d<=388?d-79:d<=648?309:d<=776?d-339:437);}
    String hud(){return "Wave "+min(5,1+count/6)+"    Gate "+health+"    $"+cash;}
    String guide(){return "Hire $30  •  Upgrade $40 / $50";}
    void down(Phone p,int x,int y){
        if(y>=512&&x>=20&&x<=154){strongest=!strongest;return;}
        if(y>=512&&x>=168&&x<=335&&freezes>0&&time>=frozen){freezes--;frozen=time+3;p.ping(2);return;}
        for(int i=0;i<8;i++)if(hypot(x-tx(i),y-ty(i))<=30){
            chosen=i;ringEnd=time+1.25;
            if(level[i]>=3||cash<30+10*level[i])return;
            cash-=30+10*level[i];level[i]++;p.ping(1);
        }
    }
    void step(Phone p,double dt){
        if(time>=next&&count<30){
            hp[count]=maxHp(count);count++;next=time+(count%6==0?3:1);
        }
        boolean any=false;
        for(int j=0;j<count;j++)if(hp[j]>0){
            any=true;if(time>=frozen)pos[j]+=(67+7*(j/6))*dt;
            if(pos[j]>1036){hp[j]=0;if(--health==0){finish(false,"Gate breached");return;}}
        }
        if(!any&&count==30){score+=health*30;finish(true,"Gate defended");return;}
        for(int i=0;i<8;i++)if(level[i]>0&&(cooldown[i]-=dt)<=0){
            int j=-1;
            for(int n=0;n<count;n++)if(hp[n]>0&&hypot(x(pos[n])-tx(i),y(pos[n])-ty(i))<82+level[i]*12){
                if(j<0||(strongest?hp[n]>hp[j]:pos[n]>pos[j]))j=n;
            }
            if(j>=0){
                cooldown[i]=.52;target[i]=j;
                hp[j]-=level[i];if(hp[j]<=0){cash+=j%6==5?25:10;score+=j%6==5?50:20;}
            }
        }
    }
    void paint(Phone p){
        p.rect(12,121,336,387,23,0x225747);
        for(int d=0;d<=1036;d+=4)p.dot(x(d),y(d),20,0xbb905d);
        p.mid("IN",50,139,-12,WHITE);p.mid("GATE",308,478,-12,WHITE);
        if(chosen>=0&&ringEnd>time){
            int radius=82+12*level[chosen];
            p.g.setColor(new java.awt.Color(170,255,217,88));
            p.g.drawOval(tx(chosen)-radius,ty(chosen)-radius,2*radius,2*radius);
        }
        p.mid(count<30?"Next in "+(int)ceil(max(0,next-time))+"s":"Final wave",180,139,-13,WHITE);
        for(int j=0;j<count;j++)if(hp[j]>0){
            int x=x(pos[j]),y=y(pos[j]);
            if(time<frozen||j%6==5)p.dot(x,y,16,time<frozen?0x71e7ff:GOLD);
            ArcadeArt.mob(p,x,y,0);bar(p,x-12,y-19,24,(double)hp[j]/maxHp(j),0xec3854);
        }
        for(int i=0;i<8;i++){
            int x=tx(i),y=ty(i);p.dot(x,y,24,CARD);
            if(level[i]==0)p.mid("+",x,y,-24,cash>=30?GOLD:DIM);
            else{
                if(cooldown[i]>.4){double d=pos[target[i]];p.g.setColor(java.awt.Color.YELLOW);p.g.drawLine(x,y,x(d),y(d));}
                ArcadeArt.mob(p,x,y-3,level[i]);p.mid("L"+level[i],x,y+14,-10,WHITE);
            }
        }
        bar(p,32,493,296,count/30.,GOLD);
        p.rect(21,512,134,42,14,CARD);
        p.mid(strongest?"Strongest first":"Gate first",88,533,-14,GOLD);
        p.rect(168,512,167,42,14,freezes>0||time<frozen?0x71e7ff:DIM);
        p.mid(time<frozen?"Frozen  "+(int)ceil(frozen-time)+"s":"Freeze  × "+freezes,251,533,-15,BG);
    }
}
