package dev.pocket;

import java.io.IOException;
import java.util.List;
import static dev.pocket.Display.*;

/** First screen of Wi-Fi. Network work belongs to NetworkUI workers, never the render loop. */
final class PairSetup {
    private enum Page { HOME, CONSENT, CLOUD, RESTORE, NOTICE, CREATE, RESUME, PASTE, LIST, REMOVE, STOP, KEY }
    private static final boolean DISCORD_LOGIN=true;
    private long reviewAfter;
    private Page page=Page.HOME;
    DiscordLinkScreen discordLogin=new DiscordLinkScreen(java.net.URI.create("https://pocket-relay.worcesterwill1-3a3.workers.dev"));
    private boolean offered;
    private PeerHub.Code code;
    private RelayPairs.Friend selected;
    private List<String> addresses=List.of();
    private int choice,offset;
    private boolean remember,waiting,runAfterLogin;
    private String notice="",preferred="";
    private long expires,numberPromptAfter,moveAfter;
    static String key(Phone p){return "personal.autostart."+p.net.me;}
    static String last(Phone p){return "personal.last."+p.net.me;}
    private static boolean ready(Phone p){return p.page.equals("Wi-Fi")&&p.focused&&!p.net.incoming&&!p.alarm&&!p.shell.guarded(p);}
    private void reset(){
        if(page==Page.CLOUD)discordLogin.close();
        reviewAfter=0;
        moveAfter=0;numberPromptAfter=0;page=Page.HOME;selected=null;code=null;notice="";waiting=runAfterLogin=false;expires=0;addresses=List.of();
    }
    void leave(){offered=false;reset();offset=0;}
    void failed(){reset();}
    void started(){if(waiting){waiting=false;runAfterLogin=true;}}
    boolean back(){
        if(page==Page.HOME)return false;
        if(page==Page.REMOVE){selected=null;page=Page.LIST;}
        else reset();
        return true;
    }
    void addresses(List<String> values){
        addresses=values;choice=0;
        boolean vpn=code==null||PrivateHost.overlay(code.address());
        if(values.contains(preferred)&&(code==null||PrivateHost.overlay(preferred)==vpn)){choice=values.indexOf(preferred);return;}
        for(int i=0;i<values.size();i++)if(PrivateHost.overlay(values.get(i))==vpn){choice=i;break;}
    }
    void tick(Phone p,NetworkUI ui,boolean visible){
        if(page==Page.CLOUD&&p.page.equals("Wi-Fi")&&!p.focused&&!p.net.incoming&&!p.alarm&&!ui.hosting())return;
        if(!visible){if(page!=Page.HOME||waiting||runAfterLogin||!notice.isEmpty())reset();return;}
        if(expires>0&&System.nanoTime()>expires){reset();notice="Review expired. Try again.";}
        if(runAfterLogin&&p.net.online&&ui.hub()!=null)finish(p,ui.hub());
        else if(runAfterLogin&&p.net.status.equals("Offline")){reset();notice="Could not connect. Stop hosting and retry.";}
    }
    private void open(Phone p,NetworkUI ui,Page action){
        boolean paste=action==Page.PASTE;
        if(!ready(p)||!ui.available())return;
        reset();
        PeerHub hub=ui.hub();
        if(hub!=null&&(hub.request()!=null||hub.busy()))return;
        if(!ui.hosting()&&(p.net.online||!p.net.status.equals("Offline"))){
            notice="Disconnect from your guest relay first.";return;
        }
        if(paste){
            try{code=PeerHub.parse(p.clipboard.get());}
            catch(IOException|RuntimeException e){notice="Copy a valid phone pairing code first.";return;}
            if(code.name().equalsIgnoreCase(p.net.me)){reset();notice="Paste your friend's code, not yours.";return;}
        }
        if(!paste&&hub!=null&&p.net.online){finish(p,hub);return;}
        expires=System.nanoTime()+120_000_000_000L;
        remember=!p.album.get(key(p),"").isEmpty();
        preferred=p.album.get(last(p),"");
        page=action;
        ui.scanPairs(p);
    }
    private void finish(Phone p,PeerHub hub){
        boolean resume=page==Page.RESUME;
        PeerHub.Code reviewed=code;reset();
        if(!ready(p)||!p.net.online||hub==null)return;
        if(resume){return;}
        if(reviewed!=null){
            try{hub.join(reviewed);}
            catch(IOException e){notice=e.getMessage()==null?"Could not pair":e.getMessage();}
        }else{
            try{
                String raw=hub.code();
                p.copy.accept(raw);
                if(!raw.equals(p.clipboard.get()))throw new IOException();
                notice="";
            }catch(IOException|RuntimeException e){hub.cancel();notice="Couldn't copy. Check phone and clipboard.";}
        }
    }
    private void review(Phone p,NetworkUI ui){
        boolean paste=page==Page.PASTE,resume=page==Page.RESUME;
        boolean setup=ui.hub()==null;
        p.rect(15,169,330,391,21,p.tile);
        p.mid(paste?"Pair with "+code.name()+"?":resume?"Reconnect paired phones":"Create a pairing code",180,200,-19,p.ink);
        if(paste){
            p.mid(Phone.formatNumber(code.number())+"    "+code.address()+":"+code.port(),180,231,14,p.sub);
            p.mid("Check their device fingerprint",180,263,-14,p.ink);
            NetworkUI.fingerprint(p,code.pin(),287);
        }else if(resume){
            p.mid("Start on the same network as before.",180,239,15,p.ink);
            p.mid("Saved phones reconnect automatically",180,264,15,p.ink);
            p.mid("when both sides are online.",180,289,15,p.ink);
        }else{
            p.mid("Send the code to one trusted friend.",180,239,15,p.ink);
            p.mid("They paste it on their phone.",180,264,15,p.ink);
            p.mid("You approve their device here.",180,289,15,p.ink);
        }
        if(addresses.isEmpty()){
            p.mid("Join a LAN or private VPN first.",180,367,-16,p.ink);
            p.button("Check again",62,406,236,40,BLUE,()->ui.scanPairs(p));
            p.button("Cancel",62,478,236,42,0x677789,this::reset);return;
        }
        String ip=addresses.get(choice);
        boolean mismatch=paste&&PrivateHost.overlay(ip)!=PrivateHost.overlay(code.address());
        String label=(PrivateHost.overlay(ip)?"Private VPN   ":"LAN   ")+ip;
        p.button(label+(addresses.size()>1?"    ›":""),29,331,302,40,0x465679,()->choice=(choice+1)%addresses.size());
        if(setup){
            p.text("Start with Minecraft",34,402,-14,p.ink);
            p.button(remember?"On":"Off",251,383,76,37,remember?GREEN:0x707d91,()->remember=!remember);
        }else p.mid("Both phones keep their own relay.",180,401,14,p.sub);
        p.mid(mismatch?"Choose the same network type.":setup?"Starts a host on this address.":"Ask your friend to confirm.",180,442,14,p.sub);
        p.mid("Only pair with friends. Your IP is visible.",180,466,-13,RED);
        p.button("Cancel",29,492,115,43,0x677789,this::reset);
        p.button(paste?"Request pairing":resume?"Start hosting":"Create & copy",151,492,179,43,mismatch?0x767c8d:BLUE,()->{
            if(mismatch||!ready(p)||!ui.available()||System.nanoTime()>=expires)return;
            if(setup){waiting=true;ui.startPairs(p,ip,remember,false);}
            else finish(p,ui.hub());
        });
        p.mid("Keep this window open until setup finishes.",180,589,13,p.sub);
    }
    private void request(Phone p,PeerHub hub,PeerHub.Ask a){
        p.rect(15,174,330,353,21,p.tile);p.person(a.name(),180,228,33);
        p.mid(a.name(),180,287,-22,p.ink);
        p.mid(Phone.formatNumber(a.number())+"   ·   Pair this device?",180,319,15,p.sub);
        p.mid("Check their device fingerprint first",180,362,-15,p.ink);
        NetworkUI.fingerprint(p,a.pin(),390);
        p.button("Decline",28,452,145,45,RED,()->{if(ready(p))hub.answer(a,false);});
        p.button("Approve",185,452,146,45,BLUE,()->{if(ready(p))hub.answer(a,true);});
        p.mid("Only approve someone you know.",180,561,14,p.sub);
    }
    private void list(Phone p,NetworkUI ui,PeerHub hub){
        var all=hub.list();
        if(offset>=all.size())offset=0;
        p.mid("Paired phones   ·   "+all.size()+" / 64",180,190,-18,p.ink);
        if(all.isEmpty())p.mid("No paired phones yet",180,315,15,p.sub);
        for(int i=offset;i<Math.min(offset+5,all.size());i++){
            var f=all.get(i);
            p.row(213+55*(i-offset),f.name(),f.blocked()?"Blocked":p.net.present.contains(f.name())?"Online":"Offline",()->{
                selected=f;page=Page.REMOVE;
            });
        }
        if(all.size()>5)p.button("More",18,496,146,41,BLUE,()->offset=offset+5>=all.size()?0:offset+5);
        p.button("Done",181,496,160,41,0x556682,this::reset);
        p.mid("Tap a device to manage the pairing.",180,574,14,p.sub);
    }
    private void restoreButton(Phone p,NetworkUI ui){
        p.button("Restore number",29,326,302,39,0x147765,()->{
            if(!ready(p)||!ui.available()||ui.hosting()||p.net.online)return;
            if(p.net.cloudMode){
                if(!p.net.offerNewNumber)return;
                p.net.disconnect();
            }else if(page!=Page.CLOUD||!p.net.status.equals("Offline"))return;
            reset();page=Page.RESTORE;moveAfter=System.nanoTime()+1_000_000_000L;
        });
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
                    !ready(p)||!ui.available()||ui.hosting()||p.net.online||p.net.cloudMode||
                    !p.net.status.equals("Offline"))return;
            reset();page=Page.CLOUD;
        });
    }
    void draw(Phone p,NetworkUI ui){
        PeerHub hub=ui.hub();
        if(!ui.available()||waiting||runAfterLogin){
            p.mid(runAfterLogin?"Connecting to your phone…":"Preparing Wi-Fi…",180,282,-19,p.ink);
            p.mid(p.fit(p.net.status,304,14),180,326,14,p.sub);
            if(runAfterLogin||waiting)p.button("Stop setup",62,403,236,44,0x626f84,()->ui.disconnect(p));
            return;
        }
        PeerHub.Ask ask=hub==null?null:hub.request();
        if(ask!=null){reset();request(p,hub,ask);return;}
        if(page==Page.CREATE||page==Page.PASTE||page==Page.RESUME){review(p,ui);return;}
        if(page==Page.STOP){
            p.mid("Stop hosting?",180,241,-22,p.ink);
            p.mid("This disconnects your guests and paired",180,295,15,p.ink);
            p.mid("phones and turns off automatic startup.",180,320,15,p.ink);
            p.mid("Your pairings stay saved.",180,365,14,p.sub);
            p.button("Cancel",20,417,151,44,0x677789,this::reset);
            p.button("Stop hosting",183,417,157,44,RED,()->ui.disconnect(p));return;
        }
        if(hub!=null&&page==Page.LIST){list(p,ui,hub);return;}
        if(hub!=null&&page==Page.REMOVE&&selected!=null){
            var f=selected;
            p.mid(f.name(),180,209,-22,p.ink);p.mid(Phone.formatNumber(f.number()),180,248,17,p.sub);
            NetworkUI.fingerprint(p,f.pin(),296);
            p.mid("Forgetting removes local paired chat history.",180,375,14,p.sub);
            p.mid("Pair again to reconnect.",180,396,14,p.sub);
            p.button("Cancel",21,444,150,43,0x677789,()->back());
            p.button("Forget phone",183,444,156,43,RED,()->{ui.forgetPair(p,f);reset();});return;
        }
        if(hub!=null&&(page==Page.KEY||hub.busy())){
            p.mid(hub.busy()?"Pairing in progress…":"My device",180,211,-22,p.ink);
            p.mid(hub.endpoint(),180,249,15,p.sub);
            p.mid("My device fingerprint",180,304,-16,p.ink);
            NetworkUI.fingerprint(p,hub.fingerprint(),343);
            p.mid("Compare this with your friend privately.",180,407,14,p.sub);
            if(!hub.busy())p.button("Done",60,460,240,43,BLUE,this::reset);
            else p.button("Cancel pairing",60,460,240,43,0x677789,hub::cancelJoin);
            return;
        }
        if(p.net.cloudMode){DiscordLinkScreen.connected(p,this::reset);return;}
        if(!offered&&page==Page.HOME&&!ui.hosting()&&!p.net.online&&p.net.status.equals("Offline")&&ready(p)){
            offered=true;page=Page.CONSENT;long now=System.nanoTime();
            reviewAfter=now+1_000_000_000L;expires=now+120_000_000_000L;
        }
        if(page==Page.CONSENT){beforeCloud(p,ui);return;}
        if(page==Page.CLOUD&&!ui.hosting()&&!p.net.online&&!p.net.cloudMode){discordLogin.draw(p,this::reset);return;}
        if(page==Page.CLOUD||page==Page.RESTORE||p.net.cloudMode){reset();return;}
        boolean guest=!ui.hosting()&&(p.net.online||!p.net.status.equals("Offline"));
        long left=hub==null?0:hub.remaining();
        if(left>0){
            p.rect(15,165,330,199,20,p.tile);
            p.mid("Code copied",180,198,-19,p.ink);
            p.mid("Send it privately. Your friend chooses",180,233,14,p.sub);
            p.mid("Paste code in their Wi-Fi settings.",180,254,14,p.sub);
            p.mid("One use   ·   "+String.format(java.util.Locale.ROOT,"%d:%02d",left/60,left%60),180,287,-18,p.accent);
            p.button("Cancel code",72,310,216,38,0x68768a,hub::cancel);
        }else{
            p.rect(15,165,330,182,20,p.tile);
            if(!guest&&!ui.hosting()){
                p.button("Pocket Cloud   ·   Verify with Discord",27,177,305,45,BLUE,()->{
                    if(page==Page.HOME&&ready(p)&&ui.available()&&!ui.hosting()&&!p.net.online&&
                            !p.net.cloudMode&&p.net.status.equals("Offline")){
                        reset();page=Page.CONSENT;
                        long now=System.nanoTime();
                        reviewAfter=now+1_000_000_000L;
                        expires=now+120_000_000_000L;
                    }
                });
                p.mid("Pair locally on one LAN or private VPN",180,248,14,p.sub);
            }else{
                p.text("Pair phones",31,194,-19,p.ink);
                p.text("Both phones need the same network",31,222,14,p.sub);
                p.text("or a private VPN like Tailscale.",31,243,14,p.sub);
            }
            if(guest)p.button("Manage guest connection",31,270,298,48,0x596b87,ui::showLegacy);
            else{
                p.button("Create code",27,270,147,48,BLUE,()->open(p,ui,Page.CREATE));
                p.button("Paste code",184,270,148,48,0x147765,()->open(p,ui,Page.PASTE));
            }
        }
        String feedback=left>0?"":!notice.isEmpty()?notice:hub!=null&&!hub.status.isEmpty()?hub.status:ui.issue();
        if(guest&&feedback.isEmpty())feedback="Disconnect before pairing as a host.";
        if(!feedback.isEmpty())p.mid(p.fit(feedback,320,13),180,366,13,p.sub);
        if(hub!=null){
            p.row(384,"Paired phones",hub.list().size()+" saved",()->{offset=0;page=Page.LIST;});
            boolean auto=!p.album.get(key(p),"").isEmpty();
            p.row(438,"Start with Minecraft",auto?"On":"Off",()->p.album.set(key(p),auto?"":ui.address()));
            p.row(492,"Guest invites & settings","Open",ui::showLegacy);
            p.button("My device",17,557,154,42,0x556682,()->page=Page.KEY);
            p.button("Stop hosting",182,557,160,42,RED,()->page=Page.STOP);
        }else{
            p.row(389,ui.hosting()?"Manage hosted relay":"Guest invites & hosting","Open",ui::showLegacy);
            p.row(446,"Windows Wi-Fi","Settings",p.openWifi);
            p.row(503,"Advanced","Manual relay",()->p.open("Network"));
            if(!guest&&!p.album.get(last(p),"").isEmpty())
                p.row(560,"Paired phones","Reconnect",()->open(p,ui,Page.RESUME));
            else p.mid("Pair once per friend. Both can keep hosting.",180,584,14,p.sub);
        }
    }
}
