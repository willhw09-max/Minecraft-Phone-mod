package dev.pocket;

import java.awt.image.BufferedImage;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import static dev.pocket.Display.*;

/** Session-only sharing. Never writes posts or positions to the address book. */
final class Circle {
    static final String EDIT="circle.text";
    static final class Post{
        final String id,peer,text;
        final Object binding;
        final long expires;
        final boolean mine,story;
        boolean liked;
        final List<String> comments=new ArrayList<>();
        Post(String id,String peer,String text,long now,boolean mine,boolean story,Object binding){
            this.id=id;this.peer=peer;this.text=text;this.mine=mine;this.story=story;
            this.binding=binding;
            expires=now+(story?86400000L:604800000L);
        }
    }
    record Offer(String id,String peer,String kind,long until,long length,BufferedImage image,Path clip,Object binding){}
    final List<Post> posts=new ArrayList<>();
    long epoch=-1,connection=-1,nextFix,shareUntil,fixUntil;
    int index,page,kind;
    boolean story;
    Post reply;
    String peer="",share="",session="",fix="",card="",owner="";
    Offer incoming,outgoing,watch;
    private Object sharingWith;
    private long nextWatch,watchUntil;
    private boolean requested;
    static String id(){return UUID.randomUUID().toString();}
    static boolean member(Phone p,String name){
        return !name.equals(p.net.me)&&p.net.contacts.contains(name)&&!p.net.blocked.contains(name);
    }
    static boolean connected(Phone p,String name){return p.net.online&&member(p,name)&&p.net.present.contains(name);}
    static boolean online(Phone p,String name){return connected(p,name)&&p.net.mediaReady(name);}
    // A peer starts with an empty private feed after reconnecting.
    static boolean livePost(Phone p,Post post){
        return post.expires>p.now&&member(p,post.peer)&&
                (!p.net.cloudMode||post.binding!=null&&post.binding==p.net.mediaBinding(post.peer));
    }
    // Local transfers use player proximity. Cloud transfers use a verified Pocket contact,
    // never a Minecraft display name, and the invitation belongs to one connection only.
    static boolean eligible(Phone p,String name){
        return online(p,name)&&(p.net.cloudMode||p.photoShare.nearby.get().contains(name));
    }
    static boolean samePeer(Phone p,String name,Object binding){
        return eligible(p,name)&&(!p.net.cloudMode||binding!=null&&binding==p.net.mediaBinding(name));
    }
    static boolean location(String s){return s.matches("XYZ -?[0-9]{1,8}, -?[0-9]{1,8}, -?[0-9]{1,8}");}
    static boolean text(String s){return !s.isBlank()&&s.length()<=180&&s.codePoints().noneMatch(c->Character.isISOControl(c)||Character.getType(c)==Character.FORMAT);}
    boolean current(Phone p){return epoch==p.net.accountEpoch&&connection==p.net.connectionEpoch;}
    boolean valid(Phone p,Offer o){return o!=null&&current(p)&&o.until>p.now&&samePeer(p,o.peer,o.binding);}
    boolean send(Phone p,String name,String op,String id,String data){
        return send(p,name,op,id,data,p.net.mediaBinding(name));
    }
    boolean send(Phone p,String name,String op,String id,String data,Object binding){
        if(!current(p)||!online(p,name))return false;
        String payload="C19:"+op+":"+id+":"+data;
        if(p.net.cloudMode)return p.net.boundMedia(new Wire.P("GAME",name,payload),binding);
        p.net.game(name,payload);return true;
    }
    void clear(Phone p){
        p.inputs.remove(EDIT);if(p.input.equals(EDIT))p.input="";
        peer=card=owner="";page=index=kind=0;story=false;reply=null;
    }
    void stop(Phone p){
        if(!share.isEmpty())send(p,share,"STOP",session,"",sharingWith);
        if(watch!=null)send(p,watch.peer,"STOP",watch.id,"",watch.binding);
        watch=null;share=session=fix="";shareUntil=fixUntil=nextWatch=watchUntil=0;
        sharingWith=null;requested=false;
    }
    void leave(Phone p,String next){
        if(!List.of("Circle","Find My","AirDrop").contains(p.page))return;
        stop(p);clear(p);
        if(outgoing!=null)send(p,outgoing.peer,"STOP",outgoing.id,"",outgoing.binding);
        outgoing=null;
    }
    boolean back(Phone p){
        if(!List.of("Circle","Find My","AirDrop").contains(p.page))return false;
        if(reply!=null||!peer.isEmpty()||!card.isEmpty()||kind>0){clear(p);return true;}
        return false;
    }
    void close(){
        posts.clear();incoming=outgoing=watch=null;share=session=fix="";
        shareUntil=fixUntil=nextWatch=watchUntil=0;sharingWith=null;requested=false;
    }
    void sync(Phone p){
        if(!current(p)){close();clear(p);epoch=p.net.accountEpoch;connection=p.net.connectionEpoch;}
    }
    void tick(Phone p,boolean focus){
        sync(p);
        posts.removeIf(a->!livePost(p,a));
        if(reply!=null&&!posts.contains(reply)||!peer.isEmpty()&&!online(p,peer)||!owner.isEmpty()&&!member(p,owner))clear(p);
        if(!p.net.online&&!posts.isEmpty()){posts.clear();clear(p);}
        if(!valid(p,incoming))incoming=null;
        if(outgoing!=null&&(!focus||p.alarm||p.net.incoming||!valid(p,outgoing))){
            send(p,outgoing.peer,"STOP",outgoing.id,"",outgoing.binding);outgoing=null;
        }
        if(!focus||p.alarm||p.net.incoming||!p.page.equals(watch!=null&&watch.kind.equals("CARD")?"AirDrop":"Find My")||p.now>=shareUntil||
                (!share.isEmpty()&&(!samePeer(p,share,sharingWith)||p.net.cloudMode&&p.now>=watchUntil))||
                (watch!=null&&!valid(p,watch))){
            if(!share.isEmpty()||watch!=null)stop(p);
            return;
        }
        if(p.now>=fixUntil)fix="";
        // A Cloud viewer requests each fix. A lost Stop signal cannot leave XYZ streaming.
        if(p.net.cloudMode&&watch!=null&&watch.kind.equals("MAP")&&p.now>=nextWatch){
            nextWatch=p.now+1500;
            if(!send(p,watch.peer,"WATCH",watch.id,"",watch.binding)){stop(p);return;}
        }
        if(!share.isEmpty()&&p.now>=nextFix&&(!p.net.cloudMode||requested)){
            requested=false;
            nextFix=p.now+1500;String loc=p.location.get();
            if(!location(loc)||!send(p,share,"XYZ",session,loc,sharingWith))stop(p);
        }
    }
    void add(Post post){posts.add(0,post);if(posts.size()>64)posts.removeLast();index=0;}
    Post find(String from,String id){for(Post a:posts)if(a.peer.equals(from)&&a.id.equals(id))return a;return null;}
    static boolean match(Offer o,String from,String id){return o!=null&&o.id.equals(id)&&o.peer.equals(from);}
    void receive(Phone p,String from,String payload){
        sync(p);
        if(!online(p,from)||payload==null||payload.length()>300)return;
        String[] s=payload.split(":",3);if(s.length!=3||!s[1].matches("[a-zA-Z0-9_-]{8,48}"))return;
        String op=s[0],id=s[1],data=s[2];Post a=find(from,id);
        if(a!=null&&!livePost(p,a)){posts.remove(a);a=null;}
        switch(op){
            case "POST","STORY"->{
                if(a==null&&text(data)){
                    add(new Post(id,from,data,p.now,false,op.equals("STORY"),p.net.mediaBinding(from)));
                    if(!p.page.equals("Circle"))p.notify(from,"Private update","Circle");
                }
            }
            case "LIKE"->{if(a!=null&&a.mine)a.liked=data.equals("1");}
            case "COMMENT"->{if(a!=null&&text(data)&&a.comments.size()<8)a.comments.add(from+"  "+data);}
            case "STOP"->{
                p.drop.cancelledBy(from,id);
                if(match(incoming,from,id))incoming=null;
                if(match(outgoing,from,id))outgoing=null;
                if(match(watch,from,id)||from.equals(share)&&id.equals(session))stop(p);
            }
            case "PHOTO","VIDEO","CARD","MAP"->{
                if(!eligible(p,from)||valid(p,incoming)||valid(p,outgoing)||watch!=null||!share.isEmpty()||p.drop.active()){
                    send(p,from,"STOP",id,"");return;
                }
                long length=0;
                if(op.equals("VIDEO")){
                    if(!data.matches("[1-9][0-9]{0,7}"))return;
                    length=Long.parseLong(data);if(!p.net.dropSupported||length<16||length>AirPipe.MAX)return;
                }
                incoming=new Offer(id,from,op,p.now+30000,length,null,null,p.net.mediaBinding(from));
                String page=op.equals("MAP")?"Find My":"AirDrop";
                if(!p.page.equals(page))p.notify(from,page+" invitation",page);
            }
            case "OK"->{
                Offer o=outgoing;if(!match(o,from,id)||!valid(p,o)||!p.focused||p.alarm||p.net.incoming)return;
                outgoing=null;
                if(o.kind.equals("MAP")){
                    if(p.page.equals("Find My")){
                        share=from;session=id;shareUntil=p.now+60000;nextFix=0;
                        sharingWith=o.binding;requested=false;watchUntil=p.now+5000;
                    }
                    return;
                }
                if(!p.page.equals("AirDrop"))return;
                switch(o.kind){
                    case "PHOTO"->{
                        synchronized(p.net){
                            if(samePeer(p,from,o.binding)&&p.album.pics.contains(o.image))p.net.photo(from,o.image,"");
                        }
                    }
                    case "VIDEO"->{if(!p.drop.send(p,from,id,o.clip,o.length,o.binding)){send(p,from,"STOP",id,"",o.binding);p.info("Clip unavailable");}}
                    case "CARD"->{if(p.net.number.matches("[1-9][0-9]{6}"))send(p,from,"NUMBER",id,p.net.number,o.binding);}
                }
            }
            case "WATCH"->{
                if(p.net.cloudMode&&from.equals(share)&&id.equals(session)&&p.now<shareUntil&&
                        p.focused&&p.page.equals("Find My")&&!p.alarm&&!p.net.incoming&&samePeer(p,from,sharingWith)){
                    watchUntil=p.now+5000;requested=true;
                }
            }
            case "XYZ"->{
                if(match(watch,from,id)&&valid(p,watch)&&watch.kind.equals("MAP")&&p.focused&&!p.net.incoming&&!p.alarm&&p.page.equals("Find My")&&location(data)){
                    fix=data;fixUntil=p.now+4000;
                }
            }
            case "NUMBER"->{
                if(match(watch,from,id)&&valid(p,watch)&&watch.kind.equals("CARD")&&p.page.equals("AirDrop")
                    &&data.matches("[1-9][0-9]{6}")&&data.equals(p.net.numbers.get(from))){
                    card=data;owner=from;watch=null;
                }
            }
        }
    }
    void offer(Phone p,String name,String type,BufferedImage image,Path clip){
        if(!current(p)||!eligible(p,name)||outgoing!=null||incoming!=null||watch!=null||!share.isEmpty()||p.drop.active())return;
        long size=0;
        if(type.equals("VIDEO")){
            if(!p.net.dropSupported){p.info("Videos need a Pocket 1.9 relay");return;}
            try{size=Files.size(clip);}catch(Exception e){p.info("Clip unavailable");return;}
            if(size<=0||size>AirPipe.MAX){p.info("Choose a clip under 24 MB");return;}
        }
        outgoing=new Offer(id(),name,type,p.now+30000,size,image,clip,p.net.mediaBinding(name));
        if(!send(p,name,type,outgoing.id,Long.toString(size),outgoing.binding)){
            outgoing=null;p.info("Couldn’t send invitation");return;
        }
        clear(p);
    }
    void accept(Phone p,Offer o){
        if(!p.focused||p.alarm||p.net.incoming||incoming!=o||!valid(p,o)||!p.page.equals(o.kind.equals("MAP")?"Find My":"AirDrop"))return;
        if(o.kind.equals("VIDEO")&&!p.drop.accept(p,o.peer,o.id,o.length,o.binding)){p.info("Video transfer busy");return;}
        if(o.kind.equals("MAP")||o.kind.equals("CARD")){
            shareUntil=p.now+(o.kind.equals("MAP")?60000:10000);
            watch=new Offer(o.id,o.peer,o.kind,shareUntil,0,null,null,o.binding);nextWatch=0;
        }
        incoming=null;
        if(!send(p,o.peer,"OK",o.id,"",o.binding)){
            if(o.kind.equals("VIDEO"))p.drop.cancel();
            if(watch!=null)stop(p);
            p.info("Invitation expired");
        }
    }
    void draw(Phone p){
        sync(p);p.title(p.page);
        if(!p.net.online){
            p.icon(p.page,180,205,74);
            p.mid("Connect to Pocket Cloud",180,281,-21,p.ink);
            p.mid("Share with a contact while both online.",180,317,15,p.sub);
            p.button("Wi-Fi settings",52,367,256,45,BLUE,()->p.open("Wi-Fi"));return;
        }
        if(p.page.equals("Circle")){feed(p);return;}
        boolean map=p.page.equals("Find My");
        p.mid(map?"Share XYZ for up to 60 seconds":p.net.cloudMode?"Online Pocket contacts":"Trusted friends within 16 blocks",180,104,-16,p.ink);
        p.mid(map?"Both players must keep Find My open.":"Each transfer needs approval.",180,130,14,p.sub);
        Offer o=incoming;
        if(valid(p,o)){
            if(o.kind.equals("MAP")!=map){p.row(192,"Invitation",map?"AirDrop":"Find My",()->p.open(map?"AirDrop":"Find My"));return;}
            p.person(o.peer,180,222,41);p.mid(p.fit(p.displayPeer(o.peer),312,-20),180,293,-20,p.ink);
            p.mid(switch(o.kind){
                case "MAP"->"View their live coordinates?";
                case "PHOTO"->"Receive a photo in Messages?";
                case "CARD"->"View their contact card?";
                default->"Save clip to Videos?  "+(o.length/1024)+" KiB";
            },180,337,16,p.ink);
            p.button("Decline",21,396,148,44,RED,()->{if(incoming==o){send(p,o.peer,"STOP",o.id,"",o.binding);incoming=null;}});
            p.button("Accept",189,396,148,44,BLUE,()->accept(p,o));return;
        }
        if(outgoing!=null){
            Offer waiting=outgoing;p.mid(p.fit("Waiting for "+p.displayPeer(waiting.peer),312,-18),180,273,-18,p.ink);
            p.button("Cancel",95,345,170,43,RED,()->{if(outgoing==waiting){send(p,waiting.peer,"STOP",waiting.id,"",waiting.binding);outgoing=null;}});return;
        }
        if(map&&(!share.isEmpty()||watch!=null)){
            p.person(watch==null?share:watch.peer,180,219,40);
            p.mid(p.fit(watch==null?"Sharing with "+p.displayPeer(share):p.displayPeer(watch.peer),312,-19),180,284,-19,p.ink);
            p.mid(watch==null?"Your live coordinates":fix.isEmpty()?"Waiting for location":fix,180,325,-16,p.accent);
            p.mid((shareUntil-p.now+999)/1000+" seconds left",180,360,14,p.sub);
            p.button("Stop",87,405,186,42,RED,()->stop(p));return;
        }
        if(map&&!peer.isEmpty()){
            String to=peer;
            p.person(to,180,215,42);
            p.mid(p.fit("Share with "+p.displayPeer(to)+"?",312,-20),180,287,-20,p.ink);
            p.mid("They’ll see your live Minecraft coordinates",180,324,15,p.sub);
            p.mid("even if they’re in a different world.",180,346,15,p.sub);
            p.button("Share my XYZ",42,391,276,46,BLUE,()->{if(peer.equals(to))offer(p,to,"MAP",null,null);});
            p.button("Cancel",42,448,276,44,0x697380,()->clear(p));return;
        }
        if(!map){
            p.mid(p.fit(p.drop.status(),310,14),180,580,14,p.sub);
            if(p.drop.active()){p.button("Cancel transfer",82,355,196,42,RED,p.drop::cancel);return;}
            if(!card.isEmpty()){
                p.person(owner,180,224,44);p.mid(p.fit(p.displayPeer(owner),312,-23),180,300,-23,p.ink);p.mid(Phone.formatNumber(card),180,341,-21,p.accent);
                p.button("Open contact",75,408,210,40,BLUE,()->p.openAs("Contact",owner));return;
            }
            if(watch!=null){p.mid("Waiting for card",180,314,-17,p.ink);return;}
            if(!peer.isEmpty()){choose(p);return;}
        }
        contacts(p,true,map);
    }
    void contacts(Phone p,boolean near,boolean map){
        boolean local=near&&!p.net.cloudMode;
        var users=(local?p.photoShare.nearby.get().stream():p.net.contacts.stream()).filter(n->online(p,n)).distinct().sorted().toList();
        if(page>=users.size())page=0;
        if(users.isEmpty()){
            if(p.net.cloudMode){
                p.mid(emptyHint(p),180,287,-17,p.ink);
                p.mid("Both phones need the latest update",180,321,14,p.sub);
                p.mid("and matching safety codes.",180,341,14,p.sub);
                p.button("Open Contacts",64,385,232,44,BLUE,()->p.open("Contacts"));
            }else p.mid(local?"No nearby friends online":"No friends online",180,320,-17,p.sub);
            return;
        }
        for(int i=page;i<Math.min(users.size(),page+6);i++){
            String name=users.get(i);p.row(165+(i-page)*54,p.fit(p.displayPeer(name),166,16),map?"Share XYZ":near?"Choose item":"Write",()->{
                if(map&&local)offer(p,name,"MAP",null,null);else if(online(p,name)){peer=name;page=0;}
            });
        }
        if(users.size()>6)p.button("More friends",94,506,172,41,BLUE,()->page=page+6>=users.size()?0:page+6);
    }
    static String emptyHint(Phone p){
        if(p.net.contacts.isEmpty())return "Add a contact to start sharing";
        return p.net.contacts.stream().anyMatch(p.net.present::contains)?"Update both phones to share":"No verified friends online";
    }
    void choose(Phone p){
        String to=peer;
        p.mid(p.fit("To "+p.displayPeer(to),312,-19),180,179,-19,p.ink);
        if(kind==0){
            p.row(219,"Photo","via Messages",()->{kind=1;index=0;});
            p.row(274,"Video","up to 24 MB",()->{kind=2;index=0;});
            if(p.net.number.matches("[1-9][0-9]{6}")&&p.net.numbers.containsKey(to))
                p.row(329,"Offer my number",Phone.formatNumber(p.net.number),()->offer(p,to,"CARD",null,null));
            return;
        }
        boolean photo=kind==1;
        var pics=List.copyOf(p.album.pics);var clips=p.recorder.clips();int n=photo?pics.size():clips.size();
        if(n==0){p.mid(photo?"No photos":"No videos",180,320,-19,p.sub);return;}
        index=Math.floorMod(index,n);BufferedImage image=photo?pics.get(index):null;Path path=photo?null:clips.get(index);
        if(photo)p.cover(image,41,209,278,178,18);
        else p.mid(p.fit(path.getFileName().toString(),285,16),180,310,16,p.ink);
        pager(p,n,405);
        p.button(photo?"Offer photo":"Offer video",60,479,240,45,BLUE,()->offer(p,to,photo?"PHOTO":"VIDEO",image,path));
    }
    void pager(Phone p,int n,int y){
        p.mid((index+1)+" / "+n,180,y+18,-14,p.sub);
        if(n>1){p.button("‹",25,y,68,36,BLUE,()->index=Math.floorMod(index-1,n));p.button("›",267,y,68,36,BLUE,()->index=(index+1)%n);}
    }
    void feed(Phone p){
        if(reply!=null||!peer.isEmpty()){
            Post a=reply;String to=a==null?peer:a.peer;
            p.mid(p.fit((a==null?"Private post to ":"Reply to ")+p.displayPeer(to),312,-18),180,129,-18,p.ink);
            p.field(EDIT,"Write something",18,169,324);
            if(a==null)p.row(235,"Expires",story?"Story · 24 hours":"Post · 7 days",()->story=!story);
            p.mid("Cleared on disconnect or restart.",180,305,14,p.sub);
            p.button(a==null?"Share privately":"Comment",70,348,220,44,BLUE,()->{
                String value=p.get(EDIT).strip();
                if(!text(value)){p.info("Enter up to 180 characters");return;}
                if(!online(p,to)||!current(p)){p.info("Friend unavailable");return;}
                if(a==null){
                    Post post=new Post(id(),to,value,p.now,true,story,p.net.mediaBinding(to));
                    if(!send(p,to,story?"STORY":"POST",post.id,value,post.binding)){p.info("Couldn’t send post");return;}
                    add(post);
                }else{
                    if(!posts.contains(a)||!livePost(p,a)){p.info("Post expired");return;}
                    if(a.comments.size()>=8){p.info("Comment limit reached");return;}
                    if(!send(p,to,"COMMENT",a.id,value,a.binding)){p.info("Couldn’t send comment");return;}
                    a.comments.add("You  "+value);
                }
                clear(p);
            });return;
        }
        if(kind==3){p.mid("Choose one friend",180,115,-18,p.ink);contacts(p,false,false);return;}
        p.button("New private post",18,88,324,41,BLUE,()->kind=3);
        if(posts.isEmpty()){p.mid("Your private feed is empty",180,319,-18,p.sub);return;}
        index=Math.floorMod(index,posts.size());Post a=posts.get(index);
        p.rect(15,147,330,365,21,p.tile);p.person(a.peer,53,185,21);
        p.text(p.fit((a.mine?"To ":"From ")+p.displayPeer(a.peer),240,-16),86,175,-16,p.ink);
        p.text((a.story?"Story":"Post")+"   •   "+((a.expires-p.now+3599999)/3600000)+"h left",86,196,13,p.sub);
        String rest=a.text;
        for(int i=0;i<7&&!rest.isEmpty();i++){
            int n=rest.length();while(n>0&&p.width(rest.substring(0,n),16)>287)n=rest.offsetByCodePoints(n,-1);
            if(n==0)break;
            p.text(rest.substring(0,n),34,231+20*i,16,p.ink);rest=rest.substring(n);
        }
        if(a.mine)p.mid(a.liked?"Liked":"No likes yet",82,389,14,a.liked?RED:p.sub);
        else p.button(a.liked?"Liked":"Like",29,372,105,36,a.liked?RED:BLUE,()->{
            if(posts.contains(a)&&livePost(p,a)&&send(p,a.peer,"LIKE",a.id,a.liked?"0":"1",a.binding))a.liked=!a.liked;
            else p.info("Friend unavailable");
        });
        p.button("Comment  "+a.comments.size(),144,372,184,36,BLUE,()->{
            if(!posts.contains(a)||!livePost(p,a)||!online(p,a.peer))p.info("Friend unavailable");
            else if(a.comments.size()>=8)p.info("Comment limit reached");
            else reply=a;
        });
        for(int j=0;j<Math.min(3,a.comments.size());j++)p.text(p.fit(a.comments.get(a.comments.size()-1-j),287,14),32,432+j*26,14,p.sub);
        pager(p,posts.size(),540);
    }
}
