package dev.pocket;

import java.awt.image.BufferedImage;
import java.nio.file.Files;
import net.minecraft.client.CameraType;

public final class FaceTimeCameraTest {
    static int checks;
    static void check(boolean ok,String text){if(!ok)throw new AssertionError(text);checks++;}
    static void tap(Phone p,int x,int y){p.transition=p.wake=p.noticeStart=p.noteUntil=0;p.render();p.click(x,y,0);}
    public static void main(String[] args)throws Exception{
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
        try(Phone p=new Phone(Files.createTempDirectory("pocket-facetime-camera"),"Steve")){
            p.selfie=false;
            p.home();p.open("Call");
            p.net.callId="call-one";p.net.active=true;p.net.video=true;
            p.net.participants.add(p.net.me);p.net.participants.add("Alex");p.peer="Alex";
            p.syncCallCamera();
            check(p.callSelfie&&!p.net.camera&&!p.wantsCamera(),"new call defaults front choice without sharing");
            tap(p,247,461);
            check(!p.callSelfie&&!p.selfie&&!p.net.camera,"flip before sharing changes only call lens");
            tap(p,180,461);
            check(p.callGameVideo()&&p.wantsCamera()&&!p.captureFront()&&CameraRig.desired(p)==rear,"explicit rear camera sharing");
            long stale=p.net.captureSession();
            p.frame=new BufferedImage(20,20,BufferedImage.TYPE_INT_RGB);
            tap(p,247,461);
            check(p.callSelfie&&!p.selfie&&p.captureFront()&&CameraRig.desired(p)==front,"in-call front flip does not alter photo selfie");
            check(p.frame==null&&p.net.captureSession()!=stale,"flip invalidates old preview/queued network generation");
            tap(p,180,461);
            check(!p.video()&&!p.wantsCamera()&&CameraRig.desired(p)==null,"stop camera releases rig");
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
            p.net.callId="call-two";p.callSelfie=false;p.syncCallCamera();
            check(p.callSelfie&&!p.net.camera&&p.selfie,"new call resets lens only, still off");
            tap(p,180,461);p.away(0);
            check(!p.net.camera&&!p.wantsCamera(),"world-away stops transmission");
            p.net.active=false;p.net.callId="";p.syncCallCamera();
            check(!p.video()&&!p.callGameVideo(),"ended call no capture");
        }
        System.out.println("FaceTime camera: "+checks+" checks passed");
    }
}
