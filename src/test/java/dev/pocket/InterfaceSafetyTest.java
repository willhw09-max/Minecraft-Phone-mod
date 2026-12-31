package dev.pocket;

import java.awt.image.BufferedImage;
import java.net.URI;
import java.nio.file.Files;
import java.util.List;

/** Real phone layout and input paths with synthetic contacts and local views. */
public final class InterfaceSafetyTest {
    static int checks;
    static void check(boolean ok,String label){
        if(!ok)throw new AssertionError(label);
        checks++;
    }
    static void show(Phone p){p.transition=p.wake=p.noteUntil=0;p.render();}
    static void tap(Phone p,int x,int y){show(p);p.click(x,y,0);p.release(x,y);}
    static final class Page implements GoogleView.View {
        final BufferedImage pixels=new BufferedImage(360,450,BufferedImage.TYPE_INT_RGB);
        boolean visible,closed;
        long rev;
        int clicks,drags;
        URI request;
        public void search(URI link){request=link;rev++;}
        public URI currentUrl(){return request;}
        public long revision(){return rev;}
        public void click(int x,int y){clicks++;}
        public void drag(int x,int y,int ex,int ey){if(x==42&&ex==248&&y==ey)drags++;}
        public void scroll(double n){}
        public BufferedImage frame(){return visible?pixels:null;}
        public String status(){return "";}
        public void close(){closed=true;}
    }
    static void web(Phone p,String app){
        Page page=new Page();
        p.google.factory=()->page;p.youtube.factory=()->page;p.tiktok.factory=()->page;
        p.home();p.open(app);p.type("first");p.key(257,false,"");show(p);
        page.visible=true;p.click(42,305,0);p.release(42,305);
        check(page.clicks==0,app+" rejects an unseen page");
        tap(p,42,305);check(page.clicks==1,app+" forwards a visible tap exactly once");
        show(p);p.click(42,305,0);page.rev++;show(p);p.release(42,305);
        check(page.clicks==1,app+" cancels a tap across navigation");
        show(p);p.click(42,305,0);p.drag(248,305);p.release(248,305);
        check(page.drags==1&&page.clicks==1,app+" forwards the seek endpoint");
        tap(p,115,106);p.key(65,true,"");p.type("second");
        URI[] link={null};p.openWeb=u->link[0]=u;tap(p,245,605);
        check(link[0]!=null&&link[0].toString().contains("second"),app+" uses edited search");
        tap(p,290,16);check(p.page.equals("Control Center")&&!page.closed,app+" retains view");
        tap(p,306,67);check(p.page.equals(app)&&!page.closed,app+" returns to same page");
        tap(p,290,16);p.home();check(page.closed,app+" closes session on actual exit");
    }
    static void chat()throws Exception{
        var dir=Files.createTempDirectory("thread-display");
        try(Phone a=new Phone(dir.resolve("a"),"Alex");Phone b=new Phone(dir.resolve("b"),"Bob");
            var pair=new CloudMediaTest.Pair(a.net,b.net)){
            a.home();b.home();pair.pump();a.tick(0,true);b.tick(0,true);
            String peer=pair.left.number;
            b.thread(peer);a.net.send(pair.right.number,"Got it");pair.pump();
            b.tick(0,false);show(b);check(b.unread(peer)==1,"background thread remains unread");
            b.net.incoming=true;b.tick(0,true);show(b);check(b.unread(peer)==1,"ringing call covers chat");
            b.net.incoming=false;b.tick(0,true);show(b);check(b.unread(peer)==0,"visible thread clears unread");
            b.type("Keep my draft");tap(b,41,454);
            check(b.get("chat."+peer).endsWith("Keep my draft")&&b.get("chat."+peer).contains("Got it"),"quote keeps a draft");
            b.inputs.remove("chat."+peer);
            for(int i=0;i<12;i++){a.net.send(pair.right.number,"line "+i);pair.pump();}
            b.tick(0,true);show(b);b.scroll(2);show(b);
            int before=b.scroll;check(before>0,"scrolled up");
            a.net.send(pair.right.number,"new arrival");pair.pump();b.tick(0,true);show(b);
            check(b.scroll>before&&b.unread(peer)>0,"arrival stays below the reading position");
            b.scroll(-100);show(b);check(b.unread(peer)==0,"return to bottom marks read");
        }
    }
    public static void main(String[] args)throws Exception{
        try(Phone p=new Phone(Files.createTempDirectory("ui-reliability"),"Alex")){
            p.tick(0,true);
            for(String app:List.of("Google","YouTube","TikTok"))web(p,app);
            check(TikTokUI.destination("Minecraft: Java").getPath().equals("/search"),"colon in search");
            check(YouTubeUI.searchUrl("https://youtu.be/12345678901?t=32").toString().endsWith("watch?v=12345678901&t=32"),"video link with timestamp");
        }
        chat();
        System.out.println("Interface safety PASS "+checks+" checks");
    }
}
