package dev.pocket;

import java.nio.file.*;
import java.nio.charset.StandardCharsets;
import java.net.InetAddress;
import java.io.IOException;
import java.security.KeyStore;
import java.util.function.BooleanSupplier;
import javax.net.ssl.KeyManagerFactory;
import javax.net.ssl.SSLContext;

/** Synthetic invite and phone UI with optional local TLS. No real clipboard, DNS or external service. */
public final class RelaySetupTest {
    private static int checks;
    private static final String PLAYER="Mara",HOST="relay.pocket.test";
    private static final String DEMO="pocket-tls1|"+HOST+"|24751|"+PLAYER+"|"+"a".repeat(43)+"|"+"ab".repeat(32);
    private static void check(boolean ok,String msg){if(!ok)throw new AssertionError(msg);checks++;}
    interface Attempt {void run()throws Exception;}
    private static void reject(Attempt attempt)throws Exception{
        try{attempt.run();throw new AssertionError("expected invalid input");}catch(IOException expected){checks++;}
    }
    private static void draw(Phone p){
        p.tick(0,true);p.transition=p.noteUntil=p.wake=0;p.render();
    }
    private static void press(Phone p,int x,int y){draw(p);p.click(x,y,0);p.release(x,y);}
    private static boolean has(Phone p,int x,int y){return p.hits.stream().anyMatch(h->h.box().contains(x,y));}
    private static void until(Phone p,BooleanSupplier result,String reason)throws Exception{
        long end=System.nanoTime()+8_000_000_000L;
        do{draw(p);if(result.getAsBoolean()){checks++;return;}Thread.sleep(15);}while(System.nanoTime()<end);
        throw new AssertionError(reason+" / "+p.net.status);
    }
    private static void disk(Path folder)throws Exception{
        var parsed=RelayInvite.parse(DEMO,PLAYER);
        var invite=new PrivateHost.Invite(parsed.host(),parsed.port(),parsed.name(),parsed.token(),parsed.pin());
        check(!SavedRelay.exists(folder,PLAYER),"opt in only");
        reject(()->SavedRelay.save(folder,"Other",invite));
        reject(()->SavedRelay.save(folder,PLAYER,new PrivateHost.Invite("192.168.0.1",24751,PLAYER,parsed.token(),parsed.pin())));
        if(!SavedRelay.supported()){reject(()->SavedRelay.save(folder,PLAYER,invite));return;}
        SavedRelay.save(folder,PLAYER,invite);
        check(invite.equals(SavedRelay.load(folder,PLAYER)),"local record round trip");
        Path file=SavedRelay.file(folder,PLAYER);
        String stored=Files.readString(file,StandardCharsets.ISO_8859_1);
        check(!stored.contains(parsed.token())&&!stored.contains(parsed.host()),"no plaintext invitation");
        check(!SavedRelay.exists(folder,"Other"),"scoped to player");
        var replacement=new PrivateHost.Invite("second.example.test",3210,PLAYER,"b".repeat(43),"cc".repeat(32));
        SavedRelay.save(folder,PLAYER,replacement);
        check(SavedRelay.load(folder,PLAYER).equals(replacement),"confirmed replacement");
        Files.write(file,new byte[4100]);reject(()->SavedRelay.load(folder,PLAYER));
        SavedRelay.forget(folder,PLAYER);
        check(!SavedRelay.exists(folder,PLAYER),"removed on request");
    }
    private static void offline(Path folder)throws Exception{
        for(String s:new String[]{"100.64.0.1","100.98.22.57","100.127.255.254"}){
            String code=DEMO.replace("pocket-tls1","pocket-vpn1").replace(HOST,s);
            check(PrivateHost.parse(code,PLAYER).host().equals(s),"explicit VPN format");
            reject(()->PrivateHost.parse(code.replace("pocket-vpn1","pocket1"),PLAYER));
        }
        for(String s:new String[]{"100.63.255.255","100.128.0.0","192.168.1.1","8.8.8.8","127.0.0.1","100.064.0.1"})
            reject(()->PrivateHost.parse(DEMO.replace("pocket-tls1","pocket-vpn1").replace(HOST,s),PLAYER));
        check(PrivateHost.recognizedAdapter("Tailscale Tunnel")&&!PrivateHost.recognizedAdapter("Ethernet"),"explicit adapter filter");
        try(Phone p=new Phone(folder,PLAYER)){
            p.home();p.open("Keypad");
            p.clipboard=()->"202-4105";press(p,89,466);
            check(p.get("digits").equals("2024105"),"paste formatted number");
            p.key(86,true,DEMO);
            check(p.get("digits").equals("2024105"),"invite cannot become number");
            p.key(86,true," 123 4567 ");check(p.get("digits").equals("1234567"),"keyboard paste");
            p.key(86,true,"12345678");check(p.get("digits").equals("1234567"),"long number rejected");
            press(p,174,91);check(p.page.equals("Wi-Fi"),"offline setup");press(p,175,477);
            p.clipboard=()->{throw new AssertionError("Wi-Fi must not read a private invitation");};
            draw(p);
            check(!has(p,244,480)&&!p.net.online,"No host or join control");
            press(p,150,423);
            check(p.page.equals("User Guide")&&!p.net.online,"Guide opens offline without reading a private invitation");
            p.home();p.open("Wi-Fi");draw(p);
            check(has(p,175,477)&&p.net.status.equals("Offline"),"Opening Wi-Fi asks first");
        }
    }
    private static void network(Path dir,Path certificate)throws Exception{
        InetAddress loop=InetAddress.getByName(HOST);
        check(loop.isLoopbackAddress(),"loopback resolver");
        KeyStore ks=KeyStore.getInstance("PKCS12");
        char[] password="test-only".toCharArray();
        try(var in=Files.newInputStream(certificate)){ks.load(in,password);}
        var managers=KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm());
        managers.init(ks,password);
        var tls=SSLContext.getInstance("TLS");tls.init(managers.getKeyManagers(),null,null);
        Path server=dir.resolve("server"),profile=dir.resolve("client");
        String token=Relay.provision(server,PLAYER);
        String pin=Wire.fingerprint(ks.getCertificate("test"));
        try(Relay relay=new Relay(server,loop,0,tls);Phone p=new Phone(profile,PLAYER)){
            Thread.startVirtualThread(relay::run);
            p.home();p.open("Wi-Fi");
            p.net.connect(HOST,relay.port(),token,pin);
            until(p,()->p.net.online,"joined pinned TLS relay");
            String number=p.net.number;
            check(number.matches("[1-9][0-9]{6}"),"seven digit number");
            String[] copy={""};p.copy=v->copy[0]=v;press(p,298,133);
            check(copy[0].equals(number),"copies just the number");
            check(!SavedRelay.exists(profile,PLAYER),"first join is transient");
            p.net.disconnect();p.net.connect(HOST,relay.port(),token,pin);
            until(p,()->p.net.online,"explicit reconnect");
            check(number.equals(p.net.number),"same number on reconnect");
            p.net.disconnect();check(p.net.status.equals("Offline"),"explicit disconnect");
        }
    }
    public static void main(String[] args)throws Exception{
        Path base=Files.createTempDirectory(Path.of("build"),"relay-ui-");
        if(args.length>0&&System.getProperty("jdk.net.hosts.file")==null)
            throw new IllegalArgumentException("Use build.py --test to set the JVM-only loopback resolver");
        disk(base.resolve("records"));
        offline(base.resolve("offline"));
        if(args.length>0)network(base.resolve("test"),Path.of(args[0]));
        System.out.println("Relay setup PASS "+checks+" checks / TLS "+(args.length>0)+" / Windows save "+SavedRelay.supported());
    }
}
