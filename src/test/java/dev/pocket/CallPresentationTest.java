package dev.pocket;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.nio.file.Files;

/** Headless real CallUI drawing and action regressions. No devices or network. */
public final class CallPresentationTest {
    private static int checks;
    private static void check(boolean ok,String message){
        if(!ok)throw new AssertionError(message);
        checks++;
    }
    private static int rgb(BufferedImage image,int x,int y){return image.getRGB(x,y)&0xffffff;}
    private static BufferedImage solid(int width,int height,int rgb){
        var image=new BufferedImage(width,height,BufferedImage.TYPE_INT_RGB);
        Graphics2D g=image.createGraphics();
        g.setColor(new Color(rgb));g.fillRect(0,0,width,height);g.dispose();
        return image;
    }
    /** Use distinct thick edge bands; cropped video would lose at least one of them. */
    private static BufferedImage edges(int width,int height){
        var image=solid(width,height,0x30bd30);
        Graphics2D g=image.createGraphics();
        try {
            g.setColor(new Color(0xff0000));g.fillRect(0,0,width/4,height);
            g.setColor(new Color(0x0000ff));g.fillRect(width-width/4,0,width/4,height);
            g.setColor(new Color(0xffff00));g.fillRect(width/4,0,width/2,height/5);
            g.setColor(new Color(0x00ffff));g.fillRect(width/4,height-height/5,width/2,height/5);
        }finally{g.dispose();}
        return image;
    }
    private static void aspect(){
        Display panel=new Display(){};
        BufferedImage viewport=Display.canvas(120,140);
        panel.start(viewport,true,1);
        CallUI.sensor(panel,edges(160,90),10,10,90,120,0);
        panel.g.dispose();
        // 16:9 sensor becomes 90x51, centered vertically at y44.
        check(rgb(viewport,15,70)==0xff0000,"16:9 left edge");
        check(rgb(viewport,95,70)==0x0000ff,"16:9 right edge");
        check(rgb(viewport,55,48)==0xffff00,"16:9 top edge");
        check(rgb(viewport,55,90)==0x00ffff,"16:9 bottom edge");
        check(rgb(viewport,55,20)==0x111820,"letterboxing is not an enlarged duplicate crop");

        viewport=Display.canvas(120,140);
        panel.start(viewport,true,1);
        CallUI.sensor(panel,edges(90,160),10,10,90,120,0);
        panel.g.dispose();
        // Tall sensor becomes 68x120, centered horizontally at x21.
        check(rgb(viewport,25,70)==0xff0000,"tall left edge");
        check(rgb(viewport,85,70)==0x0000ff,"tall right edge");
        check(rgb(viewport,55,14)==0xffff00,"tall top edge");
        check(rgb(viewport,55,126)==0x00ffff,"tall bottom edge");
        check(rgb(viewport,15,70)==0x111820,"pillarboxing preserves aspect");

        viewport=Display.canvas(120,140);
        panel.start(viewport,true,1);
        CallUI.sensor(panel,edges(90,120),10,10,90,120,0);
        panel.g.dispose();
        check(rgb(viewport,55,14)==0xffff00&&rgb(viewport,55,126)==0x00ffff,
                "ordinary 3:4 Minecraft sensor fills the viewport at its native ratio");
        for(int[] size:new int[][]{{360,480},{270,480},{108,144},{540,960},{160,90},{200,200}}){
            viewport=Display.canvas(360,640);
            panel.start(viewport,true,1);
            CallUI.portrait(panel,edges(size[0],size[1]));
            panel.g.dispose();
            check(rgb(viewport,1,320)==0xff0000&&rgb(viewport,358,320)==0x0000ff,
                    "remote left and right remain in natural order");
            if(size[0]<size[1]){
                check(rgb(viewport,180,1)==0xffff00&&rgb(viewport,180,638)==0x00ffff,
                        "portrait fills the glass right to the edges");
            }else{
                int inset=(640-(int)Math.round(360.*size[1]/size[0]))/2;
                check(rgb(viewport,180,inset+1)==0xffff00&&rgb(viewport,180,638-inset)==0x00ffff,
                        "square and landscape retain top and bottom edges");
                check(rgb(viewport,180,inset-1)==0x111820,"letterbox ends at the actual frame");
            }
        }
    }
    private static BufferedImage draw(Phone p){
        var canvas=Display.canvas(360,640);
        p.start(canvas,true,1);
        p.hits.clear();
        CallUI.draw(p);
        p.g.dispose();
        return canvas;
    }
    /** Use the actual last/topmost action hit by the selected logical coordinate. */
    private static Runnable action(Phone p,int x,int y){
        for(int i=p.hits.size()-1;i>=0;i--){
            Display.Hit hit=p.hits.get(i);
            if(hit.box().contains(x,y))return hit.action();
        }
        throw new AssertionError("Missing action at "+x+","+y);
    }
    private static void presentation()throws Exception{
        try(Phone p=new Phone(Files.createTempDirectory("call-presentation-"),"Steve")){
            p.density(1);p.home();p.open("Call");
            Comms c=p.net;
            c.callId="presentation-room";c.active=true;c.video=true;
            c.participants.add(c.me);c.participants.add("Alex");p.peer="Alex";
            p.syncCallCamera();
            BufferedImage ours=solid(360,480,0xe511ab);
            BufferedImage peer=solid(360,480,0x11d7c5);

            p.frame=ours;
            check(CallUI.local(p)==null&&CallUI.cameraStatus(p,null).equals("Camera off"),
                    "camera off ignores a leftover local frame");
            c.frames.put(c.me,ours);
            check(CallUI.remote(p)==null,"encoded self frame is not substituted for a missing caller");
            c.frames.put("Alex",peer);
            check(CallUI.remote(p)==peer,"actual connected caller image selected");

            p.frame=null;c.camera(true);
            check(CallUI.local(p)==null&&CallUI.cameraStatus(p,null).equals("Starting camera"),
                    "enabled but no capture is starting, not a fake live feed");
            BufferedImage screen=draw(p);
            check(rgb(screen,50,130)!=0xe511ab,"starting preview does not reuse the old frame");

            p.frame=ours;
            check(CallUI.local(p)==ours&&CallUI.cameraStatus(p,ours).equals("Game view"),
                    "preview directly references current captured image");
            screen=draw(p);
            check(rgb(screen,50,130)==0xe511ab,"small preview at upper left for a left-hand phone");
            check(rgb(screen,180,250)==0x11d7c5,"remote is the large primary feed");
            check(rgb(screen,300,150)!=0xe511ab,"other side is clear");
            check(rgb(screen,80,350)!=0xe511ab,"center and lower screen stay clear");
            // The PIP action is bounded to its own image, and control coordinates stay intact.
            Runnable pip=action(p,50,130);pip.run();
            screen=draw(p);
            check(rgb(screen,310,130)==0xe511ab&&rgb(screen,50,130)!=0xe511ab,
                    "existing preview tap moves the preview without changing the feed");
            CallUI.holdingRight(p,true);
            check(rgb(draw(p),310,130)==0xe511ab,"hand switch resets an old temporary inset override");
            check(!CallUI.holdingRight(p,true),"stable hand does not trigger a redraw");
            check(CallUI.holdingRight(p,false),"free-hand fallback changes presentation");
            p.lowering=true;screen=draw(p);
            check(rgb(screen,50,96)==0xe511ab,"same outgoing preview stays when lowered");
            check(p.hits.stream().noneMatch(h->h.box().contains(50,96)),
                    "lowered preview cannot intercept gameplay input");
            check(p.hits.isEmpty()&&rgb(screen,180,554)==0x11d7c5&&rgb(screen,180,461)==0x11d7c5,
                    "lowered controls recede and cannot intercept gameplay");
            CallUI.holdingRight(p,true);screen=draw(p);
            check(rgb(screen,310,96)==0xe511ab&&rgb(screen,50,96)==0x11d7c5,
                    "other available hand can override saved preference without a stale preview");
            p.lowering=false;
            draw(p);action(p,180,250).run();
            screen=draw(p);
            check(rgb(screen,180,554)==0x11d7c5&&rgb(screen,310,96)==0xe511ab,
                    "tapping a raised video hides controls and keeps the inset");
            action(p,180,250).run();

            draw(p);Runnable staleFlip=action(p,247,461);
            c.camera(false);staleFlip.run();
            check(!p.callSelfie&&!c.camera,"stale flip after camera stop is ignored");
            draw(p);action(p,247,461).run();
            check(p.callSelfie&&!c.camera,"fresh flip while camera off selects lens but does not share");
            draw(p);action(p,180,461).run();
            check(c.camera&&p.callSelfie&&p.frame==null,"explicit Camera on creates pending selfie");
            check(CallUI.cameraStatus(p,null).equals("Starting camera"),"selfie starts without old rear frame");
            p.frame=ours;
            check(CallUI.cameraStatus(p,ours).equals("Selfie"),"current selfie source label");

            draw(p);Runnable staleSpeaker=action(p,113,461);
            boolean priorSpeaker=c.speaker;
            c.speaker(!priorSpeaker);staleSpeaker.run();
            check(c.speaker!=priorSpeaker,"stale speaker action cannot reverse a newer state");

            draw(p);Runnable staleEnd=action(p,180,554);
            c.callId="replacement-room";staleEnd.run();
            check(c.active&&c.callId.equals("replacement-room")&&p.page.equals("Call"),
                    "old End control cannot hang up another active call");

            c.active=false;c.frames.put("Alex",peer);p.frame=ours;
            check(CallUI.remote(p)==null&&CallUI.local(p)==null,"ended call cannot show old peer or local frames");
            CallOverlay overlay=new CallOverlay();
            BufferedImage bar=overlay.render(p,peer,"",true);
            check(rgb(bar,144,144)!=0x11d7c5,"ended expanded overlay does not render stale remote pixels");
            check(!CallOverlay.available(p),"ended call overlay unavailable");
        }
    }
    /** A local front-facing mirror is a draw transform only. Both physical
     * hands are represented by an asymmetric optical source, not fake avatars.
     */
    private static void localMirror()throws Exception{
        try(Phone p=new Phone(Files.createTempDirectory("call-mirror-"),"Steve")){
            p.density(1);p.home();p.open("Call");
            Comms c=p.net;
            c.callId="mirror-room";c.active=true;c.video=true;
            c.participants.add(c.me);c.participants.add("Alex");p.peer="Alex";
            p.syncCallCamera();
            BufferedImage remote=edges(360,480);
            c.frames.put("Alex",remote);
            c.camera(true);
            p.frame=edges(360,480);
            var rear=draw(p);
            check(!CallUI.localMirrored(p)&&rgb(rear,20,130)==0xff0000&&rgb(rear,80,130)==0x0000ff,
                    "local rear preview preserves optical left/right");
            p.flipCallCamera();
            check(p.callSelfie&&p.frame==null&&CallUI.localMirrored(p),
                    "flip clears the previous lens before enabling mirror");
            for(boolean right:new boolean[]{false,true}){
                p.album.set("right",right);
                // An optical selfie of the avatar's physical RIGHT arm presents
                // it on image-left; physical LEFT presents it on image-right.
                BufferedImage optical=solid(360,480,0x12ac34);
                Graphics2D g=optical.createGraphics();
                try{
                    g.setColor(new Color(0xf03016));
                    g.fillRect(right?0:270,0,90,480);
                }finally{g.dispose();}
                p.frame=optical;
                int[] original=pixels(optical);
                for(boolean lowered:new boolean[]{false,true}){
                    p.lowering=lowered;
                    BufferedImage screen=draw(p);
                    int mark=right?338:20,other=right?280:80;
                    check(rgb(screen,mark,119)==0xf03016&&rgb(screen,other,119)==0x12ac34,
                            "local selfie mirror matches physical "+(right?"right":"left")+" hand (lowered="+lowered+")");
                    check(rgb(screen,20,200)==0xff0000&&rgb(screen,340,200)==0x0000ff,
                            "peer footage is never mirrored");
                    check(CallUI.local(p)==optical&&java.util.Arrays.equals(original,pixels(optical)),
                            "local presentation never mutates the original transmitted frame");
                }
            }
            p.lowering=false;p.flipCallCamera();
            check(!CallUI.localMirrored(p)&&p.frame==null,"rear flip stops mirroring and clears old selfie");
            p.frame=edges(360,480);
            var rearAgain=draw(p);
            check(rgb(rearAgain,280,130)==0xff0000&&rgb(rearAgain,338,130)==0x0000ff,
                    "restored rear preview is unmirrored");
            c.camera(false);
            check(!CallUI.localMirrored(p)&&CallUI.local(p)==null,"camera stopped has no local selfie");
        }
    }
    private static BufferedImage banner(Phone p){
        var canvas=Display.canvas(360,640);
        p.start(canvas,true,1);p.hits.clear();p.notification(10,3);p.g.dispose();
        return canvas;
    }
    private static int[] pixels(BufferedImage image){
        return image.getRGB(0,0,image.getWidth(),image.getHeight(),null,0,image.getWidth());
    }
    private static void incomingIdentity()throws Exception{
        try(Phone p=new Phone(Files.createTempDirectory("caller-presentation-"),"Steve")){
            p.density(1);p.home();
            var c=p.net;
            c.cloudMode=true;c.incoming=true;c.video=true;c.callId="ring-one";c.caller="P1234567";
            var first=Alerts.incoming(p);
            check(first!=null&&first.caller().equals("P1234567")&&
                Alerts.incomingTitle(p,first).equals("123-4567"),"incoming retains the raw identity and formats the number");
            p.album.set("alerts.private",true);
            check(!Alerts.incoming(p).hidden(),"message-preview-only setting leaves the caller name visible");
            p.album.set("alerts.anonymous",true);
            check(Alerts.incomingTitle(p,Alerts.incoming(p)).equals("Incoming call"),"anonymous hides caller in call title");
            int[] firstBanner=pixels(banner(p));int[] firstHud=pixels(p.hud());
            c.caller="P9876543";c.callId="ring-two";
            check(java.util.Arrays.equals(firstBanner,pixels(banner(p))),"anonymous full incoming banner reveals no changed identity");
            check(java.util.Arrays.equals(firstHud,pixels(p.hud())),"anonymous incoming HUD reveals no changed identity");
            p.album.set("alerts.anonymous",false);
            check(Alerts.incomingTitle(p,Alerts.incoming(p)).equals("987-6543"),"revealed caller matches formatted peer");
            banner(p);Runnable staleAccept=action(p,311,35);
            c.callId="ring-three";
            staleAccept.run();
            check(p.page.equals("Home")&&c.incoming,"old accept cannot open a replacement incoming call");
            check(!Alerts.answer(p,first,false),"old decline cannot act on a different incoming call");
            var current=Alerts.incoming(p);c.accountEpoch++;
            check(!Alerts.answer(p,current,true),"old account cannot answer even a coincident room");
            current=Alerts.incoming(p);
            c.video=false;
            check(!Alerts.answer(p,current,true),"stale incoming video control cannot accept changed call type");
            c.video=true;
            banner(p);action(p,311,35).run();
            check(p.page.equals("Call")&&!c.camera,"fresh acceptance still opens Call without sharing game video");
            p.album.set("screen.pass","synthetic-lock-marker");p.shell.arm(p);
            check(p.shell.guarded(p)&&Alerts.incoming(p).hidden(),"passcode-guarded caller identity stays hidden");
            c.incoming=false;c.active=false;c.outgoing=false;p.noteUntil=0;p.alarm=false;
            check(Alerts.incoming(p)==null&&(p.hud().getRGB(180,34)>>>24)==0,"ended call does not display a phantom Calling HUD");
        }
    }
    private static void captureFacts()throws Exception{
        try(Phone p=new Phone(Files.createTempDirectory("photo-frame-facts-"),"Alex")){
            p.home();p.open("Camera");
            p.album.io.submit(()->{}).get();
            p.location=()->"XYZ 999, 91, 222"; // different position when the asynchronous frame arrives
            var captured=new PhotoDetails(1_800_000_000_000L,"minecraft:cherry_grove","XYZ 11, -30, 52");
            BufferedImage image=solid(90,120,0x3070d0);
            p.frame=image;p.bindCaptureDetails(image,captured);
            check(p.captureDetails(image)==captured,"capture facts are associated with the exact raw frame");
            p.saveShot();p.album.io.submit(()->{}).get();
            BufferedImage saved=p.album.pics.getFirst();
            check(captured.equals(p.album.detailsOf(saved)),"saved photo uses capture-time facts, not later player location");
            check(captured.equals(PhotoDetails.read(p.album.pathOf(saved))),"bound capture facts persist to sidecar");

            BufferedImage next=solid(90,120,0x986010);
            p.frame=next;
            check(p.captureDetails(image)==null&&p.captureDetails(next)==null,"neither old nor unbound different frame receives facts");
            p.saveShot();p.album.io.submit(()->{}).get();
            saved=p.album.pics.getFirst();
            check(p.album.detailsOf(saved)==null&&PhotoDetails.read(p.album.pathOf(saved))==null,
                    "missing capture facts remain absent rather than sampling later location");
            p.bindCaptureDetails(next,captured);p.frame=null;p.clearCaptureDetails();p.frame=next;
            check(p.captureDetails(next)==null,"cleared frame binding cannot be resurrected");
        }
    }
    private static void paint(Phone p){
        p.transition=p.wake=p.noticeStart=p.noteUntil=0;
        p.render();
    }
    private static void staleHitset()throws Exception{
        try(Phone p=new Phone(Files.createTempDirectory("call-hitset-"),"Steve")){
            p.density(1);p.home();p.open("Call");
            var c=p.net;
            c.active=true;c.video=true;c.callId="first";c.caller="Alex";
            c.participants.add(c.me);c.participants.add("Alex");
            paint(p);
            // Previously a stale Message control could navigate to the former caller.
            c.callId="second";c.caller="Other";c.participants.remove("Alex");c.participants.add("Other");
            p.click(314,461,0);
            check(p.page.equals("Call"),"active room replacement rejects stale Message hitset");
            int[] minimized={0};p.minimizeCall=()->minimized[0]++;
            paint(p);
            c.active=false;c.outgoing=true;c.callId="third";
            p.click(47,50,0);
            check(minimized[0]==0,"outgoing room replacement rejects stale Play");
            paint(p);
            c.active=true;c.outgoing=false;
            p.click(180,554,0);
            check(c.active&&p.page.equals("Call"),"phase change rejects old outgoing End");
            paint(p);p.click(47,50,0);
            check(minimized[0]==1,"fresh active call still allows Play");
        }
    }
    private static void cameraEffects()throws Exception{
        try(Phone p=new Phone(Files.createTempDirectory("photo-effect-facts-"),"Steve")){
            p.density(1);p.home();p.open("Camera");p.album.io.submit(()->{}).get();
            var frame=solid(90,120,0x406080);
            var facts=new PhotoDetails(1_800_000_001_000L,"minecraft:forest","XYZ 1, 2, 3");
            p.frame=frame;p.bindCaptureDetails(frame,facts);p.requestPhoto=true;p.shutter=System.currentTimeMillis()+3000;
            long deadline=p.shutter,revision=CameraUI.captureRevision(p);
            paint(p);p.click(32,26,0); // Fill light changes pixels, not the optical capture.
            check(p.frame==frame&&p.captureDetails(frame)==facts&&p.shutter==deadline,
                    "presentation-only fill retains exact frame facts and timer");
            check(!p.requestPhoto&&CameraUI.captureRevision(p)>revision,"fill retires pending raw readback");
            p.shutter=0;p.saveShot();p.album.io.submit(()->{}).get();
            check(facts.equals(p.album.detailsOf(p.album.pics.getFirst())),"image effect retains correct saved facts");
            p.shutter=System.currentTimeMillis()+3000;revision=CameraUI.captureRevision(p);
            paint(p);p.click(282,26,0);
            check(p.frame==frame&&p.captureDetails(frame)==facts&&p.shutter==0&&CameraUI.captureRevision(p)>revision,
                    "changed crop preserves retained optical facts but cancels old framing countdown");
            p.shutter=System.currentTimeMillis()+3000;revision=CameraUI.captureRevision(p);
            paint(p);p.click(198,500,0);
            check(p.frame==null&&p.captureDetails(frame)==null&&p.shutter==0&&CameraUI.captureRevision(p)>revision,
                    "new optical zoom clears old frame, facts and countdown");
            var fresh=solid(90,120,0x102030);
            var newer=new PhotoDetails(1_800_000_002_000L,"minecraft:plains","XYZ 4, 5, 6");
            p.frame=fresh;p.bindCaptureDetails(fresh,newer);p.saveShot();p.album.io.submit(()->{}).get();
            check(newer.equals(p.album.detailsOf(p.album.pics.getFirst())),"new lens photo receives only its new facts");
        }
    }
    private static void privateInterrupt()throws Exception{
        try(Phone p=new Phone(Files.createTempDirectory("photo-private-interrupt-"),"Steve")){
            p.home();p.open("Hidden Gate");
            p.net.incoming=true;p.net.callId="ring";p.net.caller="Other";
            paint(p);
            check(!PhotoAlbums.privatePage(p.page)&&!PhotoAlbums.privatePage(p.paintedPage),
                    "incoming between tick and render cannot retain a private photo page");
            p.net.incoming=false;p.open("Hidden Gate");p.alarm=true;
            paint(p);
            check(!PhotoAlbums.privatePage(p.page)&&!PhotoAlbums.privatePage(p.paintedPage),
                    "alarm arriving before render also retires the private page");
        }
    }
    private static void privateRecents()throws Exception{
        try(Phone p=new Phone(Files.createTempDirectory("private-recents-"),"Steve")){
            p.density(1);p.home();p.open("Settings");paint(p);p.home();
            check(p.recent.containsKey("Settings"),"clean Settings can retain its ordinary app-switcher card");
            p.open("Settings");p.net.incoming=true;p.net.callId="private-ring";p.net.caller="Other";
            paint(p);p.open("Call");
            check(!p.recent.containsKey("Settings"),"a painted ringing contact cannot persist in app recents");
            p.net.incoming=false;p.home();p.open("Settings");
            p.now=System.currentTimeMillis();p.notify("Other","Private message","Thread");
            p.transition=p.wake=0;p.render();
            p.home();
            check(!p.recent.containsKey("Settings"),"a painted notification cannot persist in app recents");
            for(String app:new String[]{"Phone","FaceTime"}){
                p.open(app);paint(p);p.home();
                check(!p.recent.containsKey(app),"call history does not persist as a private screenshot: "+app);
            }
            // Test the exact late-arrival branch's mask with a private image already on screen.
            BufferedImage privatePixels=solid(360,640,0xffffff);
            p.start(privatePixels,true,1);p.paintedPage="Hidden Photo";p.maskInterrupt();p.g.dispose();
            check(rgb(privatePixels,180,320)==Display.BLACK&&(privatePixels.getRGB(180,320)>>>24)==255,
                    "late incoming alert opaquely masks already-painted private pixels");
            BufferedImage ordinary=solid(360,640,0xffffff);
            p.start(ordinary,true,1);p.paintedPage="Settings";p.maskInterrupt();p.g.dispose();
            check(rgb(ordinary,180,320)!=Display.BLACK&&rgb(ordinary,180,320)!=0xffffff,
                    "normal incoming alert still dims an ordinary page");
        }
    }
    private static void contactsScroll()throws Exception{
        try(Phone p=new Phone(Files.createTempDirectory("contacts-scroll-"),"Steve")){
            p.density(1);p.net.online=true;p.home();p.open("Contacts");
            p.net.requests.add("Request");
            for(int i=0;i<12;i++)p.net.contacts.add(String.format("Friend%02d",i));
            paint(p);check(p.limit>20,"contact list scrolls");
            p.scroll=20;paint(p);
            var accept=p.hits.stream().filter(z->z.box().x==253&&z.box().width==86).findFirst().orElseThrow();
            check(accept.box().y==88&&accept.box().height==24,"partially visible request remains tappable only in its visible fragment");
            check(p.hits.stream().filter(z->z.box().x==14&&z.box().width==332)
                    .allMatch(z->z.box().y>=88&&z.box().y+z.box().height<=606),
                    "scrolled contact rows cannot cover fixed header or home affordance");
            p.scroll=p.limit;paint(p);
            var last=p.hits.stream().filter(z->z.box().x==14&&z.box().width==332)
                    .max(java.util.Comparator.comparingInt(z->z.box().y)).orElseThrow();
            p.click(80,last.box().y+last.box().height/2,0);
            check(p.page.equals("Contact")&&p.peer.equals("Friend11"),"scroll end keeps the final contact accessible");
            p.home();p.open("Phone");
            p.net.recent.add(new Comms.Call("LongPlayerName",false,"Missed",System.currentTimeMillis()));
            paint(p);
            // Count the exact accent within the two text rows; unrelated keypad and status
            // colors are outside these bounds.
            int red=0;
            for(int yy=153;yy<190;yy++)for(int xx=76;xx<220;xx++)
                if(rgb(p.portrait,xx,yy)==Display.RED)red++;
            check(red>0,"missed call identity/state clearly uses red in call history");
        }
    }
    private static void gripPreviewClearance(){
        check(CallUI.previewBottom(false,false)==194&&CallUI.previewBottom(true,false)==144,
                "raised inset clears controls and moves up when those controls hide");
        check(CallUI.previewBottom(false,true)==CallUI.previewBottom(true,true),
                "lowered compact and normal previews share the wrist-safe inset");
        for(int[] data:new int[][]{{360,480,78,104},{270,480,59,104},{1080,1920,59,104},{1920,1080,96,54}}){
            BufferedImage frame=edges(data[0],data[1]);
            for(boolean lowered:new boolean[]{false,true}){
                var a=CallUI.inset(frame,false,false,false,lowered);
                var b=CallUI.inset(frame,true,false,false,lowered);
                check(a.width==data[2]&&a.height==data[3],"inset follows the local capture shape");
                check(a.x==12&&b.x+b.width==348&&a.y==b.y&&a.width==b.width&&a.height==b.height,
                        "symmetric positions for both physical hands");
                check(a.y>=(lowered?40:90)&&a.y+a.height<=CallUI.previewBottom(false,lowered),
                        "status and grip clearance maintained for all lenses");
                var tiny=CallUI.inset(frame,true,true,false,lowered);
                check(tiny.y+tiny.height<=(lowered?122:176),"group inset stays above the grid");
            }
        }
        // The real case and wrist share the bilinear panel projection. Check the exact
        // over-bezel slices in logical screen coordinates, including case border and sway.
        for(int[] viewport:new int[][]{{1000,640},{1920,1080},{640,1000},{600,400}})
            for(boolean right:new boolean[]{false,true})
                for(boolean slim:new boolean[]{false,true})
                    for(float focus:new float[]{0,.25f,.5f,.75f,1})
                        for(float phase:new float[]{0,1.57f,3.14f,4.71f}){
                            Pose panel=HeldArm.bob(Pose.screen(viewport[0],viewport[1],false,right,focus,1),phase,1);
                            var arm=HeldArm.project(panel,right,slim);
                            check(arm!=null,"valid projected handheld wrist");
                            var wrap=HeldArm.wrap(right);
                            for(Pose slice:new Pose[]{wrap.front().of(arm.front().pose()),wrap.end().of(arm.end().pose())}){
                                int top=Math.min(Math.min(panel.local(slice.ax(),slice.ay(),false).y,
                                                            panel.local(slice.bx(),slice.by(),false).y),
                                                 Math.min(panel.local(slice.cx(),slice.cy(),false).y,
                                                            panel.local(slice.dx(),slice.dy(),false).y));
                                check(top>CallUI.previewBottom(false,true)+1,
                                        "lowered preview border stays above projected grip for both hands / skins / viewport sizes");
                            }
                        }
    }
    public static void main(String[] args)throws Exception{
        aspect();presentation();localMirror();incomingIdentity();captureFacts();staleHitset();cameraEffects();privateInterrupt();privateRecents();contactsScroll();gripPreviewClearance();
        System.out.println("Call presentation PASS "+checks+" checks");
    }
}
