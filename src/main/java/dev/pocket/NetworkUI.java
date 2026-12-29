package dev.pocket;

import java.awt.BasicStroke;
import java.awt.Color;
import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.function.Consumer;
import static dev.pocket.Display.*;

/** Private LAN setup. Only explicit user actions or a saved startup preference can start hosting. */
final class NetworkUI implements AutoCloseable {
    private enum Job { NONE, ADDRESSES, START, INVITE, STOP, SAVE, LOAD, FORGET }
    private final ExecutorService worker=Executors.newSingleThreadExecutor(
            Thread.ofVirtual().name("Pocket LAN setup").factory());
    private final ArrayDeque<Consumer<Phone>> replies=new ArrayDeque<>();
    private volatile PrivateHost server; // Started and closed by the serial worker.
    final PairSetup pairs=new PairSetup();
    boolean legacy;
    private boolean autoChecked;
    private PeerHub.Ask announced;
    PeerHub hub(){PrivateHost s=server;return hosting&&s!=null?s.pairs():null;}
    boolean hosting(){return hosting;}
    String address(){return hosting?endpoint.split(":")[0]:"";}
    boolean available(){return !closed&&busy==Job.NONE;}
    String issue(){return message;}
    void showLegacy(){if(available()){legacy=true;message="";pairs.leave();}}
    void exit(){leave();pairs.leave();legacy=false;}
    void scanPairs(Phone p){
        if(!available()||!inView(p))return;
        message="";
        if(hosting){pairs.addresses(List.of(address()));return;}
        busy=Job.ADDRESSES;long ticket=++generation;
        operation=worker.submit(()->{
            List<String> choices;
            try{choices=List.copyOf(PrivateHost.addresses());}
            catch(RuntimeException ex){choices=List.of();}
            var result=choices;
            post(ticket,phone->{if(inView(phone)&&!legacy)pairs.addresses(result);});
        });
    }
    void startPairs(Phone p,String address,boolean remember,boolean startup){
        if(!available()||!startup&&!inView(p)||!hosting&&connected(p)||hub()!=null)return;
        String name=p.net.me;
        if(!Wire.name(name)){message="Check your Minecraft name";pairs.failed();return;}
        Path directory=p.album.dir.resolve("private-host");
        message="";busy=Job.START;long ticket=++generation;
        boolean existing=hosting;
        operation=worker.submit(()->{
            try{
                if(ticket!=generation)return;
                if(!existing)server=PrivateHost.start(directory,name,address);
                if(ticket!=generation){stopServer();return;}
                var owner=PrivateHost.parse(server.ownerInvite(),name);
                server.enablePairs();
                if(ticket!=generation){stopServer();return;}
                post(ticket,phone->{
                    if(!existing){clearReview();hosting=true;connect(phone,owner);}
                    phone.album.set(PairSetup.last(phone),address);
                    if(!startup)phone.album.set(PairSetup.key(phone),remember?address:"");
                    pairs.started();
                });
            }catch(Exception ex){
                if(!existing)stopServer();
                post(ticket,phone->{
                    pairs.failed();message=startup?"Saved network unavailable. Set up again.":"Could not start. Check network or name.";
                });
            }
        });
    }
    void forgetPair(Phone p,RelayPairs.Friend f){
        PeerHub hub=hub();
        if(hub==null||!inView(p)||!available())return;
        busy=Job.FORGET;long ticket=++generation;
        operation=worker.submit(()->{
            try{hub.remove(f);post(ticket,phone->message="Removed "+f.name());}
            catch(Exception ex){post(ticket,phone->message="Could not remove phone");}
        });
    }
    private Future<?> operation;
    private volatile long generation;
    private boolean closed,hostTab,hosting;
    private Job busy=Job.NONE;
    private List<String> addresses=List.of();
    private int selected;
    private String endpoint="",guest="",message="";
    private PrivateHost.Invite review;
    private boolean remote,fromSaved,saved,currentSaved,showPin,confirmStop;
    private String hostPin="";
    private PrivateHost.Invite entered;
    private long joinedEpoch;
    private Future<Boolean> savedCheck;
    private boolean checked;
    private Job prompt=Job.NONE;
    private static boolean inView(Phone p){
        return p.page.equals("Wi-Fi")&&p.focused&&!p.net.incoming&&!p.alarm;
    }
    private long expires,copyConsent;

    private void post(long ticket,Consumer<Phone> completion){
        synchronized(replies){
            if(ticket==generation&&!closed)replies.addLast(completion);
        }
    }
    private void invalidate(){
        synchronized(replies){generation++;replies.clear();}
        if(operation!=null&&(busy==Job.ADDRESSES||busy==Job.START))operation.cancel(true);
        operation=null;
        busy=Job.NONE;
    }
    private void clearReview(){
        review=null;remote=fromSaved=showPin=confirmStop=false;guest="";expires=0;prompt=Job.NONE;
    }
    void leave(){
        if(busy==Job.LOAD)invalidate();
        clearReview();copyConsent=0;
    }
    boolean back(){
        if(!legacy)return pairs.back();
        if(busy==Job.LOAD||prompt!=Job.NONE||review!=null||!guest.isEmpty()||showPin||confirmStop){
            leave();return true;
        }
        legacy=false;return true;
    }
    void tick(Phone p){
        if(closed)return;
        if(!autoChecked){
            autoChecked=true;
            String savedAddress=p.album.get(PairSetup.key(p),"");
            if(!savedAddress.isEmpty()&&!connected(p)&&!hosting&&available())startPairs(p,savedAddress,true,true);
        }
        if(entered!=null&&(joinedEpoch!=p.net.accountEpoch||!connected(p))){entered=null;currentSaved=false;}
        if(!inView(p)){
            leave();
        }else if(expires!=0&&System.nanoTime()-expires>=0){
            clearReview();
            message="Review expired. Try again.";
        }
        Consumer<Phone> reply;
        synchronized(replies){reply=replies.pollFirst();}
        if(reply!=null){
            operation=null;
            busy=Job.NONE;
            reply.accept(p);
        }
        PeerHub hub=hub();
        PeerHub.Ask invite=hub==null?null:hub.request();
        if(invite!=announced){
            announced=invite;
            if(invite!=null&&(!inView(p)||legacy)&&!p.quiet())p.notify("","New pairing request. Review in Wi-Fi.","Wi-Fi");
        }
        pairs.tick(p,this,inView(p)&&!legacy);
    }
    private void checkDisk(Phone p){
        if(closed||checked||!SavedRelay.supported())return;
        if(savedCheck==null){
            Path base=p.album.dir;String player=p.net.me;
            savedCheck=worker.submit(()->SavedRelay.exists(base,player));
        }
        if(savedCheck.isDone()){
            try{saved=savedCheck.resultNow();}catch(IllegalStateException failure){saved=false;}
            checked=true;savedCheck=null;
        }
    }
    private void ask(Phone p,Job next){
        if(closed||!inView(p)||busy!=Job.NONE)return;
        prompt=next;message="";expires=System.nanoTime()+60_000_000_000L;
    }
    private void disk(Phone p,Job job){
        if(closed||!inView(p)||busy!=Job.NONE||!SavedRelay.supported())return;
        if(job!=Job.LOAD&&(job!=prompt||expires==0||System.nanoTime()-expires>=0))return;
        if(job==Job.LOAD&&(connected(p)||!saved||hosting))return;
        if(job==Job.SAVE&&(entered==null||joinedEpoch!=p.net.accountEpoch||!p.net.online))return;
        if(job==Job.FORGET&&!saved)return;
        clearReview();message="";
        Path base=p.album.dir;String player=p.net.me;
        PrivateHost.Invite target=entered;
        busy=job;
        long ticket=++generation;
        operation=worker.submit(()->{
            try{
                if(ticket!=generation)return;
                if(job==Job.LOAD){
                    var value=SavedRelay.load(base,player);
                    post(ticket,phone->{
                        if(!inView(phone)||connected(phone))return;
                        review=value;fromSaved=remote=true;
                        expires=System.nanoTime()+60_000_000_000L;
                    });
                }else{
                    if(job==Job.SAVE)SavedRelay.save(base,player,target);
                    else SavedRelay.forget(base,player);
                    post(ticket,phone->{
                        saved=currentSaved=job==Job.SAVE;
                        message=saved?"Saved for this Windows account.":"Forgot the saved invite.";
                    });
                }
            }catch(IOException|RuntimeException ex){
                post(ticket,phone->{
                    message=job==Job.LOAD?"Unable to open. Paste a new invite.":job==Job.SAVE?"Could not save this invite.":"Could not remove this invite.";
                    checked=false;savedCheck=null;
                });
            }
        });
    }
    private void scan(){
        if(closed||busy!=Job.NONE||hosting)return;
        hostTab=true;
        message="";
        String previous=addresses.isEmpty()?"":addresses.get(selected);
        busy=Job.ADDRESSES;
        long ticket=++generation;
        operation=worker.submit(()->{
            List<String> available;
            try{available=List.copyOf(PrivateHost.addresses());}
            catch(RuntimeException ex){available=List.of();}
            List<String> found=available;
            post(ticket,p->{
                addresses=found;
                selected=Math.max(0,found.indexOf(previous));
                if(found.isEmpty())message="Join a private network and refresh.";
            });
        });
    }
    private void stopServer(){
        PrivateHost old=server;
        server=null;
        if(old!=null)old.close();
    }
    private void start(Phone p){
        if(closed||busy!=Job.NONE||hosting||addresses.isEmpty()||connected(p))return;
        String name=p.net.me,address=addresses.get(selected);
        if(!Wire.name(name)){message="Use a valid Minecraft username.";return;}
        Path directory=p.album.dir.resolve("private-host");
        message="";
        busy=Job.START;
        long ticket=++generation;
        operation=worker.submit(()->{
            try{
                if(ticket!=generation)return;
                server=PrivateHost.start(directory,name,address);
                if(ticket!=generation){stopServer();return;}
                var owner=PrivateHost.parse(server.ownerInvite(),name);
                post(ticket,phone->{
                    hosting=true;
                    connect(phone,owner);
                });
            }catch(Exception ex){
                stopServer();
                post(ticket,phone->message="Host unavailable. Refresh or try Advanced.");
            }
        });
    }
    private static boolean connected(Phone p){
        return p.net.online||!"Offline".equals(p.net.status);
    }
    private void connect(Phone p,PrivateHost.Invite invite){
        entered=remote?invite:null;
        currentSaved=fromSaved;
        clearReview();
        message="";
        endpoint=invite.host()+":"+invite.port();
        hostPin=hosting?invite.pin():"";
        p.input="";
        p.inputs.remove("token");
        p.net.connect(invite.host(),invite.port(),invite.token(),invite.pin());
        joinedEpoch=p.net.accountEpoch;
    }
    private void paste(Phone p){
        if(closed||hosting||busy!=Job.NONE||connected(p)||!inView(p))return;
        clearReview();
        message="";
        try{
            String code=p.clipboard.get();
            if(code!=null&&code.strip().startsWith("pocket-tls1|")){
                var parsed=RelayInvite.parse(code,p.net.me);
                review=new PrivateHost.Invite(parsed.host(),parsed.port(),parsed.name(),parsed.token(),parsed.pin());
                remote=true;
            }else review=PrivateHost.parse(code,p.net.me);
            expires=System.nanoTime()+60_000_000_000L;
        }catch(IOException ex){
            message="Use a valid invite for "+p.net.me+".";
        }catch(RuntimeException ex){message="Clipboard unavailable. Try again.";}
    }
    private void reviewGuest(Phone p){
        if(closed||!hosting||busy!=Job.NONE)return;
        String name=p.get("guest");
        if(!Wire.name(name)||name.equalsIgnoreCase(p.net.me)){
            message="Enter another player's exact username.";return;
        }
        p.input="";
        message="";
        guest=name;
        expires=System.nanoTime()+60_000_000_000L;
    }
    private void issue(Phone p){
        if(closed||!hosting||busy!=Job.NONE||guest.isEmpty()||System.nanoTime()-expires>=0)return;
        String name=guest;
        clearReview();
        busy=Job.INVITE;
        long ticket=++generation;
        copyConsent=ticket;
        operation=worker.submit(()->{
            try{
                if(ticket!=generation)return;
                String invite=server.invite(name);
                post(ticket,phone->{
                    if(copyConsent!=ticket){
                        message="Invite not copied. Create another.";return;
                    }
                    copyConsent=0;
                    try{
                        phone.copy.accept(invite);
                        message="Copied for "+name+". Send it privately.";
                        phone.inputs.remove("guest");
                    }catch(RuntimeException ex){message="Copy failed. Create a new invite.";}
                });
            }catch(IOException|RuntimeException ex){
                post(ticket,phone->{
                    copyConsent=0;
                    message="Cannot invite. Check the name or sign out.";
                });
            }
        });
    }
    void disconnect(Phone p){
        if(!p.album.get(PairSetup.key(p),"").isEmpty())p.album.set(PairSetup.key(p),"");
        pairs.leave();announced=null;
        boolean stopping=hosting||busy==Job.START||busy==Job.STOP;
        invalidate();
        clearReview();
        copyConsent=0;
        hosting=hostTab=false;entered=null;currentSaved=false;checked=false;savedCheck=null;
        endpoint=message=hostPin="";
        addresses=List.of();selected=0;
        if(p.input.equals("guest"))p.input="";
        p.inputs.remove("guest");
        p.net.disconnect();
        if(stopping&&!closed){
            busy=Job.STOP;
            long ticket=generation;
            worker.execute(()->{
                try{stopServer();}
                finally{post(ticket,phone->message="Hosting stopped.");}
            });
        }
    }
    @Override public void close(){
        if(closed)return;
        closed=true;entered=null;pairs.leave();
        invalidate();clearReview();copyConsent=0;
        worker.execute(this::stopServer);
        worker.shutdown();
    }

    void draw(Phone p){
        checkDisk(p);
        p.title("Wi-Fi");
        account(p);
        if(!legacy){pairs.draw(p,this);return;}
        p.row(164,"Windows Wi-Fi","Open settings",()->p.openWifi.run());
        if(busy==Job.STOP||busy==Job.START)starting(p);
        else if(busy==Job.LOAD||busy==Job.SAVE||busy==Job.FORGET){
            p.mid(busy==Job.LOAD?"Opening saved invite…":busy==Job.SAVE?"Saving invite…":"Removing invite…",180,329,-16,p.ink);
        }
        else if(prompt!=Job.NONE)confirmDisk(p);
        else if(review!=null)confirmJoin(p);
        else if(hosting)hosted(p);
        else if(connected(p))connectedCard(p);
        else choose(p);
        if(!message.isEmpty())p.mid(p.fit(message,322,13),180,539,13,p.sub);
        if(busy==Job.NONE&&review==null&&guest.isEmpty()&&prompt==Job.NONE&&!showPin&&!confirmStop){
            if(hosting)p.row(563,"Host fingerprint","Compare",()->{showPin=true;p.input="";message="";});
            else p.row(563,"Advanced","Manual relay",()->p.open("Network"));
        }
    }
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
        p.text(digits.length()==7?"My number  "+Phone.formatNumber(digits):"Pocket network",79,130,14,p.sub);
        if(digits.length()==7){
            p.right("Copy",328,130,-13,p.accent);
            p.hit(243,115,100,36,()->{if(digits.equals(p.net.number))p.copyNumber();});
        }
        String state=p.net.online?(hub()!=null?"Paired mode":"Connected"):hosting?"Hosting":connected(p)?"Relay":"Offline";
        int color=p.net.online?0x138d55:p.sub;
        int width=p.width(state,-12)+18;
        p.tint(331-width,95,width,24,12,color,29);
        p.mid(state,331-width/2,107,-12,color);
    }
    private void choose(Phone p){
        p.rect(15,229,330,40,13,p.line);
        p.rect(hostTab?180:18,232,162,34,10,p.tile);
        p.mid("Join",97,249,-15,hostTab?p.sub:p.ink);
        p.mid("Host",262,249,-15,hostTab?p.ink:p.sub);
        p.hit(15,229,165,40,()->{
            if(busy==Job.ADDRESSES)invalidate();
            hostTab=false;message="";
        });
        p.hit(180,229,165,40,()->{if(!hostTab)scan();});
        p.rect(15,284,330,232,17,p.tile);
        if(!hostTab){
            p.text("Join a private network",31,310,-18,p.ink);
            p.text("Only join relays run by trusted friends.",31,340,-14,RED);
            p.text("The host may see your IP address.",31,361,14,p.sub);
            p.text("The host can read chats and call data.",31,382,14,p.sub);
            p.button("Paste invite",30,401,300,43,BLUE,()->paste(p));
            if(saved){
                p.button("Saved network",30,451,203,39,0x167956,()->disk(p,Job.LOAD));
                p.mid("Forget",284,470,-14,RED);
                p.hit(239,450,94,41,()->ask(p,Job.FORGET));
            }else p.mid("Use an invite for your exact player name.",180,473,13,p.sub);
            p.mid("Clipboard history may keep a copy.",180,503,12,p.sub);
        }else{
            boolean vpn=!addresses.isEmpty()&&PrivateHost.overlay(addresses.get(selected));
            p.text(vpn?"Private VPN address":"LAN or private VPN",31,310,-17,p.ink);
            p.right("Refresh",329,310,-14,p.accent);
            p.hit(249,286,94,45,this::scan);
            p.rect(29,333,302,44,12,p.paper);
            if(busy==Job.ADDRESSES)p.mid("Finding local addresses…",180,355,15,p.sub);
            else if(addresses.isEmpty())p.mid("No private IPv4 address",180,355,15,p.sub);
            else{
                p.mid(addresses.get(selected),180,355,-17,p.ink);
                if(addresses.size()>1){
                    p.mid("‹",52,353,-24,p.accent);p.mid("›",308,353,-24,p.accent);
                    p.hit(28,333,62,44,()->selected=Math.floorMod(selected-1,addresses.size()));
                    p.hit(270,333,62,44,()->selected=(selected+1)%addresses.size());
                }
            }
            p.text("Only invite trusted friends.",31,400,-14,RED);
            p.text("The host can read messages and call data.",31,421,14,p.sub);
            p.text(vpn?"Use only your trusted VPN adapter.":"Guests may see your IP address.",31,442,14,p.sub);
            if(!addresses.isEmpty()&&busy==Job.NONE)
                p.button(vpn?"Host on private VPN":"Start hosting",30,459,300,43,BLUE,()->start(p));
            else p.mid("Select an address to host",180,480,-14,p.sub);
        }
    }
    private static void pair(Phone p,String label,String value,int y){
        p.text(label,31,y,14,p.sub);
        p.right(p.fit(value,212,-15),329,y,-15,p.ink);
    }
    private void confirmDisk(Phone p){
        boolean write=prompt==Job.SAVE;
        p.rect(15,229,330,290,17,p.tile);
        p.text(write?(saved?"Replace saved invite?":"Save this invite?"):"Forget saved invite?",31,259,-18,p.ink);
        p.mid(write?"One saved network per profile and player.":"The local invite will be removed.",180,300,14,p.ink);
        p.mid(write?"Protected by your Windows account.":"Your relay account will stay active.",180,327,14,p.ink);
        p.mid(write?"Anyone using this Windows sign-in":"You will need the original invite",180,367,14,p.sub);
        p.mid(write?"could reconnect as you.":"to sign in again.",180,387,14,p.sub);
        p.mid(write?"Only save on a private PC.":"This won't revoke a shared invite.",180,420,-13,RED);
        Job action=prompt;
        p.button("Cancel",30,458,139,44,0x747480,this::clearReview);
        p.button(write?"Save":"Forget",179,458,151,44,write?BLUE:RED,()->disk(p,action));
    }
    private void confirmJoin(Phone p){
        p.rect(15,229,330,290,17,p.tile);
        p.text(fromSaved?"Review saved network":remote?"Review internet relay":PrivateHost.overlay(review.host())?"Review VPN invitation":"Review LAN invitation",31,253,-18,p.ink);
        pair(p,"Player",review.name(),284);
        if(remote){
            String host=review.host()+":"+review.port();
            int split=Math.min(29,host.length());
            while(split>1&&p.width(host.substring(0,split),-13)>296)split--;
            p.text(host.substring(0,split),31,307,-13,p.ink);
            p.text(host.substring(split),31,323,-12,p.ink);
        }else pair(p,"Host",review.host()+":"+review.port(),312);
        p.text("Verify the host certificate with your friend",31,345,13,p.sub);
        fingerprint(p,review.pin(),368);
        p.text("Only join trusted friends. IP may be visible.",31,411,-13,RED);
        p.text("They can read your chats and call data.",31,432,14,p.sub);
        p.button("Cancel",30,458,139,44,0x747480,this::clearReview);
        p.button("Join network",179,458,151,44,BLUE,()->{
            if(review!=null&&inView(p)&&System.nanoTime()-expires<0&&!closed&&!connected(p))
                connect(p,review);
        });
    }
    static void fingerprint(Phone p,String pin,int y){
        String digits=pin.toUpperCase(java.util.Locale.ROOT);
        for(int i=0;i<8;i++)p.mid(digits.substring(i*8,i*8+8),67+(i%4)*75,y+(i/4)*18,-11,p.ink);
    }
    private void starting(Phone p){
        boolean starting=busy==Job.START;
        p.rect(15,229,330,185,17,p.tile);
        p.mid(starting?"Starting your network…":"Stopping the network…",180,269,-18,p.ink);
        p.mid(starting?"Preparing a private connection.":"Closing guest connections.",180,305,14,p.sub);
        if(starting)p.button("Cancel",30,347,300,44,0x747480,()->disconnect(p));
    }
    private void hosted(Phone p){
        p.rect(15,229,330,289,17,p.tile);
        pair(p,"Hosting",endpoint,255);
        p.rect(30,278,300,1,0,p.line);
        if(showPin){
            p.mid("Host fingerprint",180,308,-18,p.ink);
            fingerprint(p,hostPin,345);
            p.mid("Compare all eight groups with your friend",180,400,14,p.sub);
            p.mid("before they join this network.",180,419,14,p.sub);
            p.button("Done",30,452,300,43,BLUE,this::clearReview);
            return;
        }
        if(confirmStop){
            p.mid("Stop hosting?",180,319,-18,p.ink);
            p.mid("All guests will be disconnected.",180,355,14,p.sub);
            p.mid("Restarting requires new invites.",180,378,14,p.sub);
            p.button("Cancel",30,435,138,44,0x747480,this::clearReview);
            p.button("Stop hosting",178,435,152,44,RED,()->{if(confirmStop&&hosting&&inView(p))disconnect(p);});
            return;
        }
        if(!guest.isEmpty()){
            p.mid("Invite "+guest+"?",180,309,-17,p.ink);
            p.mid("A new invite replaces their previous code.",180,341,14,p.sub);
            p.mid("Anyone with the code can sign in as them.",180,363,14,p.sub);
            p.mid("Invite trusted friends. Your IP is visible.",180,385,-13,RED);
            p.button("Cancel",30,414,119,43,0x747480,this::clearReview);
            p.button("Create & copy",159,414,171,43,BLUE,()->issue(p));
            return;
        }
        p.text("Invite a player",31,302,-16,p.ink);
        if(busy==Job.INVITE)p.mid("Creating a private invite…",180,360,15,p.sub);
        else{
            p.field("guest","Exact Minecraft username",30,320,300);
            p.button("Review invite",30,376,300,43,BLUE,()->reviewGuest(p));
        }
        p.mid("Invite trusted friends. Your IP may be visible.",180,435,-12,RED);
        p.mid(p.net.online?"Keep Minecraft open for guests.":p.fit(p.net.status,296,13),180,454,12,p.sub);
        p.mid("Stop hosting for everyone",180,485,-15,RED);
        if(busy==Job.NONE)p.hit(16,461,328,50,()->{confirmStop=true;message="";p.input="";});
    }
    static String[] guidance(String status){
        if(status.startsWith("TLS failed"))return new String[]{"Verify the host key with your friend.","Use a fresh invite if it changed."};
        if(status.startsWith("Invalid account"))return new String[]{"Ask the host for a current invite.","Check your exact player name."};
        if(status.startsWith("Account already"))return new String[]{"This account is already in use.","Sign out on your other device."};
        if(status.startsWith("Relay host not"))return new String[]{"Check the relay name and connection.","The phone will keep trying."};
        if(status.equals("Connecting")||status.equals("Syncing"))return new String[]{"Connecting to your relay…","Keep the host online."};
        return new String[]{"Check the host is still online.","Join the same private LAN or VPN."};
    }
    private void connectedCard(Phone p){
        p.rect(15,229,330,286,17,p.tile);
        p.text(p.net.online?"Connected to Pocket":"Relay status",31,258,-18,p.ink);
        pair(p,"Host",endpoint.isEmpty()?p.get("host"):endpoint,303);
        p.mid(p.fit(p.net.status,298,14),180,337,14,p.sub);
        if(p.net.online){
            p.mid("The host can read chats and call data.",180,364,14,p.sub);
            p.mid("The host may see your IP address.",180,385,-13,RED);
            if(entered!=null&&SavedRelay.supported()&&checked){
                if(currentSaved)p.button("Forget saved invite",30,402,300,41,0x747480,()->ask(p,Job.FORGET));
                else p.button(saved?"Replace saved network":"Save network",30,402,300,41,BLUE,()->ask(p,Job.SAVE));
            }else p.mid("Use Keypad to add contacts by number.",180,420,14,p.ink);
        }else{
            String[] guide=guidance(p.net.status);
            p.mid(guide[0],180,375,-14,p.ink);p.mid(guide[1],180,396,13,p.sub);
        }
        p.button(p.net.online?"Disconnect":"Back to setup",30,456,300,43,RED,()->disconnect(p));
    }
}
