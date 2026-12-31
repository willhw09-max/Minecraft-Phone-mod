package dev.pocket;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import javax.imageio.ImageIO;

/** Isolated local address book. No login, audio device, public directory or remote calls. */
public final class ContactNamesTest {
    private static final String A="P2345678",B="P3456789",ME="1234567";
    private static int checks;
    private static void check(boolean ok,String message){
        if(!ok)throw new AssertionError(message);
        checks++;
    }
    private static void setup(Phone p){
        p.home();p.net.cloudMode=true;p.net.online=true;p.net.number=ME;
        p.net.contacts.addAll(List.of(A,B));p.net.numbers.putAll(Map.of(A,"2345678",B,"3456789"));
        p.net.present.add(A);p.net.present.add(B);
    }
    private static void draw(Phone p){
        p.transition=p.wake=p.noticeStart=p.noteUntil=0;p.render();
    }
    private static void shot(Phone p,String name)throws Exception{
        draw(p);
        if(Boolean.getBoolean("pocket.contactPreviews"))
            ImageIO.write(p.portrait,"png",Path.of("build","contacts-"+name+".png").toFile());
    }
    private static void tap(Phone p,int x,int y){
        draw(p);p.click(x,y,0);p.release(x,y);
    }
    private static void edit(Phone p){
        tap(p,322,54);
        check(p.contactNames.editing()&&p.input.equals(ContactNames.FIELD),"name field active");
    }
    private static void fill(Phone p,String value){
        p.key(65,true,"");p.key(86,true,value);
    }
    public static void main(String[] args)throws Exception{
        Path dir=Files.createTempDirectory("contact-names");
        try(Phone p=new Phone(dir,"PlayerOne")){
            setup(p);p.open("Contacts");
            tap(p,108,108);check(p.peer.equals(A)&&p.page.equals("Contact"),"open first contact");
            check(p.displayPeer(A).equals("234-5678"),"original number visible");
            edit(p);p.type("Ocean Crew");shot(p,"edit");fill(p,"  Ocean   Crew  ");
            tap(p,313,54);check(!p.contactNames.editing()&&p.displayPeer(A).equals("Ocean Crew"),"save cleaned label");
            check(p.input.isEmpty()&&!p.inputs.containsKey(ContactNames.FIELD),"draft cleared");
            check(ContactNames.identity(p,A).equals("234-5678"),"number retained for identity check");
            check(p.net.contacts.equals(java.util.Set.of(A,B))&&p.net.numbers.get(A).equals("2345678"),"unchanged routing");
            shot(p,"card");
            edit(p);fill(p,"Discard me");tap(p,44,52);
            check(p.displayPeer(A).equals("Ocean Crew")&&p.page.equals("Contact"),"cancel without leaving card");
            edit(p);fill(p,"Discard me");p.back();
            check(!p.contactNames.editing()&&p.displayPeer(A).equals("Ocean Crew"),"back cancels");
            edit(p);
            for(String invalid:List.of("     ","\u200B","\u202Ehello","z".repeat(33),"\uD800","\u2800")){
                fill(p,invalid);p.key(257,false,"");
                check(p.contactNames.editing()&&p.displayPeer(A).equals("Ocean Crew"),"reject invisible, direction override, invalid or long name");
            }
            fill(p,"Mira 🌙");p.key(257,false,"");
            check(p.displayPeer(A).equals("Mira 🌙")&&!p.contactNames.editing(),"Unicode and Enter");
            check(p.net.events.isEmpty(),"no chat or call while editing");
            p.back();check(p.page.equals("Contacts"),"back to list");
            tap(p,90,108);check(p.peer.equals(B),"alphabetical order follows saved display names");
            edit(p);fill(p,"Ava");tap(p,318,51);p.back();shot(p,"list");
            tap(p,94,110);check(p.peer.equals(B)&&p.displayPeer(B).equals("Ava"),"second contact independent");
            tap(p,120,310);check(p.page.equals("Thread")&&p.peer.equals(B)&&p.input.equals("chat."+B),"messages retain original recipient");
            p.type("Do not overwrite this draft");tap(p,151,48);edit(p);fill(p,"Ava L.");tap(p,314,54);p.back();
            check(p.page.equals("Thread")&&p.peer.equals(B)&&p.get("chat."+B).equals("Do not overwrite this draft"),"editing from chat preserves draft and recipient");
            p.home();p.open("Keypad");p.inputs.put("digits","2345678");
            check(p.contactByNumber().equals(A),"keypad resolves original contact");
            p.net.caller=A;p.net.incoming=true;p.net.callId="fixture";
            check(Alerts.incomingTitle(p,Alerts.incoming(p)).equals("Mira 🌙"),"incoming call shows name");
            p.album.set("alerts.anonymous",true);
            check(Alerts.incomingTitle(p,Alerts.incoming(p)).equals("Incoming call"),"anonymous call keeps name hidden");
            p.net.incoming=false;p.net.caller=p.net.callId="";
            p.net.recent.add(new Comms.Call(A,false,"Missed",1234L));
            check(p.alerts.feed.rows(p).getFirst().title().equals("Phone"),"anonymous missed call");
            p.album.set("alerts.anonymous",false);
            check(p.alerts.feed.rows(p).getFirst().title().equals("Mira 🌙"),"notification center uses label");
            p.home();p.openAs("Contact",A);edit(p);fill(p,"Stale");
            draw(p);Runnable late=p.hits.stream().filter(h->h.box().contains(316,54)).findFirst().orElseThrow().action();
            p.net.accountEpoch++;late.run();
            check(p.displayPeer(A).equals("Mira 🌙"),"reject a late save from a previous account");
            draw(p);check(p.page.equals("Home")&&!p.contactNames.editing(),"account change clears contact screen");
            p.openAs("Contact",A);
            edit(p);fill(p,"Blocked");p.net.blocked.add(A);p.contactNames.save(p);p.net.blocked.remove(A);
            check(p.displayPeer(A).equals("Mira 🌙"),"blocked contact cannot be renamed");
            edit(p);fill(p,"Deleted");p.net.contacts.remove(A);p.contactNames.save(p);
            check(p.displayPeer(A).equals("234-5678"),"request or removed contact does not inherit alias");
            p.net.contacts.add(A);check(p.displayPeer(A).equals("Mira 🌙"),"unchanged after contact removal");
            edit(p);fill(p,"Lost draft");p.openAs("Contact",B);
            check(!p.contactNames.editing()&&!p.inputs.containsKey(ContactNames.FIELD),"identity switch clears editor");
            p.net.number="7777777";check(p.displayPeer(B).equals("345-6789"),"scope by cloud account");
            p.net.number=ME;p.net.cloudMode=false;check(p.displayPeer(B).equals(B),"separate local and cloud namespaces");
            p.net.cloudMode=true;p.openAs("Contact",A);
            edit(p);tap(p,136,442);tap(p,42,52);
            check(p.displayPeer(A).equals("Mira 🌙"),"cancel staged reset");
            p.album.set("dark",true);edit(p);shot(p,"edit-dark");p.back();shot(p,"card-dark");
            for(String route:List.of("Contacts","Messages","Phone","FaceTime","Safety code","Contact","Thread")){
                p.home();p.openAs(route,A);draw(p);check(p.page.equals(route),"render "+route);
            }
        }
        try(Phone p=new Phone(dir,"PlayerOne")){
            setup(p);
            check(p.displayPeer(A).equals("Mira 🌙")&&p.displayPeer(B).equals("Ava L."),"persist after restart");
            p.openAs("Contact",A);edit(p);tap(p,112,443);tap(p,312,51);
            check(p.displayPeer(A).equals("234-5678"),"restore original number");
            p.home();p.net.cloudMode=false;p.net.contacts.add("Taylor");p.openAs("Contact","Taylor");
            edit(p);fill(p,"Tay");tap(p,314,50);
            check(p.displayPeer("Taylor").equals("Tay"),"local contact can have a name");
            p.net.contactDomain="second";check(p.displayPeer("Taylor").equals("Taylor"),"different relay domain");
        }
        try(Phone p=new Phone(dir,"PlayerTwo")){
            setup(p);check(p.displayPeer(B).equals("345-6789"),"different Minecraft account");
        }
        try(Phone p=new Phone(dir,A)){
            setup(p);p.net.contacts.remove(A);p.net.contacts.add("N2345678");
            p.openAs("Contact","N2345678");edit(p);fill(p,"Nova");tap(p,314,50);
            check(p.displayPeer("N2345678").equals("Nova")&&p.displayPeer(A).equals("234-5678"),"Cloud contact ID colliding with our Minecraft username");
        }
        try(Phone p=new Phone(dir,"PlayerOne")){
            setup(p);
            check(p.displayPeer(A).equals("234-5678")&&p.displayPeer(B).equals("Ava L."),"reset survives restart without changing other names");
            check(UserGuide.TOPICS.stream().anyMatch(t->t.matches("rename contact")&&t.target().equals("Contacts")),"offline guide entry");
        }
        System.out.println("Contact names PASS "+checks+" checks");
    }
}
