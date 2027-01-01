package dev.pocket;
import java.nio.file.*;
public final class AllowanceUITest {
    static int checks;
    static void check(boolean ok,String cause){if(!ok)throw new AssertionError(cause);checks++;}
    static void draw(Phone p){p.transition=p.wake=p.noticeStart=p.noteUntil=0;p.render();}
    static void tap(Phone p,int x,int y){draw(p);p.click(x,y,0);p.release(x,y);}
    static void snap(Phone p,String file)throws Exception{
        draw(p);
        if(Boolean.getBoolean("pocket.security.preview"))
            javax.imageio.ImageIO.write(p.portrait,"png",Path.of("build",file+".png").toFile());
    }
    public static void main(String[] args)throws Exception{
        check(TokenBalance.MAX_FRAMES==200000&&TokenBalance.PER_TOKEN==500,"free plan");
        check(AllowanceUI.credits(1).equals("0.002"),"last packet");
        check(AllowanceUI.credits(199999).equals("399.998"),"first packet");
        check(AllowanceUI.credits(200000).equals("400")&&AllowanceUI.credits(0).equals("0"),"exact whole amounts");
        check(AllowanceUI.reset("2026-12").equals("Jan 1, 2027 UTC"),"year rollover");
        check(AllowanceUI.reset("2028-02").equals("Mar 1, 2028 UTC"),"leap month");
        for(int i:new int[]{0,1,10000,10001,40000,40001,200000})
            check(AllowanceUI.level(i)==(i==0?3:i<=10000?2:i<=40000?1:0),"warning "+i);
        Path dir=Files.createTempDirectory(Path.of("build"),"credits-");
        try(Phone p=new Phone(dir,"Alex")){
            p.focused=true;p.home();p.open("Settings");tap(p,90,105);p.type("allowance");tap(p,90,176);
            check(p.page.equals(AllowanceUI.PAGE),"settings search");
            check(AllowanceUI.summary(p).equals("Offline"),"offline shows no balance");
            tap(p,110,561);check(p.page.equals("Wi-Fi"),"manual connection");
            TokenBalanceTest.attach(p.net,"1111111",43821);
            snap(p,"wifi-example");
            check(AllowanceUI.summary(p).equals("312.358 left"),"Wi-Fi summary");
            tap(p,180,351);
            check(p.page.equals(AllowanceUI.PAGE),"Wi-Fi shortcut");
            snap(p,"credits-example");
            p.density(1);tap(p,288,328);
            check(p.page.equals(AllowanceUI.PAGE)&&!p.links.visible(),"no purchase navigation");
            snap(p,"credits-small");p.density(2);
            p.net.disconnect();draw(p);
            check(AllowanceUI.summary(p).equals("Offline"),"no stale amount");
            TokenBalanceTest.attach(p.net,"2222222",-1);
            check(AllowanceUI.summary(p).equals("Unavailable"),"no fake grant on legacy service");
            p.net.disconnect();draw(p);
            TokenBalanceTest.attach(p.net,"3333333",200000);
            p.home();draw(p);p.allowance.tick(p);
            check(p.allowance.warningVisible(p)&&p.note.isEmpty(),"warning kept out of HUD");
            p.album.set("quiet",true);p.allowance.tick(p);
            check(!p.allowance.warningVisible(p),"DND dismisses warning");
            p.album.set("quiet",false);p.allowance.tick(p);
            check(!p.allowance.warningVisible(p),"warning not repeated");
            p.album.set("dark",true);p.open(AllowanceUI.PAGE);snap(p,"credits-empty");
            check(AllowanceUI.summary(p).equals("0 left"),"actual zero");
            p.lock();check(p.net.tokenBalance()==null,"lock invalidates snapshot");
            p.home();p.net.disconnect();draw(p);
            TokenBalanceTest.attach(p.net,"4444444",190000);
            p.allowance.tick(p);check(p.allowance.warningVisible(p),"low balance warning");
            p.focused=false;p.allowance.tick(p);p.focused=true;
            check(!p.allowance.warningVisible(p),"blur dismisses warning");
            p.net.setCloudPaused(true);
            check(p.net.tokenBalance()==null,"no amount on pause");
        }
        System.out.println("Allowance UI PASS "+checks+" checks");
    }
}
