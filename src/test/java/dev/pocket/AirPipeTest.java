package dev.pocket;

import java.io.ByteArrayOutputStream;
import java.net.InetAddress;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Random;
import javax.imageio.ImageIO;
import static dev.pocket.GameRelayTest.*;

/** Synthetic clip and two phones on a disposable local relay. No camera, mic or game. */
public final class AirPipeTest {
    static Path clip(Phone a)throws Exception{
        var image=VideoRecorderTest.frame(1,320,180);
        var random=new Random(612);
        for(int y=0;y<180;y++)for(int x=0;x<320;x++)image.setRGB(x,y,random.nextInt());
        var buf=new ByteArrayOutputStream();ImageIO.write(image,"jpg",buf);
        Path file=Files.createDirectories(a.album.dir.resolve("videos")).resolve("transfer.avi");
        byte[] jpeg=buf.toByteArray();
        try(var out=new MjpegAvi(file,320,180,30)){
            for(int i=0;i<60;i++)out.frame(jpeg);
        }
        a.recorder.refresh();return file;
    }
    static String offer(Phone a,Phone b,Path file)throws Exception{
        a.circle.offer(a,"Taylor","VIDEO",null,file);
        waitFor("invitation",()->b.circle.incoming!=null,a,b);
        String id=b.circle.incoming.id();
        b.circle.accept(b,b.circle.incoming);
        return id;
    }
    public static void main(String[] args)throws Exception{
        Path dir=Files.createTempDirectory(Path.of("build"),"airpipe-");
        String alice=Relay.provision(dir,"Alex"),bob=Relay.provision(dir,"Taylor");
        try(Relay r=new Relay(dir,InetAddress.getByName("127.0.0.1"),0,null);
            Phone a=new Phone(dir.resolve("a"),"Alex");Phone b=new Phone(dir.resolve("b"),"Taylor")){
            Thread.startVirtualThread(r::run);
            a.net.connect("127.0.0.1",r.port(),alice);b.net.connect("127.0.0.1",r.port(),bob);
            waitFor("connect",()->a.net.online&&b.net.online,a,b);
            check(a.net.dropSupported&&b.net.dropSupported,"relay feature negotiated");
            a.net.request("Taylor");waitFor("request",()->b.net.requests.contains("Alex"),a,b);
            b.net.accept("Alex");waitFor("contacts",()->a.net.contacts.contains("Taylor")&&b.net.contacts.contains("Alex")
                &&a.net.present.contains("Taylor")&&b.net.present.contains("Alex"),a,b);
            // Network readiness can change between two polls. Sync both UI sessions before simulating a tap.
            a.tick(0,true);b.tick(0,true);
            check(a.circle.current(a)&&b.circle.current(b),"AirDrop opened on the current connection");
            a.photoShare.nearby=()->List.of("Taylor");b.photoShare.nearby=()->List.of("Alex");
            a.open("AirDrop");b.open("AirDrop");Path file=clip(a);
            a.net.dropSupported=false;
            a.circle.offer(a,"Taylor","VIDEO",null,file);
            check(a.circle.outgoing==null&&a.note.contains("relay"),"legacy relay hint");
            a.net.dropSupported=true;
            for(boolean receiver:new boolean[]{true,false}){
                String id=offer(a,b,file);
                waitFor("started",()->a.drop.active()&&b.drop.active(),a,b);
                b.drop.cancelledBy("Someone",id);b.drop.cancelledBy("Alex",Circle.id());
                check(b.drop.active(),"wrong peer or stale stop ignored");
                (receiver?b:a).drop.cancel();
                waitFor("both ended",()->!a.drop.active()&&!b.drop.active(),a,b);
                check((receiver?a:b).drop.status().contains("stopped by"),"remote cancellation");
                check(b.recorder.clips().isEmpty(),"partial transfer not saved");
            }
            a.circle.offer(a,"Taylor","VIDEO",null,file);
            waitFor("pending",()->b.circle.incoming!=null,a,b);
            a.tick(0,false);
            waitFor("withdrawn",()->b.circle.incoming==null,a,b);
            offer(a,b,file);waitFor("started",()->a.drop.active()&&b.drop.active(),a,b);
            b.photoShare.nearby=List::of;
            waitFor("lost proximity",()->!a.drop.active()&&!b.drop.active(),a,b);
            check(b.recorder.clips().isEmpty(),"distant transfer not saved");
            a.net.disconnect();check(!a.net.dropSupported,"capability reset");
        }
        System.out.println("AirPipe PASS "+checks+" checks");
    }
}
