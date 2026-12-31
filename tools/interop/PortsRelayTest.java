package dev.pocket;

import java.nio.file.*;
import java.net.InetAddress;
import java.util.function.BooleanSupplier;
import java.util.concurrent.TimeUnit;
import java.awt.image.BufferedImage;

/** Invoke with a host phone and pass the guest JAR path for a second JVM. */
public final class PortsRelayTest {
    static void await(String step,BooleanSupplier condition)throws Exception{
        long until=System.nanoTime()+10_000_000_000L;
        while(!condition.getAsBoolean()){
            if(System.nanoTime()>until)throw new AssertionError(step);
            Thread.sleep(12);
        }
    }
    static BufferedImage frame(){
        BufferedImage im=new BufferedImage(160,90,BufferedImage.TYPE_INT_RGB);
        for(int x=0;x<160;x++)for(int y=0;y<90;y++)im.setRGB(x,y,(x*11023+y*3357)&0xffffff);
        return im;
    }
    static String version()throws Exception{
        try(var in=Comms.class.getResourceAsStream("/fabric.mod.json")){
            return new String(in.readAllBytes(),java.nio.charset.StandardCharsets.UTF_8).replaceAll("\\s","");
        }
    }
    public static void main(String[] args)throws Exception{
        if(args.length==2){
            if(!version().contains("\"minecraft\":\""+args[0]+"\""))throw new AssertionError("Wrong guest JAR");
            try(Comms c=new Comms("Juniper")){
                c.connect("127.0.0.1",Integer.parseInt(args[1]),System.getenv("POCKET_TEST_INVITE"));
                // A pending request can arrive in the initial snapshot before READY permits replies.
                await("guest ready",()->c.online&&c.number.length()==7);
                await("request",()->c.requests.contains("River"));c.accept("River");
                await("delivered",()->c.messages("River").stream().anyMatch(m->m.text().equals("at spawn")));
                c.send("River","see you there");await("incoming",()->c.incoming);
                c.answer(true);await("reception",()->c.active&&c.frames.containsKey("River"));
                c.camera(true);c.frame(frame());
                await("hangup",()->!c.active);System.out.println(args[0]+" guest PASS");
            }
            return;
        }
        if(!version().contains("\"minecraft\":\""+args[0]+"\""))throw new AssertionError("Wrong host JAR");
        Path dir=Files.createTempDirectory(Path.of(System.getProperty("java.io.tmpdir")),"cross-");
        String host=Relay.provision(dir,"River"),guest=Relay.provision(dir,"Juniper");
        try(Relay relay=new Relay(dir,InetAddress.getByName("127.0.0.1"),0,null);Comms c=new Comms("River")){
            Thread.startVirtualThread(relay::run);
            c.connect("127.0.0.1",relay.port(),host);
            await("number",()->c.online&&c.number.length()==7);
            String classes=Path.of(PortsRelayTest.class.getProtectionDomain().getCodeSource().getLocation().toURI()).toString();
            ProcessBuilder pb=new ProcessBuilder(ProcessHandle.current().info().command().orElseThrow(),"-Djava.awt.headless=true","-cp",classes+java.io.File.pathSeparator+args[1],PortsRelayTest.class.getName(),args[2],""+relay.port());
            pb.environment().put("POCKET_TEST_INVITE",guest);
            Process child=pb.inheritIO().start();
            try{
                c.request("Juniper");await("contact",()->c.present.contains("Juniper")&&c.numbers.containsKey("Juniper"));
                c.send("Juniper","at spawn");await("reply",()->c.messages("Juniper").stream().anyMatch(m->m.text().equals("see you there")));
                c.call("Juniper",true);await("active",()->c.active);
                c.camera(true);c.frame(frame());await("return frame",()->c.frames.containsKey("Juniper"));
                c.hangup();
                if(!child.waitFor(12,TimeUnit.SECONDS)||child.exitValue()!=0)throw new AssertionError("guest");
                System.out.println(args[0]+" host PASS, shared relay numbers, messages, call and video both ways");
            }finally{if(child.isAlive())child.destroyForcibly();}
        }
    }
}
