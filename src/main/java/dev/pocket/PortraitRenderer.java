package dev.pocket;

import java.awt.*;
import java.awt.geom.AffineTransform;
import java.awt.image.BufferedImage;
import static java.lang.Math.*;

/** Orthographic skin boxes. UV rectangles follow the standard 64-pixel player layout. */
final class PortraitRenderer {
    private final Graphics2D g;
    private final BufferedImage texture;
    private final int scale;
    private PortraitRenderer(Graphics2D g,BufferedImage texture){
        this.g=g;this.texture=texture;this.scale=texture.getWidth()/64;
    }
    private void face(double x,double y,double ax,double ay,double bx,double by,
                      int u,int v,int w,int h,int shade){
        if(abs(ax*by-ay*bx)<1)return;
        var tile=texture.getSubimage(u*scale,v*scale,w*scale,h*scale);
        int width=tile.getWidth(),height=tile.getHeight();
        var old=g.getTransform();
        g.transform(new AffineTransform(ax/width,ay/width,bx/height,by/height,x,y));
        g.drawImage(tile,0,0,null);
        if(shade>0){
            g.setColor(new Color(0,0,0,shade));g.fillRect(0,0,width,height);
        }
        g.setTransform(old);
    }
    private void box(double cx,double cy,double unit,double yaw,double pitch,
                     int u,int v,int w,int h,int d,boolean overlay){
        double a=unit*w*cos(yaw),b=-unit*w*sin(yaw)*sin(pitch);
        double c=unit*h*cos(pitch),dx=unit*d*sin(yaw),dy=unit*d*cos(yaw)*sin(pitch);
        double x=cx+(dx-a)/2, y=cy+(dy-b-c)/2;
        if(dx>0)face(x-dx,y-dy,dx,dy,0,c,u,v+d,d,h,overlay?0:57);
        else face(x+a,y+b,-dx,-dy,0,c,u+d+w,v+d,d,h,overlay?0:66);
        if(dy>0)face(x-dx,y-dy,a,b,dx,dy,u+d,v,w,d,overlay?0:20);
        else face(x,y+c,a,b,-dx,-dy,u+d+w,v,w,d,overlay?0:83);
        face(x,y,a,b,0,c,u+d,v+d,w,h,0);
    }
    static BufferedImage draw(BufferedImage skin,BufferedImage background,boolean slim,int layers,
                              double turn,double pitch,double stride,boolean crouch,double t){
        var out=new BufferedImage(360,480,BufferedImage.TYPE_INT_RGB);
        var g=out.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION,RenderingHints.VALUE_INTERPOLATION_NEAREST_NEIGHBOR);
        g.drawImage(background,0,0,360,480,null);
        g.setColor(new Color(16,25,48,42));g.fillRect(0,0,360,480);
        if(skin==null){
            g.setColor(new Color(0x344861));g.fillOval(103,86,154,154);g.fillRoundRect(44,259,272,290,128,128);
            g.dispose();return out;
        }
        var r=new PortraitRenderer(g,skin);
        double step=sin(11*t)*stride,bob=abs(step)*9+sin(t*2.8)*2;
        double cx=180+step*8,cy=189+bob+(crouch?30:0);
        double yaw=max(-.58,min(.58,turn)),tilt=max(-.38,min(.38,pitch));
        double bx=cx-42*sin(yaw),by=cy+222;
        int w=slim?3:4;
        for(int part=-1;part<=1;part++){
            int side=part==0?0:part*(yaw>0?-1:1);
            if(side==0){
                r.box(bx,by,22,yaw,0,16,16,8,12,4,false);
                if((layers&2)!=0)r.box(bx,by,22.7,yaw,0,16,32,8,12,4,true);
            }else{
                double x=bx+side*(4+w*.5)*22*cos(yaw),y=by+side*step*19;
                r.box(x,y,22,yaw,side*step*.39,side<0?40:32,side<0?16:48,w,12,4,false);
                if((layers&(side<0?4:8))!=0)
                    r.box(x,y,22.8,yaw,side*step*.39,side<0?40:48,side<0?32:48,w,12,4,true);
            }
        }
        r.box(cx,cy,25,yaw*.3,tilt,0,0,8,8,8,false);
        if((layers&1)!=0)r.box(cx,cy,27.4,yaw*.3,tilt,32,0,8,8,8,true);
        g.dispose();return out;
    }
}
