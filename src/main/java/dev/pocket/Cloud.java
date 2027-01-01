package dev.pocket;
import java.nio.file.*;
import java.io.*;
import java.net.*;
import java.nio.ByteBuffer;
import java.net.http.*;
import java.time.Duration;
import java.util.*;
import java.util.concurrent.*;
import java.nio.charset.StandardCharsets;
import dev.pocket.Wire.P;

final class Cloud implements WebSocket.Listener, AutoCloseable {
    static final URI URL=URI.create("wss://pocket-relay.worcesterwill1-3a3.workers.dev/v3");
    private final String local;
    private final boolean alias;
    private String self="",expected="";
    private final long usageAccount,usageConnection;
    private TokenBalance usage;
    private long usageDeadline;
    Cloud(String name){this(name,0,0);}
    Cloud(String name,long account,long connection){
        if(!Wire.name(name))throw new IllegalArgumentException();
        usageAccount=account;usageConnection=connection;
        local=name;conversation=new PrivateConversation(name,this::event,this::encrypt,committed::addLast);alias=local.matches("P[1-9][0-9]{6}");
    }
    synchronized void hideBalance(){usageDeadline=System.nanoTime();}
    synchronized TokenBalance tokenBalance(String number,long account,long connection){
        if(closed||usage==null||account!=usageAccount||connection!=usageConnection||
                !self.equals("P"+number)||!expected.equals(self)||System.nanoTime()-usageDeadline>=0)return null;
        return usage;
    }
    private String incoming(String id){
        if(id.isEmpty())return "";
        if(id.equals(self))return local;
        if(id.equals(local)&&id.matches("P[1-9][0-9]{6}"))return "N"+id.substring(1);
        return id;
    }
    private String outgoing(String id){
        if(alias&&id.equals("N"+local.substring(1)))return local;
        return id;
    }

    private final BlockingQueue<Object> inbound=new ArrayBlockingQueue<>(320);
    // Reader-only results of a validated receipt. Drain before processing another wire
    // event so a subsequent AWAY cannot discard the sender's message or its draft ACK.
    private final ArrayDeque<P> committed=new ArrayDeque<>(2);
    private final BlockingQueue<Object> outbound=new ArrayBlockingQueue<>(128);
    private final StringBuilder buffer=new StringBuilder();
    private final ByteBuffer binary=ByteBuffer.allocate(106520);
    private static final int MAX_CONTACTS=64, MAX_REQUESTS=24, MAX_ROSTER_BLOCKS=128;
    private int rosterBlocks;
    private final Set<String> approvedContacts=new HashSet<>(),blocked=new HashSet<>();
    private final Set<String> requests=new HashSet<>(),accepting=new HashSet<>();
    private final ArrayDeque<String> restoredBlocks=new ArrayDeque<>();
    private CloudBlocks localBlocks;
    private final Map<String,Tunnel> peers=new HashMap<>();
    private final PrivateConversation conversation;
    private Path identityFolder;
    private PairIdentity identity;
    private volatile WebSocket socket;
    private volatile boolean closed;
    private volatile Thread writer;
    private volatile long lastInbound=System.nanoTime(),videoWrite,slowUntil;
    private volatile String pcmRoom="";
    private boolean tlsOnly;
    volatile boolean replaced,restricted,sessionEnded;
    void prepare(Path root,String token)throws Exception{
        // The identity belongs to one specific local Cloud device and never goes to the Worker.
        identityFolder=root.resolve("private-"+Wire.key("pocket/peer-cert/v1/"+token));
        Files.createDirectories(identityFolder);
        if(Files.isSymbolicLink(root)||Files.isSymbolicLink(identityFolder))throw new IOException("Unsafe identity folder");
        restoreBlocks();
        identity=PairIdentity.load(identityFolder,"127.0.0.1");
    }
    private void restoreBlocks()throws IOException{
        localBlocks=new CloudBlocks(identityFolder);
        blocked.addAll(localBlocks.saved());
        restoredBlocks.addAll(blocked);
    }
    private void decideBlock(String n,boolean block)throws IOException{
        // The local decision takes effect even if the relay drops the confirmation.
        if(localBlocks==null)localBlocks=new CloudBlocks(identityFolder);
        localBlocks.change(n,block);
        if(block){
            blocked.add(n);
            revoke(n);
            event(new P("REMOVE",incoming(n),""));
        }else blocked.remove(n);
        event(new P("BLOCK",incoming(n),block?"1":"0"));
    }
    private record Verify(Tunnel owner,String code){}
    private record PeerEvent(Tunnel owner,P packet){}
    private Tunnel reading;
    private record Flight(Tunnel owner,ByteBuffer data,boolean video){}
    private final class Tunnel {
        final String number,session,code,pin;
        final PeerTls stream;
        final Path trust;
        final Object binding=new Object();
        boolean checked,confirmed,announced,connected;
        volatile boolean retired;
        Tunnel(String number,String material)throws Exception{
            this.number=number;session=material.substring(64);
            pin=material.substring(0,64);
            boolean client=self.compareTo(number)<0;
            String mine=self+"/"+identity.pin(),theirs=number+"/"+pin;
            code=Wire.key("pocket/safety/tls1/"+(client?mine+"/"+theirs:theirs+"/"+mine)).substring(0,32);
            trust=identityFolder.resolve("verified-"+number+".txt");
            checked=Files.isRegularFile(trust,LinkOption.NOFOLLOW_LINKS)&&Files.size(trust)==32&&
                code.equals(Files.readString(trust,StandardCharsets.US_ASCII));
            stream=new PeerTls(identity,pin,client);
        }
        void flight(byte[] data,boolean video)throws IOException{
            if(data.length==0)return;
            if(data.length>106496)throw new IOException("Oversized TLS flight");
            ByteBuffer wire=ByteBuffer.allocate(24+data.length);
            wire.put((number+session).getBytes(StandardCharsets.US_ASCII)).put(data).flip();
            // A TLS stream must never drop, reorder or replace a sealed record.
            if(!outbound.offer(new Flight(this,wire,video))){close();throw new IOException("Busy");}
        }
        void send(P packet)throws Exception{
            ByteArrayOutputStream bytes=new ByteArrayOutputStream();
            try(DataOutputStream out=new DataOutputStream(bytes)){out.writeInt(0);packet.write(out);}
            byte[] body=bytes.toByteArray();
            ByteBuffer.wrap(body).putInt(body.length-4);
            flight(stream.seal(body),packet.op().equals("FRAME"));
        }
        void approved()throws Exception{
            if(!stream.ready())return;
            if(checked&&!announced){
                send(new P("VERIFY","",code));announced=true;
            }
            if(confirmed&&announced&&!connected){
                // Older phones ignore this optional message and keep their ordinary calls and chat.
                send(new P("APPS","","media1"));
                send(new P("APPS","","scores1"));
                send(new P("APPS","",CallVideo.CAPABILITY));
                connected=true;peerEvent(this,new P("PRESENT",incoming(number),"0,0"));
            }
        }
        void receive(byte[] data)throws Exception{
            flight(stream.accept(data),false);
            approved();
            byte[] plain=stream.take();
            if(plain==null||plain.length==0)return;
            if(!stream.ready())throw new IOException("Incomplete authentication");
            try(DataInputStream in=new DataInputStream(new ByteArrayInputStream(plain))){
                int length=in.readInt();
                if(length!=plain.length-4)throw new IOException("Invalid envelope");
                P packet=P.read(in);
                if(in.available()!=0)throw new IOException("Invalid envelope");
                if(packet.op().equals("VERIFY")){
                    if(confirmed||!packet.data().equals(code)||!packet.peer().isEmpty()||!packet.id().isEmpty()||
                        packet.time()!=0||packet.bytes().length!=0)throw new IOException("Peer mismatch");
                    confirmed=true;approved();
                }else{
                    if(!connected||!checked||!confirmed||retired)throw new IOException("Peer not verified");
                    reading=this;
                    try{conversation.receive(incoming(number),packet);}finally{reading=null;}
                }
            }
        }
    }
    private void peerEvent(Tunnel owner,P p){
        if(!closed&&!inbound.offer(new PeerEvent(owner,p)))close();
    }
    private void event(P p){
        // Do not display data queued by a retired peer. Teardown events still end calls.
        if(reading!=null&&!p.op().equals("END")&&!p.op().equals("ERR")&&!p.op().equals("LOG"))peerEvent(reading,p);
        else if(!closed&&!inbound.offer(p))close();
    }
    synchronized Object binding(String target){
        Tunnel t=peers.get(outgoing(target));
        return !closed&&t!=null&&t.connected&&!t.retired&&t.stream.ready()?t.binding:null;
    }
    synchronized boolean sendBound(P packet,Object expected){
        return expected!=null&&binding(packet.peer())==expected&&send(packet);
    }
    synchronized boolean mediaReady(String peer){
        return binding(peer)!=null&&conversation.mediaReady(peer);
    }
    synchronized boolean hdVideo(String peer){
        return binding(peer)!=null&&conversation.hdVideo(peer);
    }
    synchronized String safetyCode(String peer){
        Tunnel t=peers.get(outgoing(peer));
        return t==null||!t.stream.ready()||closed?"":t.code;
    }
    synchronized boolean checked(String peer){
        Tunnel t=peers.get(outgoing(peer));return t!=null&&t.checked;
    }
    synchronized boolean verifyPeer(String peer,String code){
        if(code==null||code.isEmpty()||!code.equals(safetyCode(peer)))return false;
        return inbound.offer(new Verify(peers.get(outgoing(peer)),code));
    }
    private void approve(Verify v)throws Exception{
        Tunnel t=v.owner();
        if(peers.get(t.number)!=t||t.retired||!t.code.equals(v.code())||!t.stream.ready())return;
        if(!t.checked){
            Path tmp=Files.createTempFile(identityFolder,"trust-",".tmp");
            try{
                Files.writeString(tmp,t.code,StandardCharsets.US_ASCII,LinkOption.NOFOLLOW_LINKS);
                Files.move(tmp,t.trust,StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);
            }finally{Files.deleteIfExists(tmp);}
            t.checked=true;
        }
        t.approved();
    }
    private void away(String number){
        Tunnel old=peers.remove(number);
        if(old!=null){
            old.retired=true;
            // Purge a whole retired stream only. Removing a record from a live stream would break TLS.
            outbound.removeIf(item->item instanceof Flight f&&f.owner()==old);
            inbound.removeIf(item->item instanceof PeerEvent e&&e.owner()==old||item instanceof Verify v&&v.owner()==old);
            conversation.away(incoming(number));pcmRoom=conversation.activeRoom();
            event(new P("AWAY",incoming(number),""));
        }
    }
    private void revoke(String number)throws IOException{
        requests.remove(number);accepting.remove(number);
        approvedContacts.remove(number);away(number);
        conversation.forgetReceipts(incoming(number));
        // Retain history and the number. Re-adding a removed contact requires a fresh comparison.
        if(identityFolder!=null)Files.deleteIfExists(identityFolder.resolve("verified-"+number+".txt"));
    }
    private void failed(String number){
        away(number);event(new P("ERR","","Secure link failed. Reconnect to Cloud."));
    }
    private boolean encrypt(String target,P msg){
        String number=outgoing(target);
        Tunnel t=peers.get(number);
        if(closed||t==null||!t.connected||t.retired||!t.stream.ready())return false;
        try{t.send(msg);return true;}catch(Exception failure){failed(number);return false;}
    }
    boolean frameWaiting(){return outbound.size()>=4||System.nanoTime()<slowUntil||
        videoWrite!=0&&System.nanoTime()-videoWrite>40_000_000L;}
    synchronized void clearAudio(){/* After sealing, records cannot be removed. The microphone producer stops at source. */}
    @Override public void onOpen(WebSocket ws){socket=ws;if(closed)ws.abort();else ws.request(1);}
    static final class MissingDevice extends java.io.IOException {}
    static String device(Path dir,String name,String accountScope)throws Exception{
        return device(dir,name,accountScope,false);
    }
    static String device(Path dir,String name,String accountScope,boolean allowNew)throws Exception{
        if(!Wire.name(name)||!accountScope.matches("[0-9a-f]{32}"))throw new IllegalArgumentException();
        Files.createDirectories(dir);
        if(Files.isSymbolicLink(dir))throw new java.io.IOException("Unsafe device folder");
        boolean win=SavedRelay.supported();
        String scope=localScope(accountScope);
        Path restored=dir.resolve("restored-"+scope+".device");
        if(!Files.notExists(restored,LinkOption.NOFOLLOW_LINKS))return encodedDevice(restored,win);
        Path file=dir.resolve("account-"+scope+".device"), legacy=dir.resolve("cloud-"+name+".device");
        byte[] key;
        if(!Files.exists(file,LinkOption.NOFOLLOW_LINKS)){
            // Retain the old credential and its number; a renamed Java account uses the same scoped file.
            boolean migrate=Files.exists(legacy,LinkOption.NOFOLLOW_LINKS);
            if(!migrate){
                // Never substitute a new key for an unreadable key or a renamed profile.
                if(!Files.notExists(file,LinkOption.NOFOLLOW_LINKS)||!Files.notExists(legacy,LinkOption.NOFOLLOW_LINKS))
                    throw new java.io.IOException("Cannot check device files");
                // A refused registration must never mask the original legacy file.
                file=dir.resolve("pending-"+scope+".device");
                if(Files.exists(file,LinkOption.NOFOLLOW_LINKS))return encodedDevice(file,win);
                if(!Files.notExists(file,LinkOption.NOFOLLOW_LINKS))throw new java.io.IOException("Cannot check pending key");
                if(!allowNew)throw new MissingDevice();
            }
            key=migrate?readDevice(legacy,win):new byte[32];
            if(!migrate)new java.security.SecureRandom().nextBytes(key);
            Path tmp=win?Files.createTempFile(dir,"new-",".tmp"):Files.createTempFile(dir,"new-",".tmp",
                java.nio.file.attribute.PosixFilePermissions.asFileAttribute(java.nio.file.attribute.PosixFilePermissions.fromString("rw-------")));
            try{
                Files.write(tmp,win?SavedRelay.protect(key,true):key);
                Files.move(tmp,file);
            }finally{Files.deleteIfExists(tmp);}
        }else key=readDevice(file,win);
        if(key.length!=32)throw new IllegalArgumentException();
        String token=HexFormat.of().formatHex(key);
        Arrays.fill(key,(byte)0);
        return token;
    }
    private static String localScope(String accountScope)throws Exception{
        return HexFormat.of().formatHex(java.security.MessageDigest.getInstance("SHA-256")
            .digest(("pocket/local-device/v3/"+accountScope).getBytes(StandardCharsets.US_ASCII)));
    }
    private static String encodedDevice(Path file,boolean win)throws Exception{
        byte[] key=readDevice(file,win);
        try{return HexFormat.of().formatHex(key);}finally{Arrays.fill(key,(byte)0);}
    }
    // A transfer only uses a separate, durable candidate key. No original device file
    // changes on denial. A lost READY can be retried with the same candidate.
    static synchronized String recoveryDevice(Path dir,String accountScope)throws Exception{
        if(!accountScope.matches("[0-9a-f]{32}"))throw new IllegalArgumentException();
        Files.createDirectories(dir);
        if(Files.isSymbolicLink(dir))throw new java.io.IOException("Unsafe device folder");
        Path pending=dir.resolve("move-"+localScope(accountScope)+".device");
        boolean win=SavedRelay.supported();
        if(Files.notExists(pending,LinkOption.NOFOLLOW_LINKS)){
            Path tmp=win?Files.createTempFile(dir,"move-",".tmp"):Files.createTempFile(dir,"move-",".tmp",
                java.nio.file.attribute.PosixFilePermissions.asFileAttribute(java.nio.file.attribute.PosixFilePermissions.fromString("rw-------")));
            byte[] key=new byte[32];
            try{
                new java.security.SecureRandom().nextBytes(key);
                Files.write(tmp,win?SavedRelay.protect(key,true):key);
                Files.move(tmp,pending);
            }finally{Arrays.fill(key,(byte)0);Files.deleteIfExists(tmp);}
        }
        return encodedDevice(pending,win);
    }
    static synchronized void confirmRecovery(Path dir,String accountScope,String expected)throws Exception{
        if(Files.isSymbolicLink(dir))throw new java.io.IOException("Unsafe device folder");
        String scope=localScope(accountScope);
        Path pending=dir.resolve("move-"+scope+".device"),active=dir.resolve("restored-"+scope+".device");
        if(Files.isSymbolicLink(active)||!encodedDevice(pending,SavedRelay.supported()).equals(expected))
            throw new java.io.IOException("Recovery device changed");
        Files.move(pending,active,StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);
    }
    static void confirmDevice(Path dir,String accountScope,String expected)throws Exception{
        String scope=localScope(accountScope);
        Path restored=dir.resolve("restored-"+scope+".device");
        if(!Files.notExists(restored,LinkOption.NOFOLLOW_LINKS)){
            if(!encodedDevice(restored,SavedRelay.supported()).equals(expected))throw new java.io.IOException("Device changed");
            return;
        }
        Path file=dir.resolve("account-"+scope+".device");
        if(Files.exists(file,LinkOption.NOFOLLOW_LINKS)){
            if(!encodedDevice(file,SavedRelay.supported()).equals(expected))throw new java.io.IOException("Device changed");
            return;
        }
        Path pending=dir.resolve("pending-"+scope+".device");
        if(!encodedDevice(pending,SavedRelay.supported()).equals(expected))throw new java.io.IOException("Device changed");
        Files.move(pending,file);
    }
    private static byte[] readDevice(Path file,boolean win)throws Exception{
        if(!Files.isRegularFile(file,LinkOption.NOFOLLOW_LINKS)||Files.size(file)>8192)throw new IllegalArgumentException();
        if(!win){
            var perms=Files.getPosixFilePermissions(file,LinkOption.NOFOLLOW_LINKS);
            var safe=java.nio.file.attribute.PosixFilePermissions.fromString("rw-------");
            if(!safe.containsAll(perms))throw new java.io.IOException("Unsafe device key permissions");
        }
        byte[] key=Files.readAllBytes(file);
        if(win)key=SavedRelay.protect(key,false);
        if(key.length!=32)throw new IllegalArgumentException();
        return key;
    }
    static final class LinkFailure extends IOException {
        final int status;
        LinkFailure(int status){super("Discord sign-in unavailable");this.status=status;}
    }
    void connect(DiscordLink.Verified verified)throws Exception{
        final String token=verified.device;
        if(identity==null||!token.matches("[0-9a-f]{64}")||!verified.session.matches("[0-9a-f]{64}")||
                !verified.number.matches("[1-9][0-9]{6}")||blocked.contains("P"+verified.number))
            throw new LinkFailure(403);
        expected="P"+verified.number;
        HttpClient http=HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10))
            .followRedirects(HttpClient.Redirect.NEVER).build();
        URI challenge=URI.create("https://"+URL.getRawAuthority()+URL.getRawPath()+"/challenge");
        HttpRequest req=HttpRequest.newBuilder(challenge).timeout(Duration.ofSeconds(12))
              .header("X-Pocket-Auth","discord-v1").header("X-Pocket-Session",verified.session)
              .header("Authorization","Bearer "+token).header("X-Pocket-Pin",identity.pin())
              .POST(HttpRequest.BodyPublishers.noBody()).build();
        HttpResponse<java.io.InputStream> response=http.send(req,HttpResponse.BodyHandlers.ofInputStream());
        String nonce;
        try(var body=response.body()){
            if(response.statusCode()!=200)throw new LinkFailure(response.statusCode());
            nonce=new String(body.readNBytes(41),StandardCharsets.US_ASCII);
        }
        if(!nonce.matches("[0-9a-f]{40}"))throw new LinkFailure(403);
        if(closed)throw new IOException();
        socket=http.newWebSocketBuilder().connectTimeout(Duration.ofSeconds(12))
              .header("X-Pocket-Auth","discord-v1").header("X-Pocket-Session",verified.session)
              .header("X-Pocket-Privacy","tls1").header("X-Pocket-Pin",identity.pin())
              .header("X-Pocket-Usage","tokens1")
              .header("Authorization","Bearer "+token)
              .header("X-Pocket-Challenge",nonce).buildAsync(URL,this).get(15,TimeUnit.SECONDS);
        if(closed){socket.abort();throw new IOException();}

        writer=Thread.startVirtualThread(()->{
            try{
                long ping=System.nanoTime();
                FlightBudget budget=new FlightBudget();
                while(!closed){
                    Object item=outbound.poll(1,TimeUnit.SECONDS);
                    if(System.nanoTime()-lastInbound>TimeUnit.SECONDS.toNanos(70))throw new EOFException();
                    if(System.nanoTime()-ping>=TimeUnit.SECONDS.toNanos(25)){
                        socket.sendText("PING\t\t\t\t",true).get(5,TimeUnit.SECONDS);
                        ping=System.nanoTime();
                    }
                    if(item instanceof Flight flight){
                        if(flight.owner().retired)continue;
                        budget.pace(flight.data().remaining());
                        if(flight.owner().retired||closed)continue;
                        if(flight.video())videoWrite=System.nanoTime();
                        socket.sendBinary(flight.data(),true).get(5,TimeUnit.SECONDS);
                        if(flight.video()){
                            if(System.nanoTime()-videoWrite>41_000_000L)slowUntil=System.nanoTime()+65_000_000L;
                            videoWrite=0;
                        }
                    }else if(item instanceof String text)socket.sendText(text,true).get(5,TimeUnit.SECONDS);
                }
            }catch(Exception e){close();}
        });
    }
    // Throttle the serialized stream without dropping individual TLS records. Keep room for
    // network jitter below the relay's 2 MiB and 256 binary messages per second limits.
    private static final class FlightBudget {
        private record Sent(long expires,int length){}
        private final ArrayDeque<Sent> recent=new ArrayDeque<>();
        private int used;
        void pace(int bytes)throws InterruptedException{
            for(;;){
                long now=System.nanoTime();
                while(!recent.isEmpty()&&recent.peekFirst().expires<=now)used-=recent.removeFirst().length;
                if(used+bytes<=1_800_000&&recent.size()<220){
                    used+=bytes;recent.addLast(new Sent(now+1_000_000_000L,bytes));return;
                }
                TimeUnit.NANOSECONDS.sleep(recent.peekFirst().expires-now);
            }
        }
    }
    synchronized boolean send(P p){
        if(closed||!tlsOnly||self.isEmpty())return false;
        String op=p.op(),n=outgoing(p.peer()),d=p.data();
        if(op.equals("HOLD"))return true;
        if(Set.of("REQUEST_NUMBER","ACCEPT","BLOCK","DECLINE").contains(op)){
            if(op.equals("REQUEST_NUMBER")){
                if(!n.isEmpty()||!d.matches("[1-9][0-9]{6}")||self.equals("P"+d)||blocked.contains("P"+d))return false;
            }else if(!n.matches("P[1-9][0-9]{6}")||self.equals(n)||!(op.equals("BLOCK")?d.matches("[01]"):d.isEmpty()))return false;
            if(op.equals("BLOCK")){
                boolean block=d.equals("1");
                if(block?(!approvedContacts.contains(n)&&!requests.contains(n)):!blocked.contains(n))return false;
                try{decideBlock(n,block);}catch(IOException e){close();return false;}
            }else if(!n.isEmpty()&&(!requests.contains(n)||blocked.contains(n)))return false;
            boolean queued=!closed&&outbound.offer(op+"\t"+n+"\t"+d+"\t\t");
            if(queued){
                if(op.equals("ACCEPT"))accepting.add(n);
                if(op.equals("DECLINE"))accepting.remove(n);
            }
            return queued;
        }
        if(op.equals("FRAME")&&frameWaiting())return true;
        if((op.equals("VOICE")||op.equals("DROP"))&&outbound.size()>=64)return false;
        boolean ok=conversation.send(p);
        pcmRoom=conversation.activeRoom();return ok;
    }
    // Independent inbound budgets. Allow a complete roster on connection, plus
    // roughly two seconds of relay traffic in one second to tolerate jitter.
    static final class Ingress {
        private long start=System.nanoTime();
        private int controls,frames,bytes,parts;
        boolean admit(boolean text,int length,boolean complete,long now){
            if(now-start>=1_000_000_000L){start=now;controls=frames=bytes=parts=0;}
            if(++parts>16_384)return false;
            if(text)return !complete||++controls<=512;
            if(length<0||length>12*1024*1024-bytes)return false;
            bytes+=length;
            return !complete||++frames<=1536;
        }
    }
    private final Ingress ingress=new Ingress();
    public CompletionStage<?> onBinary(WebSocket ws,ByteBuffer part,boolean last){
        if(closed)return null;
        if(part.remaining()>binary.remaining()||!ingress.admit(false,part.remaining(),last,System.nanoTime())){close();return null;}
        binary.put(part);
        if(last){
            if(binary.position()<=24||!inbound.offer(Arrays.copyOf(binary.array(),binary.position()))){close();return null;}
            binary.clear();lastInbound=System.nanoTime();
        }
        ws.request(1);return null;
    }
    public CompletionStage<?> onText(WebSocket ws,CharSequence part,boolean last){
        if(closed)return null;
        if(part.length()>512-buffer.length()||!ingress.admit(true,part.length(),last,System.nanoTime())){close();return null;}
        buffer.append(part);
        if(last){lastInbound=System.nanoTime();if(!inbound.offer(buffer.toString())){close();return null;}buffer.setLength(0);}
        ws.request(1);return null;
    }
    public CompletionStage<?> onClose(WebSocket ws,int code,String reason){sessionEnded=code==4004;restricted=code==4003;replaced=code==4001||code==1000&&reason.equals("Reconnected");close();return null;}
    public void onError(WebSocket ws,Throwable t){close();}
    private void acceptBinary(byte[] b){
        String n=new String(b,0,8,StandardCharsets.US_ASCII),session=new String(b,8,16,StandardCharsets.US_ASCII);
        Tunnel t=peers.get(n);
        if(t==null||!session.equals(t.session))return;
        try{t.receive(Arrays.copyOfRange(b,24,b.length));}
        catch(Exception e){failed(n);}
        pcmRoom=conversation.activeRoom();
    }
    private P directory(String line)throws Exception{
        if(line.length()>512)throw new IOException("Invalid control");
        String[] f=line.split("\t",-1);
        if(f.length!=6||!f[3].isEmpty()||!f[4].matches("[0-9]{1,18}")||!f[5].isEmpty())throw new IOException("Invalid control");
        String op=f[0],n=f[1],d=URLDecoder.decode(f[2],StandardCharsets.UTF_8);
        if(op.equals("FEATURES")&&n.isEmpty()&&d.equals("tls1")&&!tlsOnly&&self.isEmpty()){
            tlsOnly=true;return new P("FEATURES","","ack1");
        }
        if(!tlsOnly)throw new IOException("Private transport required");
        if(!n.isEmpty()&&(!n.matches("P[1-9][0-9]{6}")||n.equals(self)||n.equals(expected)))throw new IOException("Invalid number");
        if(self.isEmpty()&&!Set.of("READY","CONTACT","REQUEST","BLOCK").contains(op))throw new IOException("Unexpected directory state");
        switch(op){
            case "READY" -> {
                if(!n.isEmpty()||!d.matches("[1-9][0-9]{6}")||!self.isEmpty()||approvedContacts.contains("P"+d)||
                        requests.contains("P"+d)||blocked.contains("P"+d)||!expected.isEmpty()&&!expected.equals("P"+d))throw new IOException();
                self="P"+d;
            }
            case "USAGE" -> {
                // Consume only on this authenticated directory path, never from a peer or private relay.
                if(!n.isEmpty()||!self.equals(expected))throw new IOException("Unexpected usage");
                long serverMillis=Long.parseLong(f[4]);
                TokenBalance next=TokenBalance.parse(d,serverMillis,usage);
                usageDeadline=System.nanoTime()+TimeUnit.MILLISECONDS.toNanos(next.freshnessMillis(serverMillis));
                usage=next;
                return null;
            }
            case "CONTACT" -> {
                if(!n.equals("P"+d)||n.isEmpty())throw new IOException();
                if(blocked.contains(n)||approvedContacts.contains(n))return null;
                if(requests.contains(n)&&!accepting.remove(n))return null;
                if(approvedContacts.size()>=MAX_CONTACTS)throw new IOException("Contact limit");
                requests.remove(n);
                approvedContacts.add(n);
            }
            case "PRESENT" -> {if(n.isEmpty()||!d.equals("0,0"))throw new IOException();return null;}
            case "PONG" -> {if(!n.isEmpty()||!d.isEmpty())throw new IOException();return null;}
            case "PEER" -> {
                if(n.isEmpty()||!d.matches("[0-9a-f]{80}"))throw new IOException("Invalid peer");
                if(blocked.contains(n)||!approvedContacts.contains(n))return null;
                Tunnel prior=peers.get(n);
                if(prior!=null&&d.equals(prior.pin+prior.session))return null;
                away(n);
                try{
                    Tunnel t=new Tunnel(n,d);peers.put(n,t);
                    // Preserve outstanding read receipts only across a return of the same verified device.
                    if(!t.checked)conversation.forgetReceipts(incoming(n));
                    t.flight(t.stream.start(),false);
                }catch(Exception e){failed(n);}
                return null;
            }
            case "REMOVE" -> {
                if(n.isEmpty()||!d.isEmpty())throw new IOException();
                if(!approvedContacts.contains(n)&&!requests.contains(n))return null;
                revoke(n);
            }
            case "BLOCK" -> {
                if(n.isEmpty()||!d.matches("[01]"))throw new IOException();
                // v3 sends the saved block list before READY. Later BLOCK records
                // only echo this socket's own actions and may already be obsolete.
                if(!self.isEmpty()||d.equals("0")||blocked.contains(n))return null;
                if(++rosterBlocks>MAX_ROSTER_BLOCKS)throw new IOException("Block limit");
                blocked.add(n);
                if(approvedContacts.contains(n)||requests.contains(n)){
                    revoke(n);
                    event(new P("REMOVE",incoming(n),""));
                }
            }
            case "AWAY" -> {if(n.isEmpty()||!d.isEmpty())throw new IOException();away(n);return null;}
            case "REQUEST" -> {
                if(n.isEmpty()||!d.isEmpty())throw new IOException();
                if(blocked.contains(n)||requests.contains(n)||approvedContacts.contains(n))return null;
                if(requests.size()>=MAX_REQUESTS)throw new IOException("Request limit");
                requests.add(n);
            }
            // Relay notices are protocol constants. A relay cannot supply arbitrary chat or prompts.
            case "ERR" -> {
                if(!Set.of("Unavailable","Daily request limit reached","Contact list full").contains(d)||
                   !n.isEmpty()&&!d.equals("Unavailable"))throw new IOException();
            }
            case "INFO" -> {if(!n.isEmpty()||!d.equals("Submitted. Delivery not confirmed."))throw new IOException();}
            default -> throw new IOException("Unexpected plaintext operation");
        }
        return new P(op,incoming(n),d);
    }
    P read()throws Exception{
        while(!closed){
            if(!restoredBlocks.isEmpty())return new P("BLOCK",incoming(restoredBlocks.removeFirst()),"1");
            if(!committed.isEmpty())return committed.removeFirst();
            Object entry=inbound.poll(500,TimeUnit.MILLISECONDS);
            synchronized(this){
                if(closed)break;
                conversation.tick();pcmRoom=conversation.activeRoom();
                if(entry instanceof PeerEvent e){
                    if(!e.owner().retired&&peers.get(e.owner().number)==e.owner())return e.packet();
                    continue;
                }
                if(entry instanceof P packet)return packet;
                if(entry instanceof Verify v)approve(v);
                else if(entry instanceof byte[] data)acceptBinary(data);
                else if(entry instanceof String line){
                    try{
                        P packet=directory(line);
                        if(packet!=null)return packet;
                    }catch(Exception invalid){close();throw invalid;}
                }
            }
        }
        throw new EOFException();
    }
    public void close(){
        closed=true;outbound.clear();inbound.offer("");
        if(writer!=null)writer.interrupt();
        if(socket!=null)socket.abort();
    }
}
