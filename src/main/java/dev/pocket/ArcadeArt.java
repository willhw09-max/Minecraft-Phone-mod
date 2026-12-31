package dev.pocket;

import java.awt.*;
import java.awt.geom.RoundRectangle2D;
import static dev.pocket.ArcadeHub.*;

final class ArcadeArt {
    static void banner(Phone p,int i,int x,int y,int w,int h){
        Graphics2D old=p.g;p.g=(Graphics2D)old.create();p.g.translate(x,y);
        p.g.clip(new RoundRectangle2D.Double(0,0,w,h,27,27));
        if(i>=8){
            try{cover(p,i,w,h);}finally{p.g.dispose();p.g=old;}
            return;
        }
        p.g.scale(w/162.,h/68.);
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
    /** Uniformly scale the 76 x 42 action area and extend only the scenery. */
    private static void cover(Phone p,int id,int w,int h){
        final int ink=0x171c39,cream=0xfff9dc,sun=0xffd452,mint=0x50f2c8,red=0xff535d,blue=0x5bbdff;
        int c=COLORS[id];
        p.g.setPaint(new GradientPaint(0,0,new Color(c),w*.36f,h*1.18f,new Color(CARD)));
        p.g.fillRect(0,0,w,h);
        double scale=Math.min(w/76.,h/42.);
        p.g.translate(w*.5-38*scale,h*.5-21*scale);
        p.g.scale(scale,scale);
        p.g.setRenderingHint(RenderingHints.KEY_ANTIALIASING,RenderingHints.VALUE_ANTIALIAS_OFF);
        for(int j=0;j<24;j++){
            int a=(j*53)%126-25,b=(j*29)%80-19;
            p.tint(a,b,2+j%3,2+j%3,0,WHITE,36);
        }
        for(int j=0;j<3;j++){
            int a=j==2?71:4+j*7,b=j==0?29:7;
            p.tint(a,b+2,5,1,0,cream,162);p.tint(a+2,b,1,5,0,cream,162);
        }
        p.tint(10,35,56,4,2,ink,91);
        switch(id){
            case 8->{ // A sketch in progress and a diagonal pencil
                box(p,15,5,37,32,ink);box(p,17,7,33,28,cream);
                box(p,17,31,33,4,0xdbcda4);
                for(int j=0;j<5;j++)box(p,20+j*6,4,2,6,ink);
                box(p,28,20,12,9,0xefa754);box(p,32,23,4,6,0x8c4350);
                for(int j=0;j<5;j++)box(p,24+j*2,20-j*2,20-j*4,2,red);
                for(int layer=0;layer<2;layer++)for(int j=0;j<24-layer*2;j++){
                    int wide=Math.min(5,1+j/2)-layer;
                    int color=j<3?ink:j<8?0xffdda0:j<18?sun:j<20?cream:red;
                    box(p,43+j+layer,32-j-wide,2,wide*2+1,layer==0?ink:color);
                }
                for(int j=8;j<18;j++)box(p,44+j,29-j,1,2,cream);
            }
            case 9->{ // Three masked seats
                for(int j=0;j<3;j++){
                    int a=new int[]{9,48,27}[j],b=j==2?12:16;
                    box(p,a-2,b+16,26,6,ink);box(p,a,b+17,22,4,j==2?0xa32856:0x3c5589);
                    box(p,a,b,22,18,ink);box(p,a+2,b+2,18,13,j==2?red:0x829bca);
                    box(p,a+4,b+2,10,2,j==2?0xff9784:0xb8e4ff);
                    box(p,a+3,b+6,16,6,ink);
                    box(p,a+6,b+7,3,3,j==2?sun:WHITE);box(p,a+13,b+7,3,3,j==2?sun:WHITE);
                }
                question(p,34,1,sun);
            }
            case 10->{ // Two diverging routes
                for(int d:new int[]{-1,1}){
                    int a=d<0?8:43,b=d<0?5:18,color=d<0?blue:red;
                    box(p,a,b+3,23,13,ink);box(p,a+2,b+5,19,9,color);
                    for(int j=0;j<5;j++){
                        int left=d<0?a-6+j*2:a+27-j*2;
                        box(p,left,b+8-j*2,2,3+4*j,ink);
                        if(j>0&&j<4)box(p,left,b+10-j*2,2,4*j-1,color);
                        if(j==4)box(p,left,b+5,2,9,color);
                    }
                    box(p,a+7,b+6,10,2,cream);
                }
                box(p,34,4,8,34,ink);box(p,36,6,4,30,0xd98343);box(p,36,6,2,30,sun);
                box(p,28,36,20,3,ink);
            }
            case 11->{ // Pattern board and mystery output
                box(p,10,6,31,31,ink);box(p,12,8,27,27,0xc57844);
                for(int j=0;j<9;j++){
                    int a=13+j%3*9,b=9+j/3*9;
                    box(p,a,b,7,7,0x643950);
                    if(j<3){box(p,a+1,b+1,5,4,mint);box(p,a+1,b+1,3,1,cream);}
                    if(j==4||j==7)box(p,a+2,b,3,7,sun);
                }
                box(p,43,20,8,3,WHITE);box(p,46,16,2,11,WHITE);box(p,48,18,2,7,WHITE);box(p,50,20,2,3,WHITE);
                box(p,54,13,16,18,ink);question(p,58,17,sun);
            }
            case 12->{ // Expressive, hand-drawn paired faces
                for(int j=0;j<2;j++){
                    int a=j==0?11:38,b=j==0?11:5;
                    box(p,a+3,b,20,27,ink);box(p,a,b+3,26,21,ink);
                    box(p,a+4,b+2,18,23,0xe4772e);box(p,a+2,b+5,22,16,sun);box(p,a+5,b+2,16,21,sun);
                    box(p,a+5,b+3,9,2,cream);
                    if(j==0){
                        box(p,a+3,b+8,20,3,ink);box(p,a+4,b+10,8,4,ink);box(p,a+14,b+10,8,4,ink);
                        box(p,a+8,b+17,10,2,ink);box(p,a+16,b+15,3,2,ink);
                    }else{
                        for(int i=0;i<2;i++){
                            int x=a+4+10*i;box(p,x,b+9,8,4,red);box(p,x,b+7,3,2,red);box(p,x+5,b+7,3,2,red);box(p,x+2,b+13,4,2,red);
                        }
                        box(p,a+8,b+17,10,4,ink);box(p,a+10,b+19,6,2,red);
                    }
                }
            }
            case 13->{ // Speaker cabinet, cone and stepped sound waves
                box(p,17,5,24,33,ink);box(p,19,7,20,29,0x815144);
                for(int j=0;j<3;j++)box(p,19+j*7,7,2,29,0xaf6a44);
                box(p,21,9,16,5,ink);box(p,23,11,7,1,mint);box(p,32,10,3,3,red);
                p.dot(29,25,9,ink);p.dot(29,25,6,0x50789c);p.dot(29,25,4,ink);p.dot(28,24,2,mint);
                for(int j=0;j<3;j++){
                    int x=45+j*8,y=16-j*4;
                    box(p,x,y,3,3,cream);box(p,x,39-y,3,3,cream);
                    box(p,x+2,y+2,3,38-2*y,cream);
                }
            }
            case 14->{ // Two check marks flank the false statement
                for(int j=0;j<3;j++){
                    int x=new int[]{5,47,26}[j],y=j==2?4:10;
                    box(p,x,y,24,28,ink);box(p,x+2,y+2,20,24,j==2?0xffd5ce:cream);
                    box(p,x+5,y+5,14,2,j==2?0xb15169:0x72a595);
                    if(j==2)for(int i=0;i<5;i++){
                        box(p,x+6+i*2,y+11+i*2,4,4,red);box(p,x+14-i*2,y+11+i*2,4,4,red);
                    }else for(int i=0;i<7;i++)box(p,x+4+i*2,y+17-Math.abs(i-2)*2,4,4,0x11896b);
                }
            }
            case 15->{ // Bank shot
                box(p,57,6,6,32,ink);box(p,58,7,2,30,cream);
                for(int j=0;j<5;j++){
                    int x=35+j*4;
                    box(p,x,23,1,6,cream);box(p,x+1,28,1,4,cream);box(p,x+2,32,1,4,cream);
                }
                box(p,36,28,16,1,cream);box(p,37,32,16,1,cream);
                box(p,31,19,29,5,ink);box(p,32,20,26,2,red);
                p.dot(23,16,12,ink);p.dot(23,16,10,0xff932d);
                box(p,13,15,20,2,ink);box(p,22,6,2,20,ink);
                for(int i:new int[]{-1,1}){
                    box(p,22+6*i,12,2,8,ink);box(p,22+7*i,10,2,2,ink);box(p,22+7*i,20,2,2,ink);
                }
                box(p,18,10,3,2,cream);box(p,7,23,5,2,sun);box(p,8,28,11,2,sun);
            }
            case 16->{ // Ball and striped goal
                box(p,-24,31,126,30,0x23875e);
                for(int j=0;j<10;j++)box(p,-24+14*j,31,7,30,0x2c9765);
                for(int j=0;j<6;j++){
                    box(p,37+j*5,10,1,22,0xbadbc7);box(p,37,10+j*4,26,1,0xbadbc7);
                }
                box(p,34,7,32,3,WHITE);box(p,34,9,3,25,WHITE);box(p,63,9,3,25,WHITE);
                p.tint(9,33,28,4,2,ink,100);
                p.dot(23,21,14,ink);p.dot(23,21,12,0xc5d7ef);p.dot(22,19,10,WHITE);
                for(int j=0;j<5;j++){
                    double t=j*2*Math.PI/5;
                    int x=(int)Math.round(11*Math.sin(t)),y=(int)Math.round(11*Math.cos(t));
                    box(p,20+x,18+y,6,5,ink);
                    p.g.setColor(new Color(ink));p.g.drawLine(23,21,23+x,21+y);
                }
                box(p,19,18,8,6,ink);box(p,21,16,4,9,ink);
            }
            case 17->{ // Faceoff
                p.tint(-27,5,130,32,1,0xcefbff,110);
                box(p,37,5,2,32,cream);
                p.g.setColor(new Color(cream));p.g.drawOval(26,9,24,24);
                for(int j=0;j<2;j++){
                    int x=j==0?17:60,y=j==0?26:15,hue=j==0?0x009edf:red;
                    p.dot(x,y+2,11,ink);p.dot(x,y,10,hue);p.dot(x,y,7,ink);p.dot(x,y-2,5,hue);box(p,x-3,y-5,5,2,cream);
                }
                box(p,25,15,10,1,WHITE);box(p,30,18,8,2,WHITE);
                p.dot(39,22,6,ink);p.dot(39,20,4,0x566388);box(p,36,18,4,1,WHITE);
            }
            case 18->{ // Buried loot and bingo grid
                box(p,10,6,31,31,ink);box(p,12,8,27,27,cream);
                for(int i=0;i<9;i++){
                    int a=13+i%3*9,b=9+i/3*9;
                    box(p,a,b,7,7,0xc3b291);
                    if(i%4==0||i==2||i==5){
                        int color=i%4==0?red:0x21a59c;
                        box(p,a+1,b+1,5,5,color);box(p,a+2,b+2,2,1,cream);
                    }
                }
                box(p,42,17,25,19,ink);box(p,44,19,21,15,0xb25933);box(p,44,19,21,4,sun);
                box(p,44,24,21,3,ink);box(p,51,23,7,7,ink);box(p,53,24,3,5,sun);
                gem(p,53,11,6,mint);gem(p,65,9,4,red);
            }
            case 19->{ // Offset tower and floating drop
                for(int j=0;j<5;j++){
                    int a=new int[]{17,23,27,21,34}[j],b=j==4?1:35-7*j,wide=38-j*3;
                    box(p,a,b,wide,7,ink);box(p,a+1,b+1,wide-2,5,new int[]{blue,mint,sun,red,0xad79ff}[j]);
                    box(p,a+2,b+1,wide-4,1,cream);p.tint(a+1,b+5,wide-2,1,0,ink,96);
                    for(int i=5;i<wide-3;i+=9)box(p,a+i,b+3,2,1,ink);
                }
                for(int i=0;i<3;i++)box(p,44+i*2,9+Math.min(i,2-i)*2,2,2,cream);
            }
        }
    }
    private static void box(Phone p,int x,int y,int w,int h,int color){p.rect(x,y,w,h,0,color);}
    private static void question(Phone p,int x,int y,int c){
        box(p,x+1,y,6,2,c);box(p,x,y+1,2,3,c);box(p,x+6,y+1,2,4,c);
        box(p,x+3,y+4,4,2,c);box(p,x+3,y+5,2,2,c);box(p,x+3,y+8,2,2,c);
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
