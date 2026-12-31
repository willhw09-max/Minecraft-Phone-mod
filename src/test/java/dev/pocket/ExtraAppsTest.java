package dev.pocket;
import java.nio.file.*;
public final class ExtraAppsTest {
    static int checks;
    static void check(boolean b,String label){if(!b)throw new AssertionError(label);checks++;}
    static void tap(Phone p,int x,int y){p.transition=p.wake=0;p.noteUntil=0;p.render();p.click(x,y,0);}
    public static void main(String[] args)throws Exception{
        try(Phone p=new Phone(Files.createTempDirectory("pocket-apps"),"Alex")){
            for(String name:Phone.OPTIONAL_APPS)check(!p.installed(name),name+" optional");
            p.home();tap(p,60,580);check(p.page.equals("App Store"),"store opens");
            for(String name:Phone.OPTIONAL_APPS){
                p.inputs.put("store.search",name);
                tap(p,282,168);check(p.installed(name),"GET "+name);
            }
            p.inputs.remove("store.search");
            p.album.set("hide.8 Block Pool",false);p.album.set("hide.Stone Paper Scissors",false);
            p.home();tap(p,270,518);check(p.homePage==1,"second home screen");
            tap(p,90,518);check(p.homePage==0,"first home screen");
            p.scroll(-1);check(p.homePage==1,"paging with scroll");
            tap(p,180,518);check(p.page.equals("Search"),"search");p.type("YouTube");tap(p,48,130);check(p.page.equals("YouTube"),"search / open YouTube");
            p.home();p.open("Maps");p.render();check(p.page.equals("Maps"),"maps render");
            p.home();p.open("Snap");p.render();check(p.page.equals("Snap"),"snap render");
            p.home();p.open("Weather");p.render();check(p.page.equals("Weather"),"weather render");
            p.home();p.open("Notes");p.render();check(p.page.equals("Notes"),"notes render");
            p.home();p.open("Music");p.render();check(p.page.equals("Music"),"music render");
        }
        System.out.println("Extra App Store and Home navigation PASS "+checks+" checks");
    }
}
