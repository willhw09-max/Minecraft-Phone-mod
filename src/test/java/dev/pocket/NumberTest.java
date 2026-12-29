package dev.pocket;

import java.io.IOException;
import java.io.InputStream;
import java.net.InetAddress;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import java.util.function.BooleanSupplier;

/** Local disposable accounts only. Never prints credentials or assigned numbers. */
public final class NumberTest {
    private static final InetAddress LOOP=InetAddress.getLoopbackAddress();
    private static int checks;
    private static void check(boolean ok,String what){
        if(!ok)throw new AssertionError(what);
        checks++;
    }
    private static void await(String what,BooleanSupplier test)throws Exception{
        long end=System.nanoTime()+6_000_000_000L;
        while(!test.getAsBoolean()&&System.nanoTime()<end)Thread.sleep(8);
        check(test.getAsBoolean(),what);
    }
    private static void join(Comms c,Relay r,String token)throws Exception{
        c.connect(LOOP.getHostAddress(),r.port(),token);
        await("authorized and enrolled",()->c.online&&c.number.matches("[1-9][0-9]{6}"));
    }
    private static void reject(Comms c,Relay r,String token)throws Exception{
        c.connect(LOOP.getHostAddress(),r.port(),token);
        await("old token refused",()->!c.online&&c.status.startsWith("Invalid account"));
        check(c.numbers.isEmpty()&&c.number.isEmpty(),"no directory on failed login");
    }
    private static void refused(Relay r,String n)throws IOException{
        try{r.invite(n);throw new AssertionError("unexpected invite");}
        catch(IOException expected){checks++;}
    }
    private static void dial(Comms from,Comms to,boolean video)throws Exception{
        String dialed=to.number;
        String name=from.numbers.entrySet().stream().filter(e->dialed.equals(e.getValue()))
            .map(Map.Entry::getKey).findFirst().orElseThrow();
        from.call(name,video);
        await("call by accepted number",()->to.incoming&&to.caller.equals(from.me)&&to.video==video);
        to.answer(true);
        await("answered",()->from.active&&to.active);
        check(!from.camera&&!from.mic&&!to.camera&&!to.mic,"no automatic media capture");
        from.hangup();await("hung up",()->to.callId.isEmpty()&&!from.active);
    }
    private static void generic(Comms c,String digits)throws Exception{
        c.events.clear();c.requestNumber(digits);
        await("no identifying response",()->c.events.stream().anyMatch(e->e.from().isEmpty()&&e.text().equals("Request sent if available")));
    }
    private static void checkHashes(Path dir,String... tokens)throws Exception{
        Properties values=new Properties();
        try(InputStream in=Files.newInputStream(dir.resolve("users.properties"))){values.load(in);}
        check(values.values().stream().allMatch(s->s.toString().matches("[0-9a-f]{64}")),"only digests in account file");
        String data=Files.readString(dir.resolve("users.properties"))+Files.readString(dir.resolve("numbers.properties"));
        for(String token:tokens)check(token.length()==43&&!data.contains(token),"token excluded from disk");
        Properties assigned=new Properties();
        try(InputStream in=Files.newInputStream(dir.resolve("numbers.properties"))){assigned.load(in);}
        check(assigned.size()==new HashSet<>(assigned.values()).size()&&assigned.keySet().containsAll(values.keySet()),"unique allocations");
    }
    public static void main(String[] args)throws Exception{
        Files.createDirectories(Path.of("build"));
        Path dir=Files.createTempDirectory(Path.of("build"),"numbers-");
        String host=Relay.provision(dir,"Host"),first,second,third;
        String aNumber,bNumber;
        Relay r=new Relay(dir,LOOP,0,null);
        try(r;Comms a=new Comms("Host");Comms b=new Comms("Guest");Comms c=new Comms("Other")){
            Thread.startVirtualThread(r::run);
            join(a,r,host);
            refused(r,"Host");refused(r,"host");refused(r,"Not valid");refused(r,"");
            first=r.invite("Guest");third=r.invite("Other");refused(r,"gUest");
            join(b,r,first);join(c,r,third);
            aNumber=a.number;bNumber=b.number;
            check(Set.of(aNumber,bNumber,c.number).size()==3,"distinct numbers");
            await("presence active",()->c.present.contains("Guest")&&c.present.contains("Host"));
            check(c.numbers.isEmpty()&&a.numbers.isEmpty(),"no public aliases");
            a.requestNumber(null);a.requestNumber(" 1234567");a.requestNumber("12345678");a.requestNumber("１２３４５６７");
            check(a.events.stream().filter(e->e.text().equals("Enter exactly 7 digits")).count()==4,"exact ASCII digits only");
            generic(a,"0000000");generic(a,bNumber);
            await("number request received",()->b.requests.contains("Host"));
            check(a.numbers.isEmpty()&&b.numbers.isEmpty()&&c.numbers.isEmpty(),"mutual consent required");
            b.accept("Host");
            await("both accepted numbers",()->bNumber.equals(a.numbers.get("Guest"))&&aNumber.equals(b.numbers.get("Host")));
            check(c.numbers.isEmpty()&&a.numbers.size()==1&&b.numbers.size()==1,"accepted names only");
            dial(a,b,false);dial(b,a,true);
            b.block("Host",true);
            await("block clears both aliases",()->a.numbers.isEmpty()&&b.numbers.isEmpty()&&b.blocked.contains("Host"));
            generic(a,bNumber);
            b.block("Host",false);await("unblock",()->!b.blocked.contains("Host"));
            check(a.numbers.isEmpty()&&b.numbers.isEmpty()&&b.requests.isEmpty(),"unblock needs new consent");
            a.request("Guest");await("name request",()->b.requests.contains("Host"));
            b.accept("Host");await("name acceptance also shares alias",()->bNumber.equals(a.numbers.get("Guest")));
            a.send("Guest","persistent");
            await("message",()->b.messages("Host").size()==1);
            refused(r,"Guest");
            b.disconnect();await("guest left",()->!a.present.contains("Guest"));
            check(b.number.isEmpty()&&b.numbers.isEmpty(),"local disconnect clears numbers");
            second=r.invite("Guest");check(!second.equals(first),"new access");
            reject(b,r,first);join(b,r,second);
            check(b.number.equals(bNumber)&&aNumber.equals(b.numbers.get("Host"))&&b.messages("Host").size()==1,"rotation preserves data");
            checkHashes(dir,host,first,second,third);
            c.events.clear();
            for(int i=0;i<13;i++)c.requestNumber("0000000");
            await("number requests rate limited",()->c.events.stream().anyMatch(e->e.text().startsWith("Too many requests")));
        }
        refused(r,"Later");
        try(Relay restarted=new Relay(dir,LOOP,0,null);Comms a=new Comms("Host");Comms b=new Comms("Guest")){
            Thread.startVirtualThread(restarted::run);
            join(a,restarted,host);join(b,restarted,second);
            check(a.number.equals(aNumber)&&b.number.equals(bNumber),"stable across restart");
            check(a.numbers.equals(Map.of("Guest",bNumber))&&b.numbers.equals(Map.of("Host",aNumber)),"private roster restored");
            check(b.messages("Host").size()==1&&!b.recent.isEmpty(),"history preserved");
        }
        String next=Relay.newHostSession(dir,"Host");
        try(Relay hosted=new Relay(dir,LOOP,0,null);Comms a=new Comms("Host");Comms b=new Comms("Guest");Comms c=new Comms("Other")){
            Thread.startVirtualThread(hosted::run);
            reject(a,hosted,host);reject(b,hosted,second);reject(c,hosted,third);
            join(a,hosted,next);
            String fresh=hosted.invite("Guest");join(b,hosted,fresh);
            check(a.number.equals(aNumber)&&b.number.equals(bNumber)&&b.messages("Host").size()==1,"session renewal preserves aliases and messages");
            checkHashes(dir,next,fresh);
        }
        Path empty=Files.createTempDirectory(Path.of("build"),"new-host-");
        String fresh=Relay.newHostSession(empty,"Fresh");
        try(Relay initial=new Relay(empty,LOOP,0,null);Comms client=new Comms("Fresh")){
            Thread.startVirtualThread(initial::run);join(client,initial,fresh);
            check(client.numbers.isEmpty(),"initial host enrollment");
        }
        System.out.println("NumberTest PASS  "+checks+" checks");
    }
}

