package dev.pocket;

import java.awt.geom.RoundRectangle2D;

final class ContactStyle {
    private ContactStyle(){}
    private static final String[] LABELS={"Default","Glass","Bell","Pluck"};
    private static int custom(Phone p,String name){
        return Math.clamp(p.number("ring."+name,-1),-1,2);
    }
    static int ring(Phone p,String name){
        int selected=custom(p,name);
        return selected<0?p.ring:selected;
    }
    static void chooser(Phone p,String name,int y){
        int value=custom(p,name);
        p.row(y,"Ringtone",LABELS[value+1],()->{
            int next=value==2?-1:value+1;
            p.album.set("ring."+name,next);
            p.ping(4+ring(p,name));
        });
    }
    static boolean paint(Phone p,String name,int x,int y,int radius){
        if(p.net.cloudMode&&!p.net.me.equals(name))return false;
        var portrait=SkinCache.face(name);
        if(portrait==null)return false;
        var g=p.g;
        var clip=g.getClip();
        int d=2*radius;
        g.clip(new RoundRectangle2D.Float(x-radius,y-radius,d,d,radius*.6f,radius*.6f));
        g.drawImage(portrait,x-radius,y-radius,d,d,null);
        g.setClip(clip);return true;
    }
}