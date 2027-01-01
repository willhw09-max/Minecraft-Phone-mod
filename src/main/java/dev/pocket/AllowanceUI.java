package dev.pocket;

import java.math.BigDecimal;
import java.time.YearMonth;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

/** Read-only. Only the connected Cloud session supplies current usage. */
final class AllowanceUI {
    static final String PAGE="Monthly credits";
    private static final int NAVY=0x133d50,MINT=0x70ebc4,CLOUD=0xc2dce3;
    private long account=-1;
    private String lastMonth="";
    private int warned;
    private long until,connection;
    static String credits(int frames){
        return BigDecimal.valueOf(frames).divide(BigDecimal.valueOf(TokenBalance.PER_TOKEN)).stripTrailingZeros().toPlainString();
    }
    static String reset(String month){
        return YearMonth.parse(month).plusMonths(1).atDay(1).format(DateTimeFormatter.ofPattern("MMM d, uuuu",Locale.ENGLISH))+" UTC";
    }
    static int level(int left){
        return left==0?3:left<=TokenBalance.MAX_FRAMES/20?2:left<=TokenBalance.MAX_FRAMES/5?1:0;
    }
    static String summary(Phone p){
        TokenBalance b=p.net.tokenBalance();
        return b!=null?credits(TokenBalance.MAX_FRAMES-b.usedFrames())+" left":
            p.privacy.paused()?"Paused":p.net.online?"Unavailable":"Offline";
    }
    private boolean eligible(Phone p){
        return p.net.cloudMode&&p.net.online&&p.focused&&!p.lowering&&!p.shell.guarded(p)&&!p.page.equals("Lock")
            &&!p.page.equals("Passcode")&&!p.quiet()&&!p.net.incoming&&!p.alarm&&!p.links.visible()&&p.noteUntil<=p.now;
    }
    void dismiss(){until=0;}
    void tick(Phone p){
        if(!eligible(p)){dismiss();return;}
        long id=p.net.accountEpoch;
        TokenBalance b=p.net.tokenBalance();
        if(b==null||id!=p.net.accountEpoch){dismiss();return;}
        if(id!=account||!lastMonth.equals(b.month())||connection!=p.net.connectionEpoch){
            account=id;connection=p.net.connectionEpoch;lastMonth=b.month();warned=0;dismiss();
        }
        int alert=level(TokenBalance.MAX_FRAMES-b.usedFrames());
        if(alert<=warned)return;
        warned=alert;
        until=p.page.equals(PAGE)?0:p.now+3400;
    }
    boolean warningVisible(Phone p){
        if(until<=p.now||!eligible(p)||p.page.equals(PAGE))return false;
        TokenBalance b=p.net.tokenBalance();
        return b!=null&&account==p.net.accountEpoch&&connection==p.net.connectionEpoch&&lastMonth.equals(b.month())
            &&level(TokenBalance.MAX_FRAMES-b.usedFrames())==warned;
    }
    // Kept out of HUD, lock screen, history and recent-app thumbnails.
    void warning(Phone p){
        int x=p.w/2-150;
        p.rect(x,32,300,45,16,NAVY);
        p.mid(warned==3?"Monthly credits used up":warned==2?"5% or less of credits left":"20% or less of credits left",p.w/2,54,-15,Display.WHITE);
        p.hit(x,32,300,45,this::dismiss);
    }
    void draw(Phone p){
        p.title(PAGE);
        TokenBalance b=p.net.tokenBalance();
        boolean live=b!=null;
        int left=live?TokenBalance.MAX_FRAMES-b.usedFrames():0;
        int alert=live?level(left):0;
        int bar=alert>1?0xffb394:alert==1?0xffd681:MINT;
        p.rect(15,93,330,209,20,NAVY);
        p.text("POCKET CLOUD",34,120,-12,CLOUD);
        p.rect(261,106,65,27,12,0x24586b);
        p.mid("FREE",293,120,-12,MINT);
        if(live){
            p.text(credits(left),32,169,-34,Display.WHITE);
            p.right("of 400 left",325,174,16,CLOUD);
            p.rect(34,204,292,9,5,0x497282);
            if(left>0)p.rect(34,204,Math.max(2,Math.round(292f*left/TokenBalance.MAX_FRAMES)),9,5,bar);
            p.text(credits(b.usedFrames())+" credits used",34,237,14,CLOUD);
            p.text("Resets "+reset(b.month()),34,271,-14,Display.WHITE);
        }else{
            p.text("400 credits",32,168,-31,Display.WHITE);
            p.text("Included each month",34,204,15,CLOUD);
            p.text(p.privacy.paused()?"Pocket Cloud is paused":p.net.online?"Balance unavailable":"Connect to check your balance",34,243,-15,Display.WHITE);
            p.text("Resets on the 1st at 00:00 UTC",34,272,14,CLOUD);
        }
        p.text("HOW IT WORKS",23,330,-12,p.sub);
        p.rect(15,348,330,165,15,p.tile);
        p.text("500 accepted packets per credit",30,373,-15,p.ink);
        p.text("Outgoing setup, typing, texts, calls,",30,400,15,p.sub);
        p.text("receipts and media share this limit.",30,422,15,p.sub);
        p.rect(30,441,299,1,0,p.line);
        p.text("Offline apps and sign-in are free.",30,463,15,p.ink);
        p.text("No rollover or overage charges.",30,488,15,p.ink);
        if(live){
            p.mid(alert==3?"Cloud data paused until reset":alert==2?"Almost out of credits":alert==1?"Low balance":"Updates about every 25 seconds",180,543,-14,alert>0?(p.dark?0xffbf89:0x9e4113):p.sub);
            p.mid(String.format(Locale.US,"%,d of 200,000 packets left",left),180,574,15,p.ink);
        }else if(p.privacy.paused()){
            p.button("Privacy & Security",24,540,312,45,0x1264c9,()->p.open(PrivacyControls.PAGE));
        }else if(!p.net.online&&!p.net.cloudMode){
            p.button("Open Wi-Fi",24,540,312,45,0x1264c9,()->p.open("Wi-Fi"));
        }else{
            p.mid("Waiting for a verified balance.",180,545,15,p.ink);
            p.mid("Older services may not provide one.",180,571,14,p.sub);
        }
    }
}
