package dev.pocket;

import java.awt.image.BufferedImage;
import java.nio.file.*;

/** Headless Settings hit routing, filtering, scroll and persistence. */
public final class SettingsUITest {
    static int checks;
    static void check(boolean ok,String reason){if(!ok)throw new AssertionError(reason);checks++;}
    static BufferedImage draw(Phone p){p.transition=p.wake=p.noticeStart=p.noteUntil=0;return p.render();}
    static void tap(Phone p,int x,int y,String dest){draw(p);p.click(x,y,0);p.release(x,y);check(p.page.equals(dest),"Tap "+x+","+y+" expected "+dest+" got "+p.page);}
    static void filter(Phone p,String query){
        tap(p,90,105,"Settings");p.key(65,true,"");p.type(query);draw(p);
    }
    static void clear(Phone p){tap(p,327,105,"Settings");draw(p);}
    public static void main(String[] args)throws Exception{
        Path dir=Files.createTempDirectory(Path.of("build"),"settings-ui-");
        try(Phone p=new Phone(dir,"Alex")){
            p.home();p.open("Settings");draw(p);check(p.limit>0,"all content scrollable");
            tap(p,90,256,"Wi-Fi");p.back();
            tap(p,90,336,"Wallpaper");p.back();
            tap(p,90,378,"Display");p.back();
            tap(p,90,420,"Settings");check(p.album.yes("dark"),"switch changes dark mode");
            draw(p);check(p.dark,"dark render theme");
            tap(p,90,464,"Settings");check(p.album.yes("right"),"hold in right hand");
            tap(p,90,540,"Settings");check(p.album.yes("quiet"),"do not disturb");
            int ring=p.ring,volume=p.volume;
            tap(p,90,584,"Settings");check(p.ring==(ring+1)%3,"ringtone cycles");
            p.scroll(-100);draw(p);check(p.scroll==p.limit,"scroll reaches final row");
            p.scroll(4);draw(p);tap(p,90,628-p.scroll,"Settings");check(p.volume==(volume+1)%5,"volume cycles");
            tap(p,90,704-p.scroll,"Blocked");p.back();
            filter(p,"wallpaper");check(p.limit==0,"search filters layout");
            tap(p,90,176,"Wallpaper");p.back();clear(p);
            filter(p,"nothing matches 987");check(p.limit==0,"empty search");
            clear(p);check(p.limit>0,"clear restores full Settings");
            filter(p,"dark");tap(p,90,176,"Settings");check(!p.album.yes("dark"),"filtered switch");
            clear(p);
            draw(p);p.scroll(-10);draw(p);tap(p,90,780-p.scroll,"Lock");
        }
        try(Phone p=new Phone(dir,"Alex")){
            check(p.album.yes("right")&&p.album.yes("quiet")&&!p.album.yes("dark"),"settings persist");
        }
        System.out.println("iOS-style Settings PASS "+checks+" checks");
    }
}
