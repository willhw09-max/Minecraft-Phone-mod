package dev.pocket;

import java.awt.*;
import java.awt.geom.*;
import java.awt.image.*;
import static dev.pocket.Display.*;

/** Draw the metal rim once per size or color change. The inset matches Pose.local. */
final class Handset {
    private final Shell portrait=new Shell(),landscape=new Shell();
    private BufferedImage wallpaper,glass,homeWall,homeScaled;
    private static final class Shell {
        BufferedImage device;
        int color;
        int[] edge;
        void build(BufferedImage b,int rgb,int scale,boolean wide){
            color=rgb;device=b;
            Graphics2D g=b.createGraphics();
            g.setComposite(AlphaComposite.Clear);g.fillRect(0,0,b.getWidth(),b.getHeight());g.setComposite(AlphaComposite.SrcOver);
            g.scale(scale,scale);g.setRenderingHint(RenderingHints.KEY_ANTIALIASING,RenderingHints.VALUE_ANTIALIAS_ON);
            int w=b.getWidth()/scale,h=b.getHeight()/scale;
            Color metal=new Color(rgb),shadow=metal.darker().darker();
            var bevel=new LinearGradientPaint(0,0,w*.36f,h,new float[]{0,.17f,.44f,.7f,.9f,1},
                new Color[]{metal.brighter(),metal.darker(),metal,metal.darker(),metal,shadow});
            g.setColor(shadow);g.fillRoundRect(2,1,w-4,h-2,92,92);
            g.setPaint(bevel);g.fillRoundRect(3,2,w-6,h-6,90,90);
            g.setStroke(new BasicStroke(1.25f));g.setColor(new Color(255,255,255,126));g.drawRoundRect(4,3,w-9,h-9,89,89);
            g.setColor(new Color(rgb));g.fillRoundRect(7,6,w-14,h-14,85,85);
            g.setColor(new Color(0x19191d));g.fillRoundRect(10,10,w-20,h-20,78,78);
            g.setColor(new Color(0x050507));g.fillRoundRect(12,12,w-24,h-24,74,74);
            if(wide){g.translate(0,h);g.rotate(-Math.PI/2);}
            g.setColor(new Color(0x24242a));g.fillRoundRect(164,12,68,3,3,3);
            for(int i=0;i<4;i++){
                int x=i==3?391:0,y=new int[]{120,183,253,201}[i],length=new int[]{31,53,53,81}[i];
                g.setColor(shadow);g.fillRoundRect(x,y,5,length,4,4);
                g.setColor(new Color(rgb).brighter());g.fillRoundRect(x+1,y+1,2,length-4,2,2);
            }
            g.dispose();
            int r=30*scale;edge=new int[r];
            for(int i=0;i<r;i++)edge[i]=(int)Math.round(r-Math.sqrt(r*r-(r-i-.5)*(r-i-.5)));
        }
    }
    void reset(){portrait.device=null;landscape.device=null;homeWall=homeScaled=null;}
    BufferedImage present(Phone p,BufferedImage screen,boolean wide){
        var shell=wide?landscape:portrait;
        BufferedImage result=wide?p.side:p.body;
        int d=p.density;
        if(shell.device!=result||shell.color!=p.caseRgb)shell.build(result,p.caseRgb,d,wide);
        int dx=wide?20:18,dy=wide?18:20;
        if(p.motion.running(p.now-p.transition)){
            Graphics2D g=result.createGraphics();g.scale(d,d);g.translate(dx,dy);
            g.clip(new RoundRectangle2D.Float(0,0,p.w,p.h,60,60));
            g.setColor(Color.BLACK);g.fillRect(0,0,p.w,p.h);
            p.motion.draw(p,g,screen);g.dispose();
        }else{
            int[] src=((DataBufferInt)screen.getRaster().getDataBuffer()).getData();
            int[] dst=((DataBufferInt)result.getRaster().getDataBuffer()).getData();
            int stride=screen.getWidth(),rows=screen.getHeight(),out=result.getWidth();
            for(int y=0;y<rows;y++){
                int i=Math.min(y,rows-1-y),e=i<shell.edge.length?shell.edge[i]:0;
                System.arraycopy(src,y*stride+e,dst,(dy*d+y)*out+dx*d+e,stride-2*e);
            }
        }
        return result;
    }
    void status(Phone p,int c){
        boolean mic=p.net.mic||p.net.recording,video=p.video()||p.webcamPreview!=null;
        boolean call=(p.net.active||p.net.outgoing)&&!p.page.equals("Call");
        int r=call?61:42;
        p.rect(180-r,6,2*r,23,12,0);
        if(call){
            CallUI.glyph(p.g,"answer",146,18,0x52dc8d);
            p.mid(p.net.active?Phone.duration(p.now-p.net.callSince):"Calling",193,17,-13,0x5df28d);
            p.hit(112,1,136,31,()->p.open("Call"));
        }else{
            p.dot(210,17,5,0x10121d);p.dot(210,17,3,0x151f32);p.dot(211,16,1,0x41516d);
            Alerts.island(p);
        }
        if(mic||video)p.dot(180+r+8,17,3,video?GREEN:0xff9f0a);
        if(!p.page.equals("Lock"))p.mid(p.clock(),50,17,-14,c);
        if(call)p.hit(12,0,83,31,()->p.open("Call"));
        for(int i=0;i<4;i++)p.tint(266+i*4,22-4-i*2,3,4+i*2,1,c,p.net.online?255:126);
        Graphics2D g=p.g;
        g.setColor(new Color(c));g.setStroke(new BasicStroke(2f,BasicStroke.CAP_ROUND,BasicStroke.JOIN_ROUND));
        g.drawArc(288,12,17,16,45,90);g.drawArc(291,15,11,11,45,90);p.dot(297,21,2,c);
        g.setStroke(new BasicStroke(1));g.setColor(new Color(0x88ffffff&(c|0xff000000),true));
        g.drawRoundRect(312,12,22,10,5,5);p.rect(336,15,2,4,1,c);p.rect(314,14,18,6,2,c);
    }
    /** Cache the expensive full-screen wallpaper scaling; no extra 4K-sized cache. */
    void background(Phone p){
        BufferedImage bg=p.wall();if(bg==null)return;
        if(p.density>3){p.cover(bg,0,0,p.w,p.h,0);return;}
        int width=p.w*p.density,height=p.h*p.density;
        if(homeWall!=bg||homeScaled==null||homeScaled.getWidth()!=width||homeScaled.getHeight()!=height){
            homeWall=bg;homeScaled=canvas(width,height);
            Graphics2D q=homeScaled.createGraphics();
            q.setRenderingHint(RenderingHints.KEY_INTERPOLATION,RenderingHints.VALUE_INTERPOLATION_NEAREST_NEIGHBOR);
            double scale=Math.max(p.w/(double)bg.getWidth(),p.h/(double)bg.getHeight());
            int wi=(int)Math.ceil(bg.getWidth()*scale),he=(int)Math.ceil(bg.getHeight()*scale);
            q.drawImage(bg,(p.w-wi)/2*p.density,(p.h-he)/2*p.density,wi*p.density,he*p.density,null);
            q.dispose();
        }
        p.g.drawImage(homeScaled,0,0,p.w,p.h,null);
    }
    void dock(Phone p){
        BufferedImage bg=p.wall();
        if(bg!=wallpaper){
            wallpaper=bg;
            BufferedImage tiny=canvas(32,57);
            Graphics2D g=tiny.createGraphics();
            g.setRenderingHint(RenderingHints.KEY_INTERPOLATION,RenderingHints.VALUE_INTERPOLATION_BILINEAR);
            double s=Math.max(32./bg.getWidth(),57./bg.getHeight());
            int w=(int)Math.ceil(s*bg.getWidth()),h=(int)Math.ceil(s*bg.getHeight());
            g.drawImage(bg,(32-w)/2,(57-h)/2,w,h,null);g.dispose();
            glass=resized(tiny,360,640);
        }
        var g=p.g;Shape saved=g.getClip();
        g.clip(new RoundRectangle2D.Float(12,538,336,85,55,55));
        g.drawImage(glass,0,0,null);g.setClip(saved);
        p.tint(12,538,336,85,28,p.dark?0x131524:WHITE,p.dark?100:87);
        g.setColor(new Color(255,255,255,82));g.drawRoundRect(12,538,335,84,54,54);
    }
    void label(Phone p,String value,int cx,int y,int maxWidth,int size){
        int fs=size;
        while(fs>10&&p.width(value,-fs)>maxWidth)fs--;
        String s=p.fit(value,maxWidth,-fs);
        int x=cx-p.width(s,-fs)/2,b=y+(p.g.getFontMetrics().getAscent()-p.g.getFontMetrics().getDescent())/2;
        p.g.setColor(new Color(0,0,0,104));
        for(int j=0;j<2;j++)p.g.drawString(s,x,b+1+j);
        p.g.setColor(Color.WHITE);p.g.drawString(s,x,b);
    }
}

