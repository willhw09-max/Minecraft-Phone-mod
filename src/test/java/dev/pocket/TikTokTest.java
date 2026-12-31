package dev.pocket;
import java.net.URI;
import java.nio.file.*;
import java.util.concurrent.atomic.AtomicReference;
import javax.imageio.ImageIO;

public class TikTokTest {
    static int checks;
    static void check(boolean ok,String msg){if(!ok)throw new AssertionError(msg);checks++;}
    static void draw(Phone p){p.transition=p.wake=p.noticeStart=p.noteUntil=0;p.render();}
    static void tap(Phone p,int x,int y){draw(p);p.click(x,y,0);p.release(x,y);}
    public static void main(String[] args)throws Exception{
        var home=TikTokUI.HOME;
        var post=home.resolve("@player/video/1234567890123456789?share=1");
        check(TikTokUI.destination("").equals(home),"Home");
        check(TikTokUI.destination("@player").equals(home.resolve("@player")),"Creator profile");
        check(TikTokUI.destination("minecraft & friends").equals(home.resolve("search?q=minecraft+%26+friends")),"Search");
        check(TikTokUI.destination("vm.tiktok.com/abcd/").equals(URI.create("https://vm.tiktok.com/abcd/")),"Share link");
        check(TikTokUI.player(post).equals(home.resolve("player/v1/1234567890123456789?controls=1&autoplay=0")),"Post player");
        for(String invalid:new String[]{"https://www.tiktok.com.evil.org","http://www.tiktok.com","file:///test","javascript:alert(1)","https://www.tiktok.com@invalid.com","https://www.tiktok.com:9999","https://www.tiktok.com/%0d","https://evil.tiktok.com","//www.tiktok.com"})check(TikTokUI.destination(invalid)==null,"reject "+invalid);
        var f=new YouTubeTest.Fake();
        var opened=new AtomicReference<URI>();
        Path dir=Files.createTempDirectory("pocket-tiktok-");
        try(Phone p=new Phone(dir,"Alex")){
            p.tiktok.factory=()->f;p.openWeb=opened::set;
            check(!p.installed("TikTok"),"optional");p.home();tap(p,59,580);draw(p);p.inputs.put("store.search","TikTok");
            tap(p,281,168);check(p.installed("TikTok"),"GET via store");tap(p,281,168);
            check(p.page.equals("TikTok")&&p.tiktok.view==null,"OPEN, no background fetch");
            if(args.length>0){draw(p);ImageIO.write(Display.resized(p.render(),396,680),"png",Path.of(args[0]).toFile());}
            tap(p,171,383);check(home.equals(f.requested),"open official site");
            tap(p,124,100);p.type(post.toString());p.key(257,false,"");
            check(post.equals(f.requested),"direct link");
            tap(p,131,277);check(f.x==131&&f.y==139,"web click");
            p.type("abc");p.key(259,false,"");check(f.typed.equals("abc")&&f.key==259&&p.get(TikTokUI.WEB).isEmpty(),"web form text stays in page");
            draw(p);p.click(70,423,0);p.drag(70,300);p.release(70,235);
            check(f.wheel<0&&f.x==131,"swipe without clicking");
            tap(p,160,605);check(f.requested.equals(TikTokUI.player(post)),"launch official player");
            tap(p,270,605);check(post.equals(opened.get()),"Edge opens canonical post");
            tap(p,160,605);check(post.equals(f.requested),"return to post");
            f.current=URI.create("https://example.org/");
            tap(p,100,240);p.type("hidden");check(f.typed.equals("abc"),"foreign page blocked");
            tap(p,275,607);check(post.equals(opened.get()),"no outside redirect");
            f.current=post;tap(p,190,53);check(f.refreshes==1,"refresh");
            tap(p,39,604);check(f.back==1,"back");
            tap(p,92,605);check(f.requested.equals(home),"home");
            p.home();check(f.closed&&p.tiktok.view==null&&p.get("tiktok.query").isEmpty(),"close and forget");
            p.open("Google");p.type("snow & ice");tap(p,201,608);
            check(opened.get().equals(GoogleView.searchUrl("snow & ice"))&&!p.google.confirmRemember,"direct Google browser without opt-in");
            p.google.view=new YouTubeTest.Fake();((YouTubeTest.Fake)p.google.view).current=post;
            p.input="google.web";tap(p,201,605);check(post.equals(opened.get()),"actual current page");
        }
        try(Phone p=new Phone(dir,"Alex")){check(p.installed("TikTok"),"persist install");}
        if(BrowserLinks.EDGE!=null){
            var argsList=BrowserLinks.edgeCommand(post).command();
            check(argsList.size()==3&&argsList.get(0).endsWith("msedge.exe")&&argsList.get(2).equals(post.toString()),"direct Edge launch with intact URL");
        }
        System.out.println("TikTok and browser routing PASS "+checks+" checks");
    }
}
