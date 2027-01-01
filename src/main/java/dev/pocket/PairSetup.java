package dev.pocket;

import static dev.pocket.Display.*;

/** The notice is local. Continue opens sign-in, which requires a separate connection action. */
final class PairSetup {
    private enum Page { HOME, CONSENT, CLOUD }
    private Page page=Page.HOME;
    private long reviewAfter,expires;
    private boolean offered;
    DiscordLinkScreen discordLogin=new DiscordLinkScreen(java.net.URI.create("https://pocket-relay.worcesterwill1-3a3.workers.dev"));
    private static boolean ready(Phone p){
        return p.page.equals("Wi-Fi")&&p.focused&&!p.privacy.paused()&&!p.net.incoming&&!p.alarm&&!p.shell.guarded(p)
            &&!p.net.cloudMode&&!p.net.online&&p.net.status.equals("Offline");
    }
    private void reset(){
        if(page==Page.CLOUD)discordLogin.close();
        page=Page.HOME;reviewAfter=expires=0;
    }
    private void offer(Phone p){
        if(!ready(p)||page!=Page.HOME)return;
        offered=true;page=Page.CONSENT;
        long now=System.nanoTime();
        reviewAfter=now+1_000_000_000L;expires=now+120_000_000_000L;
    }
    void leave(){reset();offered=false;}
    boolean back(){
        if(page==Page.HOME)return false;
        reset();return true;
    }
    void tick(Phone p,boolean visible){
        // Keep the pending sign-in while the user approves the request in Discord.
        if(page==Page.CLOUD&&p.page.equals("Wi-Fi")&&!p.focused&&!p.net.incoming&&!p.alarm&&!p.shell.guarded(p))return;
        if(!visible||expires>0&&System.nanoTime()>=expires)reset();
    }
    // A local review only. No session, device lookup or request until a separate tap.
    private void beforeCloud(Phone p,NetworkUI ui){
        p.rect(15,165,330,413,21,p.tile);
        p.mid("POCKET CLOUD",180,193,-13,p.accent);
        p.mid("Before you connect",180,225,-21,p.ink);
        p.mid("You’re responsible for how you use",180,260,15,p.ink);
        p.mid("Pocket and what you share.",180,281,15,p.ink);
        p.mid("As Pocket’s creator, I’m not liable",180,313,15,p.ink);
        p.mid("for how you use the app, except",180,334,15,p.ink);
        p.mid("where the law says otherwise.",180,355,15,p.ink);
        p.mid("Pocket links your Discord ID to your",180,389,14,p.sub);
        p.mid("number and checks this device. Sign in",180,409,14,p.sub);
        p.mid("with the same Discord to get it back.",180,429,14,p.sub);
        p.button("Stay offline",30,455,300,43,0x626f84,this::reset);
        final long review=reviewAfter;
        boolean enabled=review!=0&&System.nanoTime()>=review;
        p.button("Agree & continue",30,511,300,44,enabled?BLUE:0x626f84,()->{
            if(!enabled||page!=Page.CONSENT||review!=reviewAfter||System.nanoTime()>=expires||
                    !ready(p)||!ui.available()||p.net.online||p.net.cloudMode||
                    !p.net.status.equals("Offline"))return;
            reset();page=Page.CLOUD;
        });
    }
    void draw(Phone p,NetworkUI ui){
        if(p.net.cloudMode){DiscordLinkScreen.connected(p,this::reset);return;}
        if(p.net.online||!p.net.status.equals("Offline")){
            p.mid(p.fit(p.net.status,295,16),180,275,16,p.sub);
            p.button("Disconnect",40,336,280,44,0x626f84,()->{p.net.disconnect();reset();});
            return;
        }
        if(!offered)offer(p);
        if(page==Page.CONSENT){beforeCloud(p,ui);return;}
        if(page==Page.CLOUD){discordLogin.draw(p,this::reset);return;}
        p.rect(15,165,330,227,21,p.tile);
        p.mid("Pocket Cloud",180,206,-22,p.ink);
        p.mid("Stay in touch with friends across worlds.",180,245,15,p.sub);
        p.mid("You can still use local apps offline.",180,269,15,p.sub);
        p.button("Connect to Pocket Cloud",31,310,298,46,BLUE,()->offer(p));
        p.row(415,"User Guide","Open",()->p.open("User Guide"));
    }
}
