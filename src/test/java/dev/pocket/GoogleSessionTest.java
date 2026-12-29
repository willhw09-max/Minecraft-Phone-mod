package dev.pocket;

import java.awt.image.BufferedImage;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.concurrent.atomic.*;
import java.util.function.BooleanSupplier;
import com.sun.net.httpserver.HttpServer;

public class GoogleSessionTest {
    static int checks;
    static void check(boolean ok,String label){if(!ok)throw new AssertionError(label);checks++;}
    static void await(BooleanSupplier test,String label)throws Exception{
        long end=System.nanoTime()+20_000_000_000L;
        while(System.nanoTime()<end){if(test.getAsBoolean())return;Thread.sleep(30);}
        throw new AssertionError(label);
    }
    static class Fake implements GoogleView.View{
        URI url;boolean closed;
        public void search(URI url){this.url=url;}
        public void click(int x,int y){}
        public void scroll(double n){}
        public BufferedImage frame(){return url==null?null:new BufferedImage(360,450,BufferedImage.TYPE_INT_RGB);}
        public String status(){return "";}
        public void close(){closed=true;}
    }
    static void tap(Phone p,int x,int y){p.transition=p.wake=p.noticeStart=p.noteUntil=0;p.render();p.click(x,y,0);}
    static void actualFixture(Path root)throws Exception{
        if(GoogleView.findBrowser()==null){System.out.println("Remembered local fixture: browser unavailable, skipped");return;}
        AtomicInteger requests=new AtomicInteger(),remembered=new AtomicInteger();
        HttpServer server=HttpServer.create(new InetSocketAddress(InetAddress.getByName("127.0.0.1"),0),0);
        server.createContext("/fixture",exchange->{
            requests.incrementAndGet();
            String cookie=exchange.getRequestHeaders().getFirst("Cookie");
            if(cookie!=null&&cookie.contains("PocketFixture=local"))remembered.incrementAndGet();
            byte[] body="<!doctype html><meta name=viewport content='width=device-width'><title>Local session fixture</title>Original silent test page".getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type","text/html; charset=UTF-8");
            exchange.getResponseHeaders().add("Cache-Control","no-store");
            exchange.getResponseHeaders().add("Set-Cookie","PocketFixture=local; Max-Age=3600; SameSite=Lax; Path=/");
            exchange.sendResponseHeaders(200,body.length);
            try(var out=exchange.getResponseBody()){out.write(body);}
        });
        server.start();
        try{
            URI url=URI.create("http://127.0.0.1:"+server.getAddress().getPort()+"/fixture");
            GoogleView.Browser first=new GoogleView.Browser("Google",95,root);
            try{
                first.search(url);await(()->requests.get()>0&&first.frame()!=null,"first local session fixture: "+first.status());
            }finally{first.close();first.worker.join(18000);}
            check(!first.worker.isAlive(),"first browser worker closed");
            check(Files.exists(root.resolve("google-session/.pocket-google-profile")),"dedicated profile retained");
            int before=requests.get();
            GoogleView.Browser second=new GoogleView.Browser("Google",95,root);
            try{
                second.search(url);await(()->requests.get()>before&&remembered.get()>0,"cookie retained across actual hidden browser restart: "+second.status());
            }finally{second.close();second.worker.join(18000);}
            check(!second.worker.isAlive(),"second browser worker closed");
            check(remembered.get()>0,"real local persistent cookie reused");
            GoogleView.clearSession(root);check(!Files.exists(root.resolve("google-session")),"real dedicated browser profile cleared");
        }finally{server.stop(0);}
    }
    public static void main(String[] args)throws Exception{
        Path root=Files.createTempDirectory("pocket-google-profile-test");
        Path sibling=root.resolve("keep.txt");Files.writeString(sibling,"keep me");
        try(Phone p=new Phone(root,"Alex")){
            p.home();p.open("Google");
            check(!p.google.remember(p),"Remember off by default");
            Fake fresh=new Fake(),remembered=new Fake();AtomicReference<Path> rememberedRoot=new AtomicReference<>(),verifyRoot=new AtomicReference<>();
            AtomicReference<URI> verifyUrl=new AtomicReference<>();
            p.google.factory=()->fresh;p.google.rememberedFactory=path->{rememberedRoot.set(path);return remembered;};
            p.google.verification=(path,url)->{check(remembered.closed,"hidden browser closed before visible verification");verifyRoot.set(path);verifyUrl.set(url);};
            tap(p,60,606);check(p.google.remember(p),"opt-in from Google footer");
            try(GoogleView.SessionLease lease=GoogleView.SessionLease.acquire(root,0)){
                Path path=lease.prepare();check(path.equals(root.toRealPath().resolve("google-session")),"exact dedicated profile path");
                Files.writeString(path.resolve("cookie-fixture.txt"),"fixture");
                try{
                    GoogleView.SessionLease.acquire(root,0).close();
                    throw new AssertionError("second session lease incorrectly acquired");
                }catch(GoogleView.SessionBusy expected){checks++;}
            }
            Path profile=root.resolve("google-session");
            tap(p,315,606);check(p.google.confirmClear&&Files.exists(profile.resolve("cookie-fixture.txt")),"clear first taps confirmation only");
            tap(p,180,422);check(!p.google.confirmClear&&Files.exists(profile.resolve("cookie-fixture.txt")),"cancel preserves data");
            tap(p,130,106);p.type("Minecraft wiki");p.key(257,false,"");
            check(rememberedRoot.get().equals(root)&&remembered.url.toString().startsWith("https://www.google.com/search?"),"opted-in search selects dedicated profile");
            tap(p,175,606);await(()->!p.google.busy,"manual fallback worker finished");
            check(verifyRoot.get().equals(root)&&verifyUrl.get().equals(remembered.url),"manual fallback uses exact dedicated profile and same query");
            tap(p,315,606);tap(p,180,369);await(()->!p.google.busy,"clear worker finished");
            check(!Files.exists(profile)&&Files.readString(sibling).equals("keep me"),"clear deletes only dedicated profile");
            check(p.google.remember(p),"clear preserves user's opt-in choice");
            tap(p,60,606);check(!p.google.remember(p),"turn Remember off");
            tap(p,130,106);p.type("Ocean monument");p.key(257,false,"");
            check(fresh.url!=null,"off routes to fresh browser view");
        }
        try(Phone p=new Phone(root,"Alex")){check(!p.google.remember(p),"opt-out saved");}
        Path unknown=Files.createDirectory(root.resolve("unknown"));
        Path unmanaged=Files.createDirectory(unknown.resolve("google-session"));Files.writeString(unmanaged.resolve("keep.txt"),"unmanaged");
        try{GoogleView.clearSession(unknown);throw new AssertionError("unmarked profile should never be deleted");}
        catch(GoogleView.SessionUnsafe expected){checks++;}
        check(Files.readString(unmanaged.resolve("keep.txt")).equals("unmanaged"),"unmanaged directory preserved");
        if(args.length>0&&args[0].equals("--fixture"))actualFixture(root);
        System.out.println("GoogleSessionTest: "+checks+" checks passed; no external media or CAPTCHA automation");
    }
}
