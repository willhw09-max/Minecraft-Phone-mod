package dev.pocket;

import java.nio.file.*;

/** Local-only UI and profile tests. No device, Discord session or external relay. */
public final class PrivacyControlsTest {
    private static int checks;
    private static void check(boolean ok,String message){
        if(!ok)throw new AssertionError(message);
        checks++;
    }
    private static void draw(Phone p){
        p.transition=p.wake=p.noticeStart=p.noteUntil=0;p.render();
    }
    private static void tap(Phone p,int x,int y){
        draw(p);p.click(x,y,0);p.release(x,y);
    }
    private static Runnable action(Phone p,int x,int y){
        draw(p);
        for(int i=p.hits.size()-1;i>=0;i--){
            var hit=p.hits.get(i);
            if(hit.box().contains(x,y))return hit.action();
        }
        throw new AssertionError("Button missing");
    }
    public static void main(String[] args)throws Exception{
        Path dir=Files.createTempDirectory(Path.of("build"),"privacy-");
        try(Phone p=new Phone(dir,"Alex")){
            p.focused=true;p.home();p.open("Control Center");tap(p,250,504);
            check(p.page.equals(PrivacyControls.PAGE),"Control Center shortcut");
            check(!p.privacy.paused(),"existing profiles start unpaused");
            p.net.cloudMode=p.net.online=p.net.active=p.net.camera=p.net.video=true;
            p.net.callId="test";p.sharePosition=true;p.shutter=100;
            draw(p);
            if(Boolean.getBoolean("pocket.security.preview"))
                javax.imageio.ImageIO.write(p.portrait,"png",Path.of("build","security.png").toFile());
            tap(p,150,318);
            check(!p.net.camera&&!p.sharePosition&&p.shutter==0,"stop capture and cancel pending position and shutter");
            check(p.net.active&&p.net.online&&p.net.cloudMode,"capture stop leaves call connected");
            var pause=action(p,150,505);
            p.focused=false;pause.run();p.focused=true;
            check(!p.privacy.paused(),"no consent while unfocused");
            p.alarm=true;pause.run();p.alarm=false;
            check(!p.privacy.paused(),"alarm interrupts action");
            p.net.accountEpoch++;pause.run();
            check(!p.privacy.paused(),"old profile action rejected");
            draw(p);
            check(p.page.equals("Home"),"account change dismisses the previous profile");
            p.open(PrivacyControls.PAGE);
            pause=action(p,150,505);
            tap(p,150,505);
            check(p.privacy.paused()&&!p.net.cloudMode&&!p.net.online&&!p.net.active,"pause disconnects");
            pause.run();
            check(p.privacy.paused(),"old action cannot resume");
        }
        try(Phone p=new Phone(dir,"Alex")){
            p.focused=true;
            check(p.privacy.paused()&&!p.net.cloudMode,"paused after restart");
            p.home();p.open("Wi-Fi");tap(p,100,330);
            check(p.page.equals(PrivacyControls.PAGE),"paused Wi-Fi offers settings");
            var resume=action(p,150,505);
            p.lock();resume.run();
            check(p.privacy.paused(),"locked phone cannot resume");
            p.home();p.open("Settings");tap(p,90,105);p.type("security");tap(p,90,176);
            check(p.page.equals(PrivacyControls.PAGE),"searchable privacy controls");
            tap(p,150,505);
            check(!p.privacy.paused()&&!p.net.online&&!p.net.cloudMode,"resume requires manual connection");
        }
        try(Phone p=new Phone(dir,"Alex")){
            check(!p.privacy.paused(),"resumed preference persists");
        }
        System.out.println("Privacy controls PASS "+checks+" checks");
    }
}
