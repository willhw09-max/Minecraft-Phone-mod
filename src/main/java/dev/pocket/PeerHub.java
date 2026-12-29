package dev.pocket;

import java.io.*;
import java.net.*;
import java.nio.file.*;
import java.security.*;
import java.security.cert.CertificateException;
import java.security.cert.X509Certificate;
import java.util.*;
import java.util.concurrent.*;
import javax.net.ssl.*;
import dev.pocket.RelayPairs.Friend;

/** Private, one-hop transport for two host phones. Guest login tokens never travel on this channel. */
final class PeerHub implements AutoCloseable {
    private static final int MAGIC=0x50445031, DEFAULT_PORT=24752;
    private static final SecureRandom RNG=new SecureRandom();
    private static final long LIFE=300_000_000_000L;
    record Code(String address,int port,String name,String number,String pin,String secret){
        @Override public String toString(){return "Pocket pairing code [private]";}
        String encode(){return String.join("|","pocket-pair1",address,String.valueOf(port),name,number,pin,secret);}
        Friend friend(){return new Friend(name,number,pin,address,port,false);}
    }
    record Ask(String name,String number,String pin,CompletableFuture<Boolean> answer){}
    private record Ticket(String digest,long expires){}
    private final Relay relay;
    private final RelayPairs routes;
    private final InetAddress address;
    private final PairIdentity identity;
    private final SSLServerSocket listener;
    private final Semaphore slots=new Semaphore(72);
    private final Set<Socket> sockets=ConcurrentHashMap.newKeySet();
    private final Set<String> dialing=new HashSet<>();
    private final Map<String,Long> retry=new HashMap<>();
    private final Map<String,Integer> delay=new HashMap<>();
    private final ScheduledExecutorService reconnect=Executors.newSingleThreadScheduledExecutor(Thread.ofVirtual().factory());
    private volatile boolean closed;
    private volatile Ticket ticket;
    private volatile Ask asking;
    private volatile boolean pairing,joinCancelled;
    private volatile Socket joining;
    void cancelJoin(){
        synchronized(relay){
            if(!pairing)return;
            joinCancelled=true;status="Pairing cancelled";
            if(joining!=null)try{joining.close();}catch(IOException ignored){}
        }
    }
    volatile String status="";
    private static InetAddress privateAddress(String ip,boolean test)throws IOException{
        if(test&&ip.equals("127.0.0.1"))return InetAddress.getByAddress(new byte[]{127,0,0,1});
        InetAddress addr=PrivateHost.numeric(ip,PrivateHost.overlay(ip));
        if(!PrivateHost.overlay(ip)&&(ip.endsWith(".255")||ip.endsWith(".0")))throw new IOException("Choose a host address");
        return addr;
    }
    static Code parse(String input)throws IOException{return parse(input,false);}
    private static Code parse(String input,boolean test)throws IOException{
        if(input==null||input.length()>280)throw new IOException("Invalid code");
        String[] v=input.strip().split("[|]",-1);
        if(v.length!=7||!v[0].equals("pocket-pair1")||!v[2].matches("[1-9][0-9]{0,4}")||
                !Wire.name(v[3])||!v[4].matches("[1-9][0-9]{6}")||!v[5].matches("[0-9a-f]{64}")||
                !v[6].matches("[A-Za-z0-9_-]{43}"))throw new IOException("Invalid pairing code");
        privateAddress(v[1],test);
        int port=Integer.parseInt(v[2]);
        if(port<1024||port>65535)throw new IOException("Invalid port");
        return new Code(v[1],port,v[3],v[4],v[5],v[6]);
    }
    private boolean test(){return address.isLoopbackAddress();}
    private boolean sameNetwork(String ip){
        return test()?ip.equals("127.0.0.1"):PrivateHost.overlay(ip)==PrivateHost.overlay(address.getHostAddress());
    }
    PeerHub(Path base,String name,InetAddress bind,Relay server)throws Exception{
        relay=server;address=bind;
        Path folder=base.resolve("paired");
        Files.createDirectories(folder);
        if(Files.isSymbolicLink(folder))throw new IOException("Choose a local profile");
        identity=PairIdentity.load(folder,bind.getHostAddress());
        synchronized(relay){
            routes=new RelayPairs(relay,name,folder);
            for(var friend:routes.friends.values())if(friend.callsOut()){
                privateAddress(friend.address(),test());
                if(friend.port()<1024||friend.port()>65535)throw new IOException("Invalid stored peer");
            }
        }
        SSLContext tls=SSLContext.getInstance("TLS");
        tls.init(identity.keys(),new TrustManager[]{new X509TrustManager(){
            public X509Certificate[] getAcceptedIssuers(){return new X509Certificate[0];}
            public void checkServerTrusted(X509Certificate[] chain,String auth)throws CertificateException{throw new CertificateException();}
            public void checkClientTrusted(X509Certificate[] chain,String auth)throws CertificateException{
                if(chain==null||chain.length==0)throw new CertificateException();
                chain[0].checkValidity();
                String key=Wire.fingerprint(chain[0]);
                synchronized(relay){
                    if(!closed&&!key.equals(identity.pin())&&(remaining()>0||routes.friends.values().stream()
                        .anyMatch(f->!f.blocked()&&!f.callsOut()&&f.pin().equals(key))))return;
                }
                throw new CertificateException("Unpaired");
            }
        }},null);
        Path portPath=folder.resolve("port.txt");
        int port=DEFAULT_PORT;
        if(Files.isRegularFile(portPath,LinkOption.NOFOLLOW_LINKS)&&Files.size(portPath)<8){
            try{int n=Integer.parseInt(Files.readString(portPath));if(n>=1024&&n<=65535)port=n;}catch(NumberFormatException ignored){}
        }
        listener=(SSLServerSocket)tls.getServerSocketFactory().createServerSocket();
        try{
            listener.setReuseAddress(true);listener.setNeedClientAuth(true);
            listener.setEnabledProtocols(new String[]{"TLSv1.3"});
            try{listener.bind(new InetSocketAddress(address,port));}
            catch(BindException e){listener.bind(new InetSocketAddress(address,0));}
            if(Files.isSymbolicLink(portPath))throw new IOException();
            Files.writeString(portPath,""+listener.getLocalPort());
            synchronized(relay){
                if(relay.paired!=null)throw new IOException("Already paired");
                for(Friend f:routes.friends.values())if(!relay.availableForPair(f.name(),f.number()))throw new IOException("Guest conflict");
                relay.paired=routes;routes.snapshot();
            }
        }catch(Exception e){listener.close();throw e;}
        Thread.ofVirtual().name("Pocket paired phones").start(this::listen);
        reconnect.scheduleWithFixedDelay(this::resume,0,1,TimeUnit.SECONDS);
    }
    String fingerprint(){return identity.pin();}
    String endpoint(){return address.getHostAddress()+":"+listener.getLocalPort();}
    Ask request(){return asking;}
    boolean busy(){return pairing;}
    List<Friend> list(){synchronized(relay){return List.copyOf(routes.friends.values());}}
    long remaining(){
        Ticket t=ticket;
        return t==null?0:Math.max(0,(t.expires-System.nanoTime()+999_999_999L)/1_000_000_000L);
    }
    String code()throws IOException{
        synchronized(relay){
            if(closed||asking!=null||pairing||routes.friends.size()>=64||relay.device(routes.owner)==null)throw new IOException();
            byte[] bytes=new byte[32];RNG.nextBytes(bytes);
            String secret=Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
            ticket=new Ticket(Wire.key(secret),System.nanoTime()+LIFE);
            status="";
            return new Code(address.getHostAddress(),listener.getLocalPort(),routes.owner,routes.number,identity.pin(),secret).encode();
        }
    }
    void cancel(){synchronized(relay){ticket=null;if(asking!=null)asking.answer.complete(false);status="";}}
    void answer(Ask request,boolean accept){
        synchronized(relay){if(!closed&&asking==request&&request!=null)request.answer.complete(accept);}
    }
    void remove(Friend friend)throws IOException{
        synchronized(relay){
            if(!closed&&friend!=null&&routes.friends.get(friend.name())==friend){
                routes.remove(friend.name());delay.remove(friend.name());retry.remove(friend.name());status="Removed "+friend.name();
            }
        }
    }
    private void listen(){
        while(!closed){
            try{
                SSLSocket socket=(SSLSocket)listener.accept();
                if(!slots.tryAcquire()){socket.close();continue;}
                sockets.add(socket);
                Thread.startVirtualThread(()->{
                    try(socket){
                        if(closed)return;
                        String ip=socket.getInetAddress().getHostAddress();
                        privateAddress(ip,test());if(!sameNetwork(ip))return;
                        socket.setSoTimeout(9000);socket.setTcpNoDelay(true);socket.startHandshake();
                        receive(socket);
                    }catch(Exception ignored){}finally{sockets.remove(socket);slots.release();}
                });
            }catch(IOException e){if(!closed)status="Listener unavailable";break;}
        }
    }
    private void receive(SSLSocket socket)throws Exception{
        String pin=Wire.fingerprint(socket.getSession().getPeerCertificates()[0]);
        var in=new DataInputStream(socket.getInputStream());var out=new DataOutputStream(socket.getOutputStream());
        if(in.readInt()!=MAGIC)return;
        String name=in.readUTF(),number=in.readUTF(),secret=in.readUTF();
        if(!Wire.name(name)||!number.matches("[1-9][0-9]{6}")||pin.equals(identity.pin()))return;
        Friend f;Ask prompt=null;
        synchronized(relay){
            if(closed||relay.device(routes.owner)==null||routes.links.containsKey(name))return;
            if(secret.isEmpty()){
                f=routes.friends.get(name);
                if(f==null||f.blocked()||f.callsOut()||!f.number().equals(number)||!f.pin().equals(pin))return;
            }else{
                if(!secret.matches("[A-Za-z0-9_-]{43}")||asking!=null||pairing||remaining()==0||
                        !MessageDigest.isEqual(Wire.hash(secret.getBytes(java.nio.charset.StandardCharsets.US_ASCII)),
                                HexFormat.of().parseHex(ticket.digest)))return;
                ticket=null;
                f=new Friend(name,number,pin,"",0,false);
                try{routes.validate(f);}catch(IOException e){status="Name or number already in use";return;}
                prompt=new Ask(name,number,pin,new CompletableFuture<>());
                asking=prompt;status="Confirm pairing with "+name;
            }
        }
        try{
            if(prompt!=null){
                // No client data is valid before consent. Notice a cancelled request promptly.
                long deadline=System.nanoTime()+90_000_000_000L;
                socket.setSoTimeout(250);
                while(!prompt.answer.isDone()&&System.nanoTime()<deadline){
                    try{in.read();status="Pairing cancelled";return;}
                    catch(SocketTimeoutException waiting){}
                }
                socket.setSoTimeout(9000);
                if(!prompt.answer.getNow(false)){status="Pairing declined or expired";return;}
            }
            out.writeInt(MAGIC);out.writeUTF(routes.owner);out.writeUTF(routes.number);out.flush();
            if(in.readInt()!=MAGIC)return;
            synchronized(relay){
                if(closed||relay.device(routes.owner)==null)return;
                if(prompt!=null)routes.add(f);
                if(routes.friends.get(name)!=f)return;
            }
            out.writeInt(MAGIC);out.flush();
        }catch(IOException failure){
            if(prompt!=null)status="Pairing interrupted";
            throw failure;
        }finally{
            if(prompt!=null)synchronized(relay){if(asking==prompt)asking=null;}
        }
        session(socket,f);
    }
    void join(Code c)throws IOException{
        synchronized(relay){
            if(closed||pairing||asking!=null||relay.device(routes.owner)==null)throw new IOException("Phone busy");
            if(!c.equals(parse(c.encode(),test()))||!sameNetwork(c.address))throw new IOException("Select the same network type");
            if(c.pin.equals(identity.pin()))throw new IOException("That's your own code");
            routes.validate(c.friend());
            if(!dialing.add(c.name))throw new IOException("Already connecting");
            pairing=true;joinCancelled=false;ticket=null;status="Waiting for "+c.name+" to approve";
        }
        Thread.startVirtualThread(()->dial(c.friend(),c.secret));
    }
    private void resume(){
        synchronized(relay){
            if(closed||relay.device(routes.owner)==null)return;
            for(Friend f:routes.friends.values()){
                if(!f.callsOut()||f.blocked()||!sameNetwork(f.address())||routes.links.containsKey(f.name())||
                        retry.getOrDefault(f.name(),0L)>System.nanoTime()||!dialing.add(f.name()))continue;
                Thread.startVirtualThread(()->dial(f,""));
            }
        }
    }
    private void dial(Friend f,String secret){
        boolean fresh=!secret.isEmpty(),enrolled=false;
        try{
            privateAddress(f.address(),test());
            synchronized(relay){if(closed||!fresh&&routes.friends.get(f.name())!=f)return;}
            try(SSLSocket s=(SSLSocket)Wire.dial(f.address(),f.port(),f.pin(),identity.keys(),address)){
                sockets.add(s);
                try{
                    synchronized(relay){
                        if(closed||fresh&&joinCancelled||!fresh&&routes.friends.get(f.name())!=f)return;
                        if(fresh)joining=s;
                    }
                    s.setSoTimeout(fresh?100000:11000);
                    var in=new DataInputStream(s.getInputStream());var out=new DataOutputStream(s.getOutputStream());
                    out.writeInt(MAGIC);out.writeUTF(routes.owner);out.writeUTF(routes.number);out.writeUTF(secret);out.flush();
                    if(in.readInt()!=MAGIC||!in.readUTF().equals(f.name())||!in.readUTF().equals(f.number()))throw new IOException();
                    s.setSoTimeout(9000);
                    out.writeInt(MAGIC);out.flush();
                    if(in.readInt()!=MAGIC)throw new IOException();
                    synchronized(relay){
                        if(closed||relay.device(routes.owner)==null)return;
                        if(fresh){if(joinCancelled)return;routes.add(f);pairing=false;joining=null;enrolled=true;}
                    }
                    session(s,f);
                }finally{sockets.remove(s);}
            }
        }catch(Exception e){
            if(fresh&&!enrolled&&!closed&&!joinCancelled)status="No pairing. Check code and network.";
        }finally{
            synchronized(relay){
                if(fresh&&!enrolled){pairing=false;joining=null;}
                dialing.remove(f.name());
                if(!closed&&routes.friends.get(f.name())==f){
                    int seconds=delay.compute(f.name(),(n,v)->v==null?1:Math.min(v*2,30));
                    retry.put(f.name(),System.nanoTime()+seconds*1_000_000_000L);
                }
            }
        }
    }
    private void session(Socket s,Friend f)throws Exception{
        s.setSoTimeout(28000);
        try(Wire.Link io=new Wire.Link(s,true)){
            var guard=new Relay.Session(f.name(),io);
            synchronized(relay){
                if(closed)return;
                routes.attach(f,io);delay.remove(f.name());status=f.name()+" connected";
            }
            try{
                while(!closed){
                    Wire.P p=Wire.P.read(io.in);
                    if(!guard.allow(p))return;
                    synchronized(relay){if(routes.links.get(f.name())!=io)return;routes.receive(f.name(),io,p);}
                }
            }finally{
                synchronized(relay){
                    if(routes.links.get(f.name())==io){
                        routes.drop(f.name());status=f.name()+" offline";
                    }
                }
            }
        }
    }
    @Override public void close(){
        synchronized(relay){
            if(closed)return;
            closed=true;cancel();reconnect.shutdownNow();
            try{listener.close();}catch(IOException ignored){}
            routes.close();
            if(relay.paired==routes)relay.paired=null;
        }
        for(Socket socket:sockets)try{socket.close();}catch(IOException ignored){}
    }
}