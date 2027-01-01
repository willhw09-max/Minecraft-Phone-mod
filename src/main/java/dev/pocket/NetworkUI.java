package dev.pocket;

import java.awt.*;
import static dev.pocket.Display.*;

/** Only Pocket Cloud is offered. Older saved LAN settings are left untouched and never started. */
final class NetworkUI implements AutoCloseable {
    final PairSetup pairs=new PairSetup();
    private boolean closed;
    boolean available(){return !closed;}
    void exit(){pairs.leave();}
    boolean back(){return pairs.back();}
    void tick(Phone p){
        if(!closed)pairs.tick(p,p.page.equals("Wi-Fi")&&p.focused&&!p.net.incoming&&!p.alarm&&!p.shell.guarded(p));
    }
    void draw(Phone p){
        p.title("Wi-Fi");
        account(p);
        if(!closed&&p.privacy.paused()&&!p.net.online){
            p.rect(15,165,330,230,21,p.tile);
            p.mid("Pocket Cloud paused",180,215,-21,p.ink);
            p.mid("Sign-in is off for this profile.",180,263,15,p.sub);
            p.button("Privacy & Security",31,310,298,46,BLUE,()->p.open(PrivacyControls.PAGE));
        }else if(!closed){
            pairs.draw(p,this);
            if(p.net.cloudMode)p.row(550,PrivacyControls.PAGE,"",()->p.open(PrivacyControls.PAGE));
        }
    }
    @Override public void close(){closed=true;exit();}
    private void account(Phone p){
        p.rect(15,83,330,70,17,p.tile);
        p.rect(29,99,38,38,11,BLUE);
        var stroke=p.g.getStroke();
        p.g.setColor(Color.WHITE);
        p.g.setStroke(new BasicStroke(2.6f,BasicStroke.CAP_ROUND,BasicStroke.JOIN_ROUND));
        for(int radius:new int[]{7,12,17})
            p.g.drawArc(48-radius,126-radius,radius*2,radius*2,46,88);
        p.g.setStroke(stroke);
        p.dot(48,126,2,WHITE);
        String digits=p.net.number;
        p.text(p.fit(p.net.me,160,-17),79,106,-17,p.ink);
        p.text(digits.length()==7?"My number  "+Phone.formatNumber(digits):"Pocket Cloud",79,130,14,p.sub);
        if(digits.length()==7){
            p.right("Copy",328,130,-13,p.accent);
            p.hit(243,115,100,36,()->{if(digits.equals(p.net.number))p.copyNumber();});
        }
        String state=p.net.online?"Connected":"Offline";
        int color=p.net.online?0x138d55:p.sub;
        int width=p.width(state,-12)+18;
        p.tint(331-width,95,width,24,12,color,29);
        p.mid(state,331-width/2,107,-12,color);
    }
}
