package dev.pocket;

import java.awt.*;
import java.awt.image.BufferedImage;
import java.net.InetAddress;
import java.nio.file.*;
import java.util.List;
import java.util.function.BooleanSupplier;
import javax.imageio.ImageIO;

/** Exercises the same draw, hit, text and event paths as the live client in a headless JVM. */
public final class PhoneTest {
    static int checks;
    static void check(boolean ok,String reason){if(!ok)throw new AssertionError(reason);checks++;}
    static void waitFor(String label,BooleanSupplier test)throws Exception{
        long end=System.nanoTime()+7_000_000_000L;
        while(!test.getAsBoolean()&&System.nanoTime()<end)Thread.sleep(10);
        check(test.getAsBoolean(),label);
    }
    static BufferedImage draw(Phone p){
        p.transition=p.wake=p.noticeStart=0;return p.render();
    }
    static void tap(Phone p,int x,int y,String dest){
        draw(p);p.click(x,y,0);p.release(x,y);
        check(p.page.equals(dest),"Tap "+x+","+y+" expected "+dest+" got "+p.page);
    }
    static void poses(){
        for(boolean wide:new boolean[]{true,false})for(boolean right:new boolean[]{true,false})
        for(int width:new int[]{320,427,960,1920})for(int i=0;i<=6;i++){
            Pose p=Pose.screen(width,Math.max(240,width*.5625f),wide,right,i/6f,1);
            for(float u:new float[]{.08f,.25f,.59f,.9f})for(float v:new float[]{.09f,.34f,.8f,.96f}){
                Point pos=p.local(p.x(u,v),p.y(u,v),wide);
                check(Math.abs(pos.x+(wide?20:18)-u*(wide?680:396))<1.01,"projection x");
                check(Math.abs(pos.y+(wide?18:20)-v*(wide?396:680))<1.01,"projection y");
            }
        }
    }
    static void local(Path dir)throws Exception{
        try(Phone p=new Phone(dir,"Alex")){
            check(draw(p).getWidth()==792&&p.portrait.getHeight()==1280,"720p default");
            tap(p,155,378,"Home");
            tap(p,144,580,"Settings");tap(p,261,424,"Display");tap(p,155,220,"Display");check(draw(p).getHeight()==680,"SD");
            tap(p,155,282,"Display");check(draw(p).getHeight()==1360,"HD");tap(p,42,55,"Settings");
            tap(p,65,377,"Wallpaper");tap(p,147,122,"Wallpaper");tap(p,97,387,"Wallpaper");
            check(p.caseRgb==Phone.CASES[1]&&p.wall()==Display.art("Night Watch"),"appearance");
            tap(p,183,633,"Home");tap(p,62,580,"App Store");p.inputs.put("store.search","8 Block Pool");tap(p,281,168,"App Store");
            check(p.installed("8 Block Pool"),"installed");
            tap(p,180,630,"Home");tap(p,220,352,"8 Block Pool");check(draw(p).getWidth()==1360,"landscape HD");
            tap(p,318,349,"Home");tap(p,180,518,"Search");
            p.type("clock");tap(p,56,129,"Clock");tap(p,248,358,"Clock");check(p.stopStart>0,"stopwatch");
            p.home();tap(p,54,352,"Camera");p.frame=Display.art("Frog Pond");tap(p,179,579,"Camera");
            tap(p,55,575,"Library");tap(p,60,129,"Photo");tap(p,179,584,"Home");check(p.album.custom!=null,"photo wallpaper");
            p.open("Network");draw(p);check(p.page.equals("Wi-Fi"),"old manual route redirects to Cloud setup");
            p.home();p.open("Search");p.type("replace me");p.key(65,true,"");p.key(86,true,"pasted");
            check(p.get("search").equals("pasted"),"replace");
            p.key(259,false,"");check(p.get("search").equals("paste"),"backspace");p.home();
            p.thread("Taylor");p.type("first");p.thread("Robin");p.type("second");
            check(p.get("chat.Taylor").equals("first")&&p.get("chat.Robin").equals("second"),"notification switches draft identity");
            p.net.recording=true;p.tick(.05,false);check(!p.net.recording,"leaving the screen cancels a voice note");
            p.net.incoming=true;p.net.caller="Taylor";p.net.video=true;
            p.home();draw(p);p.hud();p.click(130,582,0);check(p.page.equals("Home"),"incoming blocks click-through");
            p.net.incoming=false;p.net.caller="";p.peer="Taylor";
            for(String s:List.of("FaceTime","Phone","Messages","Contacts","Contact","New Contact","Invite","Blocked","Share","Attach","Thread","Play","Invitation","Call","Recent","Network")){
                p.go(s);draw(p);p.scroll(-11);draw(p);
            }
            for(String s:Games.TITLES){p.go(s);p.tick(.05,true);draw(p);check(p.w==(Games.wide(s)?640:360),s+" resolution");}
            p.home();p.lock();draw(p);p.key(257,false,"");check(p.page.equals("Home"),"unlock");
        }
        try(Phone q=new Phone(dir,"Alex")){
            waitFor("album and custom persist",()->!q.album.pics.isEmpty()&&q.album.custom!=null);
            check(q.caseRgb==Phone.CASES[1]&&q.installed("8 Block Pool"),"settings persisted");
            check(!Files.readString(dir.resolve("phone.properties")).contains("paste"),"token not persisted");
        }
    }
    static void session(Path dir)throws Exception{
        Files.createDirectories(dir);
        String aKey=Relay.provision(dir,"Alex"),bKey=Relay.provision(dir,"Taylor");
        try(Relay server=new Relay(dir,InetAddress.getByName("127.0.0.1"),0,null);
            Phone a=new Phone(dir.resolve("alex"),"Alex");Phone b=new Phone(dir.resolve("taylor"),"Taylor")){
            Thread.startVirtualThread(server::run);
            for(Phone p:List.of(a,b)){
                p.home();p.net.connect("127.0.0.1",server.port(),p==a?aKey:bKey);
                waitFor("online",()->p.net.online);p.home();
            }
            a.open("Contacts");tap(a,324,55,"New Contact");a.type("Taylor");tap(a,180,249,"Contacts");
            waitFor("request",()->b.net.requests.contains("Alex"));b.open("Contacts");tap(b,288,111,"Contacts");
            waitFor("accept",()->a.net.contacts.contains("Taylor")&&b.net.contacts.contains("Alex")&&a.net.present.contains("Taylor"));
            a.tick(.05,true);b.tick(.05,true);a.noteUntil=b.noteUntil=0;
            a.home();tap(a,220,582,"Messages");tap(a,120,112,"Thread");a.type("Meet at spawn");tap(a,315,589,"Thread");
            waitFor("mail",()->b.net.messages("Alex").size()==1);b.tick(.05,true);
            tap(b,109,57,"Thread");check(b.get("chat.Alex").isEmpty(),"thread address");
            draw(b); // A receipt requires a visible message, not just a route change.
            waitFor("read receipt",()->a.net.messages("Taylor").getFirst().read());
            b.type("Draft");b.home();b.thread("Alex");check(b.get("chat.Alex").equals("Draft"),"draft survives background");
            a.album.save(Display.art("Frog Pond"),false);a.location=()->"XYZ 12, 65, 37";
            tap(a,49,530,"Attach");check(!a.sharePosition,"photo sharing defaults to private");
            tap(a,74,177,"Thread");
            waitFor("photo delivery",()->b.net.messages("Alex").size()==2);
            check(b.net.messages("Alex").getLast().photo()!=null&&b.net.messages("Alex").getLast().text().isEmpty(),"no implicit XYZ");
            tap(a,46,529,"Attach");tap(a,318,101,"Attach");tap(a,64,182,"Thread");
            waitFor("explicit photo plus location",()->b.net.messages("Alex").size()==4);
            check(b.net.messages("Alex").getLast().text().equals("XYZ 12, 65, 37")&&!a.sharePosition,"location opt-in resets");
            a.tick(.05,true);b.tick(.05,true);a.noteUntil=b.noteUntil=0;
            tap(a,319,54,"Thread");
            waitFor("dial",()->b.net.incoming&&a.net.outgoing);a.tick(.05,true);b.tick(.05,true);
            check(a.page.equals("Call"),"outgoing opens call");tap(b,308,56,"Call");
            waitFor("connect",()->a.net.active&&b.net.active);a.tick(.05,true);b.tick(.05,true);
            check(!b.net.mic&&!a.video()&&!b.video(),"media off by default");
            tap(a,181,632,"Home");check(a.net.active,"survives background");
            tap(a,48,15,"Call");tap(a,180,461,"Call");check(a.video(),"video opted in");
            long before=a.net.captureSession();
            a.net.camera(false);a.net.camera(true);a.net.frame(Display.art("Frog Pond"),before);
            Thread.sleep(180);check(b.net.frames.isEmpty(),"stale frames dropped across camera restart");
            a.net.frame(Display.art("Night Watch"));waitFor("frame",()->b.net.frames.containsKey("Alex"));
            tap(a,180,461,"Call");waitFor("frame clear",()->b.net.frames.isEmpty());
            if(Webcam.available()){
            check(a.net.active&&!a.net.cloudMode&&!a.net.camera,"private call with game video stopped");
            // A transient status banner covers the header. Test the actual webcam control once it clears.
            a.noteUntil=0;
            tap(a,292,52,"Webcam");
            check(a.webcamCall.isEmpty(),"opening webcam screen does not capture");
            tap(a,155,525,"Webcam");
            check(a.webcamValid()&&!a.net.camera,"private preview handoff");
            var sample=java.nio.ByteBuffer.wrap(new byte[]{-1,0,0,-1,0,0,0,0,0,-1,0,-1,0,0,0,0});
            BufferedImage converted=(BufferedImage)Webcam.class.getDeclaredMethod("copy",java.nio.ByteBuffer.class,int.class,int.class,int.class).invoke(null,sample,1,2,8);
            check(converted.getRGB(0,0)==0xffff0000&&converted.getRGB(0,1)==0xff00ff00,"webcam channels and pitch");
            a.webcamFrame(Display.art("Night Watch"));Thread.sleep(150);
            check(b.net.frames.isEmpty()&&a.webcamPreview!=null,"preview stays local");
            tap(a,151,528,"Call");check(a.video()&&a.webcamValid()&&!a.wantsCamera(),"camera sources exclusive");
            a.webcamFrame(Display.art("Creeper"));waitFor("opted-in webcam frame",()->b.net.frames.containsKey("Alex"));
            tap(a,177,630,"Home");check(!a.video()&&a.webcamPreview==null,"webcam cleared on leaving call screen");
            waitFor("remote webcam clear",()->b.net.frames.isEmpty());
            tap(a,36,13,"Call");
            }else{
                a.openCallWebcam();check(a.page.equals("Call")&&a.webcamCall.isEmpty(),"no webcam on this platform");
            }
            a.net.mic=true;a.net.camera(true);a.away(1);
            check(!a.net.mic&&!a.net.camera&&a.net.active,"world transfer keeps call and mutes devices");
            tap(a,180,545,"Home");waitFor("end",()->!b.net.active);
            // Send through an active relay to a contact who has disconnected.
            b.net.disconnect();
            waitFor("friend shows offline",()->!a.net.present.contains("Taylor"));
            a.home();a.open("Contacts");sample(a,"contacts-offline162");
            a.thread("Taylor");a.type("Queued while offline");tap(a,315,589,"Thread");
            waitFor("relay acknowledged queued message",()->a.net.messages("Taylor").stream().anyMatch(m->m.text().equals("Queued while offline")&&!m.read()));
            b.net.connect("127.0.0.1",server.port(),bKey);
            waitFor("friend online again",()->b.net.online&&a.net.present.contains("Taylor"));
            waitFor("queued message received on reconnect",()->b.net.messages("Alex").stream().anyMatch(m->m.text().equals("Queued while offline")));
            a.open("Contacts");sample(a,"contacts-online162");
            a.open("New Contact");sample(a,"trusted-warning162");

        }
    }
    static void motion(Path dir)throws Exception{
        try(Phone p=new Phone(dir,"Alex")){
            p.wake=0;p.home();draw(p);
            for(boolean wide:new boolean[]{false,true}){
                Pose src=Pose.screen(480,270,!wide,false,1,1),dest=Pose.screen(480,270,wide,false,1,1);
                for(int n=0;n<=12;n++){
                    Pose q=dest.turnFrom(src,wide,n/12.);
                    Point center=q.local(q.x(.5f,.5f),q.y(.5f,.5f),wide);
                    check(Math.abs(center.x-(wide?320:180))<=1&&Math.abs(center.y-(wide?180:320))<=1,"rotated hit target");
                    check((q.bx()-q.ax())*(q.dy()-q.ay())-(q.by()-q.ay())*(q.dx()-q.ax())>0,"positive orientation");
                }
            }
            p.open("Rail Runners");p.render();
            check(p.motion.running(75)&&!p.motion.running(400),"app zoom in duration");
            p.transition=0;p.lowering=true;p.keyInHand(265);p.tick(.05,false);
            Games.Runner run=(Games.Runner)p.games.current;
            check(run.playing&&run.dist>0,"play from held pose");
            p.keyInHand(262);check(run.target==1,"held right key");
            double prev=run.dist;p.net.incoming=true;p.tick(.05,false);
            check(run.dist==prev,"incoming call freezes game");p.net.incoming=false;
            p.lowering=false;p.tick(.05,false);check(run.dist==prev,"hidden phone freezes game");
            p.lowering=true;p.tick(.05,false);check(run.dist>prev,"held pose resumes");
            p.open("Camera");p.frame=Display.art("Frog Pond");p.keyInHand(265);
            check(p.album.pics.size()==1,"held up captures photo");
            p.open("Library");tap(p,299,54,"Library");check(p.number("gallery.columns",0)==4,"grid density");
            p.home();p.go("Chess");p.go("Home");
            check(p.motion.running(100),"closing animation");
            p.transition=System.currentTimeMillis()-110;p.render();
            check(PixelText.load()!=null,"vanilla font available");
        }
    }
    static void sample(Phone p,String name)throws Exception{
        ImageIO.write(draw(p),"png",Path.of("build/"+name+".png").toFile());
    }
    static void preview(Path dir)throws Exception{
        try(Phone p=new Phone(dir,"Alex")){
            BufferedImage b=new BufferedImage(4*812+20,2760,BufferedImage.TYPE_INT_RGB);
            Graphics2D g=b.createGraphics();
            g.setPaint(new GradientPaint(0,0,new Color(0x192338),2400,2760,new Color(0x0c1019)));
            g.fillRect(0,0,b.getWidth(),b.getHeight());
            String[] pages={"Lock","Home","Wallpaper","Clock","Rail Runners","Chess","Craftle","Fence Wars"};
            for(int i=0;i<pages.length;i++){
                p.go(pages[i]);p.caseRgb=Phone.CASES[i%6];
                if(i==0)p.album.set("wall","Night Watch");else if(i==1)p.album.set("wall","Frog Pond");
                g.drawImage(draw(p),20+i%4*812,12+i/4*1376,null);
            }
            g.dispose();ImageIO.write(b,"png",Path.of("build/preview.png").toFile());
            p.go("Home");ImageIO.write(draw(p),"png",Path.of("build/home.png").toFile());
            p.go("Shipwrecked");ImageIO.write(draw(p),"png",Path.of("build/ships.png").toFile());
            p.go("8 Block Pool");ImageIO.write(draw(p),"png",Path.of("build/pool.png").toFile());
            p.caseRgb=Phone.CASES[0];p.go("Home");sample(p,"launcher11");
            p.go("Camera");p.frame=Display.art("Frog Pond");sample(p,"camera11");
            p.go("Rail Runners");p.lowering=true;p.keyInHand(265);
            for(int i=0;i<19;i++)p.tick(.05,false);
            sample(p,"runners11");
            p.go("Call");p.net.video=p.net.active=true;p.net.caller="Taylor";p.net.callSince=System.currentTimeMillis()-14000;
            p.net.frames.put("Taylor",Display.art("Night Watch"));p.net.participants.add("Taylor");p.net.participants.add("Alex");
            p.net.camera=true;p.frame=Display.art("Frog Pond");sample(p,"call11");
        }
    }
    public static void main(String[] args)throws Exception{
        Path dir=Files.createTempDirectory(Path.of("build"),"ui-check-");
        poses();local(dir.resolve("local"));motion(dir.resolve("motion"));preview(dir.resolve("render"));
        session(dir.resolve("relay"));System.out.println(checks+" phone and projection checks passed");
    }
}
