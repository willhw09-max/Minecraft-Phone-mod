package dev.pocket;

import java.awt.*;
import java.awt.image.BufferedImage;
import java.io.InputStream;
import java.util.HashMap;
import java.util.Map;
import javax.imageio.ImageIO;

/** Reuse the installed game's ASCII sheet when present. No Minecraft art is packaged. */
final class PixelText {
    private static final BufferedImage sheet=load();
    private static final Map<String,BufferedImage> cache=new HashMap<>();
    static BufferedImage load(){
        try(InputStream stream=PixelText.class.getResourceAsStream("/assets/minecraft/textures/font/ascii.png")){
            if(stream!=null){
                BufferedImage b=ImageIO.read(stream);
                if(b!=null&&b.getWidth()==128&&b.getHeight()==128)return b;
            }
        }catch(Exception ignored){}
        return null;
    }
    static BufferedImage label(String value){
        int x=0;BufferedImage line=Display.canvas(value.length()*9+2,10);
        for(char ch:value.toCharArray()){
            if(ch==' '){x+=4;continue;}
            int left=(ch%16)*8,top=(ch/16)*8,right=-1;
            for(int j=0;j<8;j++)for(int i=0;i<8;i++){
                if((sheet.getRGB(left+i,top+j)>>>24)>64){
                    right=Math.max(right,i);line.setRGB(x+i,j,0xffffffff);
                }
            }
            x+=Math.max(2,right+2);
        }
        BufferedImage b=Display.canvas(Math.max(1,x),9);
        for(int j=0;j<8;j++)for(int i=0;i<x;i++)if(line.getRGB(i,j)!=0){
            b.setRGB(i+1,j+1,0xc2222029);b.setRGB(i,j,0xffffffff);
        }
        return b;
    }
    static void center(Display p,String s,int cx,int cy,int height,int max){
        if(s.isEmpty())return;
        if(sheet==null||s.chars().anyMatch(c->c<32||c>126)){
            p.mid(s,cx+1,cy+1,-height,0x2c2634);p.mid(s,cx,cy,-height,Display.WHITE);return;
        }
        if(cache.size()>112)cache.clear();
        BufferedImage b=cache.computeIfAbsent(s,PixelText::label);
        int width=Math.min(max,Math.round(height*b.getWidth()/8f));
        p.g.drawImage(b,cx-width/2,cy-height/2,width,height,null);
    }
}
