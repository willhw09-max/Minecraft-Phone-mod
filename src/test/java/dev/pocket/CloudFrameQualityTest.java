package dev.pocket;

import dev.pocket.Wire.P;
import java.awt.*;
import java.awt.image.*;
import java.lang.reflect.Proxy;
import java.util.*;
import java.util.concurrent.atomic.AtomicInteger;
import javax.sound.sampled.SourceDataLine;

/** In-process, approved peers and procedural test cards. Never contacts a server or a device. */
public final class CloudFrameQualityTest {
    private static int checks;
    private static void check(boolean ok,String label){
        if(!ok)throw new AssertionError(label);
        checks++;
    }
    private static BufferedImage card(int w,int h){
        var b=new BufferedImage(w,h,BufferedImage.TYPE_INT_RGB);
        var g=b.createGraphics();
        g.setColor(new Color(0x83c1f6));g.fillRect(0,0,w,h);
        g.setColor(new Color(0x4ca13d));g.fillRect(0,h*3/5,w,h);
        g.setColor(new Color(0x984e22));g.fillRect(w/3,h/4,w/3,h/2);
        g.setColor(new Color(0xd8a076));g.fillRect(w/3+13,h/4+96,w/3-26,h/3);
        g.setColor(Color.BLACK);g.fillRect(w/3+52,h/3+76,45,31);
        g.setColor(Color.RED);g.fillRect(0,0,w/16,h/10);
        g.setColor(Color.BLUE);g.fillRect(w-w/16,0,w/16,h/10);
        g.dispose();
        return b;
    }
    private static void dimensions(BufferedImage b,int w,int h){
        check(b!=null&&b.getWidth()==w&&b.getHeight()==h,"native size "+w+"x"+h);
        check((b.getRGB(10,10)>>16&255)>200&&(b.getRGB(w-10,10)&255)>200,"unmirrored source");
    }
    private static void codec()throws Exception{
        for(int[] size:new int[][]{{1920,1080},{1080,1920},{960,540},{320,240},{1600,1600}}){
            var frame=CallVideo.encode(card(size[0],size[1]),0);
            check(frame.bytes().length<=40960,"Cloud wire budget");
            dimensions(Comms.decodeFrame(frame.bytes(),true),size[0]==1600?1080:size[0],size[1]==1600?1080:size[1]);
            if(size[0]>640)check(Comms.decodeFrame(frame.bytes(),false)==null,"legacy decoder bound");
        }
        for(int[] size:new int[][]{{1081,1081},{1921,320},{320,1921}}){
            var jpeg=Comms.jpeg(new BufferedImage(size[0],size[1],BufferedImage.TYPE_INT_RGB),2000,40960);
            check(Comms.decodeFrame(jpeg,true)==null,"dimension guard before allocation");
        }
        check(Comms.decodeFrame(new byte[40961],true)==null,"oversize frame");
        var noise=card(1920,1080);var pixels=((DataBufferInt)noise.getRaster().getDataBuffer()).getData();
        var random=new Random(4027);
        for(int i=0;i<pixels.length;i++)pixels[i]=random.nextInt();
        var reduced=CallVideo.encode(noise,0);
        var decoded=Comms.decodeFrame(reduced.bytes(),true);
        check(reduced.step()>0&&reduced.bytes().length<=40960&&decoded.getWidth()<1920,"dense frame adapts");
        check(CallVideo.encode(noise,CallVideo.LAST).bytes().length<=16384,"congested budget");
        check(CallVideo.edge(0)==1920&&CallVideo.edge(1)==1280&&CallVideo.fps(0)==24&&CallVideo.fps(5)==12,"quality tiers");
    }
    private static void eligibility(){
        var c=new PrivateConversation("Me",p->{},(name,p)->true);
        String peer="P1234567";
        for(P p:new P[]{new P("APPS","","media1"),new P("APPS","","unknown"),
                new P("APPS","spoof",CallVideo.CAPABILITY),
                new P("APPS","",CallVideo.CAPABILITY,"",1,Wire.NONE),
                new P("APPS","",CallVideo.CAPABILITY,"",0,new byte[]{1})})c.receive(peer,p);
        check(!c.hdVideo(peer),"unsupported or invalid capability");
        c.receive(peer,new P("APPS","",CallVideo.CAPABILITY));
        check(c.hdVideo(peer)&&!c.hdVideo("P2222222"),"scope to verified sender");
        c.away(peer);
        check(!c.hdVideo(peer),"clear on departure");
    }
    private static final AtomicInteger heard=new AtomicInteger();
    private static SourceDataLine silentOutput(){
        return (SourceDataLine)Proxy.newProxyInstance(CloudFrameQualityTest.class.getClassLoader(),
                new Class<?>[]{SourceDataLine.class},(device,method,args)->{
                    if(!method.getName().equals("write"))return null;
                    if((int)args[2]==640)heard.incrementAndGet();
                    return args[2];
                });
    }
    private static void congestion(Comms a,Comms b,CloudMediaTest.Pair link)throws Exception{
        var old=b.frames.get(link.left.number);
        // A slow writer is a deterministic substitute for network backpressure.
        CloudMediaTest.field(link.left.cloud,"slowUntil",System.nanoTime()+30_000_000_000L);
        for(int i=0;i<=CallVideo.LAST;i++){
            var preview=card(288,162);
            a.frame(preview);
            link.await(()->a.frames.get(a.me)==preview);
            check(b.frames.get(link.left.number)==old,"congested frames dropped before sealing");
        }
        check(a.wideVideo()&&a.cameraMaxEdge()==288&&a.cameraRate()==12,"back off without reframing");
        check(link.left.cloud.send(new P("AUDIO","","",a.callId,0,new byte[640])),"voice accepted under pressure");
        link.await(()->heard.get()>0);
        check(a.active&&b.active&&a.camera&&!a.mic,"voice delivered without activating a device");
        CloudMediaTest.field(link.left.cloud,"slowUntil",0L);
        a.frame(card(1280,720));
        link.await(()->b.frames.get(link.left.number)!=old);
        dimensions(b.frames.get(link.left.number),288,162);
        // Reach the last frame of the healthy window without a four-second wall-clock wait.
        CloudMediaTest.field(a,"videoRecovery",44);
        a.frame(card(288,162));
        link.await(()->a.cameraMaxEdge()==384);
        check(a.wideVideo()&&a.cameraMaxEdge()==384,"one step of recovery");
    }
    public static void main(String[] args)throws Exception{
        eligibility();codec();
        try(var a=new Comms("Alex");
            var b=new Comms("Steve",format->{throw new AssertionError("Unexpected mic");},format->silentOutput());
            var link=new CloudMediaTest.Pair(a,b)){
            String left=link.left.number,right=link.right.number;
            check(link.left.cloud.hdVideo(right)&&link.right.cloud.hdVideo(left),"both sides advertise");
            check(a.cameraMaxEdge()==480,"no active video session");
            a.call(right,true);link.pump();b.answer(true);link.pump();
            check(a.cameraMaxEdge()==1920&&b.cameraMaxEdge()==1920,"negotiate bidirectionally");
            check(!a.camera&&!b.camera,"negotiation grants no camera access");
            a.camera(true);b.camera(true);
            a.frame(card(1920,1080));b.frame(card(1080,1920));
            link.await(()->a.frames.containsKey(right)&&b.frames.containsKey(left));
            dimensions(b.frames.get(left),1920,1080);dimensions(a.frames.get(right),1080,1920);
            var landscape=b.frames.get(left);
            a.frame(card(540,720));
            link.await(()->b.frames.get(left)!=landscape);
            dimensions(b.frames.get(left),540,720);
            congestion(a,b,link);
            long old=a.captureSession();
            a.camera(false);link.pump();
            a.frame(card(320,240),old);link.pump();
            check(a.active&&b.active&&!b.frames.containsKey(left),"stop keeps voice and clears old frame");
            a.hangup();link.pump();
            check(a.cameraMaxEdge()==480&&b.cameraMaxEdge()==480&&!a.active&&!b.active,"reset on hangup");
            a.call(right,false);link.pump();b.answer(true);link.pump();
            check(a.active&&!a.video&&a.cameraMaxEdge()==480,"voice does not enable video");
            a.hangup();link.pump();
            link.left.directory("AWAY",right,"");link.right.directory("AWAY",left,"");link.pump();
            check(!link.left.cloud.hdVideo(right)&&!link.right.cloud.hdVideo(left),"capabilities retired");
            link.left.meet(link.right);link.right.meet(link.left);link.pump();
            check(link.left.cloud.hdVideo(right)&&link.right.cloud.hdVideo(left),"fresh capabilities");
            b.call(left,true);link.pump();a.answer(true);link.pump();
            check(a.cameraMaxEdge()==1920&&b.cameraMaxEdge()==1920&&!a.camera&&!b.camera,"new call resets quality and consent");
            b.hangup();link.pump();
        }
        System.out.println("Cloud video quality PASS "+checks+" checks, 1920x1080 and 1080x1920 received");
    }
}
