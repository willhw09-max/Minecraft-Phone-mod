package dev.pocket;
import java.net.URI;
import java.nio.file.*;
import java.util.concurrent.*;
import static dev.pocket.DiscordLink.*;

/** No network action on Wi-Fi entry, agreement or server invite display. */
final class DiscordLinkScreen {
    static final URI INVITE=URI.create("https://discord.gg/QwmKujGrPa");
    static final URI CHANNEL=URI.create("https://discord.com/channels/1587566354083487817/1587929231143477308");
    private static final int INDIGO=0x5155cc,GRAY=0x596779,TEAL=0x11735d;
    interface Connector { void connect(Phone phone,Verified link); }
    private final URI origin;
    private final DiscordLink test;
    private final Connector connector;
    private record Pending(DiscordLink client,Attempt attempt){}
    private Pending pending;
    private Review review;
    private long allowAt;
    private String note="";
    private CompletableFuture<?> job;
    private boolean committing;
    private boolean known,checked,returning,forgetting;
    private Path hint;
    DiscordLinkScreen(URI origin){
        this.origin=origin;test=null;
        connector=(p,v)->p.net.connectVerified(p.album.dir.resolve("cloud-device"),v);
    }
    DiscordLinkScreen(DiscordLink test,Connector connector){
        origin=null;this.test=test;this.connector=connector;
    }
    void close(){
        var old=job;
        if(old!=null&&!committing)old.thenAccept(result->{if(result instanceof Pending x)discard(x);});
        if(!committing&&pending!=null)discard(pending);
        job=null;pending=null;review=null;note="";allowAt=0;committing=false;
        checked=known=returning=forgetting=false;hint=null;
    }
    private static void discard(Pending x){
        CompletableFuture.runAsync(()->{try{x.client.cancel(x.attempt);}catch(Exception ignored){}});
    }
    private boolean ready(Phone p){
        return p.focused&&p.page.equals("Wi-Fi")&&!p.privacy.paused()&&!p.net.online&&!p.net.cloudMode&&p.net.status.equals("Offline")
            &&!p.net.incoming&&!p.alarm&&!p.shell.guarded(p)&&!p.links.visible()
            &&p.networkUI.available()&&job==null;
    }
    private void request(Callable<Object> step){
        note="";
        job=CompletableFuture.supplyAsync(()->{
            try{return step.call();}catch(Exception ex){throw new CompletionException(ex);}
        });
    }
    private DiscordLink client(Path root,String name)throws Exception{
        return test!=null?test:DiscordLink.service(origin,DiscordDevice.load(root,origin,name));
    }
    // A zero-byte hint selects the UI only. The server requires the protected
    // credential, an approved Discord binding and unexpired device trust.
    private static void remember(Path path,boolean keep){
        try{
            if(path==null||!Files.isDirectory(path.getParent(),LinkOption.NOFOLLOW_LINKS))return;
            if(keep)Files.createFile(path);
            else if(Files.isRegularFile(path,LinkOption.NOFOLLOW_LINKS))Files.deleteIfExists(path);
        }catch(java.io.IOException ignored){}
    }
    private Pending start(Path root,String name)throws Exception{
        var client=client(root,name);
        return new Pending(client,client.start(client.options(),Route.DISCORD));
    }
    private boolean update(Phone p,Runnable back){
        if(job!=null&&job.isDone()){
            if(!p.focused||p.shell.guarded(p)||p.alarm||p.net.incoming||p.links.visible())return false;
            var completed=job;job=null;
            try{
                Object value=completed.join();
                if(Boolean.TRUE.equals(value)){close();note="Signed out. Your number is saved.";}
                else if(value instanceof Pending x)pending=x;
                else if(value instanceof Review r){review=r;allowAt=System.nanoTime()+900_000_000L;}
                else if(value instanceof Verified v){
                    if(!committing||!ready(p)){close();return false;}
                    back.run();connector.connect(p,v);
                    return true;
                }else note="Approve the request in Discord first.";
            }catch(CompletionException ex){
                int code=ex.getCause() instanceof Problem problem?problem.status:503;
                boolean expired=returning&&code==403;
                if(expired)remember(hint,false);
                if(committing||code==410||code==404||code==403)close();
                note=expired?"Sign in with Discord again.":switch(code){
                    case 404 -> "Cloud is unavailable. Try again later.";
                    case 410 -> "Code expired. Get a new one.";
                    case 423 -> "New numbers are paused.";
                    case 428 -> "Original account needs owner review.";
                    case 403 -> "Sign in with Discord again.";
                    case 409 -> "Check your account or pending link.";
                    case 429 -> "Too many tries. Please wait a minute.";
                    default -> "Couldn’t reach Pocket. Try again.";
                };
            }finally{committing=false;}
        }
        if(pending!=null&&pending.attempt.remaining()==0&&job==null){close();note="Code expired. Get a new one.";}
        return false;
    }
    void draw(Phone p,Runnable back){
        if(update(p,back))return;
        if(!checked){
            checked=true;
            hint=p.album.dir.resolve("cloud-device").resolve("remember-"+Wire.key("discord-only-2/"+origin+"/"+p.net.me).substring(0,32));
            known=Files.isRegularFile(hint,LinkOption.NOFOLLOW_LINKS);
        }
        p.rect(15,165,330,413,21,p.tile);
        p.mid("POCKET CLOUD",180,195,-12,p.accent);
        if(job!=null){
            p.mid(forgetting?"Signing out…":returning?"Connecting…":committing?"Verifying your phone…":pending==null?"Getting a code…":"Checking approval…",180,317,-19,p.ink);
            if(!committing)p.button("Cancel",31,482,298,44,GRAY,back);
            return;
        }
        var x=pending;
        if(x==null&&known){
            p.mid("Welcome back",180,244,-23,p.ink);
            p.mid("Use your saved Discord sign-in",180,281,15,p.sub);
            p.mid("and keep your number.",180,303,15,p.sub);
            p.button("Connect",31,339,298,44,TEAL,()->{
                if(!ready(p))return;
                Path root=p.album.dir;String name=p.net.me;
                committing=returning=true;
                request(()->client(root,name).reconnect());
            });
            p.button("Sign out on this device",31,408,298,44,INDIGO,()->{
                if(!ready(p))return;
                Path root=p.album.dir,marker=hint;String name=p.net.me;
                committing=forgetting=true;
                request(()->{client(root,name).forget();remember(marker,false);return true;});
            });
            p.button("Stay offline",31,482,298,44,GRAY,back);
        }else if(x==null){
            p.mid("Verify with Discord",180,236,-22,p.ink);
            p.mid("Join Files Pocket Phone to get started.",180,270,15,p.sub);
            p.button("Join Discord",31,297,298,45,INDIGO,()->{if(ready(p))p.links.open(p,INVITE);});
            p.mid("discord.gg/QwmKujGrPa",180,365,14,p.sub);
            p.mid("Already a member?",180,403,-15,p.ink);
            p.button("Get a code",31,422,298,44,TEAL,()->{
                if(!ready(p)||pending!=null)return;
                Path root=p.album.dir;String name=p.net.me;
                request(()->start(root,name));
            });
            p.button("Stay offline",31,482,298,44,GRAY,back);
        }else if(review==null){
            Attempt a=x.attempt;
            p.mid("Run /pocket link",180,233,-21,p.ink);
            p.mid("Enter this code in the private form.",180,267,15,p.sub);
            p.mid(a.code,180,304,-24,p.ink);
            p.mid("Never post this code in chat.",180,334,-14,p.ink);
            p.mid("Match   "+a.phrase+"   ·   "+a.remaining()+"s",180,361,-15,p.accent);
            p.button("Open #verify-pocket",31,377,298,42,INDIGO,()->{
                if(ready(p)&&pending==x&&a.remaining()>0)p.links.open(p,CHANNEL);
            });
            p.button("Check approval",31,429,298,42,TEAL,()->{
                if(ready(p)&&pending==x&&review==null)request(()->x.client.status(a));
            });
            p.button("Cancel",31,482,298,44,GRAY,back);
        }else{
            Review r=review;
            p.mid("Is this you?",180,237,-22,p.ink);
            if(r.account.startsWith("@")){
                int split=r.account.indexOf(' ');
                String handle=r.account.substring(0,split);
                if(p.width(handle,-16)>294){
                    p.mid(handle.substring(0,17),180,267,-14,p.ink);
                    p.mid(handle.substring(17),180,285,-14,p.ink);
                }else p.mid(handle,180,272,-16,p.ink);
                p.mid("Discord ID ends in "+r.account.substring(split+2,r.account.length()-1),180,305,14,p.sub);
            }else p.mid(r.account,180,282,-16,p.ink);
            p.mid("Match   "+x.attempt.phrase,180,340,-20,p.accent);
            p.mid("Only approve if both codes match.",180,372,15,p.ink);
            p.mid(switch(r.action){
                case CREATE -> "Create a new Pocket number.";
                case RESTORE -> "Your old phone will disconnect.";
                case RESUME -> "You’ll get your previous number back.";
                case ATTACH -> "Keep this phone’s number.";
            },180,398,14,p.sub);
            boolean enabled=System.nanoTime()>=allowAt;
            p.button(r.action==Action.RESTORE?"Restore & connect":"Verify & connect",31,429,298,42,enabled?TEAL:GRAY,()->{
                if(enabled&&ready(p)&&pending==x&&review==r&&x.attempt.remaining()>0){
                    Path marker=hint;
                    committing=true;request(()->{
                        Verified v=x.client.confirm(x.attempt,r);remember(marker,true);return v;
                    });
                }
            });
            p.button("Cancel",31,482,298,44,GRAY,back);
        }
        if(!note.isEmpty())p.mid(p.fit(note,308,13),180,551,13,p.sub);
    }
    static void connected(Phone p,Runnable back){
        p.rect(15,165,330,374,21,p.tile);
        p.mid("POCKET CLOUD",180,197,-12,p.accent);
        boolean online=p.net.online;
        p.mid(online?"You’re connected":"Discord verified",180,online?232:250,-22,p.ink);
        p.mid(online?Phone.formatNumber(p.net.number):"Pocket Cloud",180,online?271:307,-24,online?TEAL:p.ink);
        p.mid(online?"Your Pocket number":p.fit(p.net.status,298,14),180,online?301:352,14,p.sub);
        if(online){
            p.rect(31,329,298,48,12,p.paper);
            p.text(AllowanceUI.PAGE,43,353,-15,p.ink);
            p.right(AllowanceUI.summary(p)+"  ›",316,353,14,p.accent);
            p.hit(31,329,298,48,()->p.open(AllowanceUI.PAGE));
        }
        if(online)p.button("Contacts",31,399,298,44,INDIGO,()->p.open("Contacts"));
        p.button("Disconnect",31,458,298,44,GRAY,()->{p.net.disconnect();back.run();});
    }
}
