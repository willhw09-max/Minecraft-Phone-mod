package dev.pocket;

import java.util.*;

/** A session-local visibility filter. Never write dismissals to the relay or retain message bodies. */
final class AlertFeed {
    enum Kind {
        TEXT("Messages","New message"),REQUEST("Contacts","Contact request"),
        AUDIO("Phone","Unanswered call"),VIDEO("FaceTime","Unanswered FaceTime"),
        SNAP("Snap","New Snap"),PLAY("Messages","Game invitation");
        final String icon,label;
        Kind(String icon,String label){this.icon=icon;this.label=label;}
    }
    record Key(Kind kind,String peer,String id,long account){}
    record Tile(Key key,String title,String detail,int count,long time){}
    private final LinkedHashSet<Key> hidden=new LinkedHashSet<>();
    private Set<Key> undo=Set.of();
    private long epoch=Long.MIN_VALUE,deadline;

    private void sync(Phone p){
        if(epoch!=p.net.accountEpoch){
            hidden.clear();undo=Set.of();epoch=p.net.accountEpoch;
        }
        if(!p.net.online||p.now>=deadline)undo=Set.of();
    }
    boolean canUndo(Phone p){sync(p);return !undo.isEmpty();}
    void undo(Phone p){if(canUndo(p)){hidden.removeAll(undo);undo=Set.of();}}
    void dismiss(Phone p,List<Tile> rows){
        sync(p);
        Set<Key> keys=new HashSet<>();
        if(!p.net.online)return;
        for(var row:rows)if(row.key().account()==epoch)keys.add(row.key());
        if(keys.isEmpty())return;
        hidden.addAll(keys);
        while(hidden.size()>512)hidden.removeFirst();
        undo=keys;deadline=p.now+5000;
    }
    private static Tile item(Phone p,Kind kind,String peer,String id,String detail,int count,long time){
        // Hide identity before constructing the UI row, including any available avatar.
        boolean anonymous=p.album.yes("alerts.anonymous");
        if(anonymous||p.album.yes("alerts.private"))detail=kind.label;
        return new Tile(new Key(kind,peer,id,p.net.accountEpoch),anonymous?kind.icon:p.displayPeer(peer),detail,count,time);
    }
    List<Tile> rows(Phone p){
        sync(p);
        var out=new ArrayList<Tile>();
        var n=p.net;
        if(!n.online)return out;
        for(String peer:n.contacts){
            if(n.blocked.contains(peer))continue;
            Comms.Msg recent=null;int count=0;
            for(var m:n.messages(peer)){
                if(!peer.equals(m.from())||!n.me.equals(m.to())||m.read())continue;
                if(recent==null||m.time()>=recent.time())recent=m;
                count++;
            }
            if(recent!=null){
                String line=recent.photo()!=null?"Photo":recent.voice()!=null?"Voice message":recent.text();
                out.add(item(p,Kind.TEXT,peer,recent.id(),line,count,recent.time()));
            }
        }
        for(String peer:n.requests)if(!n.blocked.contains(peer))
            out.add(item(p,Kind.REQUEST,peer,"",Kind.REQUEST.label,1,0));
        for(var offer:n.snapOffers())if(n.contacts.contains(offer.from())&&!n.blocked.contains(offer.from()))
            out.add(item(p,Kind.SNAP,offer.from(),offer.id(),"View once in Snap",1,0));
        if(!p.match.isEmpty()&&n.contacts.contains(p.challenger)&&!n.blocked.contains(p.challenger))
            out.add(item(p,Kind.PLAY,p.challenger,p.match,"Play "+p.selectedGame+"?",1,0));
        for(var c:n.recent)if(c.state().equals("Missed")&&n.contacts.contains(c.peer())&&!n.blocked.contains(c.peer())){
            Kind kind=c.video()?Kind.VIDEO:Kind.AUDIO;
            out.add(item(p,kind,c.peer(),Long.toString(c.time()),kind.label,1,c.time()));
        }
        // Expiring offers and requests carry no wall-clock timestamp. Keep them first.
        out.sort(Comparator.comparingLong((Tile t)->t.time()==0?Long.MAX_VALUE:t.time()).reversed());
        var live=new HashSet<Key>();for(var row:out)live.add(row.key());
        hidden.retainAll(live);
        // An arriving message replaces its old thread key. Never advertise an undo that
        // cannot restore any still-hidden row, or replace the newly arrived content.
        if(!undo.isEmpty())undo.retainAll(hidden);
        out.removeIf(t->hidden.contains(t.key()));
        return out;
    }
    void open(Phone p,Key key){
        if(rows(p).stream().noneMatch(t->t.key().equals(key)))return;
        p.noteUntil=0;
        switch(key.kind()){
            case TEXT -> p.thread(key.peer());
            case REQUEST -> p.open("Contacts");
            case SNAP -> p.open(p.installed("Snap")?"Snap":"App Store");
            case VIDEO -> p.open("FaceTime");
            case AUDIO -> p.open("Phone");
            case PLAY -> p.open("Invitation");
        }
    }
}
