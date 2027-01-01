package dev.pocket;

import java.io.IOException;
import java.net.URI;
import java.nio.file.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;
import javax.imageio.ImageIO;

/** Explicit local fakes. Never opens a browser, uses personal clipboard contents or makes a request. */
public final class BrowserLinksTest {
    static int checks;
    static void check(boolean result,String step){if(!result)throw new AssertionError(step);checks++;}
    static void paint(Phone p){p.tick(0,true);p.transition=p.wake=p.noteUntil=0;p.render();}
    static void tap(Phone p,int x,int y){paint(p);p.click(x,y,0);p.release(x,y);}
    static void settle(Phone p)throws Exception{
        long end=System.nanoTime()+4_000_000_000L;
        while(p.links.waiting()&&System.nanoTime()<end)Thread.sleep(5);
        check(!p.links.waiting(),"worker completion");
    }
    public static void main(String[] args)throws Exception{
        AtomicInteger attempts=new AtomicInteger();
        BrowserLinks.Handler count=uri->{attempts.incrementAndGet();return true;};
        for(String s:new String[]{"javascript:alert(1)","file:///C:/example","ms-settings:display","data:text/plain,ok","//test.invalid/","https://user:pass@example.org/","https://example.org/%00","https://example.org/%0d%0a","https://example.org:90909/","http:abc","https://example.org/"+"x".repeat(8192)})
            check(!BrowserLinks.launch(URI.create(s),count,count),"invalid "+s.substring(0,5));
        check(!BrowserLinks.launch(null,count,count)&&attempts.get()==0,"invalid never launched");
        URI url=URI.create("https://example.org/hello?q=two%20words&c=猫#abc");
        AtomicReference<URI> target=new AtomicReference<>();
        BrowserLinks.Handler success=u->{target.set(u);return true;};
        check(BrowserLinks.launch(url,success,count)&&target.get().toString().equals(url.toASCIIString())&&attempts.get()==0,"one intact argument");
        check(BrowserLinks.launch(url,u->{throw new NoClassDefFoundError();},count)&&attempts.get()==1,"missing native library");
        check(BrowserLinks.launch(url,u->{throw new IOException();},count)&&attempts.get()==2,"OS rejected link");
        check(!BrowserLinks.launch(url,u->false,u->{throw new java.awt.HeadlessException();}),"headless failure");
        if(System.getProperty("os.name","").startsWith("Windows"))check(BrowserLinks.OLLAMA.toString().equals("https://ollama.com/download/windows"),"official Windows destination");
        try(Phone p=new Phone(Files.createTempDirectory(Path.of("build"),"links-"),"Rowan")){
            p.tick(0,true);p.home();p.open("Assistant Setup");
            Thread ui=Thread.currentThread();
            AtomicReference<Thread> worker=new AtomicReference<>();
            AtomicReference<String> clip=new AtomicReference<>("original");
            p.clipboard=clip::get;p.copy=clip::set;
            p.links.system=u->{worker.set(Thread.currentThread());target.set(u);return false;};
            p.links.desktop=u->{throw new java.awt.HeadlessException();};
            paint(p);
            if(args.length>0&&args[0].equals("--preview"))ImageIO.write(p.render(),"png",Path.of("build","links-setup.png").toFile());
            tap(p,100,165);
            check(p.links.visible()&&worker.get()==null,"setup asks first");
            tap(p,250,415);settle(p);paint(p);
            check(worker.get()!=null&&worker.get()!=ui,"browser request off game thread");
            check(target.get().equals(BrowserLinks.OLLAMA)&&p.links.status().contains("Couldn't open"),"failed handoff visible");
            check(clip.get().equals("original"),"no automatic clipboard changes");
            if(args.length>0&&args[0].equals("--preview"))ImageIO.write(p.render(),"png",Path.of("build","links-failed.png").toFile());
            tap(p,45,242);check(clip.get().equals("original"),"sheet intercepts underlying copy controls");
            tap(p,92,410);check(clip.get().equals(BrowserLinks.OLLAMA.toString())&&p.links.status().equals("Link copied"),"manual fallback");
            p.links.desktop=count;
            tap(p,269,417);settle(p);
            check(attempts.get()==3&&p.links.status().startsWith("Sent"),"retry explicit click");
            tap(p,181,472);check(!p.links.visible()&&p.page.equals("Assistant Setup"),"done keeps place");
            tap(p,295,494);check(clip.get().equals(BrowserLinks.HELP.toString())&&!p.links.visible(),"copy help without opening");
            tap(p,294,164);check(clip.get().equals(BrowserLinks.OLLAMA.toString())&&!p.links.visible(),"copy download without opening");
            p.copy=s->{throw new IllegalStateException();};
            tap(p,293,492);check(p.links.visible()&&p.links.status().contains("unavailable"),"visible URL on clipboard denial");
            p.back();check(!p.links.visible()&&p.page.equals("Assistant Setup"),"back only dismisses");
            p.copy=clip::set;
            CountDownLatch got=new CountDownLatch(1),release=new CountDownLatch(1),finished=new CountDownLatch(1);
            p.links.system=u->{got.countDown();boolean ok=release.await(3,TimeUnit.SECONDS);finished.countDown();return ok;};
            tap(p,110,490);tap(p,250,415);check(got.await(2,TimeUnit.SECONDS),"launch under way");
            p.openWeb.accept(url);tap(p,254,417);tap(p,105,413);
            check(clip.get().equals(BrowserLinks.HELP.toString())&&attempts.get()==3,"duplicate blocked, copy remains usable");
            p.home();release.countDown();
            check(finished.await(2,TimeUnit.SECONDS)&&!p.links.visible(),"stale response cannot reopen");
            p.open("Google");p.inputs.put("google.query","test & links");tap(p,183,538);
            check(clip.get().equals(GoogleView.searchUrl("test & links").toASCIIString())&&!p.google.remember(p),"copy without changing dedicated Google settings");
            p.home();p.open("YouTube");p.inputs.put("youtube.query","phone & mod");
            p.links.system=p.links.edge=success;tap(p,245,606);tap(p,250,415);settle(p);
            check(target.get().equals(YouTubeUI.searchUrl("phone & mod"))&&p.links.visible(),"YouTube route");
            p.shell.hide(p);check(!p.links.visible(),"hide clears link");
        }
        System.out.println("Browser links PASS "+checks+" checks");
    }
}
