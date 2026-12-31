package dev.pocket;

import java.nio.file.*;

/** Wi-Fi entry, offline choice, consent, and migration from a profile with old LAN settings. */
public final class PairedSetupTest {
    private static int checks;
    static void check(boolean value,String text){if(!value)throw new AssertionError(text);checks++;}
    static void draw(Phone p){p.tick(0,true);p.transition=p.noteUntil=p.wake=0;p.render();}
    static boolean hit(Phone p,int x,int y){return p.hits.stream().anyMatch(h->h.box().contains(x,y));}
    static void tap(Phone p,int x,int y){draw(p);check(hit(p,x,y),"Missing button "+x+" "+y);p.click(x,y,0);p.release(x,y);draw(p);}
    public static void main(String[] args)throws Exception{
        var folder=Files.createTempDirectory(Path.of("build"),"cloud-setup-");
        try(Phone p=new Phone(folder,"Alex")){
            p.album.set("personal.autostart.Alex","192.168.1.34");
            p.album.set("personal.last.Alex","192.168.1.34");
            p.copy=value->{throw new AssertionError("Unexpected clipboard write");};
            p.clipboard=()->{throw new AssertionError("Unexpected clipboard read");};
            p.home();p.open("Wi-Fi");draw(p);
            check(hit(p,166,476)&&hit(p,166,532),"consent shown first");
            tap(p,166,532);check(hit(p,166,476),"early confirmation ignored");
            tap(p,166,476);
            check(!hit(p,105,290)&&!hit(p,253,290)&&!hit(p,178,503)&&!hit(p,178,580),"no LAN, pairing, manual, resume or guest invite");
            check(p.net.status.equals("Offline")&&!p.net.cloudMode&&!p.net.online,"stay offline");
            tap(p,172,330);check(hit(p,166,476),"explicit retry returns to notice");
            Thread.sleep(1050);tap(p,166,532);
            check(!hit(p,166,532)&&!p.net.online&&!p.net.cloudMode,"agree alone does not authorize network");
            p.back();draw(p);check(hit(p,172,330),"cancel sign-in");
            p.home();p.open("Network");draw(p);
            check(p.page.equals("Wi-Fi")&&hit(p,166,476),"manual host deep link removed");
            check(!Files.exists(folder.resolve("private-host"))&&p.net.status.equals("Offline"),"old preferences cannot start host");
            check(p.album.get("personal.autostart.Alex","").equals("192.168.1.34"),"migration preserves preferences");
        }
        System.out.println("Cloud-only Wi-Fi PASS "+checks+" checks");
    }
}
