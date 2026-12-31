package dev.pocket;

import java.awt.*;
import java.awt.geom.*;
import java.awt.image.BufferedImage;
import java.util.Map;
import java.util.WeakHashMap;

/** Cache a masked copy at launcher resolution. Never edit the source texture. */
final class PocketIcons {
    private static final Map<BufferedImage,BufferedImage> cache=new WeakHashMap<>();
    static BufferedImage image(String app,BufferedImage original){
        if(original==null)return null;
        return cache.computeIfAbsent(original,key->paint(app,key));
    }
    private static void gradient(Graphics2D g,int top,int bottom){
        g.setPaint(new GradientPaint(50,0,new Color(top),50,100,new Color(bottom)));
        g.fillRect(0,0,100,100);g.setColor(Color.WHITE);
    }
    private static void stroke(Graphics2D g,float width){
        g.setStroke(new BasicStroke(width,BasicStroke.CAP_ROUND,BasicStroke.JOIN_ROUND));
    }
    private static BufferedImage paint(String app,BufferedImage original){
        var icon=Display.canvas(200,200);
        Graphics2D g=icon.createGraphics();g.scale(2,2);
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING,RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION,RenderingHints.VALUE_INTERPOLATION_BICUBIC);
        switch(app){
            case "Settings" -> {
                gradient(g,0xe0e3e9,0x9097a1);
                g.setPaint(new GradientPaint(50,8,new Color(0x808790),50,92,new Color(0x282f3a)));
                g.fillOval(9,9,82,82);
                g.setColor(new Color(0xf7faff, false));stroke(g,1.3f);g.drawOval(9,9,82,82);
                g.translate(50,50);
                for(int i=0;i<16;i++){g.fillRoundRect(-3,-36,6,13,2,2);g.rotate(Math.PI/8);}
                stroke(g,5);g.drawOval(-25,-25,50,50);g.drawOval(-10,-10,20,20);
                for(int i=0;i<6;i++){g.drawLine(0,-11,0,-25);g.rotate(Math.PI/3);}
                g.translate(-50,-50);
            }
            case "Messages" -> {
                gradient(g,0x65e86e,0x16b644);
                Path2D s=new Path2D.Double();
                s.moveTo(29,70);s.curveTo(0,50,20,18,50,18);s.curveTo(96,18,101,78,49,78);
                s.quadTo(43,78,39,77);s.quadTo(32,83,21,84);s.quadTo(29,77,29,70);
                g.fill(s);
                g.setColor(new Color(0x2cc653));
                for(int x:new int[]{35,50,65})g.fillOval(x-4,44,8,8);
            }
            case "Phone" -> {
                gradient(g,0x60ec73,0x13b445);
                Path2D s=new Path2D.Double();
                s.moveTo(23,21);s.quadTo(30,14,36,21);s.lineTo(45,37);
                s.quadTo(47,41,40,47);s.quadTo(39,49,45,55);s.quadTo(51,61,54,59);
                s.lineTo(60,54);s.quadTo(64,52,68,55);s.lineTo(81,64);
                s.quadTo(87,70,76,80);s.curveTo(58,94,6,42,20,25);s.closePath();g.fill(s);
            }
            case "FaceTime" -> {
                gradient(g,0x70e979,0x0eb947);
                g.fillRoundRect(15,26,49,48,15,15);
                g.fillPolygon(new int[]{69,86,86,69},new int[]{39,27,73,61},4);
            }
            case "Contacts" -> {
                gradient(g,0xf7f5ef,0xcdcdd2);
                int[] tabs={0xfe5e51,0xffb02f,0x45c964,0x419bfc};
                for(int i=0;i<4;i++){g.setColor(new Color(tabs[i]));g.fillRoundRect(83,11+20*i,22,20,6,6);}
                g.setColor(new Color(0x868d9c));g.fillOval(11,16,68,68);
                g.setColor(new Color(0xf7f8fb));g.fillOval(31,27,28,28);
                g.fillArc(20,57,50,38,0,180);
            }
            case "App Store" -> {
                gradient(g,0x50ceff,0x0560fa);stroke(g,6);
                g.drawRoundRect(19,32,62,49,11,11);g.drawArc(35,17,30,32,0,180);
                g.drawLine(50,46,50,68);g.drawLine(39,58,50,69);g.drawLine(61,58,50,69);
            }
            case "Camera" -> {
                gradient(g,0xe8eaed,0x9fa5b0);g.setColor(new Color(0x252931));
                g.fillRoundRect(12,27,76,53,12,12);g.fillRoundRect(32,19,37,25,12,12);
                g.setColor(Color.WHITE);g.fillOval(28,31,44,44);
                g.setColor(new Color(0x111926));g.fillOval(32,35,36,36);
                g.setColor(new Color(0x304b72));g.fillOval(38,41,24,24);
                g.setColor(new Color(0x0e1528));g.fillOval(42,45,16,16);
                g.setColor(new Color(0x829cc9));g.fillOval(41,43,6,6);
                g.setColor(new Color(0xffc247));g.fillOval(73,34,8,8);
            }
            case "Library" -> {
                gradient(g,0xffffff,0xf7f7fa);g.translate(50,50);
                int[] colors={0xff9229,0xffcf1e,0x7cce4e,0x35c390,0x39a7f2,0x6e66d9,0xe25cac,0xf04a51};
                for(int c:colors){g.setColor(new Color((c&0xffffff)|0xd5000000,true));g.fillRoundRect(-11,-42,22,39,22,22);g.rotate(Math.PI/4);}
                g.translate(-50,-50);
            }
            default -> g.drawImage(original,0,0,100,100,null);
        }
        g.dispose();
        var out=Display.canvas(200,200);
        Graphics2D q=out.createGraphics();
        q.setRenderingHint(RenderingHints.KEY_ANTIALIASING,RenderingHints.VALUE_ANTIALIAS_ON);
        q.setPaint(new TexturePaint(icon,new Rectangle(0,0,200,200)));
        Path2D mask=new Path2D.Double();
        mask.moveTo(100,0);mask.curveTo(184,0,200,0,200,83);mask.lineTo(200,117);
        mask.curveTo(200,200,184,200,100,200);mask.curveTo(16,200,0,200,0,117);
        mask.lineTo(0,83);mask.curveTo(0,0,16,0,100,0);mask.closePath();q.fill(mask);q.dispose();
        return out;
    }
}
