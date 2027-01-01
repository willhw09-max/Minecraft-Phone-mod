package dev.pocket;

import java.awt.image.BufferedImage;
import java.lang.reflect.Proxy;
import java.nio.file.Files;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import javax.sound.sampled.TargetDataLine;

/** In-memory call events and a simulated slow audio device. No socket or hardware access. */
public final class CallConsentTest {
    private static int checks;
    private static void check(boolean ok,String message){
        if(!ok)throw new AssertionError(message);
        checks++;
    }
    private static void incoming(Comms c,Wire.P packet)throws Exception{
        var method=Comms.class.getDeclaredMethod("receive",long.class,Wire.P.class);
        method.setAccessible(true);
        method.invoke(c,0L,packet);
    }
    private static void room(Comms c,String payload)throws Exception{
        incoming(c,new Wire.P("ROOM","",payload,"room"));
    }
    private static void established(Comms c){
        c.active=true;c.video=true;c.callId="room";c.caller="Brook";
        c.participants.addAll(List.of(c.me,"Brook"));
    }
    private static void slowDevice()throws Exception{
        var requested=new CountDownLatch(1);
        var release=new CountDownLatch(1);
        var closed=new CountDownLatch(1);
        var opened=new AtomicInteger();
        var fake=(TargetDataLine)Proxy.newProxyInstance(CallConsentTest.class.getClassLoader(),
                new Class<?>[]{TargetDataLine.class},(self,method,args)->{
                    if(method.getName().equals("open"))opened.incrementAndGet();
                    if(method.getName().equals("close"))closed.countDown();
                    return method.getReturnType()==int.class?0:null;
                });
        try(Comms c=new Comms("Alex",format->{
            requested.countDown();
            try{release.await(5,TimeUnit.SECONDS);}catch(InterruptedException ex){Thread.currentThread().interrupt();}
            return fake;
        },format->{throw new AssertionError("Unexpected playback");})){
            established(c);
            var scope=c.captureScope();
            c.camera(true);c.mic(true);
            check(requested.await(3,TimeUnit.SECONDS),"waiting on simulated microphone");
            long session=c.captureSession();
            room(c,"1|Brook,Alex|Chris");
            check(c.currentCapture(scope)&&c.mic&&c.camera,"a pending invite does not change the audience");
            room(c,"1|Alex,Brook,Chris|");
            check(c.active&&!c.camera&&!c.mic&&!c.currentCapture(scope),"joining stops sharing, keeps call");
            release.countDown();
            check(closed.await(3,TimeUnit.SECONDS)&&opened.get()==0,"revoked microphone does not open");
            c.camera(true);
            check(c.camera&&c.captureSession()!=session,"new camera consent gets a new session");
            room(c,"1|Alex,Brook|");
            check(!c.camera&&!c.currentCapture(scope),"restoring original audience cannot restore consent");
            c.camera(true);
            room(c,"0|Alex,Brook|");
            check(!c.camera&&c.active&&!c.video,"mode change stops sharing");
            incoming(c,new Wire.P("RING","Brook","1","room"));
            room(c,"1|Alex,Brook|");
            check(c.incoming&&!c.active&&!c.camera&&!c.mic,"an unanswered ring cannot switch into a call");
        }finally{release.countDown();}
    }
    private static void paint(Phone p){
        p.transition=p.wake=p.noticeStart=p.noteUntil=0;
        p.render();
    }
    private static void buttons()throws Exception{
        try(Phone p=new Phone(Files.createTempDirectory("call-consent-"),"Alex")){
            p.density(1);p.home();p.open("Call");
            var c=p.net;established(c);
            var voice=c.noteControl("Brook");
            check(c.currentNoteControl("Brook",voice),"current voice control");
            paint(p);p.stopSharedCapture();p.click(180,461,0);
            check(!c.camera,"a button painted before stop cannot restart sharing");
            check(!c.currentNoteControl("Brook",voice),"stop invalidates a previous voice control");
            paint(p);p.click(180,461,0);
            check(c.camera,"fresh camera control remains usable");
            p.stopSharedCapture();
            check(!c.camera&&c.active&&!p.callSelfie&&p.frame==null,"stop clears local capture and keeps call");
            if(Webcam.available()){
                p.openCallWebcam();paint(p);p.click(155,525,0);
                check(p.webcamValid()&&!c.camera,"private preview only");
                p.webcamFrame(new BufferedImage(48,32,BufferedImage.TYPE_INT_RGB));
                paint(p);
                c.hangup();established(c);
                p.click(155,525,0);
                check(!p.webcamValid()&&!c.camera,"room id reuse cannot share a previous preview");
                p.stopSharedCapture();
                check(p.webcamPreview==null&&p.webcamCall.isEmpty(),"stop clears preview");
            }
            var previous=c.captureScope();
            voice=c.noteControl("Brook");
            c.disconnect();established(c);
            check(!c.currentCapture(previous),"reconnect cannot reuse old consent");
            check(!c.currentNoteControl("Brook",voice),"reconnect invalidates a previous voice control");
            var beforeSwitch=c.captureScope();
            c.accountEpoch++;
            check(!c.currentCapture(beforeSwitch),"account change invalidates camera permission");
            c.camera(true);c.cloudMode=c.online=true;c.setCloudPaused(true);
            check(!c.online&&!c.cloudMode&&!c.active&&!c.camera,"pausing disconnects Cloud and stops capture");
        }
    }
    public static void main(String[] args)throws Exception{
        slowDevice();buttons();
        System.out.println("Call consent PASS "+checks+" checks");
    }
}
