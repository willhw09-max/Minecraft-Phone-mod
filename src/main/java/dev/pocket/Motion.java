package dev.pocket;

import java.awt.*;
import java.awt.geom.RoundRectangle2D;
import java.awt.image.BufferedImage;

/** The projection moves the case. This compositor handles the display inside the bezel. */
final class Motion {
    private BufferedImage old;
    private String from="",to="";
    private boolean backwards,wasWide;
    private int anchorX,anchorY;
    private long duration;
    private static double smooth(double t){return t*t*(3-2*t);}
    static double ease(double t){return 1-Math.pow(1-Math.clamp(t,0,1),3);}
    private static boolean privateScreen(String name){
        if(AssistantUI.family(name))return true;
        return switch(name){case "Camera","Webcam","Network","Call","Photo","Thread","Library","Attach","Photo Album","Photo Albums","Hidden Gate","Hide Gate","Hidden","Hidden Photo","Change Password","Snap","YouTube","Google"->true;default->false;};
    }
    void begin(Phone p,String next,boolean back){
        from=p.page;to=next;backwards=back;wasWide=p.wide();
        boolean launch=from.equals("Home"),close=next.equals("Home");
        duration=from.equals("Lock")&&close?315:close||launch?245:200;
        if(privateScreen(from)||p.net.incoming){
            old=null;duration=145;return;
        }
        Point a=anchor(p,launch?next:from);
        anchorX=a.x;anchorY=a.y;
        BufferedImage b=wasWide?p.landscape:p.portrait;
        if(old==null||old.getWidth()!=b.getWidth()||old.getHeight()!=b.getHeight())old=Display.canvas(b.getWidth(),b.getHeight());
        Graphics2D g=old.createGraphics();g.drawImage(b,0,0,null);g.dispose();
    }
    private Point anchor(Phone p,String name){
        int i=0;
        for(String s:Phone.APPS)if(p.installed(s)){
            if(s.equals(name))return new Point(55+(i%4)*83,97+((i%20)/4)*85);i++;
        }
        i=0;
        for(String s:Phone.DOCK){if(s.equals(name))return new Point(60+(i*80),580);i++;}
        return new Point(180,360);
    }
    boolean running(long ms){return duration>0&&ms>=0&&ms<duration;}
    private void card(Graphics2D q,BufferedImage image,double t,int w,int h){
        double x=(anchorX-30)*(1-t),y=(anchorY-30)*(1-t);
        double a=60+(w-60)*t,b=60+(h-60)*t,r=27*(1-t);
        Graphics2D c=(Graphics2D)q.create();
        c.clip(new RoundRectangle2D.Double(x,y,a,b,r,r));
        c.drawImage(image,(int)x,(int)y,(int)Math.ceil(a),(int)Math.ceil(b),null);
        c.dispose();
    }
    void draw(Phone p,Graphics2D q,BufferedImage image){
        int w=p.w,h=p.h;
        long dt=p.now-p.transition;
        if(!running(dt)||p.net.incoming||p.alarm){q.drawImage(image,0,0,w,h,null);return;}
        float t=(float)Math.clamp(dt/(double)duration,0,1),u=(float)ease(t);
        q.clipRect(0,0,w,h);
        q.setRenderingHint(RenderingHints.KEY_INTERPOLATION,RenderingHints.VALUE_INTERPOLATION_BILINEAR);
        if(old==null||wasWide!=p.wide()){
            int d=(int)((1-u)*24);
            q.setColor(Color.BLACK);q.fillRect(0,0,w,h);
            q.drawImage(image,d,d,w-2*d,h-2*d,null);
        }else if(from.equals("Lock")&&to.equals("Home")){
            q.drawImage(old,0,(int)(-55*smooth(t)),w,h,null);
            q.setColor(new Color(0,0,0,(int)(115*Math.sin(Math.PI*t))));
            q.fillRect(0,0,w,h);
            q.setComposite(AlphaComposite.SrcOver.derive((float)smooth(Math.clamp((t-.2)/.8,0,1))));
            int d=(int)(30*(1-smooth(t)));q.drawImage(image,-d,-2*d,w+2*d,h+4*d,null);
        }else if(from.equals("Home")){
            q.drawImage(old,0,0,w,h,null);
            q.setColor(new Color(0,0,0,(int)(95*u)));q.fillRect(0,0,w,h);
            card(q,image,u,w,h);
        }else if(to.equals("Home")){
            q.drawImage(image,0,0,w,h,null);
            q.setComposite(AlphaComposite.SrcOver.derive(1-t*t));
            card(q,old,1-u,w,h);
        }else if(to.equals("Recent")||to.equals("Attach")||to.equals("Share")||to.equals("Search")){
            q.drawImage(old,0,0,w,h,null);
            q.drawImage(image,0,(int)(h*(1-u)),w,h,null);
        }else{
            float distance=backwards?u:1-u;
            int x=(int)(distance*w);
            q.drawImage(backwards?image:old,(x-w)/4,0,w,h,null);
            q.setColor(new Color(0,0,0,(int)(72*(1-distance))));q.fillRect(0,0,x,h);
            q.drawImage(backwards?old:image,x,0,w,h,null);
        }
    }
}
