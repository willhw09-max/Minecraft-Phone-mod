package dev.pocket;

import java.awt.*;
import java.awt.geom.RoundRectangle2D;
import static dev.pocket.ArcadeHub.*;

final class ArcadeArt {
    static void banner(Phone p,int i,int x,int y,int w,int h){
        Graphics2D old=p.g;p.g=(Graphics2D)old.create();p.g.translate(x,y);
        p.g.clip(new RoundRectangle2D.Double(0,0,w,h,27,27));p.g.scale(w/162.,h/68.);
        int c=COLORS[i];
        p.g.setPaint(new GradientPaint(0,0,new Color(c),90,128,new Color(CARD)));p.g.fillRect(0,0,163,69);
        for(int j=0;j<12;j++)p.tint(j*17%156,j*j*31%62,7,7,1,WHITE,75);
        p.tint(39,51,84,8,4,BG,96);
        switch(i){
            case 0->{for(int j=0;j<3;j++)pin(p,74+17*j,40-j*3);ball(p,65,40,15);}
            case 1->{p.rect(57,48,48,6,3,0x216047);p.rect(85,10,3,42,0,WHITE);p.rect(88,10,22,14,1,0xf73955);p.dot(63,45,8,WHITE);}
            case 2->{for(int j=0;j<3;j++)mob(p,56+j*25,39-(j%2)*11,j);}
            case 3->{p.rect(0,16,162,38,0,CARD);for(int j=0;j<8;j++)p.rect(j*24,33,14,3,1,WHITE);kart(p,80,34,0,0xff5b59,1.65);}
            case 4->{for(int j=0;j<3;j++){p.rect(40+j*29,41-j*7,26,18,4,CARD);p.rect(40+j*29,37-j*7,26,14,4,WHITE);}mob(p,81,21,1);}
            case 5->{for(int j=0;j<3;j++)gem(p,53+j*28,38-(j%2)*10,13,j==1?0x65ffff:GOLD);}
            case 6->{fish(p,80,34,21,0xffac54);}
            case 7->{for(int j=0;j<6;j++){int a=50+22*(j%3),b=34-22*(j/3);p.rect(a,b,20,20,3,COLORS[(j+3)%7]);p.tint(a,b+15,20,5,1,BG,68);}}
        }
        p.g.dispose();p.g=old;
    }
    static void ball(Phone p,int x,int y,int r){
        p.dot(x,y,r,0x342758);p.dot(x,y-2,r-2,0x7151cd);
        for(int j=0;j<3;j++)p.dot(x-4+j%2*7,y-6+j/2*7,2,BG);
    }
    static void pin(Phone p,int x,int y){
        p.dot(x,y,7,WHITE);p.rect(x-4,y-15,8,17,3,WHITE);p.dot(x,y-16,5,WHITE);p.rect(x-4,y-10,8,4,0,0xef3856);
    }
    static void mob(Phone p,int x,int y,int i){
        p.rect(x-11,y-12,22,24,5,CARD);p.rect(x-10,y-11,20,19,4,COLORS[(i*2+2)%8]);
        p.rect(x-8,y-4,16,6,2,BG);p.dot(x-4,y-1,2,WHITE);p.dot(x+4,y-1,2,WHITE);
    }
    static void gem(Phone p,int x,int y,int r,int c){
        p.g.setColor(new Color(c));p.g.fillPolygon(new int[]{x-r,x-r/2,x+r/2,x+r,x},new int[]{y-r/3,y-r,y-r,y-r/3,y+r},5);
        p.tint(x-r/2,y-r+3,r,4,1,WHITE,140);
    }
    static void kart(Phone p,int x,int y,double angle,int c,double scale){
        var t=p.g.getTransform();p.g.translate(x,y);p.g.rotate(angle);p.g.scale(scale,scale);
        p.rect(-11,-8,21,16,3,BG);p.rect(-14,-6,27,12,3,c);
        p.rect(-6,-5,10,10,2,CARD);p.rect(2,-4,3,8,0,0x87eaff);
        p.rect(-13,-7,3,14,1,WHITE);p.g.setTransform(t);
    }
    static void fish(Phone p,int x,int y,int r,int c){
        p.g.setColor(new Color(c));p.g.fillPolygon(new int[]{x+r/2,x+2*r,x+2*r},new int[]{y,y-r,y+r},3);
        p.g.fillOval(x-r*3/2,y-r,r*3,r*2);p.tint(x-r,y+r/3,r*2,r/3,5,WHITE,120);
        p.dot(x-r/2,y-r/4,Math.max(2,r/4),WHITE);p.dot(x-r/2,y-r/4,Math.max(1,r/7),BG);
    }
}
