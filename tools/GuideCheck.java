package dev.pocket;
import java.awt.*;
import java.awt.image.BufferedImage;
import java.nio.file.*;
import javax.imageio.ImageIO;
import java.util.List;
public class GuideCheck{
    static Phone p;
    static Path path;
    static void check(boolean x,String msg){if(!x)throw new AssertionError(msg);}
    static BufferedImage draw(){
        p.tick(0,true);p.transition=p.noteUntil=p.wake=0;
        return p.render();
    }
    static void tap(int x,int y){
        draw();check(p.hits.stream().anyMatch(h->h.box().contains(x,y)),"No control "+p.page+" "+x+" "+y);
        p.click(x,y,0);p.release(x,y);draw();
    }
    static void frame(String label)throws Exception{
        var image=draw();
        ImageIO.write(image,"png",path.resolve(label+".png").toFile());
    }
    static void open(String page){p.home();p.open(page);draw();}
    static void strip(String out,String...pages)throws Exception{
        var strip=new BufferedImage(372*pages.length+12,650,BufferedImage.TYPE_INT_RGB);
        var g=strip.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION,RenderingHints.VALUE_INTERPOLATION_BICUBIC);
        g.setColor(new Color(0xd9dce3));g.fillRect(0,0,strip.getWidth(),strip.getHeight());int i=0;
        for(String page:pages){
            if(page.startsWith("!")){open("User Guide");p.inputs.put(UserGuide.QUERY,page.substring(1));tap(110,180);check(p.page.equals("Guide article"),page);}
            else {p.inputs.remove(UserGuide.QUERY);open(page);}
            var image=draw();
            g.drawImage(image,12+i++*372,12,360,360*image.getHeight()/image.getWidth(),null);
        }
        g.dispose();ImageIO.write(strip,"png",path.resolve(out+".png").toFile());
    }
    public static void main(String[] args)throws Exception{
        path=Path.of(args[0]);Files.createDirectories(path);
        try(Phone phone=new Phone(path.resolve("profile"),"Alex")){
            p=phone;
            for(boolean night:new boolean[]{false,true}){
                p.album.set("dark",night);
                String suffix=night?"-dark":"";
                p.inputs.clear();open("Settings");tap(110,300);check(p.page.equals("User Guide"),"settings route");
                for(var t:UserGuide.TOPICS){
                    p.inputs.put(UserGuide.QUERY,t.title());draw();
                    tap(120,181);check(p.page.equals("Guide article"),t.title());
                    check(p.width(t.title(),15)<=250,"long row "+t.title());
                    for(int i=0;i<t.copy().length;i+=2)check(p.width(t.copy()[i],-17)<316,"long heading "+t.copy()[i]);
                    p.scroll=p.limit;draw();
                    check(p.hits.stream().anyMatch(h->h.box().getX()==15&&h.box().getWidth()==330&&h.box().getHeight()>=44),"link "+t.title());
                    tap(38,53);check(p.page.equals("User Guide"),"back to index");
                }
                p.inputs.clear();open("User Guide");tap(52,105);p.type("Restore");draw();tap(100,185);check(p.page.equals("Guide article"),"typed search");
                p.scroll=p.limit;draw();var link=p.hits.stream().filter(h->h.box().getX()==15&&h.box().getWidth()==330).findFirst().orElseThrow();
                tap(120,(int)link.box().getCenterY());check(p.page.equals("Phone"),"Open Phone link");p.back();draw();check(p.page.equals("Guide article"),"return from link");
                p.inputs.clear();
                strip("guide"+suffix,"Settings","User Guide","!Use the phone in hand","!FaceTime video quality");
                strip("apps"+suffix,"Home","Contacts","Messages","App Store");
                strip("apps2"+suffix,"Wi-Fi","Phone","Keypad","Clock");
                strip("apps3"+suffix,"Search","New Contact","Wallpaper","Blocked");
                check(!p.net.online&&!p.net.cloudMode,"unexpected network");
                System.out.println("PASS all "+UserGuide.TOPICS.size()+" topics, links, search, Back and offline rendering in "+(night?"dark":"light")+" mode");
            }
        }
    }
}
