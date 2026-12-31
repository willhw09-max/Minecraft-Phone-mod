package dev.pocket;

import java.awt.Desktop;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import static dev.pocket.Display.*;

/** Explicit link clicks only. The operating system may accept a request without showing a window. */
final class BrowserLinks {
    interface Handler {boolean open(URI link)throws Exception;}
    private static final String OS=System.getProperty("os.name","").toLowerCase(Locale.ROOT);
    static final URI OLLAMA=URI.create("https://ollama.com/download"+(OS.startsWith("windows")?"/windows":""));
    static final URI HELP=URI.create("https://docs.ollama.com/faq");
    private static final AtomicBoolean opening=new AtomicBoolean();
    Handler system=BrowserLinks::systemOpen,desktop=BrowserLinks::desktopOpen,edge=BrowserLinks::edgeOpen;
    static final Path EDGE=findEdge();
    static String label(){return EDGE==null?"Open in browser":"Open in Edge";}
    private static Path findEdge(){
        if(OS.startsWith("windows"))for(String key:java.util.List.of("ProgramFiles(x86)","ProgramFiles","LOCALAPPDATA")){
            String root=System.getenv(key);
            if(root==null)continue;
            Path exe=Path.of(root,"Microsoft","Edge","Application","msedge.exe");
            if(exe.isAbsolute()&&Files.isRegularFile(exe))return exe;
        }
        return null;
    }
    static ProcessBuilder edgeCommand(URI url){
        if(EDGE==null||!valid(url))throw new IllegalArgumentException("Invalid browser request");
        // A separate URI argument keeps ampersands and query parameters intact.
        return new ProcessBuilder(EDGE.toString(),"--new-window",url.toASCIIString())
                .redirectOutput(ProcessBuilder.Redirect.DISCARD).redirectError(ProcessBuilder.Redirect.DISCARD);
    }
    static boolean edgeOpen(URI url)throws Exception{
        Process proc=edgeCommand(url).start();
        proc.getOutputStream().close();
        return !proc.waitFor(850,TimeUnit.MILLISECONDS)||proc.exitValue()==0;
    }
    private Attempt current;
    private String feedback="";
    static final class Attempt {
        final URI url;
        volatile String status="Opening browser…";
        volatile boolean done;
        Attempt(URI url){this.url=url;}
    }

    static boolean valid(URI link){
        if(link==null||link.isOpaque()||link.getHost()==null||link.getRawUserInfo()!=null)return false;
        if(!"https".equalsIgnoreCase(link.getScheme())&&!"http".equalsIgnoreCase(link.getScheme()))return false;
        if(link.getPort()==0||link.getPort()>65535)return false;
        String ascii=link.toASCIIString();
        return ascii.length()<=8192&&ascii.indexOf('\\')<0&&ascii.indexOf('"')<0&&
                !ascii.toLowerCase(Locale.ROOT).matches(".*%(00|0a|0d).*");
    }
    private static boolean desktopOpen(URI link)throws Exception{
        if(!Desktop.isDesktopSupported())return false;
        Desktop d=Desktop.getDesktop();
        if(!d.isSupported(Desktop.Action.BROWSE))return false;
        d.browse(link);
        return true;
    }
    static boolean openLocal(Path path){
        return attempt(BrowserLinks::systemOpen,path.toUri());
    }
    private static boolean systemOpen(URI link)throws Exception{
        if(OS.startsWith("windows"))return Windows.open(link.toASCIIString());
        String binary=OS.startsWith("mac")?"/usr/bin/open":"/usr/bin/xdg-open";
        if(!Files.isExecutable(Path.of(binary)))return false;
        Process proc=new ProcessBuilder(binary,link.toASCIIString())
                .redirectOutput(ProcessBuilder.Redirect.DISCARD).redirectError(ProcessBuilder.Redirect.DISCARD).start();
        proc.getOutputStream().close();
        return !proc.waitFor(3,TimeUnit.SECONDS)||proc.exitValue()==0;
    }
    private static final class Windows {
        static boolean open(String url){
            var ole=com.sun.jna.platform.win32.Ole32.INSTANCE;
            int result=ole.CoInitializeEx(null,com.sun.jna.platform.win32.Ole32.COINIT_APARTMENTTHREADED |
                    com.sun.jna.platform.win32.Ole32.COINIT_DISABLE_OLE1DDE).intValue();
            if(result<0)return false;
            try{
                return com.sun.jna.platform.win32.Shell32.INSTANCE.ShellExecute(null,"open",url,null,null,1).longValue()>32;
            }finally{ole.CoUninitialize();}
        }
    }
    private static boolean attempt(Handler handler,URI link){
        try{return handler.open(link);}
        catch(InterruptedException e){Thread.currentThread().interrupt();return false;}
        catch(Exception|LinkageError|java.awt.AWTError unavailable){return false;}
    }
    static boolean launch(URI link,Handler first,Handler second){
        if(!valid(link))return false;
        URI ascii=URI.create(link.toASCIIString());
        return attempt(first,ascii)||(!Thread.currentThread().isInterrupted()&&attempt(second,ascii));
    }
    boolean visible(){return current!=null;}
    boolean waiting(){return current!=null&&!current.done;}
    String status(){return !feedback.isEmpty()?feedback:current==null?"":current.status;}
    void dismiss(){current=null;feedback="";}
    void open(Phone p,URI link){
        if(p.shell.guarded(p)||p.alarm||p.net.incoming||waiting())return;
        if(!valid(link)){p.info("Invalid web link");return;}
        Attempt request=new Attempt(link);
        current=request;feedback="";p.noteUntil=0;
        if(!opening.compareAndSet(false,true)){
            request.status="Browser busy. Copy the link or retry.";request.done=true;return;
        }
        boolean useEdge=EDGE!=null&&java.util.Set.of("TikTok","Google","YouTube").contains(p.page);
        Handler first=system,second=desktop,direct=edge;
        Runnable run=()->{
            try{
                boolean sentEdge=useEdge&&attempt(direct,URI.create(link.toASCIIString()));
                if(sentEdge){request.status="Sent to Edge  ·  Alt + Tab to switch";return;}
                boolean sent=!Thread.currentThread().isInterrupted()&&launch(link,first,second);
                request.status=sent?"Sent to your default browser":"Couldn't open your browser";
            }finally{opening.set(false);request.done=true;}
        };
        try{Thread.ofPlatform().daemon().name("Pocket browser link").start(run);}
        catch(RuntimeException failure){
            opening.set(false);request.status="Couldn't start the browser";request.done=true;
        }
    }
    void copy(Phone p,URI link){
        if(p.shell.guarded(p)||p.alarm||p.net.incoming||!valid(link))return;
        String text=link.toASCIIString();
        boolean copied=false;
        try{p.copy.accept(text);copied=text.equals(p.clipboard.get());}
        catch(RuntimeException|LinkageError ignore){}
        String message=copied?"Link copied":"Clipboard unavailable";
        if(visible())feedback=message;
        else if(copied)p.info(message);
        else{current=new Attempt(link);current.done=true;current.status=message;p.noteUntil=0;}
    }
    void draw(Phone p){
        Attempt request=current;
        if(request==null)return;
        URI link=request.url;
        p.hits.clear();p.tint(0,0,360,640,0,BLACK,151);
        p.hit(0,0,360,640,()->{});
        p.rect(12,154,336,368,27,p.paper);
        p.mid("Browser link",180,190,-21,p.ink);
        p.mid(p.fit(status(),306,-15),180,225,-15,p.accent);
        p.rect(27,248,306,91,14,p.tile);
        p.mid(p.fit(link.getHost(),280,-16),180,271,-16,p.ink);
        String raw=link.toASCIIString();
        int end=Math.min(55,raw.length());
        while(end>0&&p.width(raw.substring(0,end),13)>280)end--;
        p.mid(raw.substring(0,end),180,297,13,p.sub);
        if(end<raw.length())p.mid(p.fit(raw.substring(end),280,13),180,317,13,p.sub);
        p.mid("No tab? Paste the link into your browser.",180,368,14,p.ink);
        p.button("Copy link",28,395,148,43,BLUE,()->copy(p,link));
        p.button(request.done?"Try again":"Opening…",184,395,148,43,request.done?0x506280:0x818794,
                ()->{if(request.done&&request==current)open(p,link);});
        p.button("Done",28,452,304,44,0x35445c,this::dismiss);
    }
}