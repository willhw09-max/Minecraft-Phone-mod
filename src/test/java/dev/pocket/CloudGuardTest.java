package dev.pocket;

import dev.pocket.Wire.P;
import java.io.IOException;
import java.lang.reflect.InvocationTargetException;
import java.nio.file.*;
import static dev.pocket.CloudMediaTest.field;

/** Disposable in-memory directory and device only. No socket or account. */
public final class CloudGuardTest {
    private static final String A="1111111",B="2222222",PEER="P"+B;
    private static int count;
    private static void check(boolean ok,String label){
        if(!ok)throw new AssertionError(label);
        count++;
    }
    private static P directory(Cloud c,String op,String peer,String data)throws Exception{
        var method=Cloud.class.getDeclaredMethod("directory",String.class);
        method.setAccessible(true);
        try{return (P)method.invoke(c,op+"\t"+peer+"\t"+data+"\t\t1\t");}
        catch(InvocationTargetException e){
            if(e.getCause() instanceof IOException bad)throw bad;
            throw e;
        }
    }
    private static void reject(Cloud c,String op,String peer,String data)throws Exception{
        try{directory(c,op,peer,data);throw new AssertionError("Expected invalid "+op);}
        catch(IOException ok){count++;}
    }
    private static Cloud fixture(Path dir)throws Exception{
        Cloud c=new Cloud(PEER); // exercise N-number alias on a username collision
        field(c,"identityFolder",dir);
        var method=Cloud.class.getDeclaredMethod("restoreBlocks");
        method.setAccessible(true);method.invoke(c);
        field(c,"expected","P"+A);
        directory(c,"FEATURES","","tls1");
        return c;
    }
    public static void main(String[] ignored)throws Exception{
        Path root=Files.createTempDirectory("pocket-directory-");
        String alias="N"+B;
        try(Cloud c=fixture(root)){
            reject(c,"CONTACT","P"+A,A);
            reject(c,"READY","","1234567");
            check(directory(c,"REQUEST",PEER,"").peer().equals(alias),"directory alias");
            directory(c,"READY","",A);
            reject(c,"READY","",A);
            reject(c,"REMOVE",PEER,"unexpected");
            reject(c,"INFO","","custom message");
            check(directory(c,"REQUEST",PEER,"")==null,"no duplicate request");
            check(directory(c,"CONTACT",PEER,B)==null,"no unsolicited promotion");
            check(!c.send(new P("ACCEPT","P3333333","")),"accept requires a pending request");
            check(c.send(new P("ACCEPT",alias,"")),"explicit local accept");
            check(directory(c,"CONTACT",PEER,B).peer().equals(alias),"confirmed contact");
            check(directory(c,"CONTACT",PEER,B)==null,"idempotent contact");
            check(c.send(new P("BLOCK",alias,"1")),"local block");
            check(c.read().op().equals("REMOVE")&&c.read().op().equals("BLOCK"),"immediate removal and block");
            check(directory(c,"BLOCK",PEER,"0")==null,"relay cannot unblock");
            check(directory(c,"REQUEST",PEER,"")==null&&directory(c,"CONTACT",PEER,B)==null,"blocked directory entries ignored");
            check(new CloudBlocks(root).saved().contains(PEER),"device block persisted");
        }
        try(Cloud c=fixture(root)){
            check(c.read().peer().equals(alias),"local block restored without relay");
            check(directory(c,"CONTACT",PEER,B)==null,"reconnect cannot override local block");
            directory(c,"READY","",A);
            check(!c.send(new P("REQUEST_NUMBER","",B)),"blocked number stays blocked");
            check(c.send(new P("BLOCK",alias,"0")),"local unblock");
            check(c.read().data().equals("0")&&new CloudBlocks(root).saved().isEmpty(),"saved unblock");
            check(directory(c,"REQUEST",PEER,"")!=null,"fresh request after unblock");
            check(directory(c,"REMOVE",PEER,"")!=null,"cancelled request removed");
            check(!c.send(new P("ACCEPT",alias,"")),"stale accept ignored");
            for(int i=0;i<24;i++)directory(c,"REQUEST","P"+(3000000+i),"");
            reject(c,"REQUEST","P4444444","");
        }
        try(Cloud c=fixture(root)){
            check(directory(c,"BLOCK",PEER,"1").peer().equals(alias),"initial server block synced");
            directory(c,"READY","",A);
            check(directory(c,"REQUEST",PEER,"")==null,"server block respected");
            check(c.send(new P("BLOCK",alias,"0"))&&c.read().data().equals("0"),"unblock synced contact");
            check(directory(c,"REQUEST",PEER,"")!=null,"contact can request again");
            check(c.send(new P("BLOCK",alias,"1"))&&c.send(new P("BLOCK",alias,"0")),"rapid local change");
            check(directory(c,"BLOCK",PEER,"1")==null&&directory(c,"BLOCK",PEER,"0")==null,"late echoes ignored");
            check(directory(c,"REQUEST",PEER,"")!=null&&new CloudBlocks(root).saved().isEmpty(),"latest local choice wins");
        }
        try(Cloud c=fixture(root)){
            for(int i=0;i<64;i++)directory(c,"CONTACT","P"+(3000000+i),""+(3000000+i));
            reject(c,"CONTACT",PEER,B);
        }
        var ingress=new Cloud.Ingress();
        long t=System.nanoTime();
        for(int i=0;i<512;i++)if(!ingress.admit(true,10,true,t))throw new AssertionError("normal directory sync");
        check(!ingress.admit(true,1,true,t),"control budget");
        check(ingress.admit(true,1,true,t+1_000_000_000L),"next interval");
        for(int i=0;i<128;i++)if(!ingress.admit(false,96*1024,true,t+1_000_000_000L))throw new AssertionError("normal media");
        check(!ingress.admit(false,1,true,t+1_000_000_000L),"binary budget");
        System.out.println("CloudGuardTest PASS "+count+" checks");
    }
}
