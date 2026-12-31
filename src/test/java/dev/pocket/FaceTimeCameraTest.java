package dev.pocket;

import java.awt.image.BufferedImage;
import java.nio.file.Files;
import net.minecraft.client.CameraType;

public final class FaceTimeCameraTest {
    static int checks;
    static void check(boolean ok,String text){if(!ok)throw new AssertionError(text);checks++;}
    static void tap(Phone p,int x,int y){p.transition=p.wake=p.noticeStart=p.noteUntil=0;p.render();p.click(x,y,0);}
    private static int captures(int hz,int limit,int minOrdinary){
        var cadence=new CallLens.Cadence();
        int count=0,normal=0;
        boolean queued=false;
        // Simulate ordinary gameplay ticks and one borrowed world pass, not UI rasters.
        for(int i=0;i<hz*10;i++){
            if(queued){
                check(normal>=2,"at least two gameplay frames between captures at "+hz+"Hz");
                if(i>=2*hz)check(normal>=minOrdinary,"slow gameplay receives priority at "+hz+"Hz");
                normal=0;cadence.used();count++;queued=false;
            }else{
                normal++;
                queued=cadence.save(1_000_000_000L+i*1_000_000_000L/hz,limit,true);
            }
        }
        return count;
    }
    private static void cadence(){
        for(int hz:new int[]{15,24,30,40,50,60,120,240}){
            int min=hz>=56?2:hz>=40?3:hz>=25?4:5;
            // At exact 40Hz (25ms), normal frames use the three-frame tier.
            for(int rate:new int[]{12,24}){
                int got=captures(hz,rate,min);
                double goal=10*Math.min(hz/(double)(min+1),rate);
                check(got>=goal*.75&&got<=goal+4,"adaptive camera cadence "+got+
                    " (target "+goal+") at "+hz+"Hz, cap "+rate);
            }
        }
        // Slow -> fast in a single session: improvement in real render throughput
        // must recover camera sampling naturally, without restarting the call.
        var recovery=new CallLens.Cadence();
        boolean queued=false;int ordinary=0;
        long clock=1_000_000_000L;int slow=0,fast=0;
        for(int phase=0;phase<2;phase++){
            int hz=phase==0?30:120;
            for(int i=0;i<hz*4;i++){
                clock+=1_000_000_000L/hz;
                if(queued){
                    check(ordinary>=2,"clock-rate change keeps gameplay frames");
                    queued=false;ordinary=0;recovery.used();
                    if(phase==0)slow++;else fast++;
                }else{
                    ordinary++;queued=recovery.save(clock,24,true);
                }
            }
        }
        check(slow>=18&&slow<=30&&fast>=2*slow&&fast<=98,
            "camera recovers from slow rendering in same session: "+slow+" then "+fast);
        var cadence=new CallLens.Cadence();
        long base=1_000_000_000L;
        // A saturated reader must not schedule a borrowed frame or consume the
        // deadline. Recovery starts on the first available ordinary frame.
        for(int i=0;i<120;i++)
            check(!cadence.save(base+i*8_333_333L,24,false),"no capture with full reader");
        long now=base+120*8_333_333L;
        check(cadence.save(now,24,true),"available reader resumes after saturation");
        cadence.used();
        check(!cadence.save(now+2*8_333_333L,24,true),"still requires gameplay after resuming");
        cadence.clear();
        check(!cadence.save(now+1_000_000_000L,24,true),"reset discards earlier cadence credit");
    }
    private static BufferedImage solid(int rgb){
        var image=new BufferedImage(40,80,BufferedImage.TYPE_INT_RGB);
        for(int y=0;y<80;y++)for(int x=0;x<40;x++)image.setRGB(x,y,rgb);
        return image;
    }
    private static boolean color(BufferedImage image,int x,int y,int rgb){
        return (image.getRGB(x,y)&0xffffff)==rgb;
    }
    private static void sensorFit(){
        var source=solid(0x334455);
        for(int y=0;y<80;y++)for(int x=0;x<40;x++){
            if(y<8)source.setRGB(x,y,0xff0000);
            else if(y>=72)source.setRGB(x,y,0x00ffff);
            else if(x<4)source.setRGB(x,y,0x00ff00);
            else if(x>=36)source.setRGB(x,y,0x0000ff);
        }
        var target=new BufferedImage(100,100,BufferedImage.TYPE_INT_RGB);
        Display display=new Display(){};
        display.start(target,true,1);
        CallUI.sensor(display,source,0,0,100,100,0);
        display.g.dispose();
        check(color(target,50,2,0xff0000)&&color(target,50,97,0x00ffff)&&
             color(target,26,50,0x00ff00)&&color(target,73,50,0x0000ff),
             "all four sensor edges retained when fitting different aspect ratio");
        check(color(target,10,50,0x111820)&&color(target,90,50,0x111820)&&
             color(target,50,50,0x334455),"sensor letterboxes rather than stretches or crops");
    }

    /** Scope-policy test only: null Options sentinel; does not instantiate or transform Minecraft. */
    private static void extractionScope()throws Exception{
        var rear=CameraType.FIRST_PERSON;
        check(CallLens.cameraType(null,rear)==rear,"unscoped reads return the player's actual option");
        var open=CallLens.class.getDeclaredMethod("openScope",net.minecraft.client.Options.class);
        var close=CallLens.class.getDeclaredMethod("closeScope");
        open.setAccessible(true);close.setAccessible(true);
        try{
            open.invoke(null,(Object)null);
            check(CallLens.cameraType(null,rear)==CameraType.THIRD_PERSON_FRONT,
                "owner extraction thread sees selfie-only camera option");
            var other=new java.util.concurrent.atomic.AtomicReference<CameraType>();
            Thread thread=Thread.ofPlatform().start(()->other.set(CallLens.cameraType(null,rear)));
            thread.join(1000);
            check(!thread.isAlive()&&other.get()==rear,"different thread cannot observe extraction override");
        }finally{close.invoke(null);}
        check(CallLens.cameraType(null,rear)==rear,"scope close restores ordinary getter");
        try{
            open.invoke(null,(Object)null);
            CallLens.clear();
            check(CallLens.cameraType(null,rear)==rear,"camera teardown clears any outstanding scope");
        }finally{close.invoke(null);}
    }
    private static void distanceAttempt(boolean known,float distance)throws Exception{
        // Fault-inject a temporary scope without a GPU. The real graphical fixture
        // exercises getMaxZoom and restoring the live camera on a nearby solid block.
        for(String name:new String[]{"front","distanceKnown","distanceSafe"}){
            var field=CallLens.class.getDeclaredField(name);field.setAccessible(true);
            field.setBoolean(null,!name.equals("distanceKnown"));
        }
        var open=CallLens.class.getDeclaredMethod("openScope",net.minecraft.client.Options.class);
        open.setAccessible(true);open.invoke(null,(Object)null);
        if(known)CallLens.observeDistance(distance,1);
    }
    private static void obstruction()throws Exception{
        check(CallLens.distanceClear(1.28f,1)&&CallLens.distanceClear(.72f,1)&&
                !CallLens.distanceClear(.71f,1)&&!CallLens.distanceClear(0,1),"bounded arm-length lens, not inside avatar");
        check(CallLens.distanceClear(2.56f,2)&&!CallLens.distanceClear(1,2)&&
                !CallLens.distanceClear(.2f,.25f)&&CallLens.distanceClear(.42f,.25f),"collision floor respects avatar scale");
        check(!CallLens.distanceClear(Float.NaN,1)&&!CallLens.distanceClear(1,Float.NaN)&&
                !CallLens.distanceClear(Float.POSITIVE_INFINITY,1)&&!CallLens.distanceClear(1,0),"unknown invalid collision result fails closed");
        Phone previous=PocketClient.phone;
        try(Phone p=new Phone(Files.createTempDirectory("pocket-obstructed-lens"),"Steve")){
            PocketClient.phone=p;p.home();p.open("Call");
            p.net.callId="blocked";p.net.active=p.net.video=true;p.syncCallCamera();
            p.callSelfie=true;p.net.camera(true);long first=p.net.captureSession();
            var session=CallLens.class.getDeclaredField("session");session.setAccessible(true);session.setLong(null,first);
            p.frame=solid(0x663311);p.net.frames.put(p.net.me,p.frame);
            distanceAttempt(true,.2f);
            check(CallLens.abortObstructed()&&p.net.camera&&p.callSelfie&&p.net.active&&p.net.callId.equals("blocked"),
                    "obstruction discards pass without stopping sharing or changing lens/call");
            long blocked=p.net.captureSession();
            check(blocked>first&&p.frame==null&&!p.net.frames.containsKey(p.net.me)&&CallLens.obstructed(p)&&
                    CallUI.cameraStatus(p,null).equals("Selfie blocked"),"obstruction retires pending/local frame and shows truthful status");
            check(CallLens.cameraType(null,CameraType.FIRST_PERSON)==CameraType.FIRST_PERSON&&!CallLens.borrowedFrame(),
                    "cancelled scope immediately restores ordinary camera option");
            distanceAttempt(false,0);check(CallLens.abortObstructed()&&p.net.captureSession()==blocked,
                    "repeated blocked attempts do not spam generation change");
            distanceAttempt(true,1.28f);check(!CallLens.abortObstructed()&&CallLens.obstructed(p),
                    "clear geometry resumes attempts but waits for first verified image");
            // If the user moves back into a wall before that new GPU frame arrives,
            // revoke this newer generation too, rather than showing stale recovery.
            distanceAttempt(true,.1f);check(CallLens.abortObstructed()&&p.net.captureSession()>blocked,
                    "new obstruction revokes pending recovery generation");
            p.stopCallGameCamera();check(!CallLens.obstructed(p)&&CallUI.cameraStatus(p,null).equals("Camera off"),
                    "Stop clears obstruction presentation without auto-enabling video");
        }finally{CallLens.clear();PocketClient.phone=previous;}
    }
    public static void main(String[] args)throws Exception{
        for(float base:new float[]{0,15,180,-480f,720f}){
            float left=SelfieGeometry.handYaw(base,SelfieGeometry.Hand.LEFT);
            float right=SelfieGeometry.handYaw(base,SelfieGeometry.Hand.RIGHT);
            check(left<base&&right>base&&base-left==right-base,
                    "camera offset is symmetric about the face");
            double offset=1.28*Math.sin(Math.toRadians(right-base));
            check(offset>.18&&offset<.27,"selfie camera is at a physical hand offset");
            check(SelfieGeometry.handYaw(base,SelfieGeometry.Hand.NONE)==base&&
                    SelfieGeometry.selfieHandYaw(null,base)==base,
                    "ordinary world and no-free-hand lens do not move");
        }
        var rig=new CameraRig();
        var front=CameraType.THIRD_PERSON_FRONT;
        var rear=CameraType.FIRST_PERSON;
        var previous=CameraType.THIRD_PERSON_BACK;
        check(!rig.ready(previous,front),"not ready before rig applied");
        check(rig.update(previous,front).type()==front&&rig.ready(front,front),"front rig arm-length perspective");
        check(rig.update(front,rear).type()==rear&&rig.ready(rear,rear),"flip rear first person");
        check(rig.update(rear,null).type()==previous,"stop restores previous F5 camera");
        rig.update(rear,front);
        var manual=rig.update(previous,front);
        check(manual.overridden()&&manual.type()==previous&&rig.update(previous,null).type()==previous,"manual F5 change respected");
        check(rig.update(front,rear).type()==rear&&rig.update(rear,null).type()==front,"rear while original was third-person front");
        cadence();sensorFit();extractionScope();obstruction();
        try(Phone p=new Phone(Files.createTempDirectory("pocket-facetime-camera"),"Steve")){
            p.selfie=false;
            p.home();p.open("Call");
            p.net.callId="call-one";p.net.active=true;p.net.video=true;
            p.net.participants.add(p.net.me);p.net.participants.add("Alex");p.peer="Alex";
            p.syncCallCamera();
            check(!p.callSelfie&&!p.net.camera&&!p.wantsCamera(),"New call starts with game view selected and no sharing");
            tap(p,247,461);
            check(p.callSelfie&&!p.selfie&&!p.net.camera&&CameraRig.desired(p)==null,"Flip before sharing changes only call lens");
            tap(p,247,461);tap(p,180,461);
            check(p.callGameVideo()&&p.wantsCamera()&&!p.captureFront()&&CameraRig.desired(p)==null,"Share game view without taking over F5");
            check(CallUI.local(p)==null&&CallUI.cameraStatus(p,null).equals("Starting camera"),
                "waiting for new capture is not a fake live preview");
            p.density(1);
            var own=solid(0x00ff00);var peerFrame=solid(0x0000ff);
            p.frame=own;p.net.frames.put("Alex",peerFrame);
            check(CallUI.local(p)==own&&CallUI.remote(p)==peerFrame&&
                CallUI.cameraStatus(p,own).equals("Game view"),"same current lens source, distinct peer");
            p.transition=p.wake=p.noticeStart=p.noteUntil=0;p.render();
            check(color(p.portrait,53,135,0x00ff00),
                "current local feed above the peer's face at the chosen left hand");
            p.lowering=true;p.render();
            check(color(p.portrait,53,95,0x00ff00)&&
                p.hits.stream().noneMatch(hit->hit.box().contains(53,95)),
                "lowered phone keeps live preview without a PiP tap target");
            p.lowering=false;p.frame=null;p.net.frames.clear();

            int[] play={0};p.minimizeCall=()->play[0]++;
            tap(p,43,53);
            check(play[0]==1&&p.callGameVideo()&&CallOverlay.available(p),"Play keeps sharing and leaves the call active");
            var incoming=Display.art("Frog Pond");
            p.net.frames.put(p.net.me,Display.art("Night Watch"));
            check(CallUI.remote(p)==null,"Never substitute local video for missing peer");
            p.net.frames.put("Alex",incoming);
            var box=new CallOverlay();
            int hits=p.hits.size();
            check(CallUI.remote(p)==incoming&&box.render(p,incoming,"K",true).getHeight()==448,"Live peer video in corner");
            check(box.render(p,null,"K",false).getHeight()==100&&p.hits.size()==hits,"Small call bar leaves phone input untouched");
            for(int width:new int[]{240,428,854,1920}){
                var left=CallOverlay.place(width,240,false,true);var right=CallOverlay.place(width,240,true,true);
                check(left.bx()<width*.32&&right.ax()>width*.68&&left.cy()<120,"HUD stays clear of central crosshair");
                check(right.ay()>=38&&right.cy()<=196,"Right call HUD reserves the ordinary toast and lower vital HUD bands");
                var tucked=CallOverlay.place(width,240,true,false);
                var banner=CallOverlay.place(width,240,false,false,true);
                check(Math.abs(tucked.x(.5f,.5f)-width/2f)<.01f&&tucked.cy()<60,
                        "tucked call has a top-center indicator");
                check(banner.ay()>=4+Math.min(width*.93f,240f*.38f)*70/360&&banner.cy()<106,
                        "active indicator clears notification banner and crosshair");
            }
            p.net.frames.clear();
            long stale=p.net.captureSession();
            p.frame=new BufferedImage(20,20,BufferedImage.TYPE_INT_RGB);
            tap(p,247,461);
            check(p.callSelfie&&!p.selfie&&p.captureFront()&&CameraRig.desired(p)==null,"live call does not take ownership of F5");
            check(CallLens.requested(p)&&rig.update(previous,CameraRig.desired(p)).type()==previous,"live selfie preserves perspective");
            check(CallLens.valid(7,7,true,true)&&!CallLens.valid(7,8,true,true)&&!CallLens.valid(7,7,false,true)&&
                !CallLens.valid(7,7,true,false)&&!CallLens.valid(-1,-1,true,true),"only confirmed local selfie frames from this session");
            check(CallOverlay.handheld(p,false,true,true)&&!CallOverlay.handheld(p,true,true,true)&&
                !CallOverlay.handheld(p,false,false,true)&&!CallOverlay.handheld(p,false,true,false),"handheld requires a visible active call");
            p.net.video=false;
            check(CallOverlay.handheld(p,false,true,true)&&!CallOverlay.handheld(p,true,true,true),
                    "voice calls can be held or tucked like video calls");
            p.net.video=true;

            check(p.frame==null&&p.net.captureSession()!=stale,"flip invalidates old preview/queued network generation");
            tap(p,180,461);
            check(!p.video()&&!p.wantsCamera()&&CameraRig.desired(p)==null,"stop camera releases rig");
            p.frame=solid(0xff0000);
            check(CallUI.local(p)==null&&CallUI.cameraStatus(p,p.frame).equals("Camera off"),
                "stale image cannot appear after Stop");
            p.net.frames.put("Alex",solid(0x0000ff));p.net.active=false;
            check(CallUI.remote(p)==null,"ended call cannot surface a retained peer frame");
            p.net.active=true;p.net.frames.clear();p.frame=null;

            tap(p,180,461);check(p.callGameVideo(),"explicit restart");
            tap(p,314,461);
            check(p.page.equals("Thread")&&!p.net.camera&&!p.wantsCamera(),"leaving Call for Messages stops game sharing");
            p.back();check(p.page.equals("Call")&&p.callSelfie&&!p.net.camera,"return does not auto share");
            tap(p,180,461);p.open("Camera");
            check(!p.net.camera&&p.wantsCamera()&&!p.captureFront()&&CameraRig.desired(p)==null,"Camera app remains independent");
            p.selfie=true;
            check(p.captureFront()&&CameraRig.desired(p)==front,"photo selfie still uses front geometry");
            p.back();check(p.page.equals("Call")&&!p.net.camera,"return from camera requires deliberate share");
            if(Webcam.available()){
            tap(p,180,461);tap(p,307,50);
            check(p.page.equals("Webcam")&&p.webcamCall.isEmpty()&&!p.net.camera&&!p.wantsCamera(),"webcam entry stops game share; hardware preview not auto-enabled");
            tap(p,180,526);
            check(p.webcamCall.equals(p.net.callId)&&!p.net.camera,"preview requires explicit action; not transmitting");
            p.webcamPreview=new BufferedImage(20,20,BufferedImage.TYPE_INT_RGB);
            tap(p,180,526);
            check(p.page.equals("Call")&&p.video()&&!p.callGameVideo()&&!p.wantsCamera()&&CameraRig.desired(p)==null,"explicit physical webcam share is independent");
            tap(p,180,461);
            check(!p.video()&&p.webcamCall.isEmpty()&&!p.wantsCamera(),"stop webcam doesn't start game camera");
            }else{p.openCallWebcam();check(p.page.equals("Call")&&p.webcamCall.isEmpty(),"unsupported physical camera");}
            p.net.callId="call-two";p.callSelfie=true;p.syncCallCamera();
            check(!p.callSelfie&&!p.net.camera&&p.selfie,"new call resets lens only, still off");
            tap(p,180,461);p.away(0);
            check(!p.net.camera&&!p.wantsCamera(),"world-away stops transmission");
            p.net.active=false;p.net.callId="";p.syncCallCamera();
            check(!p.video()&&!p.callGameVideo(),"ended call no capture");
        }
        System.out.println("FaceTime camera: "+checks+" checks passed");
    }
}
