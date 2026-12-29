package dev.pocket;

import java.awt.image.BufferedImage;
import java.io.DataInputStream;
import java.net.*;
import java.nio.file.*;
import java.util.function.BooleanSupplier;
import java.util.concurrent.locks.LockSupport;
import dev.pocket.Wire.P;

/** Runs only on loopback with synthetic images and audio packets. */
public final class StreamTest {
    private static final InetAddress LOCAL=InetAddress.getLoopbackAddress();
    private static void require(boolean ok,String what){
        if(!ok)throw new AssertionError(what);
    }
    private static void await(String label,BooleanSupplier done)throws Exception{
        long until=System.nanoTime()+5_000_000_000L;
        while(!done.getAsBoolean()&&System.nanoTime()<until)Thread.sleep(5);
        require(done.getAsBoolean(),label);
    }
    private static void congested()throws Exception{
        try(ServerSocket listener=new ServerSocket(0,1,LOCAL);
            Socket sender=new Socket(LOCAL,listener.getLocalPort());
            Socket reader=listener.accept();Wire.Link link=new Wire.Link(sender,true)){
            reader.setSoTimeout(4500);
            var in=new DataInputStream(reader.getInputStream());
            synchronized(link){
                for(int i=0;i<100;i++)link.send(new P("FRAME","Alice","","id",i,new byte[32]));
                link.send(new P("FRAME","Bob","","id",0,new byte[32]));
                link.send(new P("CAM","Bob","","id"));
                link.send(new P("AUDIO","Alice","","id",0,new byte[640]));
            }
            require(P.read(in).op().equals("CAM"),"camera control precedes video");
            require(P.read(in).op().equals("AUDIO"),"audio precedes video");
            require(P.read(in).time()==99,"latest pending frame");
            long started=System.nanoTime();
            for(int i=0;i<5;i++)link.send(new P("PHOTO","Bob","","",0,new byte[640000]));
            for(int i=0;i<4;i++)require(P.read(in).op().equals("PHOTO"),"camera off drops Bob's queued frame");
            link.send(new P("AUDIO","Alice","","id",0,new byte[640]));
            require(P.read(in).op().equals("AUDIO"),"audio passes budgeted bulk traffic");
            require(P.read(in).op().equals("PHOTO")&&System.nanoTime()-started>=960_000_000L,"rolling payload budget");
        }
    }
    public static void main(String[] args)throws Exception{
        congested();
        Files.createDirectories(Path.of("build"));
        Path dir=Files.createTempDirectory(Path.of("build"),"stream-test-");
        String x=Relay.provision(dir,"Alice"),y=Relay.provision(dir,"Bob");
        try(Relay relay=new Relay(dir,LOCAL,0,null);Comms a=new Comms("Alice");Comms b=new Comms("Bob")){
            Thread.startVirtualThread(relay::run);
            a.connect(LOCAL.getHostAddress(),relay.port(),x);
            b.connect(LOCAL.getHostAddress(),relay.port(),y);
            await("connected",()->a.online&&b.online);
            a.request("Bob");await("request",()->b.requests.contains("Alice"));
            b.accept("Alice");await("contact",()->a.contacts.contains("Bob"));
            a.call("Bob",true);await("ring",()->b.incoming);b.answer(true);
            await("join",()->a.active&&b.active);
            a.camera(true);
            long session=a.captureSession();
            BufferedImage src=new BufferedImage(432,324,BufferedImage.TYPE_INT_RGB);
            var rng=new java.util.Random(73);
            for(int iy=0;iy<src.getHeight();iy++)for(int ix=0;ix<src.getWidth();ix++)src.setRGB(ix,iy,rng.nextInt());
            a.frame(src,session);await("warmup",()->b.frames.get("Alice")!=null);
            var last=b.frames.get("Alice");
            int count=0;
            long start=System.nanoTime(),next=start;
            while(System.nanoTime()-start<2_000_000_000L){
                if(System.nanoTime()>=next){a.frame(src,session);next+=16_666_667;}
                var current=b.frames.get("Alice");
                if(current!=last&&current!=null){count++;last=current;}
                LockSupport.parkNanos(2_000_000);
            }
            require(a.online&&b.online&&count>=30,"stream sustained "+count+" frames / 2 s");
            a.camera(false);a.camera(true);a.frame(src,session);
            await("clear",()->b.frames.isEmpty());
            Thread.sleep(150);
            require(b.frames.isEmpty(),"old capture generation stayed off");
            a.frame(src,a.captureSession());await("restart",()->b.frames.containsKey("Alice"));
            a.hangup();await("end",()->!b.active&&b.frames.isEmpty());
            System.out.println("Stream PASS  "+count+" received frames in 2 s; queue, priority, bandwidth and off/on checks passed");
        }
    }
}

