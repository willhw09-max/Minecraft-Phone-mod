package dev.pocket;

import dev.pocket.Wire.P;
import java.util.*;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;

/** Peer protocol inside mutual TLS. The remote phone cannot supply a trusted sender, room or delivery event. */
final class PrivateConversation {
    private final String me;
    private final Consumer<P> local;
    interface Output { boolean send(String peer,P packet); }
    private final Output output;
    private record Delivery(String peer,P data,String nonce,long deadline){}
    private final Map<String,Delivery> pending=new HashMap<>();
    private final LinkedHashMap<String,Delivery> delivered=new LinkedHashMap<>();
    private record Rate(long until,int count){}
    private final Map<String,Rate> limits=new HashMap<>();
    private String peer="",room="";
    private boolean active,incoming,video;
    private long deadline,lastText;
    PrivateConversation(String me,Consumer<P> local,Output output){
        this.me=me;this.local=local;this.output=output;
    }
    String activeRoom(){return active?room:"";}
    private boolean allow(String key,int max,long ms){
        long now=System.nanoTime();
        Rate old=limits.get(key);
        if(old==null||old.until<=now)old=new Rate(now+TimeUnit.MILLISECONDS.toNanos(ms),0);
        if(old.count>=max)return false;
        limits.put(key,new Rate(old.until,old.count+1));
        return true;
    }
    private void end(boolean notify){
        if(room.isEmpty())return;
        String old=room,to=peer;
        peer=room="";active=incoming=video=false;
        local.accept(new P("END","","Call ended",old));
        if(notify)output.send(to,new P("HANG","","",old));
    }
    void tick(){
        long now=System.nanoTime();
        if(!room.isEmpty()&&now>=deadline)end(true);
        if(pending.values().removeIf(value->now>=value.deadline))local.accept(new P("ERR","","Delivery unconfirmed"));
    }
    void away(String target){
        if(target.equals(peer))end(false);
        if(pending.values().removeIf(value->value.peer.equals(target)))local.accept(new P("ERR","","Delivery unconfirmed"));
        delivered.values().removeIf(value->value.peer.equals(target));
    }
    private void connected(){
        active=true;deadline=System.nanoTime()+TimeUnit.MINUTES.toNanos(10);
        local.accept(new P("ROOM","",(video?"1":"0")+"|"+me+","+peer+"|",room));
    }
    private boolean game(String target,String data,boolean inbound){
        if(data.isBlank()||data.length()>4096||data.length()>200&&!data.startsWith("GC:F")||
            data.chars().anyMatch(c->c<32))return false;
        boolean invite=data.startsWith("INVITE:")||data.matches("ARCADE:[a-z0-9]{1,13}:I:[0-9]{1,2}")||data.equals("GC:Q");
        if(invite&&!allow(inbound?"invite:"+target:"invite",18,60000)){
            if(!inbound){
                String[] fields=data.split(":",4);
                String tag=data.startsWith("INVITE:")&&fields.length>2?fields[2]:fields.length>1?fields[1]:"";
                local.accept(new P("ERR",target,"Invite limit. Wait a minute.","invite-"+tag));
            }
            return false;
        }
        return allow(inbound?"game:"+target:"game",inbound?80:40,1000);
    }
    boolean send(P p){
        String op=p.op(),to=p.peer(),id=p.id(),d=p.data();
        switch(op){
            case "GAME": return game(to,d,false)&&output.send(to,new P(op,"",d));
            case "TYPE":return output.send(to,new P(op,"",""));
            case "READ","RECEIVED":{
                int slash=id.indexOf('/');
                if(slash<0||!id.substring(0,slash).equals(to))return false;
                return output.send(to,new P(op,"","",id.substring(slash+1)));
            }
            case "TEXT","PHOTO":{
                if(pending.size()>=16||op.equals("TEXT")&&(d.isBlank()||d.length()>2000)||
                    op.equals("PHOTO")&&(!p.isJpeg()||p.bytes().length>73728||!allow("photo",6,60000)))return false;
                String ticket=UUID.randomUUID().toString();
                long time=lastText=Math.max(lastText+1,System.currentTimeMillis());
                P msg=new P(op,to,d,me+"/"+ticket,time,p.bytes());
                if(!output.send(to,new P(op,"",d,ticket,time,p.bytes())))return false;
                pending.put(ticket,new Delivery(to,msg,id,System.nanoTime()+TimeUnit.SECONDS.toNanos(15)));
                return true;
            }
            case "CALL":{
                if(!room.isEmpty()||!allow("dial",5,60000))return false;
                String next=UUID.randomUUID().toString();
                if(!output.send(to,new P(op,"",d,next)))return false;
                room=next;peer=to;video=d.equals("1");incoming=false;active=false;
                deadline=System.nanoTime()+TimeUnit.SECONDS.toNanos(30);
                local.accept(new P("PLACED",to,id,room));
                local.accept(new P("ROOM","",d+"|"+me+"|"+peer,room));return true;
            }
            case "HANG":if(!room.isEmpty()&&room.equals(id))end(true);return true;
            case "ANSWER":{
                if(active||!incoming||!id.equals(room)||room.isEmpty())return false;
                if(!d.equals("1")){end(true);return true;}
                if(!output.send(peer,new P(op,"","1",id))){end(false);return false;}
                connected();return true;
            }
            case "FRAME","AUDIO","CAM":{
                if(!active||!room.equals(id))return false;
                if(op.equals("FRAME")&&(!video||p.bytes().length>40960||!p.isJpeg()))return false;
                if(op.equals("AUDIO")&&p.bytes().length!=640)return false;
                return output.send(peer,new P(op,"","",id,0,p.bytes()));
            }
            default:return false;
        }
    }
    void receive(String from,P p){
        String op=p.op(),d=p.data(),id=p.id();
        if(!p.peer().isEmpty()||p.bytes().length>0&&!Set.of("PHOTO","AUDIO","FRAME").contains(op))return;
        if(!id.isEmpty()&&!id.matches("[a-f0-9]{8}-[a-f0-9]{4}-[a-f0-9]{4}-[a-f0-9]{4}-[a-f0-9]{12}"))return;
        switch(op){
            case "TEXT","PHOTO" -> {
                if(id.isEmpty()||!allow("inbox",20,1000))return;
                if(op.equals("PHOTO")&&(!d.isEmpty()||!p.isJpeg()||p.bytes().length>73728||!allow("photo-in",12,60000)))return;
                if(op.equals("TEXT")&&(d.isBlank()||d.length()>2000))return;
                local.accept(new P(op,me,d,from+"/"+id,System.currentTimeMillis(),p.bytes()));
            }
            case "RECEIVED" -> {
                Delivery item=pending.get(id);
                if(item==null||!item.peer.equals(from)||item.deadline<=System.nanoTime())return;
                pending.remove(id);
                local.accept(item.data);
                if(!item.nonce.isEmpty())local.accept(new P("ACK",from,item.nonce));
                delivered.put(id,new Delivery(from,new P("READ",from,"","",item.data.time(),Wire.NONE),"",0));
                if(delivered.size()>256)delivered.remove(delivered.keySet().iterator().next());
            }
            case "READ" -> {
                Delivery item=delivered.get(id);
                if(item!=null&&item.peer.equals(from)){delivered.remove(id);local.accept(item.data);}
            }
            case "TYPE" -> {if(allow("typing",8,1000))local.accept(new P("TYPE",from,""));}
            case "GAME" -> {if(game(from,d,true))local.accept(new P("GAME",from,d));}
            case "CALL" -> {
                if(id.isEmpty()||!(d.equals("0")||d.equals("1")))return;
                if(!room.isEmpty()||!allow("ring:"+from,5,60000)){output.send(from,new P("HANG","","",id));return;}
                peer=from;room=id;video=d.equals("1");active=false;incoming=true;
                deadline=System.nanoTime()+TimeUnit.SECONDS.toNanos(30);
                local.accept(new P("RING",from,d,id));
            }
            case "ANSWER","HANG","AUDIO","FRAME","CAM" -> {
                if(room.isEmpty()||!room.equals(id)||!peer.equals(from))return;
                if(op.equals("HANG")){end(false);return;}
                if(op.equals("ANSWER")){
                    if(!incoming&&!active&&d.equals("1"))connected();
                    return;
                }
                if(!active)return;
                if(op.equals("AUDIO")?p.bytes().length!=640:!video||op.equals("FRAME")&&(!p.isJpeg()||p.bytes().length>40960))return;
                local.accept(new P(op,from,"",room,0,p.bytes()));
            }
        }
    }
}
