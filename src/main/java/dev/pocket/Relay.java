package dev.pocket;

import dev.pocket.Wire.Link;
import dev.pocket.Wire.P;
import java.io.*;
import java.net.*;
import java.nio.file.*;
import java.security.*;
import java.util.*;
import java.util.concurrent.*;
import javax.net.ssl.*;

/** Standalone relay for a small, owner-managed group. No game installation required. */
public final class Relay implements AutoCloseable {
    private final Path folder;
    private final ServerSocket server;
    RelayPairs paired;
    private final Properties users=new Properties();
    private final Properties numbers=new Properties();
    private final Map<String,String> byNumber=new HashMap<>();
    private static final SecureRandom random=new SecureRandom();
    private final Map<String,Person> people=new LinkedHashMap<>();
    private final Map<String,Session> clients=new HashMap<>();
    private final Map<String,Room> rooms=new HashMap<>();
    private final Set<Socket> sockets=ConcurrentHashMap.newKeySet();
    private final ScheduledExecutorService clock=Executors.newSingleThreadScheduledExecutor(Thread.ofVirtual().factory());
    private final Semaphore available=new Semaphore(64);
    private volatile boolean closed;
    private static final long RING_MS=35_000;
    // Snap payloads never enter persistent messages or relay history.
    static final long SNAP_MS=60_000, SNAP_VIEW_MS=10_000;
    private record Snap(String from,String to,String id,long expires,byte[] jpeg){}
    private final LinkedHashMap<String,Snap> snaps=new LinkedHashMap<>();
    private final Deque<P> messages=new ArrayDeque<>();
    private long messageBytes,lastMessageTime;
    private boolean dirty;
    private static final class Person {
        final Set<String> contacts=new TreeSet<>(), requests=new TreeSet<>(), blocked=new TreeSet<>();
        final Deque<P> calls=new ArrayDeque<>();
        long requestWindow;
        int numberRequests;
        boolean allowNumberRequest(){
            long now=System.nanoTime();
            if(requestWindow==0||now-requestWindow>=60_000_000_000L){requestWindow=now;numberRequests=0;}
            return ++numberRequests<=12;
        }
    }
    static final class Session {
        final String name;
        final Link io;
        String holding="0,0";
        Room room;
        boolean snapCapable;
        long window;
        int count,bytes,actions;
        Session(String name,Link io) {this.name=name;this.io=io;}
        boolean allow(P p) {
            long now=System.nanoTime();
            if(now-window>=1_000_000_000L || window==0) {window=now;count=bytes=actions=0;}
            bytes+=p.bytes().length;
            if(!p.live() && !p.op().equals("READ")) ++actions;
            return ++count<=240 && bytes<=3_000_000 && actions<=50;
        }
    }
    private static final class Room {
        final String id=UUID.randomUUID().toString(), owner;
        final boolean video;
        final Set<String> members=new LinkedHashSet<>();
        final Map<String,Long> invites=new LinkedHashMap<>();
        final Map<String,String> inviters=new HashMap<>();
        long started;
        Room(Session host,boolean video){owner=host.name;this.video=video;members.add(host.name);host.room=this;}
    }
    private static String makeToken() {
        byte[] value=new byte[32];random.nextBytes(value);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(value);
    }
    static String provision(Path dir,String name) throws IOException {
        if(!Wire.name(name)) throw new IllegalArgumentException("Provide a Minecraft username (1-16 letters, digits or underscores)");
        Files.createDirectories(dir);
        Properties users=new Properties();
        Path path=dir.resolve("users.properties");
        if(Files.exists(path))try(InputStream in=Files.newInputStream(path)){ users.load(in); }
        if(users.stringPropertyNames().stream().anyMatch(n->n.equalsIgnoreCase(name)))
            throw new IOException("Name already exists. To replace a token, remove that account line while the relay is stopped, then run add again.");
        String token=makeToken();
        users.setProperty(name,Wire.key(token));
        writeProperties(path,users);
        return token;
    }
    private static void writeProperties(Path path,Properties values)throws IOException{
        Path tmp=Files.createTempFile(path.getParent(),"pocket-",".tmp");
        try{
            try(OutputStream out=Files.newOutputStream(tmp)){values.store(out,"Private Pocket relay data");}
            replace(tmp,path);
        }finally{Files.deleteIfExists(tmp);}
    }
    private static void checkName(Properties accounts,String name)throws IOException{
        if(!Wire.name(name))throw new IOException("Use 1–16 letters, digits or underscores");
        for(String other:accounts.stringPropertyNames())
            if(!name.equals(other)&&name.equalsIgnoreCase(other))throw new IOException("Account name uses different capitalization");
    }
    /** Only for starting a stopped, in-process private host. Old guest invites expire here. */
    static String newHostSession(Path dir,String hostName)throws IOException{
        Path path=dir.resolve("users.properties");
        Properties accounts=new Properties();
        if(Files.exists(path))try(InputStream in=Files.newInputStream(path)){accounts.load(in);}
        checkName(accounts,hostName);
        Files.createDirectories(dir);
        for(String n:accounts.stringPropertyNames())accounts.setProperty(n,Wire.key(makeToken()));
        String token=makeToken();
        accounts.setProperty(hostName,Wire.key(token));
        writeProperties(path,accounts);
        return token;
    }
    /** Local administrator API only. Keep existing contacts, number and history on rotation. */
    synchronized String invite(String name)throws IOException{
        if(closed)throw new IOException("Relay is closed");
        checkName(users,name);
        if(paired!=null&&paired.reserved(name))throw new IOException("Paired device name");
        if(clients.containsKey(name))throw new IOException("Account is connected");
        assignNumbers(List.of(name));
        String token=makeToken(),hash=Wire.key(token);
        Properties updated=(Properties)users.clone();
        updated.setProperty(name,hash);
        writeProperties(folder.resolve("users.properties"),updated);
        users.setProperty(name,hash);
        people.computeIfAbsent(name,k->new Person());
        return token;
    }
    // Retain allocations even for retired accounts so old contact cards cannot
    // silently start referring to somebody else. Never publish this index.
    private void assignNumbers(Collection<String> names)throws IOException{
        Properties updated=null;
        for(String name:names){
            if(numbers.containsKey(name))continue;
            if(updated==null)updated=(Properties)numbers.clone();
            checkName(updated,name);
            if(updated.size()>=9_000_000)throw new IOException("Number directory is full");
            String digits;
            do {digits=Integer.toString(1_000_000+random.nextInt(9_000_000));} while(updated.containsValue(digits)||paired!=null&&paired.hasNumber(digits));
            updated.setProperty(name,digits);
        }
        if(updated==null)return;
        writeProperties(folder.resolve("numbers.properties"),updated);
        numbers.putAll(updated);
        for(String n:names)byNumber.put(numbers.getProperty(n),n);
    }
    private static void replace(Path tmp,Path path) throws IOException {
        try {Files.move(tmp,path,StandardCopyOption.REPLACE_EXISTING,StandardCopyOption.ATOMIC_MOVE);}
        catch(AtomicMoveNotSupportedException ignored) {Files.move(tmp,path,StandardCopyOption.REPLACE_EXISTING);}
    }
    public static void main(String[] args) throws Exception {
        Path dir=Path.of("pocket-relay");
        if(args.length==2 && args[0].equals("add")){
            System.out.println("Private token for "+args[1]+" (keep it private): "+provision(dir,args[1])); return;
        }
        if(args.length>0 && !args[0].equals("serve")) {
            System.out.println("Usage: java -jar relay.jar add NAME | serve [port] [bind-address] [keystore.p12]");return;
        }
        int port=args.length>1?Integer.parseInt(args[1]):24751;
        InetAddress address=InetAddress.getByName(args.length>2?args[2]:"127.0.0.1");
        SSLContext mode=null;
        if(args.length>3){
            String pass=System.getenv("POCKET_STOREPASS");
            char[] pwd=pass!=null?pass.toCharArray():System.console()!=null?System.console().readPassword("PKCS12 password: "):null;
            if(pwd==null) throw new IOException("Set POCKET_STOREPASS or start from a console");
            KeyStore ks=KeyStore.getInstance("PKCS12");
            try(InputStream in=Files.newInputStream(Path.of(args[3]))){ks.load(in,pwd);}
            KeyManagerFactory km=KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm());
            km.init(ks,pwd);
            Arrays.fill(pwd,'\0');
            SSLContext ctx=SSLContext.getInstance("TLS");
            ctx.init(km.getKeyManagers(),null,null);
            mode=ctx;
            for(String alias:Collections.list(ks.aliases())) if(ks.isKeyEntry(alias))
                System.out.println("SHA-256 certificate fingerprint: "+Wire.fingerprint(ks.getCertificate(alias)));
        }
        try(Relay relay=new Relay(dir,address,port,mode)){
            Runtime.getRuntime().addShutdownHook(new Thread(relay::close));
            System.out.println("Pocket relay ready at "+address.getHostAddress()+":"+relay.port()+" ("+(args.length>3?"TLS":"loopback")+")");
            relay.run();
        }
    }
    Relay(Path folder, InetAddress address, int port, SSLContext tls) throws IOException {
        this.folder=folder;
        if(!address.isLoopbackAddress() && tls==null) throw new IOException("A PKCS12 certificate is required for non-loopback connections");
        if(!Files.exists(folder.resolve("users.properties"))) throw new IOException("No accounts. Create one with: java -jar relay.jar add NAME");
        try(InputStream in=Files.newInputStream(folder.resolve("users.properties"))){ users.load(in); }
        for(String n:users.stringPropertyNames()) if(Wire.name(n)) people.put(n,new Person());
        if(people.isEmpty()) throw new IOException("No configured users");
        Path directory=folder.resolve("numbers.properties");
        if(Files.exists(directory))try(InputStream in=Files.newInputStream(directory)){numbers.load(in);}
        for(String name:numbers.stringPropertyNames()){
            String digits=numbers.getProperty(name);
            if(!Wire.name(name)||!digits.matches("[1-9][0-9]{6}")||byNumber.putIfAbsent(digits,name)!=null)
                throw new IOException("Invalid or duplicate number in numbers.properties");
        }
        assignNumbers(people.keySet());
        load();
        server=tls==null?new ServerSocket():tls.getServerSocketFactory().createServerSocket();
        try{
            server.setReuseAddress(true);
            server.bind(new InetSocketAddress(address,port));
        }catch(IOException|RuntimeException failure){
            try{server.close();}catch(IOException suppressed){failure.addSuppressed(suppressed);}
            clock.shutdownNow();
            throw failure;
        }
        clock.scheduleAtFixedRate(this::maintain,1,1,TimeUnit.SECONDS);
    }
    int port(){return server.getLocalPort();}
    boolean availableForPair(String name,String number){
        return !closed&&Wire.name(name)&&number.matches("[1-9][0-9]{6}")&&!numbers.containsValue(number)
            &&numbers.stringPropertyNames().stream().noneMatch(n->n.equalsIgnoreCase(name));
    }
    String deviceNumber(String name){return numbers.getProperty(name);}
    Session device(String name){return clients.get(name);}
    synchronized int pendingSnaps(){return snaps.size();}
    public void run(){
        while(!closed){
            try {
                Socket s=server.accept();
                if(!available.tryAcquire()){s.close();continue;}
                sockets.add(s);
                Thread.startVirtualThread(()->{try {serve(s);}finally {sockets.remove(s);available.release();}});
            }catch(IOException e){if(!closed)System.err.println("Accept failed: "+e.getMessage());}
        }
    }
    private void serve(Socket socket){
        Session session=null;
        try(socket){
            socket.setSoTimeout(10_000);
            DataInputStream in=new DataInputStream(socket.getInputStream());
            DataOutputStream out=new DataOutputStream(socket.getOutputStream());
            if(in.readInt()!=0x504F4301) return;
            String n=in.readUTF(), credential=in.readUTF();
            String expected=users.getProperty(n,"");
            boolean ok=Wire.name(n) && credential.length()<=128 &&
                MessageDigest.isEqual(Wire.key(credential).getBytes(java.nio.charset.StandardCharsets.US_ASCII),
                                      expected.getBytes(java.nio.charset.StandardCharsets.US_ASCII));
            if(!ok){Thread.sleep(300);out.writeUTF("Invalid account or token");out.flush();return;}
            socket.setSoTimeout(35_000);
            synchronized(this){
                if(closed)return;
                // Rotation may have completed between validating the credential and acquiring this lock.
                if(!expected.equals(users.getProperty(n))){out.writeUTF("Invalid account or token");out.flush();return;}
                if(clients.containsKey(n)){out.writeUTF("Account already connected");out.flush();return;}
                out.writeUTF("OK");out.flush();
                session=new Session(n,new Link(socket));
                clients.put(n,session); snapshot(session);
                if(paired!=null&&paired.owner.equals(n))paired.snapshot();
                for(Session other:clients.values()) if(session!=other){
                    announce(session,other); announce(other,session);
                }
                session.io.send("FEATURES","","snap1");
                session.io.send("FEATURES","","ack1");
                session.io.send("FEATURES","","drop1");
                session.io.send("READY","",numbers.getProperty(n));
            }
            while(!closed){
                P p=P.read(session.io.in);
                synchronized(this){
                    if(!session.allow(p) || clients.get(n)!=session)return;
                    handle(session,p);
                }
            }
        } catch(IOException | InterruptedException ignored) {
        } finally {
            if(session!=null) drop(session);
        }
    }
    private synchronized void drop(Session s){
        if(clients.get(s.name)!=s)return;
        if(paired!=null&&paired.owner.equals(s.name))paired.offline();
        leave(s,"Disconnected");
        clients.remove(s.name);
        removeSnaps(s.name,null);
        for(Session other:clients.values())other.io.send("AWAY",s.name,"");
        s.io.close();
    }
    private boolean allowed(String a,String b){
        return !a.equals(b) && people.containsKey(a) && people.containsKey(b) &&
            !people.get(a).blocked.contains(b) && !people.get(b).blocked.contains(a);
    }
    private void announce(Session from,Session to){
        if(allowed(from.name,to.name))to.io.send("PRESENT",from.name,from.holding);
    }
    private void snapshot(Session s) {
        Person u=people.get(s.name);
        for(String n:u.contacts)if(allowed(s.name,n))s.io.send("CONTACT",n,numbers.getProperty(n));
        for(String n:u.requests)s.io.send("REQUEST",n,"");
        for(String n:u.blocked)s.io.send("BLOCK",n,"1");
        for(P m:messages) if(m.peer().equals(s.name)||m.id().startsWith(s.name+"/")) s.io.send(m);
        for(P c:u.calls)s.io.send(c);
    }
    private void removeSnaps(String who,String other){
        for(Snap snap:List.copyOf(snaps.values()))if((snap.from().equals(who)&&(other==null||snap.to().equals(other)))||(snap.to().equals(who)&&(other==null||snap.from().equals(other))))discardSnap(snap,"Unavailable");
    }
    private void discardSnap(Snap snap,String why){
        if(snaps.remove(snap.id())==null)return;
        sendTo(snap.to(),new P("SNAP_GONE",snap.from(),why,snap.id()));
        sendTo(snap.from(),new P("SNAP_STATUS",snap.to(),why,snap.id()));
    }
    private void sendTo(String who,P p){Session s=clients.get(who);if(s!=null)s.io.send(p);}
    private static void error(Session s,String why){s.io.send("ERR","",why);}
    private void contact(Session s,String b,boolean request,boolean byDigits){
        String a=s.name;
        Person u=people.get(a),v=people.get(b);
        if(u.requests.remove(b)){
            v.requests.remove(a);
            u.contacts.add(b);v.contacts.add(a);
            s.io.send("CONTACT",b,numbers.getProperty(b));
            sendTo(b,new P("CONTACT",a,numbers.getProperty(a)));
            dirty=true;
        }else if(request&&!u.contacts.contains(b)&&v.requests.add(a)){
            sendTo(b,new P("REQUEST",a,""));
            if(!byDigits)s.io.send("INFO",b,"Request sent");
            dirty=true;
        }
    }
    private void handle(Session s,P p) {
        String a=s.name, b=p.peer(), op=p.op(), d=p.data();
        Person u=people.get(a);
        Session t=clients.get(b);
        Room r=s.room;
        if(paired!=null&&paired.route(s,p))return;
        switch(op) {
            case "PING" -> {s.io.send("PONG","","");return;}
            case "FEATURES" -> {if(b.isEmpty()&&p.bytes().length==0&&d.equals("snap1"))s.snapCapable=true;return;}
            case "REQUEST_NUMBER" -> {
                if(!d.matches("[0-9]{7}")){error(s,"Enter exactly 7 digits");return;}
                if(!u.allowNumberRequest()){error(s,"Too many requests. Try again in a minute");return;}
                // Give no directory or blocking hint to the sender.
                s.io.send("INFO","","Request sent if available");
                String match=byNumber.get(d);
                if(match!=null&&allowed(a,match))contact(s,match,true,true);
                return;
            }
            case "HOLD" -> {
                if(!d.matches("[01],-?[0-9]{1,10}")) return;
                try {Integer.parseInt(d.substring(2));}catch(NumberFormatException ex){return;}
                if(!d.equals(s.holding)){s.holding=d; for(Session other:clients.values())announce(s,other);}
                return;
            }
            case "ANSWER" -> {
                if(r==null||!r.id.equals(p.id())||!r.invites.containsKey(a))return;
                if(!d.equals("1")){leave(s,"Declined");return;}
                for(String peer:r.members)if(!allowed(a,peer)){leave(s,"Unavailable");return;}
                r.invites.remove(a);r.members.add(a);
                if(r.started==0)r.started=System.currentTimeMillis();
                update(r);return;
            }
            case "HANG" -> {if(r!=null && r.id.equals(p.id()))leave(s,"Ended");return;}
            case "FRAME","AUDIO","CAM" -> {
                if(r==null||!r.id.equals(p.id())||!r.members.contains(a)||r.members.size()<2)return;
                if(op.equals("AUDIO") && p.bytes().length!=640)return;
                if(op.equals("FRAME") && (!r.video || !p.isJpeg() || p.bytes().length>120_000))return;
                if(op.equals("CAM") && !d.isEmpty())return;
                P forward=new P(op,a,"",r.id,0,p.bytes());
                for(String n:r.members)if(!n.equals(a))sendTo(n,forward);
                return;
            }
            default -> {}
        }
        if(!Wire.name(b)||b.equals(a)||!people.containsKey(b)){error(s,"Unknown contact");return;}
        Person v=people.get(b);
        if(op.equals("BLOCK")){
            if(d.equals("1")){
                u.blocked.add(b);u.contacts.remove(b);v.contacts.remove(a);u.requests.remove(b);v.requests.remove(a);
                removeSnaps(a,b);
                if(t!=null && r!=null && t.room==r)leave(s,"Ended");
                s.io.send("AWAY",b,"");s.io.send("REMOVE",b,"");
                if(t!=null){t.io.send("AWAY",a,""); t.io.send("REMOVE",a,"");}
            }else{
                u.blocked.remove(b);
                if(t!=null){announce(t,s);announce(s,t);}
            }
            s.io.send("BLOCK",b,u.blocked.contains(b)?"1":"0");dirty=true;return;
        }
        if(!allowed(a,b)){if(!op.equals("TYPE")&&!op.equals("READ"))error(s,"Contact unavailable");return;}
        if(op.equals("REQUEST") || op.equals("ACCEPT")){
            contact(s,b,op.equals("REQUEST"),false);
            return;
        }
        if(!u.contacts.contains(b)){if(!op.equals("TYPE")&&!op.equals("READ"))error(s,"Add this contact first");return;}
        switch(op){
            case "SNAP" -> {
                if(t==null){error(s,"Contact must be online for Snap");return;}
                if(!s.snapCapable||!t.snapCapable){error(s,"Both phones must support Snap. Update Pocket on both computers.");return;}
                if(!v.contacts.contains(a)||!d.isEmpty()||!p.isJpeg()||p.bytes().length>300_000)return;
                // Strict global and per-account limits guard short-lived sensitive payloads.
                if(snaps.size()>=128||snaps.values().stream().filter(x->x.from().equals(a)||x.to().equals(b)).count()>=12){
                    error(s,"Too many unopened Snaps");return;
                }
                String id=UUID.randomUUID().toString();
                Snap snap=new Snap(a,b,id,System.nanoTime()+TimeUnit.MILLISECONDS.toNanos(SNAP_MS),p.bytes());
                snaps.put(id,snap);
                t.io.send(new P("SNAP_OFFER",a,"",id,SNAP_MS,Wire.NONE));
                s.io.send(new P("SNAP_STATUS",b,"Sent Snap",id));
            }
            case "SNAP_OPEN","SNAP_DISMISS" -> {
                if(!s.snapCapable||p.bytes().length!=0||!d.isEmpty())return;
                Snap snap=snaps.get(p.id());
                if(snap==null||!snap.from().equals(b)||!snap.to().equals(a)){
                    s.io.send(new P("SNAP_GONE",b,"Snap unavailable",p.id()));return;
                }
                if(snap.expires()<=System.nanoTime()){discardSnap(snap,"Expired");return;}
                if(op.equals("SNAP_DISMISS")){discardSnap(snap,"Dismissed");return;}
                // Claim once: delete from relay memory before forwarding one viewing copy.
                snaps.remove(snap.id());
                s.io.send(new P("SNAP_VIEW",b,"",snap.id(),SNAP_VIEW_MS,snap.jpeg()));
                sendTo(b,new P("SNAP_STATUS",a,"Opened Snap",snap.id()));
            }
            case "TEXT","PHOTO","VOICE" -> {
                if(op.equals("TEXT")&&(d.isBlank()||d.length()>2000||p.bytes().length!=0))return;
                if(op.equals("PHOTO")&&!p.isJpeg())return;
                if(op.equals("VOICE")&&(p.bytes().length<2||p.bytes().length%2!=0))return;
                long now=Math.max(lastMessageTime+1,System.currentTimeMillis());
                String id=a+"/"+UUID.randomUUID();
                P m=new P(op,b,op.equals("TEXT")?d:"",id,now,p.bytes());
                append(m);dirty=true;s.io.send(m);sendTo(b,m);
                if(op.equals("TEXT")&&!p.id().isEmpty())s.io.send("ACK",b,p.id());
            }
            case "READ" -> {
                boolean change=false;
                for(P m:messages)if(m.peer().equals(a)&&m.id().startsWith(b+"/")&&m.time()>0&&m.time()<=p.time()){
                    change=true;break;
                }
                if(!change)return;
                long cutoff=Math.min(p.time(),lastMessageTime);
                ArrayDeque<P> temp=new ArrayDeque<>();
                for(P m:messages)temp.add(m.peer().equals(a)&&m.id().startsWith(b+"/")&&m.time()>0&&m.time()<=cutoff?
                    new P(m.op(),m.peer(),m.data(),m.id(),-m.time(),m.bytes()):m);
                messages.clear();messages.addAll(temp);dirty=true;
                sendTo(b,new P("READ",a,"","",cutoff,Wire.NONE));s.io.send(new P("SEEN",b,"","",cutoff,Wire.NONE));
            }
            case "DROP" -> {
                if(t==null||!v.contacts.contains(a)||!d.isEmpty()||!p.id().matches("[a-zA-Z0-9_-]{8,48}")||
                        p.bytes().length>65536||p.time()<0||p.time()>25165824)return;
                t.io.send(new P("DROP",a,"",p.id(),p.time(),p.bytes()));
            }
            case "TYPE","GAME" -> {
                if(t==null){if(op.equals("GAME"))error(s,"Player offline");return;}
                t.io.send(op,a,op.equals("TYPE")?"":d);
            }
            case "CALL","INVITE" -> {
                if(t==null){error(s,"Player offline");return;}
                if(t.room!=null||paired!=null&&paired.owner.equals(b)&&paired.inCall()){error(s,"Player busy");return;}
                if(op.equals("CALL")){
                    if(r!=null){error(s,"Already in a call");return;}
                    r=new Room(s,d.equals("1"));rooms.put(r.id,r);
                    s.io.send(new P("PLACED",b,p.id(),r.id));
                }else if(r==null || !r.id.equals(p.id()) || !r.members.contains(a) || r.members.size()<2){return;}
                if(r.members.size()+r.invites.size()>=5){error(s,"Call is full");return;}
                for(String peer:r.members)if(!allowed(b,peer)){error(s,"Contact unavailable");return;}
                for(String peer:r.invites.keySet())if(!allowed(b,peer)){error(s,"Contact unavailable");return;}
                t.room=r;r.invites.put(b,System.currentTimeMillis()+RING_MS);r.inviters.put(b,a);
                t.io.send(new P("RING",a,r.video?"1":"0",r.id));update(r);
            }
            default -> {}
        }
    }
    private void update(Room r){
        String data=(r.video?"1":"0")+"|"+String.join(",",r.members)+"|"+String.join(",",r.invites.keySet());
        for(String n:r.members)sendTo(n,new P("ROOM",r.owner,data,r.id,r.started,Wire.NONE));
    }
    private void finish(String who, Room r, String reason) {
        Session s=clients.get(who);
        if(s==null||s.room!=r)return;
        s.room=null;
        String peer=r.inviters.getOrDefault(who,r.members.stream().filter(x->!x.equals(who)).findFirst()
            .orElse(r.invites.keySet().stream().findFirst().orElse(r.owner)));
        if(peer.equals(who))peer=r.inviters.keySet().stream().filter(n->!n.equals(who)).findFirst().orElse("Group");
        String state=r.started>0 && r.members.contains(who) ? (who.equals(r.owner)?"Outgoing":"Incoming") : reason;
        P c=new P("LOG",peer,(r.video?"1":"0")+state,r.id,System.currentTimeMillis(),Wire.NONE);
        Person u=people.get(who);u.calls.addLast(c);while(u.calls.size()>32)u.calls.removeFirst();
        dirty=true;s.io.send(c);s.io.send(new P("END",peer,reason,r.id));
    }
    private void leave(Session s,String reason){
        Room r=s.room;if(r==null)return;
        finish(s.name,r,reason);
        r.members.remove(s.name);r.invites.remove(s.name);
        if(r.members.size()<2 && (r.started!=0 || r.members.isEmpty() || r.invites.isEmpty())){
            for(String n:r.members)finish(n,r,reason);
            for(String n:r.invites.keySet())finish(n,r,reason);
            rooms.remove(r.id);
        }else update(r);
    }
    private void append(P p){
        lastMessageTime=Math.max(lastMessageTime,Math.abs(p.time()));
        messages.addLast(p);messageBytes+=p.bytes().length;
        while(messages.size()>280 || messageBytes>18_000_000)messageBytes-=messages.removeFirst().bytes().length;
    }
    private void load() throws IOException {
        Path path=folder.resolve("history.bin"); if(!Files.exists(path))return;
        try(DataInputStream in=new DataInputStream(new BufferedInputStream(Files.newInputStream(path)))){
            if(in.readInt()!=0x50444301)throw new IOException("Unknown relay data format");
            int n=in.readInt();
            for(int i=0;i<n;i++){
                String name=in.readUTF();Person u=people.getOrDefault(name,new Person());
                for(Set<String> names:List.of(u.contacts,u.requests,u.blocked)){
                    int count=in.readInt();for(int j=0;j<count;j++){String other=in.readUTF();if(people.containsKey(other))names.add(other);}
                }
                int count=in.readInt();for(int j=0;j<count;j++)u.calls.addLast(P.read(in));
            }
            int m=in.readInt();for(int i=0;i<m;i++)append(P.read(in));
        }
    }
    private void save(){
        if(!dirty)return;
        Path tmp=folder.resolve("history.tmp");
        try {
            try(DataOutputStream out=new DataOutputStream(new BufferedOutputStream(Files.newOutputStream(tmp)))){
                out.writeInt(0x50444301);out.writeInt(people.size());
                for(var entry:people.entrySet()){
                    out.writeUTF(entry.getKey());Person u=entry.getValue();
                    for(Set<String> names:List.of(u.contacts,u.requests,u.blocked)){
                        out.writeInt(names.size());for(String n:names)out.writeUTF(n);
                    }
                    out.writeInt(u.calls.size());for(P c:u.calls)c.write(out);
                }
                out.writeInt(messages.size());for(P m:messages)m.write(out);
            }
            replace(tmp,folder.resolve("history.bin"));dirty=false;
        }catch(IOException e){System.err.println("History save failed: "+e.getMessage());}
    }
    synchronized void expireSnaps(long now){
        for(Snap snap:List.copyOf(snaps.values()))if(snap.expires()<=now)discardSnap(snap,"Expired");
    }
    private synchronized void maintain(){
        if(closed)return;
        long now=System.currentTimeMillis();
        expireSnaps(System.nanoTime());
        if(paired!=null)paired.tick();
        for(Room r:List.copyOf(rooms.values()))for(String n:List.copyOf(r.invites.keySet())){
            Session s=clients.get(n);
            if(s!=null&&s.room==r&&r.invites.get(n)<=now)leave(s,"Missed");
        }
        save();
    }
    @Override public synchronized void close(){
        if(closed)return;closed=true;
        clock.shutdownNow();
        try{server.close();}catch(IOException ignored){}
        for(Session s:List.copyOf(clients.values()))drop(s);
        for(Socket s:sockets)try{s.close();}catch(IOException ignored){}
        save();
    }
}

