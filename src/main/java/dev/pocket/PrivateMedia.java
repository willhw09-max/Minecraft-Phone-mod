package dev.pocket;

import dev.pocket.Wire.P;
import java.util.*;
import java.util.function.Consumer;

/** Optional app messages inside a verified peer stream. Nothing survives a tunnel change. */
final class PrivateMedia {
    private static final int CHUNK=65536;
    private static final long SECOND=1_000_000_000L;
    private final Consumer<P> local;
    private final PrivateConversation.Output output;
    private final Set<String> enabled=new HashSet<>();
    private record Snap(String peer,long deadline,byte[] data){}
    private final Map<String,Snap> sent=new HashMap<>(),offers=new HashMap<>();
    private String opening="";
    private record Note(String id,long deadline,byte[] bytes,int received){}
    private final Map<String,Note> notes=new HashMap<>();
    private static final class Clip {
        final String peer;
        final boolean sending;
        final long size;
        long deadline=System.nanoTime()+30*SECOND,offset;
        boolean accepted;
        Clip(String peer,boolean sending,long size){this.peer=peer;this.sending=sending;this.size=size;}
    }
    private final Map<String,Clip> clips=new HashMap<>();

    PrivateMedia(Consumer<P> local,PrivateConversation.Output output){
        this.local=local;this.output=output;
    }
    boolean ready(String peer){return enabled.contains(peer);}
    void announce(String peer){enabled.add(peer);}
    void away(String peer){
        enabled.remove(peer);notes.remove(peer);
        sent.values().removeIf(s->s.peer.equals(peer));
        offers.values().removeIf(s->s.peer.equals(peer));
        clips.values().removeIf(c->c.peer.equals(peer));
        if(!offers.containsKey(opening))opening="";
    }
    void tick(long now){
        sent.values().removeIf(s->now>=s.deadline);
        offers.values().removeIf(s->now>=s.deadline);
        notes.values().removeIf(n->now>=n.deadline);
        clips.values().removeIf(c->now>=c.deadline);
        if(!offers.containsKey(opening))opening="";
    }

    boolean offer(String to,P p){
        tick(System.nanoTime());
        if(!ready(to)||!p.isJpeg()||p.bytes().length>73728||sent.size()>=12)return false;
        String id=UUID.randomUUID().toString();
        if(!output.send(to,new P("SNAP_OFFER","","",id)))return false;
        sent.put(id,new Snap(to,System.nanoTime()+60*SECOND,p.bytes()));
        local.accept(new P("SNAP_STATUS",to,"Snap offered"));
        return true;
    }
    boolean respond(String to,String op,String id){
        long now=System.nanoTime();
        Snap snap=offers.get(id);
        if(!ready(to)||snap==null||!snap.peer.equals(to)||now>=snap.deadline||id.equals(opening))return false;
        if(!output.send(to,new P(op,"","",id)))return false;
        if(op.equals("SNAP_OPEN")){
            if(!opening.isEmpty())offers.remove(opening);
            opening=id;offers.put(id,new Snap(to,now+10*SECOND,Wire.NONE));
        }else offers.remove(id);
        return true;
    }
    void snap(String from,P p){
        String id=p.id(),op=p.op();
        if(!ready(from)||id.isEmpty()||!p.data().isEmpty()||p.time()!=0)return;
        long now=System.nanoTime();
        switch(op){
            case "SNAP_OFFER" -> {
                if(offers.size()>=32||offers.containsKey(id))return;
                offers.put(id,new Snap(from,now+60*SECOND,Wire.NONE));
                local.accept(new P(op,from,"",id,60_000,Wire.NONE));
            }
            case "SNAP_DISMISS","SNAP_OPEN" -> {
                Snap snap=sent.get(id);
                if(snap==null||!snap.peer.equals(from)){
                    if(op.equals("SNAP_OPEN"))output.send(from,new P("SNAP_GONE","","",id));
                    return;
                }
                // Consume before sending. Replaying an open can never get the picture twice.
                sent.remove(id);
                if(op.equals("SNAP_DISMISS"))return;
                if(now>=snap.deadline||!output.send(from,new P("SNAP_VIEW","","",id,0,snap.data)))
                    output.send(from,new P("SNAP_GONE","","",id));
            }
            case "SNAP_VIEW","SNAP_GONE" -> {
                Snap snap=offers.get(id);
                if(snap==null||!id.equals(opening)||!snap.peer.equals(from))return;
                opening="";offers.remove(id);
                if(op.equals("SNAP_VIEW")&&now<snap.deadline&&p.bytes().length<=73728&&p.isJpeg())
                    local.accept(new P(op,from,"",id,10_000,p.bytes()));
                else local.accept(new P("SNAP_GONE",from,"",id));
            }
        }
    }

    /** Raw mono 16 kHz PCM. One chunk per TLS flight, with a hard cap before allocation. */
    boolean voice(String to,String id,byte[] pcm){
        if(!ready(to)||pcm.length<2||pcm.length>Wire.MAX||pcm.length%2!=0)return false;
        for(int off=0;off<pcm.length;off+=CHUNK){
            byte[] part=Arrays.copyOfRange(pcm,off,Math.min(pcm.length,off+CHUNK));
            if(!output.send(to,new P("VOICE","",Integer.toString(pcm.length),id,off,part)))return false;
        }
        return true;
    }
    byte[] receiveVoice(String from,P p){
        if(!ready(from)||p.id().isEmpty()||!p.data().matches("[1-9][0-9]{0,5}"))return null;
        int total=Integer.parseInt(p.data());
        if(total>Wire.MAX||total%2!=0||p.time()<0||p.time()>=total||
                p.bytes().length!=Math.min(CHUNK,total-p.time()))return null;
        long now=System.nanoTime();
        Note n=notes.get(from);
        if(p.time()==0){
            if(notes.size()>=8||n!=null)return null;
            n=new Note(p.id(),now+15*SECOND,new byte[total],0);
        }
        if(n==null||now>=n.deadline||!p.id().equals(n.id)||n.bytes.length!=total||p.time()!=n.received)return null;
        System.arraycopy(p.bytes(),0,n.bytes,n.received,p.bytes().length);
        int next=n.received+p.bytes().length;
        if(next==total){notes.remove(from);return n.bytes;}
        notes.put(from,new Note(n.id,n.deadline,n.bytes,next));
        return null;
    }

    /** Observe the same offer and acceptance as the app before allowing any clip bytes. */
    boolean control(String name,String data,boolean inbound){
        if(!ready(name)||data.length()>300)return false;
        String[] args=data.split(":",4);
        if(args.length!=4||!PrivateConversation.validId(args[2]))return false;
        String id=args[2];
        Clip clip=clips.get(id);
        switch(args[1]){
            case "VIDEO" -> {
                if(!args[3].matches("[1-9][0-9]{0,7}")||clips.size()>=16||clip!=null)return false;
                int length=Integer.parseInt(args[3]);
                if(length<16||length>24*1024*1024)return false;
                clips.put(id,new Clip(name,!inbound,length));
            }
            case "OK" -> {
                if(clip!=null){
                    if(!args[3].isEmpty()||!name.equals(clip.peer)||clip.sending!=inbound||clip.accepted||
                       System.nanoTime()>=clip.deadline)return false;
                    clip.accepted=true;clip.deadline=System.nanoTime()+15*SECOND;
                }
            }
            case "STOP" -> {if(clip!=null&&name.equals(clip.peer))clips.remove(id);}
            case "POST","STORY","LIKE","COMMENT","PHOTO","CARD","MAP","XYZ","NUMBER","WATCH" -> {}
            default -> {return false;}
        }
        return true;
    }
    boolean chunk(String name,P p,boolean inbound){
        Clip clip=clips.get(p.id());
        if(!ready(name)||clip==null||!clip.accepted||!clip.peer.equals(name)||System.nanoTime()>=clip.deadline||
                !p.data().isEmpty()||p.time()!=clip.offset)return false;
        int n=p.bytes().length;
        if(n==0){
            if(clip.sending!=inbound||clip.offset!=clip.size)return false;
            clips.remove(p.id());
        }else{
            if(clip.sending==inbound||n>CHUNK||clip.offset+n>clip.size)return false;
            clip.offset+=n;clip.deadline=System.nanoTime()+15*SECOND;
        }
        P packet=new P("DROP",inbound?name:"","",p.id(),p.time(),p.bytes());
        if(!inbound)return output.send(name,packet);
        local.accept(packet);return true;
    }
}
