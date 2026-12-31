package dev.pocket;

import java.awt.image.BufferedImage;
import java.nio.file.Files;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

/**
 * Exercise real camera generation and encoder cancellation with disposable phones
 * and the in-memory Cloud relay. No microphone, graphics context or real account.
 */
public final class CallSessionFrameTest {
    static int checks;
    static void check(boolean ok,String label){
        if(!ok)throw new AssertionError(label);
        checks++;
    }

    /** Pause the actual JPEG worker *after* it has copied the old call/lens generation. */
    private static final class GateImage extends BufferedImage {
        final CountDownLatch entered=new CountDownLatch(1),release=new CountDownLatch(1);
        private volatile boolean armed;
        GateImage(int rgb){
            super(48,64,BufferedImage.TYPE_INT_RGB);
            for(int y=0;y<64;y++)for(int x=0;x<48;x++)setRGB(x,y,rgb);
            armed=true;
        }
        @Override public int getWidth(){
            if(armed){
                armed=false;
                entered.countDown();
                try{
                    if(!release.await(5,TimeUnit.SECONDS))
                        throw new IllegalStateException("test never released delayed encoder");
                }catch(InterruptedException ex){
                    Thread.currentThread().interrupt();
                    throw new IllegalStateException("test encoder interrupted",ex);
                }
            }
            return super.getWidth();
        }
    }

    private static BufferedImage frame(int rgb){
        var image=new BufferedImage(48,64,BufferedImage.TYPE_INT_RGB);
        for(int y=0;y<64;y++)for(int x=0;x<48;x++)image.setRGB(x,y,rgb);
        return image;
    }
    private static boolean mainly(BufferedImage image,int channel){
        if(image==null)return false;
        return mainlyAt(image,image.getWidth()/2,image.getHeight()/2,channel);
    }
    private static boolean mainlyAt(BufferedImage image,int x,int y,int channel){
        if(image==null)return false;
        int pixel=image.getRGB(x,y);
        int chosen=(pixel>>channel)&255;
        return chosen>180&&((pixel>>((channel+8)%24))&255)<80&&
                ((pixel>>((channel+16)%24))&255)<80;
    }
    private static boolean idle(Comms c)throws Exception{
        synchronized(c){
            return !(boolean)CloudMediaTest.field(c,"encoding")&&
                    CloudMediaTest.field(c,"pendingImage")==null;
        }
    }
    private static void drain(CloudMediaTest.Pair pair,Comms c)throws Exception{
        // Worker sets encoding=false only after the queue is empty; pump all
        // flights after it is idle. A finite deadline avoids hanging the suite.
        for(int n=0;n<300;n++){
            pair.pump();
            if(idle(c)){pair.pump();return;}
            Thread.sleep(10);
        }
        throw new AssertionError("encoder did not drain within 3 seconds");
    }
    private static void connect(Phone a,Phone b,CloudMediaTest.Pair link)throws Exception{
        a.net.call(link.right.number,true);link.pump();
        check(b.net.incoming,"recipient rings");
        b.net.answer(true);link.pump();
        check(a.net.active&&b.net.active,"both clients accepted call");
        a.home();a.open("Call");a.syncCallCamera();
        check(!a.callSelfie&&!a.net.camera&&a.net.captureSession()<0,
            "new call starts with rear lens and no camera permission");
    }
    private static GateImage hold(Comms net,long generation)throws Exception{
        GateImage gate=new GateImage(0xff0000);
        try{
            net.frame(gate,generation);
            check(gate.entered.await(3,TimeUnit.SECONDS),"JPEG worker started old frame");
            return gate;
        }catch(Exception|AssertionError ex){
            gate.release.countDown();throw ex;
        }
    }
    public static void main(String[] args)throws Exception{
        var dir=Files.createTempDirectory("pocket-call-session-");
        try(Phone a=new Phone(dir.resolve("a"),"Steve");
            Phone b=new Phone(dir.resolve("b"),"Alex");
            var link=new CloudMediaTest.Pair(a.net,b.net)){
            String sender=link.left.number;
            var n=a.net;
            connect(a,b,link);
            n.frame(frame(0xff0000),-1);drain(link,n);
            check(!b.net.frames.containsKey(sender),"camera off never sends a frame");

            a.toggleCallCamera();
            long rear=n.captureSession();
            var blue=frame(0x0000ff);
            a.frame=blue;n.frame(blue,rear);
            link.await(()->mainly(b.net.frames.get(sender),0));
            check(n.frames.get(n.me)==blue,"current frame delivered and sender caches same source");

            // Force the worst race: the old JPEG is already in compression
            // while the user flips. A delayed completion must not republish it.
            var gate=hold(n,rear);
            long front;
            try{
                a.flipCallCamera();front=n.captureSession();
                check(front>=0&&front!=rear&&a.callSelfie&&a.frame==null,
                    "flip stays active but revokes the previous lens and preview");
                link.pump();
                check(!b.net.frames.containsKey(sender),"flip cleared peer's previous frame");
                n.frame(frame(0xff0000),rear);
            }finally{gate.release.countDown();}
            drain(link,n);
            check(!n.frames.containsKey(n.me)&&!b.net.frames.containsKey(sender),
                "stale rear encoder and readback cannot republish after flip");
            var green=frame(0x00ff00);
            a.frame=green;n.frame(green,front);
            link.await(()->mainly(b.net.frames.get(sender),8));
            check(n.frames.get(n.me)==green,"current front session can send");

            // Equipping a real item can switch the available physical hand while
            // the selfie stays on. Revoke old readbacks/JPEGs even on LEFT ->
            // RIGHT -> LEFT before the first in-flight encoder returns.
            drain(link,n);
            gate=hold(n,front);
            String room=n.callId;
            try{
                n.resetCameraFrames();long alternate=n.captureSession();
                check(alternate>front&&n.active&&n.camera&&n.callId.equals(room)&&a.callSelfie,
                    "alternate hand renews only the image generation, preserving camera and call");
                link.pump();
                check(!n.frames.containsKey(n.me)&&!b.net.frames.containsKey(sender),
                    "switch clears sender image and old remote view");
                n.frame(frame(0xff0000),front);
                n.resetCameraFrames();long again=n.captureSession();
                check(again>alternate&&n.camera&&n.callId.equals(room),
                    "returning to original hand gets a fresh monotonic generation");
                n.frame(frame(0xff0000),alternate);n.frame(frame(0xff0000),front);
                front=again;
            }finally{gate.release.countDown();}
            drain(link,n);
            check(!n.frames.containsKey(n.me)&&!b.net.frames.containsKey(sender),
                "obsolete readbacks and already-running encoder cannot resurrect either old hand");
            // An actual receiver-decoded JPEG must preserve optical orientation.
            // Local selfie mirroring is a UI presentation only.
            var optical=new BufferedImage(96,64,BufferedImage.TYPE_INT_RGB);
            for(int y=0;y<64;y++)for(int x=0;x<96;x++)
                optical.setRGB(x,y,x<48?0xef150b:0x1026e9);
            a.frame=optical;n.frame(optical,front);
            link.await(()->{
                BufferedImage delivered=b.net.frames.get(sender);
                return delivered!=null&&mainlyAt(delivered,delivered.getWidth()/4,delivered.getHeight()/2,16)&&
                    mainlyAt(delivered,delivered.getWidth()*3/4,delivered.getHeight()/2,0);
            });
            check(n.frames.get(n.me)==optical,"local encoder caches unchanged optical source");
            BufferedImage decoded=b.net.frames.get(sender);
            check(decoded!=optical&&mainlyAt(decoded,decoded.getWidth()/4,decoded.getHeight()/2,16)&&
                    mainlyAt(decoded,decoded.getWidth()*3/4,decoded.getHeight()/2,0),
                "actual receiver JPEG preserves left/right source orientation, not local mirror");
            drain(link,n);
            // Repeat permission revocation against an already-running encoder.
            gate=hold(n,front);
            try{
                a.stopCallGameCamera();link.pump();
                check(!a.video()&&a.frame==null&&n.captureSession()<0&&n.active,
                    "stop clears local preview, preserves connected audio");
                check(!b.net.frames.containsKey(sender),"stop clears peer picture");
                a.toggleCallCamera();
                check(n.captureSession()>=0&&n.captureSession()!=front,
                    "explicit restart gets a fresh capture generation");
                n.frame(frame(0xff0000),front);
            }finally{gate.release.countDown();}
            drain(link,n);
            check(!n.frames.containsKey(n.me)&&!b.net.frames.containsKey(sender),
                "stale image from stopped camera cannot leak into restarted camera");

            long second=n.captureSession();
            gate=hold(n,second);
            try{
                n.hangup();link.pump();a.syncCallCamera();
                check(!a.video()&&!b.net.active&&a.frame==null&&n.captureSession()<0,
                    "end revokes capture and local preview");
                connect(a,b,link);
                a.toggleCallCamera();
                check(n.captureSession()>=0&&n.captureSession()!=second,
                    "next call cannot reuse an older generation");
                n.frame(frame(0xff0000),second);
            }finally{gate.release.countDown();}
            drain(link,n);
            check(!n.frames.containsKey(n.me)&&!b.net.frames.containsKey(sender),
                "in-flight previous call frame rejected after new call starts");

            var next=frame(0x0000ff);
            n.frame(next,n.captureSession());
            link.await(()->mainly(b.net.frames.get(sender),0));
            check(n.frames.get(n.me)==next,"new call receives current frame");
            a.away(0);link.pump();
            check(!n.camera&&!b.net.frames.containsKey(sender),
                "leaving the world stops video without retaining old peer pixels");
            n.hangup();link.pump();
        }
        System.out.println("CallSessionFrameTest PASS "+checks+" checks");
    }
}
