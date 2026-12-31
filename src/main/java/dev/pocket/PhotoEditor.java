package dev.pocket;

import java.awt.*;
import java.awt.image.BufferedImage;
import java.util.*;
import java.util.List;
import static dev.pocket.Display.*;

final class PhotoEditor {
    static final String[] FILTER={"Original","Mono","Warm","Cool","Vivid"};
    private static final WeakHashMap<Phone,PhotoEditor> editors=new WeakHashMap<>();
    private final LinkedHashMap<BufferedImage,List<BufferedImage>> motion=new LinkedHashMap<>();
    private BufferedImage source,preview;
    private boolean editing,square;
    private int filter,turn;
    private long started;
    static void attach(Phone p,BufferedImage b,List<BufferedImage> frames){
        var e=editors.computeIfAbsent(p,k->new PhotoEditor());
        e.motion.put(b,frames);
        while(e.motion.size()>4)e.motion.remove(e.motion.keySet().iterator().next());
    }
    static boolean moving(Phone p,long ms){
        if(!"Photo".equals(p.page))return false;
        var e=editors.get(p);
        return e!=null&&e.started!=0&&!e.editing&&ms-e.started<1650;
    }
    static boolean editing(Phone p){
        var editor=editors.get(p);
        return editor!=null&&editor.editing&&p.page.equals("Photo");
    }
    static void leave(Phone p){
        var e=editors.get(p);
        if(e!=null){e.source=e.preview=null;e.started=0;e.editing=false;}
    }
    static BufferedImage apply(BufferedImage b,int filter,int turn,boolean square){
        int w=b.getWidth(),h=b.getHeight();
        if(square){
            int n=Math.min(w,h);b=b.getSubimage((w-n)/2,(h-n)/2,n,n);w=h=n;
        }
        var out=canvas(turn%2==0?w:h,turn%2==0?h:w);
        Graphics2D g=out.createGraphics();
        g.translate(out.getWidth()/2.,out.getHeight()/2.);
        g.rotate(Math.PI*turn/2);g.translate(-w/2.,-h/2.);
        g.drawImage(b,0,0,null);g.dispose();
        if(filter==0)return out;
        int[] px=((java.awt.image.DataBufferInt)out.getRaster().getDataBuffer()).getData();
        for(int i=0;i<px.length;i++){
            int c=px[i],r=c>>16&255,v=c>>8&255,z=c&255,l=(r*3+v*6+z)/10;
            switch(filter){
                case 1->r=v=z=l;
                case 2->{r+=25;v+=6;z-=17;}
                case 3->{z+=25;v+=5;r-=16;}
                case 4->{r+=(r-l)/2;v+=(v-l)/2;z+=(z-l)/2;}
            }
            px[i]=(c&0xff000000)|(Math.clamp(r,0,255)<<16)|(Math.clamp(v,0,255)<<8)|Math.clamp(z,0,255);
        }
        return out;
    }
    static void draw(Phone p){
        if(p.photo==null||!p.photoOrigin.isEmpty()||p.album.pathOf(p.photo)==null)return;
        var e=editors.computeIfAbsent(p,k->new PhotoEditor());
        if(e.source!=p.photo){leave(p);e.source=p.photo;}
        e.controls(p);
    }
    private void controls(Phone p){
        if(!editing){
            var frames=motion.get(source);
            if(frames!=null){
                int i=(int)((p.now-started)*12/1000);
                if(i>=frames.size())started=0;
                if(started!=0&&i>=0&&i<frames.size())fitImage(p,frames.get(i),466);
                p.button("Play Live",10,502,104,35,0x363639,()->started=p.now);
                p.button("Keep clip",122,502,108,35,0x363639,()->p.info(p.recorder.motion(frames)?"Saving in Videos":"Video busy"));
            }
            p.button("Edit",251,502,98,35,0x363639,()->{editing=true;square=false;turn=filter=0;preview=null;});
            return;
        }
        p.hits.clear();p.rect(0,0,360,640,0,0);
        p.button("Cancel",10,31,95,36,0x353537,()->editing=false);
        p.mid("Edit",173,50,-17,WHITE);
        p.button("Save copy",235,31,116,36,BLUE,()->{
            var copy=apply(source,filter,turn,square);p.album.save(copy,false);p.photo=copy;leave(p);p.info("Copy added to Library");
        });
        if(preview==null)preview=apply(source,filter,turn,square);
        fitImage(p,preview,402);
        p.mid("Original stays in your Library",180,501,13,0xcacaca);
        p.button(FILTER[filter],8,525,112,46,BLUE,()->{filter=(filter+1)%FILTER.length;preview=null;});
        p.button("Rotate",126,525,105,46,0x383838,()->{turn=(turn+1)%4;preview=null;});
        p.button(square?"Full":"Square",237,525,115,46,0x383838,()->{square=!square;preview=null;});
    }
    private void fitImage(Phone p,BufferedImage b,int height){
        double k=Math.min(360./b.getWidth(),(double)height/b.getHeight());
        int w=(int)(b.getWidth()*k),h=(int)(b.getHeight()*k);
        p.g.drawImage(b,(360-w)/2,76+(height-h)/2,w,h,null);
    }
}
