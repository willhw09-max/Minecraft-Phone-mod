package dev.pocket;

import java.awt.*;
import java.awt.geom.RoundRectangle2D;
import java.util.function.IntConsumer;

/** Shared navigation and scrolling primitives for the local utility apps. */
final class AppPanel {
    private AppPanel(){}
    static void title(Phone p,String title){
        p.title("");
        p.text(title,17,87,-30,p.ink);
    }
    static void link(Phone p,String label,int right,int y,int color,Runnable click){
        p.right(label,right,y,-15,color);
        int width=Math.max(52,p.width(label,-15)+20);
        p.hit(right+10-width,y-21,width,42,click);
    }
    static void action(Phone p,String label,int x,int top,int width,int color,Runnable click){
        p.rect(x,top,width,44,13,p.tile);
        p.mid(label,x+width/2,top+22,-15,color);
        p.hit(x,top,width,44,click);
    }
    static void empty(Phone p,String icon,int y,String title,String first,String second){
        p.icon(icon,180,y,59);
        p.mid(title,180,y+60,-21,p.ink);
        p.mid(first,180,y+91,15,p.sub);
        if(!second.isEmpty())p.mid(second,180,y+112,15,p.sub);
    }
    static void tabs(Phone p,int top,String[] labels,int selected,IntConsumer select){
        int w=328/labels.length;
        p.rect(16,top,328,39,12,p.dark?0x25252a:0xe1e1e7);
        for(int i=0;i<labels.length;i++){
            int x=16+i*w,n=i;
            if(i==selected){
                p.tint(x+2,top+3,w-4,35,10,0,24);
                p.rect(x+2,top+2,w-4,35,10,p.dark?0x55555e:0xffffff);
            }else if(i>0&&i-1!=selected)p.rect(x,top+11,1,17,0,p.dark?0x515158:0xc3c3cb);
            p.mid(labels[i],x+w/2,top+19,i==selected?-14:14,p.ink);
            p.hit(x,top-2,w,43,()->{select.accept(n);p.scroll=0;});
        }
    }
    interface PaintRow {void draw(int index,int y);}
    static void group(Phone p,int top,int bottom,int count,int row,PaintRow paint){
        int height=Math.max(0,bottom-top),full=count*row;
        p.limit=Math.max(0,full-height);
        p.scroll=Math.clamp(p.scroll,0,p.limit);
        if(count==0)return;
        int visible=Math.min(height,full);
        Shape old=p.g.getClip();
        p.rect(16,top,328,visible,15,p.tile);
        p.g.clip(new RoundRectangle2D.Float(16,top,328,visible,30,30));
        for(int i=p.scroll/row;i<count;i++){
            int y=top+i*row-p.scroll;
            if(y>=bottom)break;
            paint.draw(i,y);
        }
        p.g.setClip(old);
        if(p.limit>0){
            int h=Math.max(22,height*height/full);
            p.tint(351,top+(height-h)*p.scroll/p.limit,3,h,2,p.sub,95);
        }
    }
    static void tap(Phone p,int x,int y,int w,int h,int top,int bottom,Runnable run){
        int lo=Math.max(y,top),hi=Math.min(y+h,bottom);
        if(lo<hi)p.hit(x,lo,w,hi-lo,run);
    }
    static void chevron(Phone p,int x,int y){
        Graphics2D q=(Graphics2D)p.g.create();
        q.setStroke(new BasicStroke(2.1f,BasicStroke.CAP_ROUND,BasicStroke.JOIN_ROUND));
        q.setColor(new Color(p.dark?0x78787f:0xb3b4bc));
        q.drawLine(x-3,y-5,x+2,y);q.drawLine(x+2,y,x-3,y+5);q.dispose();
    }
    static void progress(Phone p,int x,int y,int w,double fraction,int color){
        p.rect(x,y,w,6,3,p.line);
        int filled=(int)Math.round(w*Math.clamp(fraction,0.0,1.0));
        if(filled>0)p.rect(x,y,Math.max(6,filled),6,3,color);
    }
}
