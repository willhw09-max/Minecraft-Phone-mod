package dev.pocket;

import java.io.*;
import java.nio.file.*;
import java.util.*;
import dev.pocket.Wire.P;
import dev.pocket.Wire.Link;

/**
 * Owner-only routes. All entry points run under the local relay monitor. A paired device
 * can never log in as a local player or address any of this host's guest accounts.
 */
final class RelayPairs {
    record Friend(String name,String number,String pin,String address,int port,boolean blocked){
        boolean callsOut(){return !address.isEmpty();}
        Friend block(boolean on){return new Friend(name,number,pin,address,port,on);}
    }
    record Pending(String peer,P packet,long when){}
    private final Relay local;
    final String owner,number;
    private final Path file;
    final Map<String,Friend> friends=new LinkedHashMap<>();
    final Map<String,Link> links=new HashMap<>();
    private final Deque<P> history=new ArrayDeque<>();
    private final Map<String,Pending> pending=new LinkedHashMap<>();
    private String call="",talking="";
    private boolean caller,active,video,dirty;
    private long deadline,nextPing,lastTime;
    private int historyBytes;
    RelayPairs(Relay local,String owner,Path folder)throws IOException{
        this.owner=owner;this.local=local;number=local.deviceNumber(owner);
        file=folder.resolve("friends.bin");
        if(Files.exists(file,LinkOption.NOFOLLOW_LINKS)){
            if(Files.size(file)>20_000_000)throw new IOException("Pair data too large");
            try(DataInputStream in=new DataInputStream(new BufferedInputStream(Files.newInputStream(file,LinkOption.NOFOLLOW_LINKS)))){
                if(in.readInt()!=0x50414931||!in.readUTF().equals(owner))throw new IOException("Wrong pair data");
                int count=in.readUnsignedShort();
                if(count>64)throw new IOException("Too many friends");
                for(int i=0;i<count;i++){
                    Friend f=new Friend(in.readUTF(),in.readUTF(),in.readUTF(),in.readUTF(),in.readInt(),in.readBoolean());
                    validate(f);friends.put(f.name,f);
                }
                int total=in.readUnsignedShort();
                if(total>280)throw new IOException("Too much history");
                for(int i=0;i<total;i++){
                    P m=P.read(in);
                    if(!Set.of("TEXT","PHOTO","VOICE").contains(m.op())||!friends.containsKey(peer(m)))throw new IOException("Bad history");
                    store(m);
                }
                dirty=false;
            }
        }
    }
    private String peer(P m){return m.peer().equals(owner)?m.id().split("/",2)[0]:m.peer();}
    private void save()throws IOException{
        Path temp=Files.createTempFile(file.getParent(),"paired-",".tmp");
        try{
            try(var out=new DataOutputStream(new BufferedOutputStream(Files.newOutputStream(temp)))){
                out.writeInt(0x50414931);out.writeUTF(owner);out.writeShort(friends.size());
                for(Friend f:friends.values()){
                    out.writeUTF(f.name);out.writeUTF(f.number);out.writeUTF(f.pin);
                    out.writeUTF(f.address);out.writeInt(f.port);out.writeBoolean(f.blocked);
                }
                out.writeShort(history.size());
                for(P m:history)m.write(out);
            }
            try{Files.move(temp,file,StandardCopyOption.REPLACE_EXISTING,StandardCopyOption.ATOMIC_MOVE);}
            catch(AtomicMoveNotSupportedException e){Files.move(temp,file,StandardCopyOption.REPLACE_EXISTING);}
            dirty=false;
        }finally{Files.deleteIfExists(temp);}
    }
    boolean reserved(String name){return friends.keySet().stream().anyMatch(k->k.equalsIgnoreCase(name));}
    boolean hasNumber(String digits){return friends.values().stream().anyMatch(f->f.number.equals(digits));}
    boolean inCall(){return !talking.isEmpty();}
    void validate(Friend f)throws IOException{
        if(!local.availableForPair(f.name,f.number)||reserved(f.name)||hasNumber(f.number)||friends.size()>=64||
            !f.pin.matches("[0-9a-f]{64}")||friends.values().stream().anyMatch(v->v.pin.equals(f.pin)))
            throw new IOException("Name, number or device already in use");
    }
    void add(Friend f)throws IOException{
        validate(f);friends.put(f.name,f);
        try{save();}catch(IOException e){friends.remove(f.name);throw e;}
        notifyContact(f);
    }
    void remove(String name)throws IOException{
        Friend f=friends.remove(name);if(f==null)return;
        var old=new ArrayDeque<>(history);
        history.removeIf(m->peer(m).equals(name));
        try{save();}catch(IOException ex){friends.put(name,f);history.clear();history.addAll(old);throw ex;}
        historyBytes=history.stream().mapToInt(m->m.bytes().length).sum();
        drop(name);toMe(new P("REMOVE",name,""));toMe(new P("BLOCK",name,"0"));toMe(new P("FORGET_PAIR",name,""));
    }
    private void block(Friend f,boolean value){
        Friend replacement=f.block(value);friends.put(f.name,replacement);
        if(value)drop(f.name);
        try{save();}catch(IOException ex){dirty=true;fail("Couldn't save pairing change");}
        if(value)toMe(new P("REMOVE",f.name,""));
        toMe(new P("BLOCK",f.name,value?"1":"0"));
        if(!value)notifyContact(replacement);
    }
    private void notifyContact(Friend f){
        if(f.blocked)toMe(new P("BLOCK",f.name,"1"));
        else toMe(new P("CONTACT",f.name,f.number));
    }
    void snapshot(){
        toMe(new P("PAIR_SYNC","","1"));
        friends.values().forEach(this::notifyContact);
        for(String who:links.keySet())toMe(new P("PRESENT",who,"0,0"));
        for(P m:history)toMe(m);
        toMe(new P("PAIR_SYNC","","0"));
    }
    void offline(){for(String name:List.copyOf(links.keySet()))drop(name);}
    void close(){offline();if(dirty)try{save();}catch(IOException ignored){}}
    void attach(Friend f,Link io)throws IOException{
        if(friends.get(f.name)!=f||f.blocked||links.containsKey(f.name)||local.device(owner)==null)throw new IOException();
        links.put(f.name,io);toMe(new P("PRESENT",f.name,"0,0"));
        io.send("HOLD","",local.device(owner).holding);
    }
    void drop(String who){
        Link io=links.remove(who);if(io==null)return;
        if(who.equals(talking))end("Disconnected",false);
        if(pending.values().removeIf(q->q.peer.equals(who)))fail("Delivery unconfirmed");
        toMe(new P("AWAY",who,""));io.close();
    }
    private void toMe(P packet){var s=local.device(owner);if(s!=null)s.io.send(packet);}
    private void fail(String reason){toMe(new P("ERR","",reason));}
    private void store(P m){
        history.addLast(m);historyBytes+=m.bytes().length;dirty=true;lastTime=Math.max(lastTime,Math.abs(m.time()));
        while(history.size()>240||historyBytes>12_000_000)historyBytes-=history.removeFirst().bytes().length;
    }
    private void message(String from,String to,P raw,String id){
        long now=Math.max(System.currentTimeMillis(),lastTime+1);
        P m=new P(raw.op(),to,raw.op().equals("TEXT")?raw.data():"",from+"/"+id,now,raw.bytes());
        store(m);toMe(m);
    }
    private static boolean content(P p){
        return switch(p.op()){
            case "TEXT"->!p.data().isBlank()&&p.data().length()<=2000&&p.bytes().length==0;
            case "PHOTO"->p.isJpeg();
            case "VOICE"->p.bytes().length>=2&&p.bytes().length%2==0;
            default->false;
        };
    }
    private static boolean media(P p,boolean video){
        return switch(p.op()){
            case "FRAME"->video&&p.bytes().length<=120000&&p.isJpeg();
            case "AUDIO"->p.bytes().length==640;
            case "CAM"->p.bytes().length==0;
            default->false;
        };
    }
    private static boolean clip(P p){
        return p.id().matches("[a-zA-Z0-9_-]{8,48}")&&p.bytes().length<=65536&&p.time()>=0&&p.time()<=25165824;
    }
    private void room(){
        String members=active?owner+","+talking:owner;
        toMe(new P("ROOM",caller?owner:talking,(video?"1":"0")+"|"+members+"|"+(active?"":talking),call));
    }
    private void end(String reason,boolean send){
        if(!inCall())return;
        Link io=links.get(talking);
        if(send&&io!=null)io.send(new P("HANG","",reason,call));
        String state=active?(caller?"Outgoing":"Incoming"):reason;
        toMe(new P("LOG",talking,(video?"1":"0")+state,call,System.currentTimeMillis(),Wire.NONE));
        toMe(new P("END",talking,reason,call));
        call=talking="";active=caller=video=false;
    }
    private void start(String who,boolean outgoing,boolean cam,String id){
        talking=who;caller=outgoing;video=cam;call=id;active=false;deadline=System.nanoTime()+35_000_000_000L;
    }
    boolean route(Relay.Session s,P p){
        if(!s.name.equals(owner))return false;
        String op=p.op(),dest=p.peer();
        if(op.equals("HOLD")&&p.data().matches("[01],-?[0-9]{1,10}")){
            for(Link io:links.values())io.send("HOLD","",p.data());
            return false;
        }
        if(inCall()){
            if(op.equals("INVITE")||op.equals("CALL")){fail("Paired calls are one-to-one");return true;}
            if(call.equals(p.id())&&Set.of("HANG","ANSWER","FRAME","CAM","AUDIO").contains(op)){
                Link io=links.get(talking);
                if(op.equals("HANG"))end("Ended",true);
                else if(op.equals("ANSWER")&&!active&&!caller){
                    if(p.data().equals("1")){active=true;io.send(new P("ANSWER","","1",call));room();}
                    else end("Declined",true);
                }else if(active&&media(p,video))io.send(new P(op,"","",call,0,p.bytes()));
                return true;
            }
        }
        Friend f=friends.get(dest);
        if(f==null)return false;
        if(op.equals("BLOCK")){block(f,p.data().equals("1"));return true;}
        if(f.blocked)return true;
        Link io=links.get(dest);
        if(io==null){if(!op.equals("TYPE")&&!op.equals("READ"))fail("Paired phone offline. Try later.");return true;}
        switch(op){
            case "TEXT","VOICE","PHOTO"->{
                if(!content(p))return true;
                if(pending.size()>=12){fail("Waiting for message delivery");return true;}
                String id=UUID.randomUUID().toString();
                pending.put(id,new Pending(dest,p,System.nanoTime()));
                io.send(new P(op,"",p.data(),id,0,p.bytes()));
            }
            case "READ"->{
                String last="";
                for(P m:history)if(m.peer().equals(owner)&&peer(m).equals(dest)&&m.time()>0&&m.time()<=p.time())last=m.id();
                if(!last.isEmpty()){read(dest,false,p.time());io.send(new P("READ","","",last));}
            }
            case "TYPE","GAME"->io.send(op,"",p.data());
            case "DROP"->{if(clip(p))io.send(new P("DROP","","",p.id(),p.time(),p.bytes()));}
            case "CALL"->{
                if(s.room!=null){fail("Already in a call");return true;}
                start(dest,true,p.data().equals("1"),UUID.randomUUID().toString());
                toMe(new P("PLACED",dest,p.id(),call));room();
                io.send(new P("CALL","",video?"1":"0",call));
            }
            case "INVITE"->fail("Paired calls are one-to-one");
            case "REQUEST"->fail("Already paired");
            case "SNAP"->fail("Use Messages for paired photos");
        }
        return true;
    }
    private void read(String who,boolean sent,long time){
        var changed=new ArrayDeque<P>();
        for(P m:history){
            if(peer(m).equals(who)&&m.peer().equals(sent?who:owner)&&m.time()>0&&m.time()<=time)
                m=new P(m.op(),m.peer(),m.data(),m.id(),-m.time(),m.bytes());
            changed.add(m);
        }
        history.clear();history.addAll(changed);dirty=true;
        toMe(new P(sent?"READ":"SEEN",who,"","",time,Wire.NONE));
    }
    void receive(String from,Link io,P p){
        if(links.get(from)!=io||local.device(owner)==null||!p.peer().isEmpty())return;
        String op=p.op(),d=p.data(),id=p.id();
        if(!p.live()&&!Set.of("PHOTO","VOICE","DROP").contains(op)&&p.bytes().length!=0)return;
        switch(op){
            case "PING"->{}
            case "HOLD"->{
                if(d.matches("[01],-?[0-9]{1,10}"))try{
                    Integer.parseInt(d.substring(2));toMe(new P("PRESENT",from,d));
                }catch(NumberFormatException ignored){}
            }
            case "TEXT","PHOTO","VOICE"->{
                if(!content(p)||!id.matches("[0-9a-f-]{36}"))return;
                if(history.stream().noneMatch(m->m.id().equals(from+"/"+id)))message(from,owner,p,id);
                io.send(new P("RECEIVED","","",id));
            }
            case "RECEIVED"->{
                Pending q=pending.get(id);if(q==null||!q.peer.equals(from))return;
                pending.remove(id);message(owner,from,q.packet,id);
                if(q.packet.op().equals("TEXT")&&!q.packet.id().isBlank())toMe(new P("ACK",from,q.packet.id()));
            }
            case "READ"->{
                for(P m:List.copyOf(history))if(m.id().equals(id)&&m.peer().equals(from)&&m.time()>0){
                    read(from,true,m.time());break;
                }
            }
            case "TYPE","GAME"->toMe(new P(op,from,d));
            case "DROP"->{if(clip(p))toMe(new P("DROP",from,"",id,p.time(),p.bytes()));}
            case "CALL"->{
                if(!id.matches("[0-9a-f-]{36}"))return;
                if(inCall()||local.device(owner).room!=null){io.send(new P("HANG","","Busy",id));return;}
                start(from,false,d.equals("1"),id);toMe(new P("RING",from,video?"1":"0",id));
            }
            case "ANSWER","HANG","AUDIO","FRAME","CAM"->{
                if(!talking.equals(from)||!call.equals(id))return;
                if(op.equals("HANG"))end(Set.of("Busy","Declined","Missed").contains(d)?d:"Ended",false);
                else if(op.equals("ANSWER")&&caller&&!active&&d.equals("1")){active=true;room();}
                else if(active&&media(p,video))toMe(new P(op,from,"",call,0,p.bytes()));
            }
        }
    }
    void tick(){
        long now=System.nanoTime();
        if(inCall()&&!active&&now>=deadline)end("Missed",true);
        if(now>=nextPing){nextPing=now+8_000_000_000L;for(Link io:links.values())io.send("PING","","");}
        if(pending.values().removeIf(q->now-q.when>10_000_000_000L))fail("Delivery unconfirmed");
        if(dirty)try{save();}catch(IOException ignored){}
    }
}