package dev.pocket;
import java.awt.image.BufferedImage;
import java.net.URI;
import java.nio.file.*;

public class YouTubeTest {
    static int checks;
    static void check(boolean ok,String label){if(!ok)throw new AssertionError(label);checks++;}
    static final class Fake implements GoogleView.View {
        final BufferedImage image=new BufferedImage(360,450,BufferedImage.TYPE_INT_RGB);
        URI requested,current;int x=-1,y=-1,back,key,zoom;double wheel;boolean closed;String typed="";
        public void search(URI u){requested=u;current=u;}
        public void click(int x,int y){this.x=x;this.y=y;}
        public void scroll(double n){wheel=n;}
        boolean dead;
        int refreshes;
        public boolean failed(){return dead;}
        public void reload(){refreshes++;}
        public BufferedImage frame(){return dead||requested==null?null:image;}
        public String status(){return "";}
        public URI currentUrl(){return current;}
        public void back(){back++;}
        public void text(String value){typed+=value;}
        public void key(int value,boolean ctrl,String paste){key=value;}
        public void zoom(int step){zoom=step;}
        public void close(){closed=true;}
    }
    static void draw(Phone p){
        p.transition=p.wake=p.noticeStart=p.noteUntil=0;p.render();
    }
    static void tap(Phone p,int x,int y){draw(p);p.click(x,y,0);}
    public static void main(String[] args)throws Exception {
        check(YouTubeUI.searchUrl("   ").equals(YouTubeUI.HOME),"empty query official homepage");
        check(YouTubeUI.searchUrl("Minecraft & redstone #雪").toString().equals("https://m.youtube.com/results?search_query=Minecraft+%26+redstone+%23%E9%9B%AA"),"encoded search");
        check(!YouTubeUI.youtubeUrl(URI.create("https://youtube.com.evil.example/watch?v=test")),"fallback rejects lookalike host");
        check(!YouTubeUI.youtubeUrl(URI.create("https://youtube.com@evil.example/watch?v=test")),"fallback rejects userinfo lookalike");
        check(!YouTubeUI.youtubeUrl(URI.create("file:///tmp/local.mp4")),"fallback rejects file urls");
        check(YouTubeUI.youtubeUrl(URI.create("https://www.youtube.com/watch?v=fixture")),"official watch URL");
        Path dir=Files.createTempDirectory("pocket-youtube-test");
        Fake fake=new Fake();
        try(Phone p=new Phone(dir,"Alex")){
            p.youtube.factory=()->fake;
            check(!p.installed("YouTube"),"optional app");
            p.home();tap(p,59,580);check(p.page.equals("App Store"),"open app store");
            draw(p);p.scroll(-4);tap(p,281,491);check(p.installed("YouTube"),"GET installs YouTube");
            tap(p,281,491);check(p.page.equals("YouTube"),"OPEN launches YouTube from App Store");
            p.type("Minecraft crafting & builds");p.key(257,false,"");
            check(fake.requested.equals(YouTubeUI.searchUrl("Minecraft crafting & builds")),"search through phone field and Enter");
            tap(p,160,260);check(fake.x==160&&fake.y==122,"web view pointer mapping");
            p.scroll(-2);check(fake.wheel==-2,"web view scroll mapping");
            p.type("fixture");p.key(259,false,"");check(fake.typed.equals("fixture")&&fake.key==259,"web field keyboard input");
            tap(p,329,54);check(fake.zoom==1,"zoom in");
            tap(p,196,54);check(fake.refreshes==1,"reload YouTube page");
            tap(p,46,605);check(fake.back==1,"web view back button");
            final URI[] opened={null};p.openWeb=u->opened[0]=u;
            fake.current=URI.create("https://www.youtube.com/watch?v=fixture");
            tap(p,255,605);check(opened[0].equals(fake.current),"fallback opens current watch URL without fetching it");
            fake.current=URI.create("https://youtube.com.evil.example/watch?v=fixture");
            tap(p,255,605);check(opened[0].equals(fake.requested),"fallback cannot open lookalike URL");
            fake.dead=true;
            Fake retry=new Fake();p.youtube.factory=()->retry;
            tap(p,173,372);check(fake.closed&&retry.requested.equals(fake.requested),"retry last YouTube search using new worker");
            tap(p,130,605);check(retry.requested.equals(YouTubeUI.HOME),"homepage button");
            p.home();check(fake.closed&&p.youtube.view==null,"leaving app closes isolated browser");
            Fake f2=new Fake();p.youtube.factory=()->f2;p.open("YouTube");tap(p,180,375);
            check(f2.requested.equals(YouTubeUI.HOME),"launch real-homepage action");
            p.away(0);check(f2.closed&&p.youtube.view==null,"world leave closes isolated browser");
        }
        try(Phone p=new Phone(dir,"Alex")){
            check(p.installed("YouTube"),"installed app persists");
            p.home();tap(p,59,580);draw(p);p.scroll(-4);tap(p,329,491);
            check(!p.installed("YouTube"),"App Store removal");
        }
        System.out.println("YouTube app: "+checks+" checks passed (no external media fetched)");
    }
}
