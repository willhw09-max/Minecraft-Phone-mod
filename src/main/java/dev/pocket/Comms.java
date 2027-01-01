package dev.pocket;

import dev.pocket.Wire.Link;
import dev.pocket.Wire.P;
import javax.imageio.*;
import javax.imageio.stream.*;
import javax.sound.sampled.*;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.*;
import java.net.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.locks.LockSupport;

/** Client-lifetime phone session. All public operations return without waiting on the network. */
public final class Comms implements AutoCloseable {
    public static final int DEFAULT_PORT=24751;
    public record Msg(String from,String to,String text,BufferedImage photo,long time,boolean read,String id,byte[] voice){}
    public record Call(String peer,boolean video,String state,long time){}
    public record Event(String type,String from,String text){}
    public record SnapOffer(String from,String id,long expires){}
    public record SnapView(String from,String id,BufferedImage photo,long expires){}
    private final LinkedHashMap<String,SnapOffer> snaps=new LinkedHashMap<>();
    private String snapRequest="",snapFrom="";
    private long snapUntil;
    private SnapView snapView;
    static final long SNAP_VIEW_NANOS=10_000_000_000L;
    public final String me;
    // Distinguish same-named local players on different private relays. Never include login tokens.
    volatile String contactDomain="offline";
    public volatile String number="";
    public final Map<String,String> numbers=new ConcurrentHashMap<>();
    public volatile String status="Offline",callId="",caller="";
    public volatile boolean snapSupported,online,active,incoming,outgoing,video,mic,camera,speaker,recording;
    public volatile long callSince;
    public final Set<String> contacts=names(),requests=names(),blocked=names(),present=names(),participants=names(),invited=names(),holding=names();
    public final Map<String,Integer> cases=new ConcurrentHashMap<>();
    public final List<Call> recent=new CopyOnWriteArrayList<>();
    public final Map<String,BufferedImage> frames=new ConcurrentHashMap<>();
    public final Queue<Event> events=new ArrayBlockingQueue<>(256);
    private final Map<String,List<Msg>> chats=new ConcurrentHashMap<>();
    private final Map<String,Long> typingUntil=new ConcurrentHashMap<>(),typedAt=new ConcurrentHashMap<>(),readAt=new ConcurrentHashMap<>();
    private volatile Link link;
    private volatile Cloud cloud;
    private volatile CloudHistory lastWriter;
    volatile boolean cloudMode;
    volatile boolean offerNewNumber;
    private boolean cloudPaused;
    synchronized void hideBalance(){if(cloud!=null)cloud.hideBalance();}
    synchronized TokenBalance tokenBalance(){
        return online&&cloudMode&&!cloudPaused&&cloud!=null?cloud.tokenBalance(number,accountEpoch,connectionEpoch):null;
    }
    synchronized void setCloudPaused(boolean paused){
        cloudPaused=paused;
        if(paused&&cloudMode)disconnect();
    }
    // All Cloud connections require a Discord session.
    synchronized void connectCloud(java.nio.file.Path dir){}
    synchronized void connectCloud(java.nio.file.Path dir,boolean allowNew){}
    synchronized void recoverCloud(java.nio.file.Path dir){}
    synchronized void connectVerified(java.nio.file.Path dir,DiscordLink.Verified verified){
        if(cloudPaused||online||cloudMode||!"Offline".equals(status)||verified==null||
           !dir.getFileName().toString().equals("cloud-device"))return;
        final boolean recovery=false,allowNew=false;
        disconnect();reset();events.clear();accountEpoch++;
        cloudMode=true;status=recovery?"Verifying your account":"Connecting to Pocket";
        long epoch=generation;
        connector=Thread.startVirtualThread(()->{
            final String token=verified.device;
            if(!java.nio.file.Files.isDirectory(dir,java.nio.file.LinkOption.NOFOLLOW_LINKS)){
                synchronized(this){if(epoch==generation)failure("Check your phone profile.");}
                return;
            }
            String assigned="";

            int delay=2;
            while(epoch==generation){
                boolean denied=false,missingNumber=false;
                String issue="Cloud offline. Retrying";
                long began=System.nanoTime();
                Cloud client=new Cloud(me,accountEpoch,connectionEpoch);
                try(client){
                    synchronized(this){if(epoch!=generation)return;cloud=client;}

                    // Reconnects must never allocate a replacement number.

                    try{client.prepare(dir,token);}
                    catch(Exception failure){
                        denied=true;issue="Can’t open secure identity. Check Java.";
                        return;
                    }
                    client.connect(verified);
                    CloudHistory history=null;
                    while(epoch==generation){
                        P packet=client.read();
                        if(packet.op().equals("READY")){
                            if(!assigned.isEmpty()&&!assigned.equals(packet.data()))throw new IllegalArgumentException("Number changed");
                            if(!packet.data().equals(verified.number))
                                throw new IllegalArgumentException("Unexpected number");
                            assigned=packet.data();
                            try{
                                CloudHistory pending=lastWriter;
                                if(pending!=null)pending.flush();
                                history=CloudHistory.open(dir,me,token,packet.data());
                                var saved=history.replay();
                                synchronized(this){
                                    if(generation!=epoch)return;
                                    chats.clear();retained.clear();retainedBytes=0;readAt.clear();
                                    pairSync=true;
                                    try{for(P past:saved)receive(epoch,past);}finally{pairSync=false;}
                                }
                            }catch(IOException failure){history=null;event("status","","Local chat history unavailable");}
                        }
                        if(packet.op().equals("READY")||packet.op().equals("TEXT")||packet.op().equals("READ")||packet.op().equals("SEEN")){
                            synchronized(this){
                                if(generation!=epoch)return;
                                if(packet.op().equals("READY"))lastWriter=history;
                                receive(epoch,packet);
                                if(history!=null)history.enqueue(packet,()->{if(generation==epoch)event("status","","Could not save chat history");});
                            }
                        }else receive(epoch,packet);
                    }
                }catch(Exception ex){
                    // Never repeat a move automatically, even if the server reply was lost.
                    if(client.restricted || (ex.getCause() instanceof java.net.http.WebSocketHandshakeException blocked
                        && blocked.getResponse().statusCode()==403
                        && blocked.getResponse().headers().firstValue("X-Pocket-Restriction").orElse("").equals("active"))){
                        denied=true;issue="Cloud access restricted. Contact owner.";
                    }else if(client.sessionEnded){
                        denied=true;issue="Session ended. Please reconnect.";
                    }else if(client.replaced){
                        denied=true;issue="Cloud opened on another device.";
                    }else if(ex instanceof Cloud.LinkFailure||ex.getCause() instanceof java.net.http.WebSocketHandshakeException){
                        int code=ex instanceof Cloud.LinkFailure auth?auth.status:
                            ((java.net.http.WebSocketHandshakeException)ex.getCause()).getResponse().statusCode();
                        denied=code<500;
                        issue=switch(code){
                            case 401,403->"Reconnect with Discord.";
                            case 404,426->"Cloud is unavailable.";
                            case 429->"Cloud limit reached. Try again later.";
                            default->denied?"Cannot connect to Cloud":"Cloud busy. Retrying";
                        };
                    }else if(ex instanceof IllegalArgumentException){
                        denied=true;issue="Cloud identity changed. Reconnect.";
                    }
                }finally{
                    synchronized(this){
                        if(epoch!=generation)return;
                        cloud=null;online=false;stopCall();cancelNote();clearPresence();
                        contacts.clear();requests.clear();blocked.clear();
                        offerNewNumber=missingNumber;
                        failure(issue);
                    }
                }
                if(denied)return;
                if(System.nanoTime()-began>30_000_000_000L)delay=2;
                try{Thread.sleep(delay*1000L+ThreadLocalRandom.current().nextLong(delay*250L));}catch(InterruptedException ex){return;}
                delay=Math.min(60,delay*2);
            }
        });
    }
    public static final int CALL_CAPACITY=5;
    public volatile long accountEpoch;
    volatile boolean dropSupported;
    volatile long connectionEpoch;
    private boolean ackSupported;
    private record LegacyDraft(String text,String nonce){}
    private final LinkedHashMap<String,LegacyDraft> legacyDrafts=new LinkedHashMap<>();
    private volatile long generation;
    private volatile String posture="0,0";
    private volatile Thread connector;
    private final Map<String,Decoder> decoders=new HashMap<>();
    private BufferedImage pendingImage;
    private boolean encoding;
    private long nextFrame;
    private long cameraGeneration;
    // Local authorization is scoped to one account, connection and call audience.
    record CaptureScope(long account,long connection,long revision,String room){}
    private long audienceRevision;
    private CaptureScope cameraGrant;
    private Object callBinding;
    private boolean acceptedIncoming;
    private String pendingDial="";
    private long dialDeadline;
    private boolean originated;
    private volatile int videoStep;
    private int videoRecovery;
    private volatile String hdPeer="";
    boolean wideVideo(){return !hdPeer.isEmpty();}
    int cameraRate(){
        if(wideVideo())return CallVideo.fps(videoStep);
        return !cloudMode?30:videoStep==0?24:videoStep==1?18:12;
    }
    /** Cached on ROOM so renderer reads never block on a peer or queue. */
    int cameraMaxEdge(){
        if(wideVideo())return CallVideo.edge(videoStep);
        return cloudMode?480:432;
    }
    record Retry(String peer,boolean video,long account,long expires){}
    private Retry retryCall;
    synchronized Retry reconnectOffer(){
        Retry r=retryCall;
        if(r==null)return null;
        if(r.account()!=accountEpoch||System.nanoTime()>=r.expires()||!callId.isEmpty()||!pendingDial.isEmpty()||blocked.contains(r.peer())){
            retryCall=null;return null;
        }
        return online&&present.contains(r.peer())&&contacts.contains(r.peer())?r:null;
    }
    synchronized void redial(Retry requested){
        if(requested!=null&&reconnectOffer()==requested)call(requested.peer(),requested.video());
    }
    private volatile long micGeneration,recordGeneration,playGeneration;
    private volatile TargetDataLine micLine,noteLine;
    private final Map<String,Playback> outputs=new ConcurrentHashMap<>();
    private final Map<String,Long> failedOutputs=new HashMap<>();
    private String notePeer="";
    private Object noteBinding;
    private ByteArrayOutputStream noteData;
    interface InputDevice {TargetDataLine line(AudioFormat format)throws LineUnavailableException;}
    interface OutputDevice {SourceDataLine line(AudioFormat format)throws LineUnavailableException;}
    private final InputDevice inputDevice;
    private final OutputDevice outputDevice;
    private static final AudioFormat PCM=new AudioFormat(16000f,16,1,true,false);
    private static Set<String> names(){return new ConcurrentSkipListSet<>();}
    public Comms(String name){this(name,AudioSystem::getTargetDataLine,AudioSystem::getSourceDataLine);}
    Comms(String name,InputDevice inputDevice,OutputDevice outputDevice){
        me=Objects.requireNonNull(name);this.inputDevice=inputDevice;this.outputDevice=outputDevice;
    }
    private void event(String type,String from,String text){
        Event e=new Event(type,from,text);
        if(!events.offer(e)){events.poll();events.offer(e);}
    }
    public void connect(String host,int port,String token){connect(host,port,token,"");}
    public synchronized void connect(String host,int port,String token,String pin){
        disconnect();accountEpoch++;reset();events.clear();
        if(!Wire.name(me)){failure("Use a Minecraft username with 1–16 letters, digits or underscores");return;}
        if(host==null||host.isBlank()||port<1||port>65535){failure("Check the relay host and port");return;}
        if(token==null||token.isBlank()||token.length()>128){failure("Enter the relay token for "+me);return;}
        if(pin!=null&&!pin.isBlank()&&!pin.trim().replace(":","").matches("[a-fA-F0-9]{64}")){
            failure("Expected a 64-digit SHA-256 certificate fingerprint");return;
        }
        final long epoch=generation;
        status="Connecting";
        contactDomain=java.util.UUID.nameUUIDFromBytes((host.trim().toLowerCase(java.util.Locale.ROOT)+":"+port)
                .getBytes(java.nio.charset.StandardCharsets.UTF_8)).toString();
        connector=Thread.startVirtualThread(()->run(epoch,host.trim(),port,token.trim(),pin==null?"":pin.trim()));
    }
    private void failure(String why){status=why;event("status","",why);}
    private void run(long epoch,String host,int port,String token,String pin){
        int wait=1;
        while(epoch==generation){
            Link io=null;
            Thread ping=null;
            String reason="Relay closed the connection";
            boolean retry=true;
            try(Socket socket=Wire.dial(host,port,pin)){
                io=new Link(socket,true);
                synchronized(this){if(epoch!=generation)return;link=io;}
                io.out.writeInt(0x504F4301);io.out.writeUTF(me);io.out.writeUTF(token);io.out.flush();
                String reply=io.in.readUTF();
                if(!reply.equals("OK")){
                    reason=reply.equals("Account already connected")?reply:"Invalid account or token";
                    retry=reply.equals("Account already connected");
                }else{
                    socket.setSoTimeout(35000);
                    synchronized(this){if(epoch!=generation)return;reset();status="Syncing";}
                    Link target=io;
                    ping=Thread.startVirtualThread(()->{
                        try {while(!socket.isClosed()){Thread.sleep(9000);target.send("PING","","");}}
                        catch(InterruptedException ignored){}
                    });
                    while(epoch==generation){
                        P p=P.read(io.in);
                        if(epoch!=generation)return;
                        receive(epoch,p);
                        if(online)wait=1;
                    }
                }
            }catch(Exception e){
                if(e instanceof javax.net.ssl.SSLException || e instanceof java.security.GeneralSecurityException){
                    reason="TLS failed. Check the certificate, fingerprint and relay settings";retry=false;
                }else if(e instanceof UnknownHostException)reason="Relay host not found";
                else if(e instanceof ConnectException)reason="Relay unavailable at "+host+":"+port;
                else if(e instanceof SocketTimeoutException)reason="Relay timed out";
                else if(!(e instanceof EOFException))reason="Relay connection failed: "+e.getClass().getSimpleName();
            }finally{
                if(ping!=null)ping.interrupt();
                if(io!=null)io.close();
                synchronized(this){
                    if(epoch==generation){
                        if(retry&&originated&&active&&participants.size()==2&&invited.isEmpty()&&participants.contains(caller)&&contacts.contains(caller)){
                            retryCall=new Retry(caller,video,accountEpoch,System.nanoTime()+30_000_000_000L);
                        }
                        online=false;link=null;stopCall();cancelNote();clearPresence();
                        failure(reason+(retry?" · retry in "+wait+"s":""));
                    }
                }
            }
            if(!retry||epoch!=generation)return;
            try{Thread.sleep(wait*1000L);}catch(InterruptedException e){return;}
            wait=Math.min(wait*2,30);
        }
    }
    private boolean pairSync;
    private void clearPresence(){
        if(cloudMode)events.removeIf(e->e.type().equals("game"));
        pairSync=false;connectionEpoch++;dropSupported=false;legacyDrafts.clear();ackSupported=false;snapSupported=false;
        clearSnaps();present.clear();cases.clear();holding.clear();typingUntil.clear();number="";numbers.clear();
    }
    private void reset(){
        clearPresence();contacts.clear();requests.clear();blocked.clear();recent.clear();
        chats.clear();retained.clear();retainedBytes=0;typedAt.clear();readAt.clear();
    }
    public synchronized void disconnect(){
        offerNewNumber=false;
        generation++;online=false;retryCall=null;if(cloudMode){accountEpoch++;reset();events.clear();}cloudMode=false;Cloud previous=cloud;cloud=null;if(previous!=null)previous.close();
        Thread run=connector;connector=null;if(run!=null)run.interrupt();
        Link old=link;link=null;
        if(old!=null)old.close();
        stopCall();cancelNote();playGeneration++;clearPresence();status="Offline";
    }
    @Override public void close(){
        disconnect();
        CloudHistory pending=lastWriter;
        if(pending!=null)try{pending.flush();}catch(InterruptedException ex){Thread.currentThread().interrupt();}
    }
    String safetyCode(String peer){Cloud c=cloud;return c==null||!online?"":c.safetyCode(peer);}
    boolean verifyPeer(String peer,String code){Cloud c=cloud;return online&&c!=null&&c.verifyPeer(peer,code);}
    boolean verifiedLocally(String peer){Cloud c=cloud;return c!=null&&c.checked(peer);}
    boolean mediaReady(String peer){
        if(!cloudMode)return true;
        Cloud c=cloud;
        return online&&c!=null&&Wire.name(peer)&&contacts.contains(peer)&&present.contains(peer)&&
                !blocked.contains(peer)&&c.mediaReady(peer);
    }
    // A capture belongs to exactly one peer tunnel, even on a rapid reconnect to the same number.
    synchronized Object mediaBinding(String target){
        if(!online||!contacts.contains(target)||!present.contains(target)||blocked.contains(target))return null;
        return cloudMode?(cloud==null?null:cloud.binding(target)):link;
    }
    synchronized boolean boundMedia(P packet,Object bound){
        if(bound==null||mediaBinding(packet.peer())!=bound)return false;
        if(cloudMode)return cloud.sendBound(packet,bound);
        return emit(packet);
    }
    private synchronized boolean emit(P p){
        Cloud client=cloud;
        if(cloudMode){
            if(!online||client==null)return false;
            if(!p.peer().isEmpty()&&contacts.contains(p.peer())&&!present.contains(p.peer())&&
                      Set.of("TEXT","PHOTO","CALL","GAME","VOICE","SNAP","DROP").contains(p.op())){
                event("status",p.peer(),"Check safety codes in Contacts while both online.");return false;
            }
            if(client.send(p))return true;
            event("status","",p.op().equals("PHOTO")?"Photo busy. Try again shortly.":"Unavailable on Pocket Cloud");
            return false;
        }
        Link io=link;if(io!=null&&online){io.send(p);return true;}
        if(!p.live()&&!Set.of("HOLD","TYPE","READ","CAM").contains(p.op()))event("status","","Connect to the relay first");
        return false;
    }
    private void sendOp(String op,String peer,String data){
        if(Wire.name(peer)&&!peer.equals(me))emit(new P(op,peer,data));
        else event("status","","Enter another player's username");
    }
    public List<Msg> messages(String peer){return peer==null?List.of():chats.getOrDefault(peer,List.of());}
    public boolean typingNow(String peer){return peer!=null&&typingUntil.getOrDefault(peer,0L)>System.currentTimeMillis();}
    public void request(String peer){sendOp("REQUEST",peer,"");}
    public void requestNumber(String digits){
        if(digits==null||!digits.matches("[0-9]{7}")){event("status","","Enter exactly 7 digits");return;}
        emit(new P("REQUEST_NUMBER","",digits));
    }
    void declineCloud(String peer){if(cloudMode)sendOp("DECLINE",peer,"");}
    public void accept(String peer){sendOp("ACCEPT",peer,"");}
    public synchronized void block(String peer,boolean value){
        if(value)revokePeerCapture(peer);
        sendOp("BLOCK",peer,value?"1":"0");
    }
    /** Enqueue one draft for the current connection. Acknowledgement means relay acceptance. */
    public synchronized boolean sendDraft(String peer,String text,String nonce){
        if(!online||cloudMode&&!present.contains(peer)||(link==null&&cloud==null)||!Wire.name(peer)||!contacts.contains(peer)||blocked.contains(peer)
                ||text==null||text.isBlank()||text.length()>2000||nonce==null||nonce.isBlank()||nonce.length()>96)return false;
        if(!ackSupported){
            legacyDrafts.put(peer,new LegacyDraft(text,nonce));
            if(legacyDrafts.size()>64)legacyDrafts.pollFirstEntry();
        }
        return emit(new P("TEXT",peer,text,nonce));
    }
    public void send(String peer,String text){
        if(text==null || text.isBlank())return;
        if(text.length()>2000){event("status","","Message exceeds 2,000 characters");return;}
        sendOp("TEXT",peer,text);
    }
    public void typing(String peer){
        if(!online||peer==null||!contacts.contains(peer)||cloudMode&&!present.contains(peer))return;
        long now=System.currentTimeMillis();
        if(now-typedAt.getOrDefault(peer,0L)>900){typedAt.put(peer,now);emit(new P("TYPE",peer,""));}
    }
    public synchronized void read(String peer){
        if(!online||peer==null||!contacts.contains(peer))return;
        List<Msg> ms=messages(peer);
        for(int i=ms.size()-1;i>=0;i--){
            Msg m=ms.get(i);if(!m.from().equals(peer))continue;
            if(!m.read()&&readAt.getOrDefault(peer,0L)<m.time()){
                readAt.put(peer,m.time());
                if(cloudMode){
                    P seen=new P("SEEN",peer,"","",m.time(),Wire.NONE);
                    markRead(peer,peer,m.time());
                    long epoch=generation;
                    if(lastWriter!=null)lastWriter.enqueue(seen,()->{if(generation==epoch)event("status","","Could not save chat history");});
                }
                if(!cloudMode||present.contains(peer))emit(new P("READ",peer,"",cloudMode?m.id():"",m.time(),Wire.NONE));
            }
            break;
        }
    }
    public synchronized void call(String peer,boolean withVideo){
        if(!callId.isEmpty()||!pendingDial.isEmpty()&&System.nanoTime()<dialDeadline)return;
        if(!Wire.name(peer)||peer.equals(me)){event("status","","Enter another player's username");return;}
        retryCall=null;pendingDial=UUID.randomUUID().toString();
        dialDeadline=System.nanoTime()+TimeUnit.SECONDS.toNanos(30);
        if(!emit(new P("CALL",peer,withVideo?"1":"0",pendingDial)))pendingDial="";
    }
    public synchronized void answer(boolean accept){
        if(incoming&&!acceptedIncoming)acceptedIncoming=emit(new P("ANSWER","",accept?"1":"0",callId))&&accept;
    }
    public void invite(String peer){if(active&&Wire.name(peer))emit(new P("INVITE",peer,"",callId));}
    public synchronized void hangup(){
        retryCall=null;
        if(!callId.isEmpty())emit(new P("HANG","","",callId));
        stopCall();
    }
    volatile java.util.function.Consumer<P> mediaPacket=packet->{};
    synchronized void stopMedia(String peer,String id,long connection,boolean notifyPeer){
        if(connection!=connectionEpoch)return;
        if(link!=null)link.discardMedia(peer,id);
        else if(!cloudMode||!mediaReady(peer))return;
        if(notifyPeer&&online&&contacts.contains(peer)&&present.contains(peer)&&!blocked.contains(peer))
            game(peer,"C19:STOP:"+id+":");
    }
    synchronized boolean sendMedia(String peer,String id,int offset,byte[] data){
        if(!dropSupported||!online||!contacts.contains(peer)||!present.contains(peer)||blocked.contains(peer)||data.length>65536||!mediaReady(peer))return false;
        return emit(new P("DROP",peer,"",id,offset,data));
    }
    public synchronized boolean sendMemo(String peer,byte[] data){
        if(!mediaReady(peer)||!online||!contacts.contains(peer)||blocked.contains(peer)||data==null||data.length<2||
                data.length>600000||data.length%2!=0)return false;
        return emit(new P("VOICE",peer,"","",0,data.clone()));
    }
    public void game(String peer,String payload){
        if(payload!=null&&payload.startsWith("C19:")&&!mediaReady(peer))return;
        if(payload!=null&&payload.length()<=4096)sendOp("GAME",peer,payload);
        else event("status","","Game message too large");
    }
    public void presence(boolean held,int rgb){
        String newPosture=(held?"1,":"0,")+rgb;
        if(newPosture.equals(posture))return;posture=newPosture;
        if(online)emit(new P("HOLD","",posture));
    }
    private static void replaceNames(Set<String> target,String data) {
        Set<String> next=new HashSet<>();
        for(String name:data.split(","))if(Wire.name(name))next.add(name);
        target.retainAll(next);target.addAll(next);
    }
    private void markRead(String peer,String sender,long through){
        ArrayList<Msg> changed=new ArrayList<>(messages(peer));
        changed.replaceAll(m->m.from().equals(sender)&&m.time()<=through&&!m.read()?
            new Msg(m.from(),m.to(),m.text(),m.photo(),m.time(),true,m.id(),m.voice()):m);
        chats.put(peer,List.copyOf(changed));
    }
    private void receive(long epoch,P p)throws IOException{
        String a=p.peer(),d=p.data(),op=p.op();
        BufferedImage img=null;
        if(op.equals("SNAP_VIEW")&&(p.bytes().length>300_000||!p.isJpeg()))return;
        if(op.equals("PHOTO")&&cloudMode&&(p.bytes().length>73728||!p.isJpeg()))return;
        if(op.equals("PHOTO")||op.equals("SNAP_VIEW")){
            try {img=decode(p.bytes(),1280);}
            catch(IOException | RuntimeException e){return;}
            if(img==null)return;
        }
        synchronized(this){
            if(generation!=epoch)return;
            switch(op){
                case "FEATURES" -> {
                    if(a.isEmpty()&&d.equals("snap1"))snapSupported=true;
                    if(a.isEmpty()&&d.equals("ack1"))ackSupported=true;
                    if(a.isEmpty()&&d.equals("drop1"))dropSupported=true;
                }
                case "READY" -> {
                    number=d.matches("[0-9]{7}")?d:"";
                    online=true;status="Connected";
                    if(cloudMode)snapSupported=dropSupported=true;
                    else if(snapSupported)emit(new P("FEATURES","","snap1"));
                    emit(new P("HOLD","",posture));event("status","",status);
                }
                case "PRESENT" -> {
                    if(!Wire.name(a)||!d.matches("[01],-?[0-9]{1,10}"))return;
                    present.add(a);cases.put(a,Integer.parseInt(d.substring(2)));
                    if(d.startsWith("1"))holding.add(a);else holding.remove(a);
                }
                case "AWAY" -> {
                    if(cloudMode)events.removeIf(e->e.type().equals("game")&&e.from().equals(a));
                    revokePeerCapture(a);
                    forgetSnaps(a);present.remove(a);cases.remove(a);holding.remove(a);typingUntil.remove(a);
                }
                case "REQUEST" -> {requests.add(a);if(online)event("request",a,"Contact request");}
                case "CONTACT" -> {
                    if(!Wire.name(a)||a.equals(me)||blocked.contains(a))return;
                    requests.remove(a);contacts.add(a);
                    if(d.matches("[0-9]{7}"))numbers.put(a,d);
                    if(online&&!pairSync)event("status",a,"Contact added");
                }
                case "PAIR_SYNC" -> pairSync=d.equals("1");
                case "FORGET_PAIR" -> {chats.remove(a);typedAt.remove(a);readAt.remove(a);recent.removeIf(c->c.peer().equals(a));}
                case "REMOVE" -> {revokePeerCapture(a);forgetSnaps(a);numbers.remove(a);contacts.remove(a);requests.remove(a);typingUntil.remove(a);}
                case "BLOCK" -> {if(d.equals("1")){revokePeerCapture(a);forgetSnaps(a);numbers.remove(a);blocked.add(a);}else blocked.remove(a);}
                case "SNAP_OFFER" -> {
                    if(!snapSupported||!online||!contacts.contains(a)||blocked.contains(a)||!validSnapId(p.id())||p.time()<1||p.time()>60_000||p.bytes().length!=0)return;
                    purgeSnaps();
                    if(snaps.size()<32){
                        snaps.put(p.id(),new SnapOffer(a,p.id(),System.nanoTime()+TimeUnit.MILLISECONDS.toNanos(p.time())));
                        event("snap",a,"New Snap");
                    }
                }
                case "SNAP_VIEW" -> {
                    if(!online||!contacts.contains(a)||blocked.contains(a)||!p.id().equals(snapRequest)||!a.equals(snapFrom)||snapUntil<=System.nanoTime()||p.time()<1||p.time()>10_000)return;
                    snaps.remove(p.id());snapRequest="";snapFrom="";snapUntil=0;
                    snapView=new SnapView(a,p.id(),img,System.nanoTime()+TimeUnit.MILLISECONDS.toNanos(p.time()));
                }
                case "SNAP_GONE" -> {
                    snaps.remove(p.id());
                    if(p.id().equals(snapRequest))cancelSnapView();
                    // An already claimed view stays until its own short timer ends.
                }
                case "SNAP_STATUS" -> {if(contacts.contains(a))event("status",a,d);}
                case "TEXT","PHOTO","VOICE" -> {
                    int sep=p.id().indexOf('/');
                    if(sep<1||sep>16)return;
                    String from=p.id().substring(0,sep);
                    if(!Wire.name(from)||!Wire.name(a)||(!me.equals(from)&&!me.equals(a)))return;
                    String peer=from.equals(me)?a:from;
                    byte[] voice=op.equals("VOICE")?p.bytes():null;
                    Msg msg=new Msg(from,a,d,img,Math.abs(p.time()),p.time()<0,p.id(),voice);
                    ArrayList<Msg> copy=new ArrayList<>(messages(peer));
                    int index=copy.size();
                    // A delivery receipt can arrive after a newer incoming message.
                    if(cloudMode)while(index>0&&copy.get(index-1).time()>msg.time())index--;
                    copy.add(index,msg);
                    if(copy.size()>280)copy.removeFirst();
                    chats.put(peer,List.copyOf(copy));
                    remember(msg);
                    if(cloudMode&&!pairSync&&!from.equals(me))emit(new P("RECEIVED",from,"",p.id()));
                    if(online&&!pairSync&&!ackSupported&&from.equals(me)&&op.equals("TEXT")){
                        var draft=legacyDrafts.get(peer);
                        if(draft!=null&&draft.text().equals(d)){
                            event("ack",peer,draft.nonce());legacyDrafts.remove(peer);
                        }
                    }
                    if(from.equals(me)&&img!=null&&online&&!pairSync)event("status",peer,"Photo sent");
                    if(!from.equals(me)){
                        typingUntil.remove(from);
                        if(online&&!pairSync)event("message",from,img!=null?"Photo":voice!=null?"Voice message":d);
                    }
                }
                case "READ","SEEN" -> {
                    String sender=op.equals("READ")?me:a;
                    markRead(a,sender,p.time());
                }
                case "TYPE" -> typingUntil.put(a,System.currentTimeMillis()+2400);
                case "DROP" -> {if(contacts.contains(a)&&!blocked.contains(a)&&p.bytes().length<=65536)mediaPacket.accept(p);}
                case "GAME" -> event("game",a,d);
                case "RING" -> {
                    retryCall=null;stopCall();callId=p.id();caller=a;video=d.equals("1");incoming=true;
                    event("incoming",a,video?"FaceTime Video":"Incoming call");
                }
                case "PLACED" -> {
                    // The player can hang up before the first round-trip finishes.
                    if(pendingDial.isEmpty()||!pendingDial.equals(d))emit(new P("HANG","","",p.id()));
                    else {pendingDial="";originated=true;callId=p.id();caller=a;}
                }
                case "ROOM" -> {
                    String[] parts=d.split("\\|",-1);if(parts.length!=3)return;
                    if(callId.isEmpty()||!callId.equals(p.id())||incoming&&!acceptedIncoming)return;
                    boolean priorActive=active;
                    boolean priorVideo=video;
                    Set<String> priorPeople=Set.copyOf(participants);
                    callId=p.id();video=parts[0].equals("1");incoming=false;
                    replaceNames(participants,parts[1]);replaceNames(invited,parts[2]);
                    if(participants.size()+invited.size()>2)originated=false;
                    if(!participants.contains(me)||participants.size()+invited.size()>CALL_CAPACITY||
                       !Collections.disjoint(participants,blocked)){stopCall();return;}
                    if(priorActive&&(priorVideo!=video||!participants.equals(priorPeople))){
                        boolean shared=mic||camera;
                        revokeCallCapture();
                        if(shared)event("status","","Call changed. Mic and camera stopped.");
                    }
                    frames.keySet().removeIf(n->!participants.contains(n));
                    decoders.keySet().retainAll(participants);
                    for(String n:List.copyOf(outputs.keySet()))if(!participants.contains(n))stopPlayback(n);
                    if(caller.isEmpty()||(!participants.contains(caller)&&!invited.contains(caller))){
                        caller=participants.stream().filter(x->!x.equals(me)).findFirst().orElseGet(()->invited.stream().findFirst().orElse(a));
                    }
                    active=participants.size()>=2;outgoing=!active;
                    if(cloudMode&&active){
                        Object current=mediaBinding(caller);
                        if(participants.size()!=2||!participants.contains(caller)||current==null||
                           priorActive&&current!=callBinding){stopCall();return;}
                        callBinding=current;
                    }
                    if(!priorActive&&active&&video&&cloudMode&&cloud!=null&&participants.size()==2
                            &&participants.contains(caller)&&!caller.equals(me)&&cloud.hdVideo(caller))hdPeer=caller;
                    if(!priorActive && active){
                        callSince=System.currentTimeMillis();camera=false;
                        event("status",caller,"Connected");
                    }
                }
                case "LOG" -> {
                    if(d.length()>1)recent.addFirst(new Call(a,d.startsWith("1"),d.substring(1),p.time()));
                    if(recent.size()>32)recent.removeLast();
                }
                case "END" -> {if(p.id().equals(callId)){stopCall();event("status",a,d);}}
                case "FRAME","AUDIO","CAM" -> {
                    if(!active||!p.id().equals(callId)||!participants.contains(a)||a.equals(me))return;
                    if(op.equals("FRAME")&&video&&p.bytes().length<=(cloudMode?CallVideo.MAX_BYTES:120_000)&&p.isJpeg())
                        decoders.computeIfAbsent(a,Decoder::new).offer(p.bytes());
                    else if(op.equals("CAM")){decoders.remove(a);frames.remove(a);}
                    else if(op.equals("AUDIO")&&p.bytes().length==640&&
                            (!failedOutputs.containsKey(a)||System.nanoTime()>=failedOutputs.get(a)))
                        outputs.computeIfAbsent(a,Playback::new).offer(p.bytes());
                }
                case "ACK" -> {if(Wire.name(a)&&!d.isBlank()&&d.length()<=96)event("ack",a,d);}
                case "ERR","INFO" -> {
                    if(!cloudMode&&op.equals("ERR"))pendingDial="";
                    if(cloudMode&&op.equals("ERR")&&p.id().startsWith("invite-"))event("rejectedInvite",a,p.id().substring(7));
                    event("status",a,d);
                }
                default -> {}
            }
        }
    }
    private final Deque<Msg> retained=new ArrayDeque<>();
    private long retainedBytes;
    private static long size(Msg m){return m.photo()!=null ? 4L*m.photo().getWidth()*m.photo().getHeight() : m.voice()!=null?m.voice().length:128;}
    private void remember(Msg msg){
        retained.addLast(msg);retainedBytes+=size(msg);
        while(retained.size()>280||retainedBytes>64_000_000){
            Msg first=retained.removeFirst();retainedBytes-=size(first);
            String peer=first.from().equals(me)?first.to():first.from();
            chats.computeIfPresent(peer,(k,list)->list.stream().filter(m->!m.id().equals(first.id())).toList());
        }
    }
    private void stopCall(){
        hdPeer="";
        audienceRevision++;cameraGrant=null;callBinding=null;acceptedIncoming=false;
        pendingDial="";originated=false;videoStep=videoRecovery=0;cameraGeneration++;pendingImage=null;decoders.clear();
        active=incoming=outgoing=video=camera=speaker=false;
        mic(false);
        for(String n:List.copyOf(outputs.keySet()))stopPlayback(n);
        failedOutputs.clear();frames.clear();participants.clear();invited.clear();
        callId=caller="";callSince=0;
    }
    synchronized CaptureScope captureScope(){
        return new CaptureScope(accountEpoch,connectionEpoch,audienceRevision,callId);
    }
    synchronized boolean currentCapture(CaptureScope scope){
        return scope!=null&&active&&!callId.isEmpty()&&scope.revision()==audienceRevision&&
                scope.account()==accountEpoch&&scope.connection()==connectionEpoch&&scope.room().equals(callId)&&
                (!cloudMode||callBinding!=null&&mediaBinding(caller)==callBinding);
    }
    private void revokeCallCapture(){
        audienceRevision++;
        if(camera)camera(false);
        if(mic)mic(false);
    }
    synchronized void stopCapture(){
        revokeCallCapture();
        cancelNote();
    }
    private void revokePeerCapture(String peer){
        if(peer==null||peer.isEmpty())return;
        if(notePeer.equals(peer))cancelNote();
        if(participants.contains(peer)||caller.equals(peer))revokeCallCapture();
    }
    // Called under this lock after checking consent. Cloud rechecks the same peer tunnel
    // under its own send lock so a reconnect cannot redirect a frame or audio sample.
    private void sendCapture(String op,byte[] bytes){
        if(cloudMode)boundMedia(new P(op,caller,"",callId,0,bytes),callBinding);
        else emit(new P(op,"","",callId,0,bytes));
    }
    public synchronized void camera(boolean enabled){
        CaptureScope scope=enabled?captureScope():null;
        camera=enabled&&video&&currentCapture(scope);
        cameraGrant=camera?scope:null;
        if(!camera){
            cameraGeneration++;pendingImage=null;
            frames.remove(me);
            if(active)emit(new P("CAM","","",callId));
        }
    }
    /** Discard the obsolete visual source while leaving camera permission and the call intact. */
    synchronized void resetCameraFrames(){
        if(!active||!video||!camera)return;
        cameraGeneration++;pendingImage=null;
        frames.remove(me);
        emit(new P("CAM","","",callId));
    }
    public synchronized void speaker(boolean enabled){
        speaker=enabled;
        failedOutputs.clear(); // A deliberate toggle retries immediately on the next audio packet.
    }
    synchronized long captureSession(){return video&&camera&&currentCapture(cameraGrant)?cameraGeneration:-1;}
    synchronized void frame(BufferedImage image,long session){
        if(session>=0&&session==cameraGeneration)frame(image);
    }
    public synchronized void frame(BufferedImage image){
        if(image==null||!camera||!video||!currentCapture(cameraGrant))return;
        pendingImage=image;
        if(!encoding){encoding=true;Thread.startVirtualThread(this::encodeFrames);}
    }
    // One encoder plus a replaceable pending frame. Capture and drawing never wait on JPEG work.
    private void encodeFrames(){
        for(;;){
            long wait=nextFrame-System.nanoTime();
            if(wait>0){LockSupport.parkNanos(wait);continue;}
            BufferedImage image;long seq;String id;int step;boolean hd,viaCloud;
            synchronized(this){
                if(pendingImage==null){encoding=false;return;}
                image=pendingImage;pendingImage=null;id=callId;seq=cameraGeneration;
                step=videoStep;hd=wideVideo();viaCloud=cloudMode;
                nextFrame=System.nanoTime()+(hd?1_000_000_000L/CallVideo.fps(step):viaCloud?(step==0?41_666_667L:step==1?55_555_556L:83_333_334L):
                        (step==0?33_333_333L:step==1?41_666_667L:55_555_556L));
                if(hd&&cloud!=null&&cloud.frameWaiting()){
                    // The local preview stays live. Skip work on an unsendable frame before
                    // compression and sealing, leaving queued voice and controls untouched.
                    frames.put(me,image);
                    videoStep=Math.min(CallVideo.LAST,step+1);
                    videoRecovery=0;
                    continue;
                }
            }
            try {
                long start=System.nanoTime();
                CallVideo.Encoded encoded=hd?CallVideo.encode(image,step):null;
                byte[] jpeg=hd?encoded.bytes():viaCloud?jpeg(image,480-step*96,40960-step*12288):jpeg(image,432-step*72,66_000-step*15000);
                synchronized(this){
                    if(camera&&currentCapture(cameraGrant)&&callId.equals(id)&&seq==cameraGeneration){
                        boolean waiting=(link!=null&&link.frameWaiting())||(cloud!=null&&cloud.frameWaiting());
                        if(hd){
                            int tier=encoded.step();
                            if(waiting||System.nanoTime()-start>38_000_000L)tier=Math.max(tier,step+1);
                            if(tier>step){videoStep=Math.min(CallVideo.LAST,tier);videoRecovery=0;}
                            else if(++videoRecovery>=45){videoStep=Math.max(0,step-1);videoRecovery=0;}
                        }else if(waiting||System.nanoTime()-start>32_000_000L){
                            videoStep=Math.min(2,step+1);videoRecovery=0;
                        }else if(++videoRecovery>=45){videoStep=Math.max(0,step-1);videoRecovery=0;}
                        frames.put(me,image);
                        sendCapture("FRAME",jpeg);
                    }
                }
            }catch(IOException | RuntimeException ignored){}
        }
    }
    /** A removed decoder can never restore a preview after CAM, leave or end. */
    private final class Decoder {
        final String peer;
        final boolean hd;
        byte[] pending;
        boolean running;
        Decoder(String peer){this.peer=peer;hd=peer.equals(hdPeer);}
        void offer(byte[] bytes){
            pending=bytes;
            if(!running){running=true;Thread.startVirtualThread(this::run);}
        }
        void run(){
            for(;;){
                byte[] bytes;
                synchronized(Comms.this){
                    if(decoders.get(peer)!=this||pending==null){running=false;return;}
                    bytes=pending;pending=null;
                }
                try{
                    BufferedImage image=decodeFrame(bytes,hd);
                    synchronized(Comms.this){
                        if(decoders.get(peer)!=this)return;
                        if(image!=null)frames.put(peer,image);
                    }
                }catch(IOException | RuntimeException ignored){}
            }
        }
    }
    private static boolean validSnapId(String id){try{return UUID.fromString(id).toString().equals(id);}catch(IllegalArgumentException e){return false;}}
    private void purgeSnaps(){
        long now=System.nanoTime();snaps.values().removeIf(s->s.expires()<=now);
        if(snapView!=null&&snapView.expires()<=now)snapView=null;
        if(!snapRequest.isEmpty()&&snapUntil<=now)cancelSnapView();
    }
    synchronized void clearSnaps(){snaps.clear();cancelSnapView();}
    private void forgetSnaps(String peer){
        snaps.values().removeIf(s->s.from().equals(peer));
        if(snapFrom.equals(peer)||(snapView!=null&&snapView.from().equals(peer)))cancelSnapView();
    }
    public synchronized List<SnapOffer> snapOffers(){purgeSnaps();return List.copyOf(snaps.values());}
    public synchronized boolean openSnap(String id){
        purgeSnaps();SnapOffer offer=snaps.remove(id);
        if(!online||offer==null||!contacts.contains(offer.from())||blocked.contains(offer.from()))return false;
        cancelSnapView();snapRequest=id;snapFrom=offer.from();snapUntil=System.nanoTime()+SNAP_VIEW_NANOS;
        if(!emit(new P("SNAP_OPEN",offer.from(),"",id))){cancelSnapView();return false;}
        return true;
    }
    public synchronized boolean dismissSnap(String id){
        purgeSnaps();SnapOffer offer=snaps.remove(id);
        if(!online||offer==null)return false;
        return emit(new P("SNAP_DISMISS",offer.from(),"",id));
    }
    synchronized SnapView currentSnap(){purgeSnaps();return snapView;}
    public synchronized void cancelSnapView(){snapRequest="";snapFrom="";snapUntil=0;snapView=null;}
    public synchronized boolean snapPending(){purgeSnaps();return !snapRequest.isEmpty();}
    public synchronized boolean sendSnap(String peer,BufferedImage image){
        if(image==null||!Wire.name(peer)||!snapSupported||!online||!contacts.contains(peer)||!present.contains(peer)||blocked.contains(peer)||!mediaReady(peer))return false;
        long epoch=generation;
        boolean viaCloud=cloudMode;
        Object bound=viaCloud?mediaBinding(peer):null;
        if(viaCloud&&bound==null)return false;
        Thread.startVirtualThread(()->{
            try{
                byte[] data=jpeg(image,720,viaCloud?73728:300_000);
                synchronized(this){
                    if(epoch!=generation||!online||!contacts.contains(peer)||!present.contains(peer)||blocked.contains(peer))return;
                    P snap=new P("SNAP",peer,"","",0,data);
                    if(!viaCloud)emit(snap);
                    else if(!boundMedia(snap,bound))event("status",peer,"Snap not sent. Check your connection and try again.");
                }
            }catch(IOException|RuntimeException e){event("status",peer,"Could not prepare Snap");}
        });return true;
    }
    public void photo(String peer,BufferedImage image){photo(peer,image,"");}
    public synchronized void photo(String peer,BufferedImage image,String caption){
        if(image==null||!Wire.name(peer))return;
        long epoch=generation;
        boolean viaCloud=cloudMode;
        Object bound=viaCloud?mediaBinding(peer):null;
        if(viaCloud&&bound==null){event("status",peer,"Friend offline");return;}
        Thread.startVirtualThread(()->{
            try {
                byte[] data=viaCloud?(active?jpeg(image,448,12288):jpeg(image,960,73728)):jpeg(image,1024,Wire.MAX);
                synchronized(this){
                    if(epoch!=generation)return;
                    P photo=new P("PHOTO",peer,"","",0,data);
                    if(viaCloud){
                        if(!boundMedia(photo,bound))event("status",peer,"Photo not sent. Check your secure connection.");
                    }else emit(photo);
                    if(!viaCloud&&!caption.isBlank())send(peer,caption);
                }
            }catch(IOException | RuntimeException e){event("status",peer,"Could not prepare image");}
        });
    }
    static byte[] jpeg(BufferedImage image,int max,int limit)throws IOException{
        while(max>=64){
            double ratio=Math.min(1d,(double)max/Math.max(image.getWidth(),image.getHeight()));
            BufferedImage scaled=new BufferedImage(Math.max(1,(int)(image.getWidth()*ratio)),Math.max(1,(int)(image.getHeight()*ratio)),BufferedImage.TYPE_INT_RGB);
            Graphics2D g=scaled.createGraphics();
            try {g.setRenderingHint(RenderingHints.KEY_INTERPOLATION,RenderingHints.VALUE_INTERPOLATION_BILINEAR);
                g.drawImage(image,0,0,scaled.getWidth(),scaled.getHeight(),null);
            }finally{g.dispose();}
            ByteArrayOutputStream buf=new ByteArrayOutputStream();
            try(MemoryCacheImageOutputStream stream=new MemoryCacheImageOutputStream(buf)){
                if(!ImageIO.write(scaled,"jpg",stream))throw new IOException("No JPEG writer");
            }
            if(buf.size()<=limit)return buf.toByteArray();
            max=max*3/4;
        }
        throw new IOException("Image too large");
    }
    static BufferedImage decode(byte[] bytes,int limit)throws IOException{
        return decode(bytes,limit,false);
    }
    static BufferedImage decodeFrame(byte[] bytes,boolean hd)throws IOException{
        if(hd&&bytes.length>CallVideo.MAX_BYTES)return null;
        return decode(bytes,hd?CallVideo.MAX_LONG:640,hd);
    }
    private static BufferedImage decode(byte[] bytes,int limit,boolean hd)throws IOException{
        try(var data=new MemoryCacheImageInputStream(new ByteArrayInputStream(bytes))){
            ImageReader reader=ImageIO.getImageReadersByFormatName("JPEG").next();
            try {
                reader.setInput(data,true,true);
                int w=reader.getWidth(0),h=reader.getHeight(0);
                if(w<=0||h<=0||w>limit||h>limit||hd&&!CallVideo.fits(w,h))return null;
                return reader.read(0);
            }finally{reader.dispose();}
        }
    }
    /** Input is never opened by a call invitation, acceptance or camera switch. */
    public synchronized void mic(boolean enabled) {
        if(enabled&&mic&&active)return;
        micGeneration++;mic=false;
        Cloud session=cloud;if(session!=null)session.clearAudio();
        Link legacy=link;if(!cloudMode&&legacy!=null)legacy.discardAudio(callId);
        closeInput(micLine);micLine=null;
        CaptureScope grant=enabled?captureScope():null;
        if(!enabled||!currentCapture(grant))return;
        if(recording){event("status","","Stop recording a voice note first");return;}
        long seq=micGeneration;
        mic=true;
        Thread.ofPlatform().daemon().name("Pocket microphone").start(()->{
            TargetDataLine input=null;
            try {
                synchronized(this){if(!mic||seq!=micGeneration||!currentCapture(grant))return;}
                input=inputDevice.line(PCM);
                synchronized(this){if(!mic||seq!=micGeneration||!currentCapture(grant))return;}
                input.open(PCM,3200);
                synchronized(this){if(!mic||seq!=micGeneration||!currentCapture(grant))return;micLine=input;}
                input.start();
                while(mic&&active&&seq==micGeneration){
                    byte[] data=new byte[640];
                    int got=input.read(data,0,data.length);
                    synchronized(this){
                        if(!mic||seq!=micGeneration||!currentCapture(grant))break;
                        if(got!=data.length)break;
                        sendCapture("AUDIO",data);
                    }
                }
            }catch(Exception e){
                if(seq==micGeneration)event("status","","Microphone unavailable. Check the input device and permission.");
            }finally{
                if(input!=null)input.close();
                synchronized(this){if(seq==micGeneration){mic=false;micLine=null;}}
            }
        });
    }
    private static void closeInput(TargetDataLine line){
        if(line!=null)Thread.startVirtualThread(line::close);
    }
    synchronized boolean notePending(){return recording||noteData!=null;}
    record NoteControl(long generation,Object binding,boolean pending){}
    private Object noteTarget(String peer){return cloudMode?mediaBinding(peer):link;}
    synchronized NoteControl noteControl(String peer){
        return new NoteControl(recordGeneration,noteTarget(peer),notePending());
    }
    synchronized boolean currentNoteControl(String peer,NoteControl button){
        return button.generation()==recordGeneration&&button.pending()==notePending()&&button.binding()==noteTarget(peer);
    }
    private boolean recordingCurrent(long seq){
        if(!recording||seq!=recordGeneration)return false;
        if(noteBinding!=null&&noteBinding==noteTarget(notePeer))return true;
        cancelNote();
        return false;
    }
    synchronized void cancelNote(){
        recordGeneration++;recording=false;closeInput(noteLine);noteLine=null;
        noteData=null;notePeer="";noteBinding=null;
    }
    private void sendNote(String peer){
        if(noteData==null||!notePeer.equals(peer))return;
        byte[] bytes=noteData.toByteArray();
        Object binding=noteBinding;
        cancelNote();
        if(bytes.length==0){event("status",peer,"No audio recorded");return;}
        P memo=new P("VOICE",peer,"","",0,bytes);
        boolean sent=cloudMode?boundMedia(memo,binding):
            binding==link&&online&&contacts.contains(peer)&&!blocked.contains(peer)&&emit(memo);
        if(!sent)event("status",peer,"Voice message not sent. Check your connection.");
    }
    public synchronized void record(boolean start,String peer) {
        // Sending is only possible from the explicit Send action, never from worker cleanup.
        if(!start){sendNote(peer);return;}
        if(notePending()||mic||!online||peer==null||!contacts.contains(peer)||!mediaReady(peer)){
            event("status","","Voice notes require a connected contact and a free microphone");return;
        }
        Object bound=noteTarget(peer);
        if(bound==null){event("status",peer,"Friend offline");return;}
        long seq=++recordGeneration;
        noteBinding=bound;notePeer=peer;noteData=new ByteArrayOutputStream();
        recording=true;
        Thread.ofPlatform().daemon().name("Pocket voice note").start(()->{
            TargetDataLine line=null;
            try{
                synchronized(this){if(!recordingCurrent(seq))return;}
                line=inputDevice.line(PCM);
                synchronized(this){if(!recordingCurrent(seq))return;}
                line.open(PCM,3200);
                synchronized(this){if(!recordingCurrent(seq))return;noteLine=line;}
                line.start();
                byte[] buf=new byte[640];
                while(recording&&seq==recordGeneration){
                    int len=line.read(buf,0,buf.length);
                    synchronized(this){
                        if(!recordingCurrent(seq))return;
                        if(len!=buf.length)throw new IOException("Short microphone read");
                        noteData.write(buf,0,len);
                        if(noteData.size()>=Wire.MAX){
                            recording=false;noteLine=null;
                            event("status",peer,"20 seconds recorded. Tap Send voice or leave to discard.");
                            return;
                        }
                    }
                }
            }catch(Exception e){
                synchronized(this){
                    if(seq==recordGeneration){
                        noteLine=null;cancelNote();event("status",peer,"Unable to record from microphone");
                    }
                }
            }finally{if(line!=null)line.close();}
        });
    }
    public synchronized void play(byte[] bytes) {
        long seq=++playGeneration;
        if(bytes==null||bytes.length<2||bytes.length>Wire.MAX||bytes.length%2!=0)return;
        Thread.ofPlatform().daemon().name("Pocket voice playback").start(()->{
            try(SourceDataLine line=AudioSystem.getSourceDataLine(PCM)){
                line.open(PCM,3200);line.start();
                for(int off=0;off<bytes.length&&seq==playGeneration;off+=640)
                    line.write(bytes,off,Math.min(640,bytes.length-off));
                if(seq==playGeneration)line.drain();else line.flush();
            }catch(Exception e){event("status","","Playback device unavailable");}
        });
    }
    private void stopPlayback(String peer){
        Playback out=outputs.remove(peer);if(out!=null)out.stop();failedOutputs.remove(peer);
    }
    private final class Playback {
        final ArrayBlockingQueue<byte[]> buffers=new ArrayBlockingQueue<>(8);
        final Thread worker;
        volatile boolean stopped;
        Playback(String peer){
            worker=Thread.ofPlatform().daemon().name("Pocket call output").start(()->{
                try(SourceDataLine line=outputDevice.line(PCM)){
                    line.open(PCM,3200);line.start();
                    synchronized(Comms.this){if(stopped)return;failedOutputs.remove(peer);}
                    while(!stopped){
                        byte[] data=buffers.take();
                        if(!speaker){
                            for(int i=0;i<data.length;i+=2){
                                int s=(short)((data[i]&255)|(data[i+1]<<8));
                                int v=s*2/3;data[i]=(byte)v;data[i+1]=(byte)(v>>8);
                            }
                        }
                        line.write(data,0,data.length);
                    }
                }catch(InterruptedException ignored){}
                catch(Exception e){
                    synchronized(Comms.this){
                        if(!stopped&&active&&outputs.remove(peer,this)){
                            stopped=true;buffers.clear();
                            if(failedOutputs.put(peer,System.nanoTime()+TimeUnit.SECONDS.toNanos(5))==null)
                                event("status",peer,"Audio unavailable. Tap Speaker to retry.");
                        }
                    }
                }
            });
        }
        void offer(byte[] bytes){if(!buffers.offer(bytes)){buffers.poll();buffers.offer(bytes);}}
        void stop(){stopped=true;buffers.clear();worker.interrupt();}
    }
}

