package dev.pocket;

import java.util.*;

/** Client-thread drafts are scoped to one explicit relay session. Automatic reconnects retain them. */
final class Drafts {
    private record Pending(String id,String content,long deadline){}
    private final Map<String,Pending> pending=new HashMap<>();
    private final Map<String,String> unconfirmed=new HashMap<>();
    private long account;
    boolean waiting(String peer){return pending.containsKey(peer);}
    void sync(Phone p){
        long epoch=p.net.accountEpoch;
        if(account!=epoch){
            account=epoch;
            pending.clear();unconfirmed.clear();
            p.inputs.keySet().removeIf(k->k.startsWith("chat.")||k.equals("digits")||k.equals("username"));
            p.match=p.challenger=p.selectedGame=p.peer=p.sender=p.target=p.note="";
            p.noteUntil=0;p.sharePosition=false;p.select=false;p.games.friend="";
            p.stack.clear();p.recent.clear();p.photoShare.reset();
            if(!p.photoOrigin.isEmpty()){p.photoOrigin="";p.photo=null;}
            if(!Set.of("Network","Wi-Fi","Home","Lock").contains(p.page))p.home();
            p.ready=false;
        }
        for(var it=pending.entrySet().iterator();it.hasNext();){
            var e=it.next();
            if(System.nanoTime()-e.getValue().deadline<0&&p.net.online&&p.net.contacts.contains(e.getKey()))continue;
            it.remove();
            String key="chat."+e.getKey();
            if(p.get(key).isEmpty())p.inputs.put(key,e.getValue().content);
            else unconfirmed.put(e.getKey(),e.getValue().content);
            p.info("Send unconfirmed. Check chat before retrying.");
        }
    }
    void send(Phone p){send(p,p.peer);}
    void send(Phone p,String peer){
        synchronized(p.net){
            if(p.net.accountEpoch!=account){sync(p);return;}
            String key="chat."+peer,raw=p.get(key);
            if(raw.isBlank()||waiting(peer))return;
            if(unconfirmed.containsKey(peer)){p.info("Review the previous draft first");return;}
            String id=UUID.randomUUID().toString();
            if(!p.net.sendDraft(peer,raw.strip(),id)){p.info("Contact unavailable. Draft kept.");return;}
            pending.put(peer,new Pending(id,raw,System.nanoTime()+(p.net.cloudMode?18_000_000_000L:8_000_000_000L)));
            p.inputs.remove(key);p.scroll=0;p.select=false;
        }
    }
    void ack(Phone p,String peer,String nonce){
        Pending item=pending.get(peer);
        if(item!=null&&item.id.equals(nonce))pending.remove(peer);
    }
    void controls(Phone p,int extra){
        String peer=p.peer,key="chat."+peer;
        if(!unconfirmed.containsKey(peer))return;
        p.rect(12,449-extra,336,56,14,p.tile);
        p.text("Unconfirmed draft",23,466-extra,-13,p.ink);
        p.text(p.fit(unconfirmed.get(peer),143,12),23,487-extra,12,p.sub);
        p.button("Swap",174,457-extra,77,38,Display.BLUE,()->{
            String current=p.get(key);
            p.inputs.put(key,unconfirmed.remove(peer));
            if(!current.isEmpty())unconfirmed.put(peer,current);
            p.select=false;
        });
        p.button("Discard",257,457-extra,83,38,Display.RED,()->unconfirmed.remove(peer));
    }
}