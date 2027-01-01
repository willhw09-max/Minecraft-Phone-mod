package dev.pocket;

import java.io.IOException;
import java.lang.reflect.InvocationTargetException;
import java.time.Instant;
import java.time.YearMonth;
import java.time.ZoneOffset;
import java.util.List;
import static dev.pocket.CloudMediaTest.field;

/** Synthetic directory packets only. No socket, account or system clock changes. */
public final class TokenBalanceTest {
    private static int checks;
    private static void check(boolean ok,String reason){
        if(!ok)throw new AssertionError(reason);
        checks++;
    }
    private static Wire.P directory(Cloud c,String line)throws Exception{
        var parser=Cloud.class.getDeclaredMethod("directory",String.class);
        parser.setAccessible(true);
        try{return (Wire.P)parser.invoke(c,line);}
        catch(InvocationTargetException failure){
            if(failure.getCause() instanceof IOException bad)throw bad;
            throw failure;
        }
    }
    private static String row(String data,long timestamp){
        return "USAGE\t\t"+data.replace(",","%2C")+"\t\t"+timestamp+"\t";
    }
    private static void reject(Cloud c,String line)throws Exception{
        try{directory(c,line);throw new AssertionError("Expected rejection of "+line);}
        catch(IOException expected){checks++;}
    }
    // -1 simulates an older Worker for UI tests.
    static Cloud attach(Comms net,String number,int usedFrames)throws Exception{
        Cloud c=new Cloud(net.me,net.accountEpoch,net.connectionEpoch);
        field(c,"expected","P"+number);
        directory(c,"FEATURES\t\ttls1\t\t1\t");
        directory(c,"READY\t\t"+number+"\t\t1\t");
        field(net,"cloud",c);
        net.cloudMode=net.online=true;net.number=number;net.status="Connected";
        if(usedFrames!=-1){
            Instant now=Instant.now();
            String month=YearMonth.from(now.atZone(ZoneOffset.UTC)).toString();
            directory(c,row(month+",400,500,"+usedFrames,now.toEpochMilli()));
        }
        return c;
    }
    private static void protocol()throws Exception{
        long december=Instant.parse("2026-12-31T23:59:00Z").toEpochMilli();
        long january=december+60_000;
        String first=row("2026-12,400,500,1",december);
        try(Cloud c=new Cloud("Alex")){
            reject(c,first);
            directory(c,"FEATURES\t\ttls1\t\t1\t");
            reject(c,first);
            directory(c,"READY\t\t1111111\t\t1\t");
            reject(c,first); // No matching verified session.
        }
        try(Comms net=new Comms("Alex");Cloud c=attach(net,"1111111",-1)){
            check(net.tokenBalance()==null,"legacy Worker does not invent an allowance");
            reject(c,first.replace("USAGE\t\t","USAGE\tP2222222\t"));
            reject(c,first+"extra");
            reject(c,first.replace("\t\t"+december,"\tid\t"+december));
            for(String data:List.of("2026-12,400,500,-1","2026-12,400,500,+1","2026-12,400,500,01",
                    "2026-12,400,500,200001","2026-12,400,600,1","2026-12,450,500,1",
                    "2026-13,400,500,1","2026-11,400,500,1","2026-1,400,500,0","2026-12,400,500,0,",
                    "2026-12,400,500,1.0","2026-12,400,500,0%0A","2026-12,400,500,1000000000000"))
                reject(c,row(data,december));
            check(net.tokenBalance()==null,"rejected controls cannot create a balance");
            check(directory(c,first)==null&&net.tokenBalance().equals(new TokenBalance("2026-12",1)),
                  "valid usage is consumed by the directory");
            directory(c,first);
            check(net.tokenBalance().usedFrames()==1,"unchanged heartbeat");
            reject(c,row("2026-12,400,500,0",december));
            directory(c,row("2026-12,400,500,200000",december));
            check(net.tokenBalance().usedFrames()==TokenBalance.MAX_FRAMES,"final update at cap");
            check(net.tokenBalance().freshnessMillis(january-1)==1,"expiry at UTC reset");
            directory(c,row("2027-01,400,500,0",january));
            check(net.tokenBalance().equals(new TokenBalance("2027-01",0)),"UTC rollover");
            reject(c,first);
            reject(c,row("2027-03,400,500,0",Instant.parse("2027-03-01T00:00:00Z").toEpochMilli()));
            field(c,"usageDeadline",System.nanoTime()-1);
            check(net.tokenBalance()==null,"stale snapshot hidden");
            directory(c,row("2027-01,400,500,12",january+25_000));
            check(net.tokenBalance().usedFrames()==12,"fresh heartbeat");
        }
    }
    private static void scope()throws Exception{
        try(Comms net=new Comms("Alex")){
            Cloud c=attach(net,"1111111",12345);
            check(net.tokenBalance().usedFrames()==12345,"connected snapshot");
            net.number="2222222";check(net.tokenBalance()==null,"wrong number");net.number="1111111";
            net.cloudMode=false;check(net.tokenBalance()==null,"private relay");net.cloudMode=true;
            net.online=false;check(net.tokenBalance()==null,"offline");net.online=true;
            net.accountEpoch++;check(net.tokenBalance()==null,"account changed");net.accountEpoch--;
            net.connectionEpoch++;check(net.tokenBalance()==null,"socket changed");net.connectionEpoch--;
            c.close();check(net.tokenBalance()==null,"closed socket");
            net.disconnect();
            attach(net,"1111111",7);
            net.setCloudPaused(true);check(net.tokenBalance()==null,"pause");
            net.setCloudPaused(false);check(net.tokenBalance()==null,"unpause does not restore a stale balance");
            attach(net,"1111111",91);
            net.disconnect();check(net.tokenBalance()==null,"disconnect");
            attach(net,"1111111",-1);check(net.tokenBalance()==null,"reconnect waits for new data");
        }
    }
    public static void main(String[] args)throws Exception{
        check(TokenBalance.TOKENS==400&&TokenBalance.PER_TOKEN==500&&TokenBalance.MAX_FRAMES==200_000,"rates");
        protocol();scope();
        System.out.println("Token balance PASS "+checks+" checks");
    }
}
