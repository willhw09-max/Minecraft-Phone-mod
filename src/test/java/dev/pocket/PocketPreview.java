package dev.pocket;
import java.awt.*;
import java.awt.image.BufferedImage;
import java.nio.file.*;
import javax.imageio.ImageIO;

/** Paint real phone screens in a disposable profile. No game window or device access. */
public final class PocketPreview {
    static void sheet(Phone p,String name,String... pages)throws Exception{
        int w=396,h=680,n=4;
        BufferedImage out=new BufferedImage(16+(w+16)*n,20+(h+20)*((pages.length+n-1)/n),BufferedImage.TYPE_INT_RGB);
        Graphics2D g=out.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION,RenderingHints.VALUE_INTERPOLATION_BICUBIC);
        g.setColor(new Color(0x141826));g.fillRect(0,0,out.getWidth(),out.getHeight());
        for(int i=0;i<pages.length;i++){
            String scene=pages[i];p.home();p.homePage=0;p.tick(0,true);
            if(scene.startsWith("#")){
                p.open("Arcade");p.arcade.selected=Integer.parseInt(scene.substring(1));p.arcade.start(p);
                for(int j=0;j<10;j++)p.advanceGame(.045,true);
            }else if(scene.equals("Home 2"))p.homePage=1;
            else if(scene.equals("Options")){
                p.open("Camera");p.frame=Display.art("Night Watch");p.transition=p.noteUntil=p.wake=0;p.render();p.click(53,69,0);p.release(53,69);
            }else if(scene.equals("Photo")){p.photo=Display.art("Frog Pond");p.open("Photo");}
            else if(!scene.equals("Home"))p.open(scene);
            p.wake=p.noteUntil=p.transition=0;p.render();
            g.drawImage(p.render(),16+(w+16)*(i%n),20+(h+20)*(i/n),w,h,null);
        }
        g.dispose();ImageIO.write(out,"png",Path.of("build",name+".png").toFile());
    }
    public static void main(String[] args)throws Exception{
        try(Phone p=new Phone(Files.createTempDirectory(Path.of("build"),"preview19-"),"Rowan")){
            p.density(2);p.album.set("wall","Night Watch");
            sheet(p,"preview19","Home","Home 2","Control Center","Widgets","Game Center","Arcade","Options","Performance");
            sheet(p,"arcade19","#0","#1","#2","#3","#4","#5","#6","#7");
            sheet(p,"other19","Calendar","Files","Wallet","Health","Shortcuts","AirDrop","Arrange","Appearance");
        }
    }
}