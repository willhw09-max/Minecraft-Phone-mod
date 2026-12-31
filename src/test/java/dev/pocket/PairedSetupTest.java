package dev.pocket;

import java.awt.*;
import java.awt.image.BufferedImage;
import java.net.*;
import java.nio.file.*;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.BooleanSupplier;
import javax.imageio.ImageIO;

/** Exercise the actual screen, simulated clipboard and two isolated loopback relays. */
public final class PairedSetupTest {
    private static int checks;
    private static BufferedImage samples;
    private static void check(boolean b,String why){if(!b)throw new AssertionError(why);checks++;}
    private static BufferedImage draw(Phone p){
        p.tick(0,true);p.transition=p.noteUntil=p.wake=0;return p.render();
    }
    private static void sample(Phone p,int index){
        if(samples==null)return;
        var img=draw(p);
        var g=samples.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION,RenderingHints.VALUE_INTERPOLATION_BICUBIC);
        g.drawImage(img,12+index*372,12,360,360*img.getHeight()/img.getWidth(),null);g.dispose();
    }
    private static void tap(Phone p,int x,int y){
        draw(p);check(p.hits.stream().anyMatch(h->h.box().contains(x,y)),"missing control "+x+","+y+" / "+p.page);
        p.click(x,y,0);p.release(x,y);
    }
    private static void set(Object object,String field,Object value)throws Exception{
        var f=object.getClass().getDeclaredField(field);f.setAccessible(true);f.set(object,value);
    }
    private static void waitFor(Phone p,BooleanSupplier condition,String why)throws Exception{
        long end=System.nanoTime()+12_000_000_000L;
        do{draw(p);if(condition.getAsBoolean()){checks++;return;}Thread.sleep(16);}while(System.nanoTime()<end);
        throw new AssertionError(why+" / "+p.net.status);
    }
    private static PrivateHost loop(Phone p)throws Exception{
        var bind=PrivateHost.class.getDeclaredMethod("bind",Path.class,String.class,Inet4Address.class,int.class);
        bind.setAccessible(true);
        var host=(PrivateHost)bind.invoke(null,p.album.dir.resolve("private-host"),p.net.me,InetAddress.getByAddress(new byte[]{127,0,0,1}),0);
        var creds=host.ownerInvite().split("[|]");
        check(creds[1].equals("127.0.0.1"),"loopback only");
        set(p.networkUI,"server",host);set(p.networkUI,"hosting",true);
        set(p.networkUI,"endpoint",creds[1]+":"+creds[2]);
        host.enablePairs();
        p.net.connect(creds[1],Integer.parseInt(creds[2]),creds[4],creds[5]);
        waitFor(p,()->p.net.online,"online");
        return host;
    }
    public static void main(String[] args)throws Exception{
        var dir=Files.createTempDirectory(Path.of("build"),"wifi-screen-");
        if(List.of(args).contains("--preview"))samples=new BufferedImage(1500,642,BufferedImage.TYPE_INT_RGB);
        try(var a=new Phone(dir.resolve("a"),"Alex");var b=new Phone(dir.resolve("b"),"Blair")){
            var clipboard=new AtomicReference<>("");
            for(Phone p:List.of(a,b)){
                p.copy=clipboard::set;p.clipboard=clipboard::get;
                p.home();p.open("Wi-Fi");draw(p);tap(p,168,476);draw(p);
                check(!p.networkUI.legacy&&!p.networkUI.hosting(),"Wi-Fi defaults to pairing");
                check(p.album.get(PairSetup.key(p),"").isBlank(),"startup opt-in");
            }
            sample(a,0);
            tap(b,250,290);draw(b);check(b.networkUI.available()&&!b.net.online,"invalid clipboard stays offline");
            tap(a,100,290);waitFor(a,a.networkUI::available,"scan");
            a.networkUI.pairs.addresses(List.of("192.168.1.34"));
            sample(a,1);tap(a,284,405);tap(a,80,510);
            check(a.album.get(PairSetup.key(a),"").isEmpty()&&!a.networkUI.hosting()&&clipboard.get().isEmpty(),"cancel does not save or host");
            try(var x=loop(a);var y=loop(b)){
                tap(a,100,290);
                check(clipboard.get().startsWith("pocket-pair1|")&&x.pairs().remaining()>0,"copied code");
                tap(a,170,329);check(x.pairs().remaining()==0,"cancel code");
                tap(a,100,290);
                String raw=clipboard.get();
                // The regular clipboard parser rejects loopback. Review sample LAN text, then
                // substitute the equivalent loopback-only endpoint before any network operation.
                clipboard.set(raw.replace("127.0.0.1","192.168.1.34"));
                tap(b,260,290);draw(b);
                check(!y.pairs().busy()&&x.pairs().request()==null,"review before request");
                set(b.networkUI.pairs,"code",PairedPhonesTest.demo(raw));
                tap(b,229,510);
                waitFor(a,()->x.pairs().request()!=null,"approval");
                sample(a,2);check(!a.net.contacts.contains("Blair"),"no auto approval");
                tap(a,257,472);
                waitFor(a,()->a.net.present.contains("Blair"),"first phone linked");
                waitFor(b,()->b.net.present.contains("Alex"),"second phone linked");
                tap(a,160,412);sample(a,3);
                tap(a,144,241);tap(a,90,462);
                check(x.pairs().list().size()==1,"cancel removal keeps friend");
                tap(a,144,241);tap(a,265,464);
                waitFor(a,()->x.pairs().list().isEmpty()&&!a.net.contacts.contains("Blair"),"forget from list");
                tap(a,150,462);check(!a.album.get(PairSetup.key(a),"").isEmpty(),"startup enabled");
                tap(a,265,577);tap(a,253,438);
                waitFor(a,a.networkUI::available,"stopped");
                check(!a.net.online&&!a.networkUI.hosting()&&a.album.get(PairSetup.key(a),"").isEmpty(),"stop removes startup");
                a.album.set(PairSetup.last(a),"192.168.1.34");
                draw(a);if(a.hits.stream().anyMatch(h->h.box().getY()==455))tap(a,168,476);
                tap(a,160,583);waitFor(a,a.networkUI::available,"reconnect scan");
                a.networkUI.pairs.addresses(List.of("192.168.1.34"));tap(a,90,507);
                check(!a.networkUI.hosting(),"reconnect also requires consent");
            }
        }finally{
            if(samples!=null)ImageIO.write(samples,"png",Path.of("build","pairing.png").toFile());
        }
        System.out.println("Wi-Fi pairing UI PASS "+checks+" checks");
    }
}