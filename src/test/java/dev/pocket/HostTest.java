package dev.pocket;

import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.lang.reflect.InvocationTargetException;
import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.List;

/** Disposable TLS session and mock users. All sockets use IPv4 loopback exclusively. */
public final class HostTest {
    private static final String OWNER="SampleOwner",GUEST="SampleGuest";
    private static final String TOKEN="a".repeat(43),PIN="c".repeat(64);
    private static final String ADDRESS="192.168.1.123";
    private static final String EXAMPLE="pocket1|"+ADDRESS+"|24751|"+OWNER+"|"+TOKEN+"|"+PIN;

    private static void check(boolean condition,String what){
        if(!condition)throw new AssertionError(what);
    }
    private interface Action{void run() throws Exception;}
    private static void deny(Action action) throws Exception{
        try{action.run();throw new AssertionError("Expected rejection");}
        catch(IOException expected){/* Expected. */}
    }
    private static void parser() throws Exception{
        var valid=PrivateHost.parse(" "+EXAMPLE+"\n",OWNER);
        check(valid.host().equals(ADDRESS)&&valid.port()==24751&&valid.name().equals(OWNER)
                &&valid.token().equals(TOKEN)&&valid.pin().equals(PIN),"Fields");
        check(!valid.toString().contains(TOKEN)&&!valid.toString().contains(PIN),"Redaction");
        for(String ip:List.of("10.0.0.1","172.16.0.1","172.31.255.254","192.168.250.1"))
            check(ip.equals(PrivateHost.parse(EXAMPLE.replace(ADDRESS,ip),OWNER).host()),"LAN range");
        for(String ip:List.of("0.0.0.0","127.0.0.1","100.64.0.1","172.15.1.2","172.32.0.1","8.8.8.8",
                "10.002.1.1","10.0.0.256","10.0.1","10.0.0.-1","::1","localhost","192.168.1.2.invalid"))
            deny(()->PrivateHost.parse(EXAMPLE.replace(ADDRESS,ip),OWNER));
        for(String port:List.of("0","65536","99999999999","+41"," 42","-1","1.1"))
            deny(()->PrivateHost.parse(EXAMPLE.replace("24751",port),OWNER));
        for(String bad:List.of(EXAMPLE+"|x",EXAMPLE+" ".repeat(280),EXAMPLE.replace(TOKEN,"bad!"),
                EXAMPLE.replace(PIN,"0".repeat(63)),EXAMPLE.replace(PIN,"z".repeat(64)),
                EXAMPLE.replace("pocket1","pocket2"),EXAMPLE.replace(OWNER,"")))
            deny(()->PrivateHost.parse(bad,OWNER));
        deny(()->PrivateHost.parse(EXAMPLE,"sampleOwner"));
        deny(()->PrivateHost.parse(null,OWNER));
    }

    // Production start() rejects loopback. Exercise the same private binding path on a test socket.
    private static PrivateHost loopback(Path root,Inet4Address local,int port)throws Exception{
        check(local.isLoopbackAddress(),"Test attempted a non-loopback bind");
        var bind=PrivateHost.class.getDeclaredMethod("bind",Path.class,String.class,Inet4Address.class,int.class);
        bind.setAccessible(true);
        try{return (PrivateHost)bind.invoke(null,root,OWNER,local,port);}
        catch(InvocationTargetException wrapped){
            if(wrapped.getCause() instanceof Exception failure)throw failure;
            throw wrapped;
        }
    }
    private static PrivateHost.Invite verify(String code,String name)throws IOException{
        check(code.length()<=280&&code.startsWith("pocket1|127.0.0.1|"),"Loopback test invite");
        // Validate text format offline with a sample LAN address. Never dial that address.
        return PrivateHost.parse(code.replace("|127.0.0.1|","|"+ADDRESS+"|"),name);
    }
    private static final class Client implements AutoCloseable{
        final Socket socket;
        final DataInputStream in;
        final DataOutputStream out;
        Client(PrivateHost.Invite account,String token,boolean authorized)throws Exception{
            socket=Wire.dial("127.0.0.1",account.port(),account.pin());
            try{
                socket.setSoTimeout(4_000);
                in=new DataInputStream(socket.getInputStream());out=new DataOutputStream(socket.getOutputStream());
                out.writeInt(0x504F4301);out.writeUTF(account.name());out.writeUTF(token);out.flush();
                String result=in.readUTF();
                check(result.equals(authorized?"OK":"Invalid account or token"),"Authentication status");
            }catch(Throwable error){socket.close();throw error;}
        }
        void send(String op,String name,String body)throws IOException{
            new Wire.P(op,name,body).write(out);out.flush();
        }
        Wire.P expect(String op)throws IOException{
            for(int i=0;i<40;i++){
                Wire.P packet=Wire.P.read(in);
                if(packet.op().equals(op))return packet;
            }
            throw new AssertionError("Expected "+op);
        }
        public void close()throws IOException{socket.close();}
    }
    private static void checkFiles(Path folder,PrivateHost.Invite owner,PrivateHost.Invite guest)throws IOException{
        try(var entries=Files.walk(folder)){
            check(entries.noneMatch(p->p.getFileName().toString().endsWith(".p12")||
                    p.getFileName().toString().startsWith("session-")),"Key artifacts left behind");
        }
        String data=Files.readString(folder.resolve("owner-sampleowner/users.properties"));
        check(!data.contains(owner.token())&&!data.contains(guest.token()),"Raw credentials on disk");
    }
    private static void sessions(Path root)throws Exception{
        Inet4Address loop=(Inet4Address)InetAddress.getByAddress(new byte[]{127,0,0,1});
        PrivateHost.Invite first,guest;
        String number;
        try(ServerSocket occupied=new ServerSocket(0,1,loop);
            PrivateHost host=loopback(root,loop,occupied.getLocalPort())){
            check(host.port()>0&&host.port()!=occupied.getLocalPort(),"Alternate port");
            deny(()->loopback(root,loop,0));
            first=verify(host.ownerInvite(),OWNER);
            deny(()->host.invite(OWNER));
            deny(()->host.invite("bad name"));
            var outdated=verify(host.invite(GUEST),GUEST);
            guest=verify(host.invite(GUEST),GUEST);
            check(!guest.token().equals(outdated.token()),"Guest code rotation");
            check(first.port()==host.port()&&guest.pin().equals(first.pin()),"Shared host");
            deny(()->host.invite("sampleguest"));
            checkFiles(root,first,guest);
            try(Client ignored=new Client(guest,outdated.token(),false)){}
            try(Client a=new Client(first,first.token(),true);Client b=new Client(guest,guest.token(),true)){
                a.expect("READY");b.expect("READY");
                deny(()->host.invite(GUEST));
                a.send("REQUEST",GUEST,"");b.expect("REQUEST");b.send("ACCEPT",OWNER,"");
                number=a.expect("CONTACT").data();b.expect("CONTACT");
                check(!number.isBlank(),"Contact number");
                a.send("TEXT",GUEST,"Saved example");b.expect("TEXT");
            }
        }
        PrivateHost next=loopback(root,loop,0);
        try(next){
            var owner=verify(next.ownerInvite(),OWNER);
            check(!owner.pin().equals(first.pin())&&!owner.token().equals(first.token()),"New session");
            deny(()->{
                try(Socket ignored=Wire.dial("127.0.0.1",owner.port(),first.pin())){
                    throw new AssertionError("Prior certificate accepted");
                }
            });
            try(Client ignored=new Client(owner,first.token(),false)){}
            var oldGuest=new PrivateHost.Invite(ADDRESS,owner.port(),GUEST,guest.token(),owner.pin());
            try(Client ignored=new Client(oldGuest,guest.token(),false)){}
            var again=verify(next.invite(GUEST),GUEST);
            try(Client a=new Client(owner,owner.token(),true);Client b=new Client(again,again.token(),true)){
                check(number.equals(a.expect("CONTACT").data()),"Contact number changed");
                check("Saved example".equals(b.expect("TEXT").data()),"Message history");
            }
            checkFiles(root,owner,again);
        }
        next.close();check(next.ownerInvite().isEmpty(),"Closed host exposed invite");deny(()->next.invite(GUEST));
    }
    public static void main(String[] args)throws Exception{
        parser();
        Path base=Files.createDirectories(Path.of("work","host-test"));
        Path root=Files.createTempDirectory(base,"tls-");
        try{sessions(root);}
        finally{
            try(var entries=Files.walk(root)){
                for(Path path:entries.sorted(Comparator.reverseOrder()).toList())Files.deleteIfExists(path);
            }
        }
        System.out.println("PrivateHost checks passed: local TLS, parsing, fallback port, rotation, persistence and cleanup.");
    }
}
