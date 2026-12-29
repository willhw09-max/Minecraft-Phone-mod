package dev.pocket;
import java.awt.image.BufferedImage;
import java.net.URI;
import java.nio.file.*;
import javax.imageio.ImageIO;

public class GoogleTest {
    static int checks;
    static void check(boolean ok,String s){if(!ok)throw new AssertionError(s);checks++;}
    static class Fake implements GoogleView.View{
        int back;public void back(){back++;}
        URI requested;boolean closed,challenge;int x,y,zoom,key;double wheel;String typed="";
        public void search(URI uri){requested=uri;}
        public void click(int x,int y){this.x=x;this.y=y;}
        public void scroll(double n){wheel=n;}
        boolean dead;
        int refreshes;
        public boolean failed(){return dead;}
        public void reload(){refreshes++;}
        public BufferedImage frame(){return dead||requested==null?null:new BufferedImage(360,450,BufferedImage.TYPE_INT_RGB);}
        public String status(){return challenge?"Google requests human verification":"";}
        public void text(String value){typed+=value;}
        public void key(int k,boolean ctrl,String paste){key=k;}
        public void zoom(int n){zoom=n;}
        public void close(){closed=true;}
    }
    static void draw(Phone p){p.transition=p.wake=p.noticeStart=0;p.noteUntil=0;p.render();}
    static void tap(Phone p,int x,int y){draw(p);p.click(x,y,0);}
    public static void main(String[] args)throws Exception{
        Path dir=Files.createTempDirectory("pocket-google-test");
        Fake mock=new Fake();
        try(Phone p=new Phone(dir,"Alex")){
            p.google.factory=()->mock;
            check(!p.installed("Google"),"optional by default");
            p.home();tap(p,59,580);check(p.page.equals("App Store"),"store");
            tap(p,281,163);check(p.installed("Google"),"GET");
            tap(p,281,163);check(p.page.equals("Google"),"OPEN");
            p.type("Minecraft & redstone");p.key(257,false,"");
            check(mock.requested.toString().equals("https://www.google.com/search?hl=en&q=Minecraft+%26+redstone"),"query encoded and submitted");
            tap(p,80,245);check(mock.x==80&&mock.y==107,"page click mapped");
            p.scroll(-2);check(mock.wheel==-2,"scroll mapped");
            p.type("fixture text");p.key(259,false,"");
            check(mock.typed.equals("fixture text")&&mock.key==259,"clicked webpage receives explicit text and edit keys");
            tap(p,329,54);check(mock.zoom==1,"zoom control");
            tap(p,196,54);check(mock.refreshes==1,"reload Google page");
            tap(p,132,54);check(mock.back==1&&p.page.equals("Google"),"back within Google");
            final URI[] opened={null};p.openWeb=u->opened[0]=u;
            mock.challenge=true;
            tap(p,180,399);check(p.google.confirmRemember&&!p.google.remember(p)&&opened[0]==null,"prominent verification opens dedicated consent, not personal browser");
            Fake after=new Fake();p.google.rememberedFactory=root->after;
            final java.util.concurrent.atomic.AtomicReference<URI> verified=new java.util.concurrent.atomic.AtomicReference<>();
            p.google.verification=(root,url)->{check(mock.closed,"old private browser closed before dedicated verification");verified.set(url);};
            tap(p,180,397);
            long verifyEnd=System.nanoTime()+5_000_000_000L;
            while(p.google.busy&&System.nanoTime()<verifyEnd)Thread.sleep(20);
            check(!p.google.busy&&mock.requested.equals(verified.get())&&p.google.remember(p),"explicit consent opens isolated full-size browser with same query");
            draw(p);check(after.requested.equals(mock.requested),"resume search automatically when returning to active app");
            after.dead=true;
            Fake fresh=new Fake();p.google.rememberedFactory=root->fresh;
            tap(p,178,483);check(after.closed&&fresh.requested.equals(mock.requested),"replace failed worker and retry Google search");
            p.home();check(mock.closed&&after.closed&&fresh.closed,"leave shuts down private browser");
            tap(p,180,517);p.type("Google");tap(p,59,130);check(p.page.equals("Google"),"installed app found in launcher search");
        }
        try(Phone p=new Phone(dir,"Alex")){
            check(p.installed("Google"),"install persisted");
            p.home();tap(p,60,580);tap(p,329,163);check(!p.installed("Google"),"remove");
        }
        System.out.println("Google app: "+checks+" checks passed");
        if(args.length>0&&args[0].equals("--live")){
            try(Phone p=new Phone(Files.createTempDirectory("pocket-google-live"),"Alex")){
                p.home();tap(p,60,580);tap(p,281,163);tap(p,281,163);
                p.type("Minecraft crafting");p.key(257,false,"");
                long end=System.nanoTime()+40_000_000_000L;
                while(System.nanoTime()<end){
                    if(p.google.view!=null&&p.google.view.frame()!=null){Thread.sleep(8000);break;}
                    Thread.sleep(250);
                }
                check(p.google.view!=null&&p.google.view.frame()!=null,"live embedded browser frame: "+(p.google.view==null?"":p.google.view.status()));
                draw(p);ImageIO.write(p.portrait,"png",Path.of("build","google-live.png").toFile());
                System.out.println("Live browser screenshot saved");
            }
            Thread.sleep(1000);
        }
    }
}
