package dev.pocket;

import java.awt.*;
import java.awt.image.BufferedImage;
import java.awt.geom.RoundRectangle2D;
import java.io.*;
import javax.imageio.ImageIO;
import java.util.*;
import java.util.List;

abstract class Display {
    static final int BLUE=0x087df7, GREEN=0x23b960, RED=0xfa4049, WHITE=0xffffff, BLACK=0x08090b;
    static final String[] WALLS={"Frog Pond","Night Watch","Creeper"};
    static final Map<String, BufferedImage> images=new HashMap<>();
    static final Map<Integer, Font> fonts=new HashMap<>();
    static final String family=new Font("Segoe UI",0,14).getFamily().equals("Dialog")?"SansSerif":"Segoe UI";
    record Hit(Rectangle box,Runnable action) {}
    final List<Hit> hits=new ArrayList<>();
    Graphics2D g;
    int w,h,ink,sub,paper,tile,line,accent;
    boolean dark;
    static BufferedImage canvas(int w,int h){return new BufferedImage(w,h,BufferedImage.TYPE_INT_ARGB);}
    static BufferedImage art(String name) {
        if(name.equals("Calendar")){
            String key="calendar.day."+java.time.LocalDate.now().getDayOfMonth();
            return images.computeIfAbsent(key,n->AppSymbols.create("Calendar"));
        }
        return images.computeIfAbsent(name,n->{
            String id=n.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]","");
            if(n.equals("Arcade"))return ArcadeHub.icon();
            if(PhoneShell.NEW.contains(n))return AppSymbols.create(n);
            if(n.equals("Google"))return googleIcon();
            if(n.equals("Assistant"))return AssistantUI.icon();
            if(n.equals("Maps"))return MapsUI.icon();
            if(n.equals("Snap"))return SnapUI.icon();
            if(n.equals("TikTok"))return TikTokUI.icon();
            if(n.equals("Music"))return MusicUI.icon();
            if(n.equals("Notes"))return NotesUI.icon();
            if(n.equals("Weather"))return WeatherUI.icon();
            try(InputStream in=Display.class.getResourceAsStream("/assets/pocket/art/"+id+".png")){
                if(in!=null)return ImageIO.read(in);
            }catch(IOException ignored){}
            BufferedImage b=canvas(96,96);
            Graphics2D q=b.createGraphics();q.setColor(new Color(BLUE));q.fillRoundRect(0,0,96,96,24,24);
            q.setColor(Color.WHITE);q.setFont(new Font(family,1,40));q.drawString(n.substring(0,1),34,62);q.dispose();return b;
        });
    }
    static BufferedImage googleIcon(){
        BufferedImage b=canvas(96,96);Graphics2D q=b.createGraphics();
        q.setRenderingHint(RenderingHints.KEY_ANTIALIASING,RenderingHints.VALUE_ANTIALIAS_ON);
        q.setColor(Color.WHITE);q.fillRoundRect(0,0,96,96,25,25);
        q.setStroke(new BasicStroke(10,BasicStroke.CAP_BUTT,BasicStroke.JOIN_ROUND));
        int[] colors={0x4285f4,0x34a853,0xfbbc05,0xea4335};int[] starts={-48,-142,-220,-315};int[] lengths={48,94,78,95};
        for(int i=0;i<4;i++){q.setColor(new Color(colors[i]));q.drawArc(23,23,50,50,starts[i],-lengths[i]);}
        q.setColor(new Color(0x4285f4));q.fillRect(49,43,29,10);q.dispose();return b;
    }
    void start(BufferedImage buf,boolean night,int scale){
        w=buf.getWidth()/scale;h=buf.getHeight()/scale;dark=night;
        ink=night?0xf7f7fa:0x15151a;sub=night?0xabaebc:0x696975;paper=night?0x050507:0xf2f2f7;
        tile=night?0x1c1c20:WHITE;line=night?0x343438:0xdbdbe0;accent=night?0x51a8ff:0x0372ed;
        g=buf.createGraphics();g.scale(scale,scale);
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING,RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION,RenderingHints.VALUE_INTERPOLATION_NEAREST_NEIGHBOR);
    }
    void rect(int x,int y,int width,int height,int r,int c){
        g.setColor(new Color(c));g.fillRoundRect(x,y,width,height,r*2,r*2);
    }
    void tint(int x,int y,int width,int height,int r,int c,int alpha){
        g.setColor(new Color((c&0xffffff)|(Math.clamp(alpha,0,255)<<24),true));g.fillRoundRect(x,y,width,height,r*2,r*2);
    }
    void dot(int x,int y,int r,int c){g.setColor(new Color(c));g.fillOval(x-r,y-r,r*2,r*2);}
    void font(int size){g.setFont(fonts.computeIfAbsent(size,v->new Font(family,v<0?1:0,Math.abs(v))));}
    int width(String str,int size){font(size);return EmojiArt.layout(g,str,0,0,false);}
    String fit(String s,int px,int size){
        if(s==null)return "";
        if(width(s,size)<=px)return s;
        int len=s.length();
        while(len>0 && width(s.substring(0,len)+"…",size)>px)len=EmojiArt.previous(s,len);
        return s.substring(0,len)+"…";
    }
    void text(String s,int x,int y,int size,int c){
        font(size);g.setColor(new Color(c));EmojiArt.layout(g,s,x,y,true);
    }
    void mid(String s,int x,int y,int size,int c){text(s,x-width(s,size)/2,y,size,c);}
    void right(String s,int x,int y,int size,int c){text(s,x-width(s,size),y,size,c);}
    void hit(int x,int y,int width,int height,Runnable act){hits.add(new Hit(new Rectangle(x,y,width,height),act));}
    void button(String s,int x,int y,int width,int height,int c,Runnable run){
        rect(x,y,width,height,height/2,c);mid(s,x+width/2,y+height/2,-14,WHITE);hit(x,y,width,height,run);
    }
    void cover(BufferedImage b,int x,int y,int width,int height,int radius){
        if(b==null)return;
        Shape prev=g.getClip();g.clip(new RoundRectangle2D.Float(x,y,width,height,radius*2,radius*2));
        double scale=Math.max(width/(double)b.getWidth(),height/(double)b.getHeight());
        int wi=(int)Math.ceil(b.getWidth()*scale),he=(int)Math.ceil(b.getHeight()*scale);
        g.drawImage(b,x+(width-wi)/2,y+(height-he)/2,wi,he,null);g.setClip(prev);
    }
    static BufferedImage resized(BufferedImage b,int w,int h){
        BufferedImage result=canvas(w,h);Graphics2D q=result.createGraphics();
        q.setRenderingHint(RenderingHints.KEY_INTERPOLATION,RenderingHints.VALUE_INTERPOLATION_BILINEAR);
        q.drawImage(b,0,0,w,h,null);q.dispose();return result;
    }
    void icon(String name,int x,int y,int size){
        if(name.startsWith("@")&&this instanceof Phone p&&p.community.icon(p,name,x,y,size))return;
        g.drawImage(PocketIcons.image(name,art(name)),x-size/2,y-size/2,size,size,null);
    }
    void person(String s,int x,int y,int radius){
        if(this instanceof Phone p&&ContactStyle.paint(p,s,x,y,radius))return;
        if(this instanceof Phone p&&p.net.cloudMode&&s.length()==8&&!p.displayPeer(s).equals(s)){
            dot(x,y,radius,Color.HSBtoRGB(Math.floorMod(s.hashCode(),97)/97f,.72f,.53f));
            mid(s.substring(6),x,y,-Math.max(9,radius*4/5),WHITE);
            return;
        }
        dot(x,y,radius,Color.HSBtoRGB(Math.floorMod(s.hashCode(),97)/97f,0.48f,0.82f));
        if(!s.isEmpty())mid(s.substring(0,1).toUpperCase(Locale.ROOT),x,y,-radius,WHITE);
    }
}
