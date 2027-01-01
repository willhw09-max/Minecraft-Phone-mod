package dev.pocket;

import java.net.URI;
import java.nio.file.*;
import java.util.concurrent.atomic.*;
import static dev.pocket.BrowserLinksTest.*;

/** Uses in-memory browser and clipboard handlers only. No network, desktop, or game launch. */
public final class BrowserConsentTest {
    private static final URI DEST=URI.create("https://example.org:8443/guide?edition=java&mode=reader");
    private static Runnable paintedAction(Phone p,int x,int y){
        paint(p);
        for(int i=p.hits.size()-1;i>=0;i--){
            var action=p.hits.get(i);
            if(action.box().contains(x,y))return action.action();
        }
        throw new AssertionError("Missing confirmation control");
    }
    private static Runnable request(Phone p){
        p.openWeb.accept(DEST);
        check(p.links.visible()&&!p.links.waiting(),"choice required before browser handoff");
        return paintedAction(p,245,413);
    }
    public static void main(String[] args)throws Exception{
        var attempts=new AtomicInteger();
        var launched=new AtomicReference<URI>();
        var clipboard=new AtomicReference<>("untouched");
        for(String text:new String[]{"https://example.org:/","https://example.org:0/path","https://example.org/%09",
                "https://example.org/%7F","https://example.org/%1f","https://user@example.org/","https://127.1/",
                "https://example.org:00080/","http://0177.0.0.1/","file:///tmp/example"}){
            check(!BrowserLinks.valid(URI.create(text)),"disallowed web destination");
        }
        for(String text:new String[]{"http://example.org","https://example.org:8443/one%20two","https://[2001:db8::1]:443/help",
                "https://192.0.2.14/path","https://example.org/?q=%22hello%22","https://example.org/🌍"}){
            check(BrowserLinks.valid(URI.create(text)),"valid web destination");
        }
        check(BrowserLinks.origin(DEST).equals("https://example.org:8443"),"complete origin with nondefault port");
        try(Phone p=new Phone(Files.createTempDirectory(Path.of("build"),"consent-"),"Rowan")){
            p.clipboard=clipboard::get;p.copy=clipboard::set;
            p.links.system=p.links.desktop=p.links.edge=uri->{attempts.incrementAndGet();launched.set(uri);return true;};
            p.tick(0,true);p.home();p.open("Assistant Setup");
            Runnable first=request(p);
            p.openWeb.accept(URI.create("https://other.example.org/"));
            tap(p,91,411);
            check(attempts.get()==0&&DEST.toASCIIString().equals(clipboard.get()),"copy only, no substitution");
            tap(p,180,470);first.run();
            check(!p.links.visible()&&attempts.get()==0,"cancel consumes painted approval");
            Runnable moved=request(p);p.home();moved.run();
            check(!p.links.visible()&&attempts.get()==0,"page switch invalidates approval");
            p.open("Assistant Setup");
            Runnable blurred=request(p);p.tick(0,false);p.links.tick(p);p.tick(0,true);blurred.run();
            check(!p.links.visible()&&attempts.get()==0,"no handoff after blur");
            Runnable stale=request(p);p.net.accountEpoch++;stale.run();p.links.tick(p);
            check(!p.links.visible()&&attempts.get()==0,"rebound profile cannot reuse approval");
            Runnable interrupted=request(p);p.alarm=true;p.links.tick(p);p.alarm=false;interrupted.run();
            check(!p.links.visible()&&attempts.get()==0,"interruption cancels approval");
            Runnable hidden=request(p);p.lock();hidden.run();p.openWeb.accept(DEST);
            check(!p.links.visible()&&attempts.get()==0,"lock prevents opening");
            p.home();p.open("Assistant Setup");
            URI longHost=URI.create("https://"+"w".repeat(61)+"."+"x".repeat(63)+".example.org:8080/abc");
            p.openWeb.accept(longHost);paint(p);
            var lines=BrowserLinks.originLines(p,longHost);
            check(lines.size()>1&&String.join("",lines).equals(BrowserLinks.origin(longHost)),"long destination remains whole");
            check(lines.stream().allMatch(v->p.width(v,-14)<=280),"origin rows fit");
            p.back();
            Runnable confirm=request(p);
            confirm.run();settle(p);confirm.run();
            check(DEST.equals(launched.get())&&attempts.get()==1,"exact approval delivered just once");
        }
        System.out.println("Browser consent PASS "+checks+" checks");
    }
}
