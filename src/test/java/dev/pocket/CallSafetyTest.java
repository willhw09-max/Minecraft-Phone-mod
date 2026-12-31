package dev.pocket;

import dev.pocket.Wire.P;
import java.awt.image.BufferedImage;
import java.lang.reflect.Proxy;
import java.io.*;
import java.net.Socket;
import java.util.ArrayList;
import java.nio.file.Files;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.BooleanSupplier;
import javax.sound.sampled.*;

/** No device, socket, game window or shared profile. Exercise real peer delivery in memory. */
public final class CallSafetyTest {
    private static int checks;
    private static void check(boolean condition,String name){
        if(!condition)throw new AssertionError(name);
        checks++;
    }
    private static void await(BooleanSupplier ready,String name)throws Exception{
        for(int i=0;i<300&&!ready.getAsBoolean();i++)Thread.sleep(10);
        check(ready.getAsBoolean(),name);
    }
    private static final class Devices {
        final AtomicInteger opens=new AtomicInteger(),played=new AtomicInteger();
        volatile boolean failInput;
        TargetDataLine input(AudioFormat format){
            int[] reads={0};
            return (TargetDataLine)Proxy.newProxyInstance(getClass().getClassLoader(),new Class<?>[]{TargetDataLine.class},
                (o,m,a)->{
                    if(!m.getName().equals("read"))return null;
                    if(failInput&&reads[0]++==2)throw new IllegalStateException("synthetic device loss");
                    return a[2];
                });
        }
        SourceDataLine output(AudioFormat format)throws LineUnavailableException{
            if(opens.incrementAndGet()==1)throw new LineUnavailableException("synthetic device loss");
            return (SourceDataLine)Proxy.newProxyInstance(getClass().getClassLoader(),new Class<?>[]{SourceDataLine.class},
                (o,m,a)->{
                    if(!m.getName().equals("write"))return null;
                    played.incrementAndGet();return a[2];
                });
        }
    }
    private static void audio()throws Exception{
        var dev=new Devices();
        try(var a=new Comms("Alex",dev::input,dev::output);var b=new Comms("Steve");
            var link=new CloudMediaTest.Pair(a,b)){
            String me=link.left.number,to=link.right.number;
            dev.failInput=true;
            a.record(true,to);await(()->!a.recording,"input failure finished");link.pump();
            check(!a.notePending()&&b.messages(me).isEmpty(),"failed recordings discarded");
            dev.failInput=false;
            a.record(true,to);await(()->!a.recording,"full recording finished");link.pump();
            check(a.notePending()&&b.messages(me).isEmpty(),"a full note requires Send");
            a.record(false,"P7654321");link.pump();
            check(a.notePending()&&b.messages(me).isEmpty(),"wrong recipient cannot commit");
            a.cancelNote();a.record(false,to);link.pump();
            check(!a.notePending()&&b.messages(me).isEmpty(),"cancel revokes the note");
            a.record(true,to);await(()->!a.recording,"second note finished");
            a.record(false,to);a.record(false,to);link.pump();
            check(b.messages(me).size()==1&&b.messages(me).get(0).voice().length==Wire.MAX,"explicit send exactly once");
            a.call(to,true);a.call(to,true);link.pump();
            check(a.outgoing&&b.incoming,"duplicate dial keeps the original room");
            b.answer(true);link.pump();
            check(a.active&&b.active,"original room connected");
            P audio=new P("AUDIO",to,"",a.callId,0,new byte[640]);
            link.left.receive.invoke(a,link.left.generation,audio);
            await(()->a.events.stream().anyMatch(e->e.text().contains("Speaker")),"audio error reported");
            for(int i=0;i<30;i++)link.left.receive.invoke(a,link.left.generation,audio);
            check(dev.opens.get()==1,"no retry loop during failure");
            a.speaker(true);link.left.receive.invoke(a,link.left.generation,audio);
            await(()->dev.played.get()==1,"retry plays audio");
            check(a.active&&!a.mic&&dev.opens.get()==2,"speaker retry leaves call and mic state intact");
        }
    }
    /** Queue operations execute while holding the same monitor the legacy writer uses. */
    private static void legacyMute()throws Exception{
        var output=new ByteArrayOutputStream();
        Socket simulated=new Socket(){
            @Override public void setTcpNoDelay(boolean value){}
            @Override public InputStream getInputStream(){return new ByteArrayInputStream(new byte[0]);}
            @Override public OutputStream getOutputStream(){return output;}
        };
        try(var a=new Comms("Alex");var link=new Wire.Link(simulated)){
            var field=Comms.class.getDeclaredField("link");field.setAccessible(true);field.set(a,link);
            a.callId="mute-room";a.active=a.online=a.mic=true;
            P old=new P("AUDIO","","",a.callId,0,new byte[640]);
            P different=new P("AUDIO","","","other-room",0,new byte[640]);
            P sentinel=new P("PING","","");
            synchronized(link){
                for(int i=0;i<3;i++)link.send(old);
                link.send(different);
                a.mic(false);
                check(!a.mic,"legacy mute stops local microphone");
                link.send(sentinel);
            }
            var expected=new ByteArrayOutputStream();
            try(var encoded=new DataOutputStream(expected)){different.write(encoded);sentinel.write(encoded);}
            await(()->output.size()>=expected.size(),"legacy writer drains unrelated audio and control");
            check(java.util.Arrays.equals(output.toByteArray(),expected.toByteArray()),
                "mute purges only unsent audio for the current room");
            field.set(a,null);
        }
    }
    private static void paint(Phone p){p.transition=p.wake=p.noticeStart=p.noteUntil=0;p.render();}
    private static void controls()throws Exception{
        try(Phone p=new Phone(Files.createTempDirectory("call-controls-"),"Steve")){
            p.density(1);p.home();p.open("Call");
            var c=p.net;
            c.callId="room";c.incoming=true;c.video=true;
            c.participants.add(c.me);c.participants.add("Alex");
            var overlay=new CallOverlay();
            overlay.answering(c.callId);
            check(!overlay.readyAfterAnswer(p),"await room before minimizing");
            c.incoming=false;c.active=true;
            check(overlay.readyAfterAnswer(p)&&!overlay.readyAfterAnswer(p),"minimize exactly once");
            overlay.answering("prior");
            check(!overlay.readyAfterAnswer(p),"old acceptance ignored");
            c.camera(true);paint(p);
            p.stopCallGameCamera();p.info("Video unavailable. Try Camera again.");
            p.click(180,461,0);
            check(!c.camera,"stale Stop cannot restart transmission");
            paint(p);p.click(180,461,0);check(c.camera,"fresh Camera still works");
            paint(p);p.click(180,461,0);check(!c.camera,"fresh Stop still works");
            var image=new BufferedImage(360,480,BufferedImage.TYPE_INT_RGB);
            p.album.set("call.pip",true);
            int before=Refresh.callFrames(p,1);
            c.frames.put(c.me,image);
            check(before==Refresh.callFrames(p,1)&&!p.shell.animating(p),"no duplicate repaint for encoded self frame");
            c.frames.put("Alex",image);
            check(before!=Refresh.callFrames(p,1)&&!p.shell.animating(p),"remote frame visible without double animation");
            p.home();p.open("Clock");paint(p);
            check(p.shell.paintedVideo,"remote video in Clock");
            c.frames.clear();p.home();
            check(!p.recent.containsKey("Clock"),"no private video retained in recent apps");
            p.open("Clock");paint(p);p.home();
            check(p.recent.containsKey("Clock"),"ordinary Clock thumbnail retained");
            var rate=new Refresh();
            int paints=0;long last=0;
            for(int i=0;i<120;i++){
                long stamp=1_000_000_000L+i*1_000_000_000L/120;
                if(rate.callDue(stamp,30,false,true,last)){paints++;last=stamp;}
            }
            check(paints==30&&rate.callDue(last+1,30,true,false,last),"video capped, input immediate");
            // Switching a fast input/animation paint from 60Hz to ordinary video must
            // not accidentally schedule a second 30Hz paint one millisecond later.
            var fastInput=new Refresh();long t0=1_000_000_000L;
            check(fastInput.callDue(t0,60,true,true,t0),"fast input still responds immediately");
            check(!fastInput.callDue(t0+1_000_000,60,false,true,t0),
                "ordinary media skips redundant paint after fast input");
            check(fastInput.callDue(t0+33_333_334,60,false,true,t0),"normal media resumes at capped period");
            check(fastInput.callDue(t0+33_333_335,60,true,false,t0+33_333_334),
                "deliberate user input can still bypass the media cap");
        }
    }
    public static void main(String[] args)throws Exception{
        audio();legacyMute();controls();
        System.out.println("Call safety PASS "+checks+" checks");
    }
}
