package dev.pocket;

import java.awt.Desktop;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import static dev.pocket.Display.*;

/** External browser handoffs require a fresh local choice on the exact displayed destination. */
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
    private volatile Attempt current;
    private String feedback="";
    private static final class Attempt {
        final URI url;
        final String page,peer;
        final long account;
        final boolean review;
        volatile String status;
        volatile boolean done;
        Attempt(Phone p,URI url,boolean review){
            this.url=url;this.review=review;
            page=p.page;peer=p.peer;account=p.net.accountEpoch;
            status=review?"Check the destination":"Opening browser…";
        }
    }

    static boolean valid(URI link){
        if(link==null||link.isOpaque()||link.getHost()==null||link.getRawUserInfo()!=null)return false;
        if(!"https".equalsIgnoreCase(link.getScheme())&&!"http".equalsIgnoreCase(link.getScheme()))return false;
        int port=link.getPort();
        if(port==0||port>65535||link.toString().length()>8192)return false;
        String host=link.getHost();
        if(host.length()>253||host.indexOf('%')>=0||
           !link.getRawAuthority().equals(host+(port<0?"":":"+port)))return false;
        // Keep the browser and the confirmation sheet in agreement on numeric hosts.
        if(!host.startsWith("[")){
            String dns=host.endsWith(".")?host.substring(0,host.length()-1):host;
            String[] labels=dns.split("\\.",-1);
            for(String label:labels)if(label.isEmpty()||label.length()>63)return false;
            if(labels[labels.length-1].matches("[0-9]+|0[xX][a-fA-F0-9]*")){
                if(labels.length!=4)return false;
                for(String part:labels)if(!part.matches("0|[1-9][0-9]{0,2}")||Integer.parseInt(part)>255)return false;
            }
        }
        String raw=link.toString();
        for(int i=0;i<raw.length();i++){
            char c=raw.charAt(i);
            if(Character.isSurrogate(c)){
                if(i+1>=raw.length()||!Character.isSurrogatePair(c,raw.charAt(i+1)))return false;
                i++;continue;
            }
            if(c=='\\'||c=='"'||Character.isISOControl(c))return false;
            if(c=='%'){
                int value=Integer.parseInt(raw,i+1,i+3,16);
                if(value<32||value==127)return false;
                i+=2;
            }
        }
        return link.toASCIIString().length()<=8192;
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
    static boolean openWindowsFolder(Path path){
        return OS.startsWith("windows") && path.isAbsolute() && Files.isDirectory(path,java.nio.file.LinkOption.NOFOLLOW_LINKS)
                && Windows.open(path.toString());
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
    boolean waiting(){return current!=null&&!current.review&&!current.done;}
    String status(){return !feedback.isEmpty()?feedback:current==null?"":current.status;}
    void dismiss(){current=null;feedback="";}
    private static boolean foreground(Phone p){
        return p.focused&&!p.shell.guarded(p)&&!p.alarm&&!p.net.incoming&&!p.lowering&&
                !p.page.equals("Lock")&&!p.page.equals("Passcode")&&!p.sideChat.active();
    }
    private boolean active(Phone p,Attempt shown){
        return current==shown&&foreground(p)&&shown.page.equals(p.page)&&shown.peer.equals(p.peer)
                &&shown.account==p.net.accountEpoch;
    }
    void tick(Phone p){if(current!=null&&!active(p,current))dismiss();}
    void open(Phone p,URI link){
        if(!foreground(p)||visible())return;
        if(!valid(link)){p.info("Invalid web link");return;}
        current=new Attempt(p,URI.create(link.toASCIIString()),true);
        feedback="";p.noteUntil=0;
    }
    private void confirm(Phone p,Attempt shown){
        if(!active(p,shown)||(!shown.review&&!shown.done)||!valid(shown.url))return;
        URI link=shown.url;
        // Consume the painted control so replaying that click cannot retry the handoff.
        Attempt request=new Attempt(p,link,false);
        current=request;feedback="";p.noteUntil=0;
        if(!opening.compareAndSet(false,true)){
            request.status="Browser busy. Copy the link or retry.";request.done=true;return;
        }
        boolean useEdge=EDGE!=null&&java.util.Set.of("TikTok","Google","YouTube").contains(p.page);
        Handler first=bound(p,request,system),second=bound(p,request,desktop),direct=bound(p,request,edge);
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
    // A dismissed or rebound sheet must not try another browser after a slow failure.
    private Handler bound(Phone p,Attempt request,Handler handler){
        return uri->current==request&&p.net.accountEpoch==request.account&&handler.open(uri);
    }
    void copy(Phone p,URI link){
        if(!foreground(p)||!valid(link)||current!=null&&(!active(p,current)||!current.url.toASCIIString().equals(link.toASCIIString())))return;
        String text=link.toASCIIString();
        boolean copied=false;
        try{p.copy.accept(text);copied=text.equals(p.clipboard.get());}
        catch(RuntimeException|LinkageError ignore){}
        String message=copied?"Link copied":"Clipboard unavailable";
        if(visible())feedback=message;
        else if(copied)p.info(message);
        else{open(p,link);feedback=message;}
    }
    static String origin(URI link){
        return (link.getScheme()+"://"+link.getRawAuthority()).toLowerCase(Locale.ROOT);
    }
    static java.util.List<String> originLines(Phone p,URI link){
        String remaining=origin(link);
        var lines=new java.util.ArrayList<String>();
        while(!remaining.isEmpty()){
            int end=1;
            while(end<remaining.length()&&p.width(remaining.substring(0,end+1),-14)<=280)end++;
            lines.add(remaining.substring(0,end));
            remaining=remaining.substring(end);
        }
        return lines;
    }
    void draw(Phone p){
        tick(p);
        Attempt request=current;
        if(request==null)return;
        URI link=request.url;
        p.hits.clear();p.tint(0,0,360,640,0,BLACK,151);
        p.hit(0,0,360,640,()->{});
        var lines=originLines(p,link);
        boolean fits=lines.size()<=13;
        int extra=fits?(lines.size()-1)*17:0;
        int top=130-extra/2,buttons=395+extra/2;
        p.rect(12,top,336,buttons+127-top,27,p.paper);
        p.mid(request.review?"Open in browser?":"Browser link",180,top+35,-21,p.ink);
        p.mid(p.fit(status(),306,-15),180,top+66,-15,p.accent);
        p.rect(27,top+88,306,84+extra,14,p.tile);
        if(fits)for(int i=0;i<lines.size();i++)p.mid(lines.get(i),180,top+112+i*17,-14,p.ink);
        else p.mid("Address too wide to display",180,top+112,-14,p.ink);
        String raw=link.toASCIIString();
        String path=raw.substring(origin(link).length());
        String preview=path.isEmpty()?"/":path.length()>100?path.substring(0,100)+"…":path;
        p.mid(p.fit(preview,280,13),180,top+145+extra,13,p.sub);
        boolean secure="https".equalsIgnoreCase(link.getScheme());
        p.mid(secure?"Opens outside Pocket":"HTTP · Connection is not encrypted",180,buttons-64,-14,secure?p.ink:RED);
        p.mid(request.review?"Copy the link to review the full address.":"No tab? Copy the link and paste it.",180,buttons-36,14,p.sub);
        p.button("Copy link",28,buttons,148,43,0x506280,()->{if(active(p,request))copy(p,link);});
        boolean enabled=fits&&(request.review||request.done);
        p.button(!fits?"Copy only":request.review?"Open":request.done?"Try again":"Opening…",184,buttons,148,43,enabled?BLUE:0x818794,
                ()->{if(enabled)confirm(p,request);});
        p.button(request.review?"Cancel":"Done",28,buttons+57,304,44,0x35445c,()->{if(request==current)dismiss();});
    }
}
