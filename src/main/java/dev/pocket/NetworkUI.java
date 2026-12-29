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

/** Private LAN setup. Only explicit button actions enumerate interfaces, access the clipboard or connect. */
final class NetworkUI implements AutoCloseable {
    private enum Job { NONE, ADDRESSES, START, INVITE, STOP }
    private final ExecutorService worker=Executors.newSingleThreadExecutor(
            Thread.ofVirtual().name("Pocket LAN setup").factory());
    private final ArrayDeque<Consumer<Phone>> replies=new ArrayDeque<>();
    private PrivateHost server; // Owned exclusively by the serial worker.
    private Future<?> operation;
    private volatile long generation;
    private boolean closed,hostTab,hosting;
    private Job busy=Job.NONE;
    private List<String> addresses=List.of();
    private int selected;
    private String endpoint="",guest="",message="";
    private PrivateHost.Invite review;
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
        review=null;guest="";expires=0;
    }
    void tick(Phone p){
        if(closed)return;
        if(!p.page.equals("Wi-Fi")||!p.focused||p.net.incoming||p.alarm){
            clearReview();
            copyConsent=0;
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
        clearReview();
        message="";
        endpoint=invite.host()+":"+invite.port();
        p.input="";
        p.inputs.remove("token");
        p.net.connect(invite.host(),invite.port(),invite.token(),invite.pin());
    }
    private void paste(Phone p){
        if(closed||hosting||busy!=Job.NONE||connected(p))return;
        clearReview();
        message="";
        try{
            review=PrivateHost.parse(p.clipboard.get(),p.net.me);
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
        boolean stopping=hosting||busy==Job.START||busy==Job.STOP;
        invalidate();
        clearReview();
        copyConsent=0;
        hosting=hostTab=false;
        endpoint=message="";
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
        closed=true;
        invalidate();clearReview();copyConsent=0;
        worker.execute(this::stopServer);
        worker.shutdown();
    }

    void draw(Phone p){
        p.title("Wi-Fi");
        account(p);
        p.row(164,"Windows Wi-Fi","Open settings",()->p.openWifi.run());
        if(busy==Job.STOP||busy==Job.START)starting(p);
        else if(review!=null)confirmJoin(p);
        else if(hosting)hosted(p);
        else if(connected(p))connectedCard(p);
        else choose(p);
        if(!message.isEmpty())p.mid(p.fit(message,322,13),180,539,13,p.sub);
        if(busy==Job.NONE&&review==null&&guest.isEmpty())
            p.row(563,"Advanced","Manual relay",()->p.open("Network"));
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
        String state=p.net.online?"Connected":hosting?"Hosting":connected(p)?"Relay":"Offline";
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
            p.button("Paste invite",30,407,300,43,BLUE,()->paste(p));
            p.mid("Use a private invite for your exact username.",180,472,13,p.sub);
            p.mid("Clipboard history may keep a copy.",180,491,13,p.sub);
        }else{
            p.text("Private LAN address",31,310,-17,p.ink);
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
            p.text("Guests may see your IP address.",31,442,14,p.sub);
            if(!addresses.isEmpty()&&busy==Job.NONE)
                p.button("Start hosting",30,459,300,43,BLUE,()->start(p));
            else p.mid("Select an address to host",180,480,-14,p.sub);
        }
    }
    private static void pair(Phone p,String label,String value,int y){
        p.text(label,31,y,14,p.sub);
        p.right(p.fit(value,212,-15),329,y,-15,p.ink);
    }
    private void confirmJoin(Phone p){
        p.rect(15,229,330,290,17,p.tile);
        p.text("Review invitation",31,257,-19,p.ink);
        pair(p,"Player",review.name(),300);
        pair(p,"Host",review.host()+":"+review.port(),334);
        String pin=review.pin();
        pair(p,"Host key",pin.substring(0,8)+"…"+pin.substring(pin.length()-8),368);
        p.text("Only join trusted friends. IP may be visible.",31,409,-13,RED);
        p.text("They can read your chats and call data.",31,430,14,p.sub);
        p.button("Cancel",30,458,139,44,0x747480,this::clearReview);
        p.button("Join network",179,458,151,44,BLUE,()->{
            if(review!=null&&System.nanoTime()-expires<0&&!closed&&!connected(p))
                connect(p,review);
        });
    }
    private void starting(Phone p){
        boolean starting=busy==Job.START;
        p.rect(15,229,330,185,17,p.tile);
        p.mid(starting?"Starting your network…":"Stopping the network…",180,269,-18,p.ink);
        p.mid(starting?"Preparing a private LAN connection.":"Closing guest connections.",180,305,14,p.sub);
        if(starting)p.button("Cancel",30,347,300,44,0x747480,()->disconnect(p));
    }
    private void hosted(Phone p){
        p.rect(15,229,330,289,17,p.tile);
        pair(p,"Hosting",endpoint,255);
        p.rect(30,278,300,1,0,p.line);
        if(!guest.isEmpty()){
            p.mid("Invite "+guest+"?",180,309,-17,p.ink);
            p.mid("A new invite replaces their previous code.",180,341,14,p.sub);
            p.mid("Anyone with the code can sign in as them.",180,363,14,p.sub);
            p.mid("Only invite trusted friends; your IP is visible.",180,385,-13,RED);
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
        p.mid("Only invite trusted friends; your IP may be visible.",180,435,-12,RED);
        p.mid(p.net.online?"Keep Minecraft open for guests.":p.fit(p.net.status,296,13),180,454,12,p.sub);
        p.mid("Stop hosting for everyone",180,485,-15,RED);
        p.hit(16,461,328,50,()->disconnect(p));
    }
    private void connectedCard(Phone p){
        p.rect(15,229,330,251,17,p.tile);
        p.text(p.net.online?"Connected to Pocket":"Relay status",31,258,-18,p.ink);
        pair(p,"Host",endpoint.isEmpty()?p.get("host"):endpoint,303);
        p.mid(p.fit(p.net.status,298,14),180,342,14,p.sub);
        p.mid("The host can read chats and call data.",180,369,14,p.sub);
        p.mid("The host may see your IP address.",180,390,-13,RED);
        p.button("Disconnect",30,414,300,44,RED,()->disconnect(p));
    }
}
