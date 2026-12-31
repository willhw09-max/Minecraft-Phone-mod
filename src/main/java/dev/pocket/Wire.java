package dev.pocket;

import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.security.*;
import java.security.cert.CertificateException;
import java.security.cert.X509Certificate;
import java.util.*;
import java.util.concurrent.*;
import javax.net.ssl.*;

/** Bounded length-prefixed protocol shared by client and relay, version 1. */
final class Wire {
    private Wire() {}
    static final int MAX = 640_000;
    static final byte[] NONE = new byte[0];
    static boolean name(String value) {
        return value != null && value.matches("[A-Za-z0-9_]{1,16}");
    }
    static byte[] hash(byte[] value) {
        try { return MessageDigest.getInstance("SHA-256").digest(value); }
        catch (NoSuchAlgorithmException impossible) { throw new AssertionError(impossible); }
    }
    static String key(String token) {
        return HexFormat.of().formatHex(hash(token.getBytes(StandardCharsets.UTF_8)));
    }
    static String fingerprint(java.security.cert.Certificate cert) throws CertificateException {
        return HexFormat.of().formatHex(hash(cert.getEncoded()));
    }
    static Socket dial(String host, int port, String pin) throws IOException, GeneralSecurityException {
        return dial(host,port,pin,null,null);
    }
    static Socket dial(String host,int port,String pin,KeyManager[] keys,InetAddress local) throws IOException, GeneralSecurityException {
        InetAddress address = InetAddress.getByName(host);
        Socket raw = new Socket();
        try {
            if(local!=null)raw.bind(new InetSocketAddress(local,0));
            raw.connect(new InetSocketAddress(address, port), 7000);
            raw.setSoTimeout(12000);
            raw.setTcpNoDelay(true);
            if (address.isLoopbackAddress() && pin.isEmpty()) return raw;
            SSLSocketFactory factory;
            if (pin.isEmpty()) {
                factory = (SSLSocketFactory) SSLSocketFactory.getDefault();
            } else {
                String expected = pin.replace(":", "").toLowerCase(Locale.ROOT);
                if (!expected.matches("[a-f0-9]{64}")) throw new IOException("Expected a SHA-256 certificate fingerprint");
                SSLContext ssl = SSLContext.getInstance("TLS");
                ssl.init(keys, new TrustManager[]{new X509TrustManager(){
                    public X509Certificate[] getAcceptedIssuers() {return new X509Certificate[0];}
                    public void checkClientTrusted(X509Certificate[] c, String a) throws CertificateException {throw new CertificateException();}
                    public void checkServerTrusted(X509Certificate[] c, String a) throws CertificateException {
                        if (c == null || c.length == 0 || !expected.equals(fingerprint(c[0])))
                            throw new CertificateException("Relay certificate fingerprint mismatch");
                        c[0].checkValidity();
                    }
                }}, null);
                factory = ssl.getSocketFactory();
            }
            SSLSocket s = (SSLSocket) factory.createSocket(raw, host, port, true);
            if (pin.isEmpty()) {
                SSLParameters par = s.getSSLParameters();
                par.setEndpointIdentificationAlgorithm("HTTPS");
                s.setSSLParameters(par);
            }
            s.startHandshake();
            return s;
        } catch (IOException | GeneralSecurityException | RuntimeException e) {
            try { raw.close(); } catch (IOException ignored) {}
            throw e;
        }
    }

    record P(String op, String peer, String data, String id, long time, byte[] bytes) {
        P(String op, String peer, String data) {this(op,peer,data,"",0,NONE);}
        P(String op, String peer, String data, String id) {this(op,peer,data,id,0,NONE);}
        boolean live() { return op.equals("AUDIO") || op.equals("FRAME"); }
        boolean isJpeg() {
            return bytes.length>=10 && bytes[0]==(byte)0xff && bytes[1]==(byte)0xd8 &&
                   bytes[bytes.length-2]==(byte)0xff && bytes[bytes.length-1]==(byte)0xd9;
        }
        void write(DataOutputStream out) throws IOException {
            if (op.length()>24 || peer.length()>24 || data.length()>4096 || id.length()>96 || bytes.length>MAX)
                throw new IOException("Oversized packet");
            out.writeUTF(op); out.writeUTF(peer); out.writeUTF(data); out.writeUTF(id);
            out.writeLong(time); out.writeInt(bytes.length); out.write(bytes);
        }
        static P read(DataInputStream in) throws IOException {
            String op=in.readUTF(), peer=in.readUTF(), data=in.readUTF(), id=in.readUTF();
            long time=in.readLong();
            int n=in.readInt();
            if (op.length()>24 || peer.length()>24 || data.length()>4096 || id.length()>96 || n<0 || n>MAX)
                throw new IOException("Invalid packet size");
            byte[] bytes = n==0 ? NONE : new byte[n];
            in.readFully(bytes);
            return new P(op,peer,data,id,time,bytes);
        }
    }
    static final class Link implements AutoCloseable {
        final Socket socket;
        final DataInputStream in;
        final DataOutputStream out;
        private final ArrayDeque<P> queue=new ArrayDeque<>();
        private final LinkedHashMap<String,P> pictures=new LinkedHashMap<>();
        private final boolean throttle;
        private record Usage(long until,int bytes){}
        private final ArrayDeque<Usage> usage=new ArrayDeque<>();
        private int charged;
        private final Thread writer;
        Link(Socket socket) throws IOException {this(socket,false);}
        Link(Socket socket,boolean throttle) throws IOException {
            this.throttle=throttle;
            this.socket=socket;
            socket.setTcpNoDelay(true);
            in=new DataInputStream(new BufferedInputStream(socket.getInputStream()));
            out=new DataOutputStream(new BufferedOutputStream(socket.getOutputStream()));
            writer=Thread.startVirtualThread(() -> {
                try {
                    while(!socket.isClosed()) { take().write(out); out.flush(); }
                } catch(IOException | InterruptedException ignored) {
                    try {socket.close();} catch(IOException ignored2){}
                }
            });
        }
        // Control and voice go before video. The relay keeps one latest frame per
        // source, in round-robin order even if one participant produces faster.
        synchronized boolean frameWaiting(){return !pictures.isEmpty();}
        synchronized void discardMedia(String peer,String id){
            queue.removeIf(p->p.op().equals("DROP")&&p.peer().equals(peer)&&p.id().equals(id));
            notifyAll();
        }
        /** Revoke only unsent legacy audio for this call. A packet already taken by the writer cannot be recalled. */
        synchronized void discardAudio(String room){
            if(room.isEmpty())return;
            queue.removeIf(p->p.op().equals("AUDIO")&&p.id().equals(room));
            notifyAll();
        }
        synchronized void send(P p) {
            if(socket.isClosed())return;
            switch(p.op()){
                case "FRAME" -> {pictures.put(p.peer(),p);notify();return;}
                case "CAM" -> pictures.remove(p.peer());
                case "END","HANG" -> {
                    pictures.values().removeIf(pkt->pkt.id().equals(p.id()));
                    queue.removeIf(pkt->pkt.live()&&pkt.id().equals(p.id()));
                }
                case "AUDIO" -> {
                    if(queue.size()>=6){
                        int n=0;P oldest=null;
                        for(P pkt:queue)if(pkt.op().equals("AUDIO")&&pkt.peer().equals(p.peer())){
                            if(oldest==null)oldest=pkt;
                            if(++n>=6){queue.removeFirstOccurrence(oldest);break;}
                        }
                    }
                }
                default -> {}
            }
            if(queue.size()>=512){close();return;}
            queue.addLast(p);notify();
        }
        private synchronized P take() throws InterruptedException {
            for(;;){
                if(queue.isEmpty()&&pictures.isEmpty()){wait();continue;}
                P candidate=queue.isEmpty()?pictures.firstEntry().getValue():queue.getFirst();
                if(throttle&&candidate.bytes().length!=0&&!candidate.op().equals("AUDIO")){
                    // Leave 300 kB/s for audio and transport jitter under the relay's
                    // 3 MB/s payload ceiling. Never queue a backlog of live frames.
                    long now=System.nanoTime();
                    while(!usage.isEmpty()&&usage.getFirst().until()<=now)charged-=usage.removeFirst().bytes();
                    int cost=candidate.bytes().length;
                    if(charged+cost>2_700_000){
                        for(Iterator<P> it=queue.iterator();it.hasNext();){
                            P p=it.next();
                            switch(p.op()){
                                case "AUDIO","HANG","CAM","PING","ANSWER" -> {it.remove();return p;}
                            }
                        }
                        TimeUnit.NANOSECONDS.timedWait(this,usage.getFirst().until()-now);
                        continue;
                    }
                    charged+=cost;usage.addLast(new Usage(now+1_000_000_000L,cost));
                }
                return queue.isEmpty()?pictures.pollFirstEntry().getValue():queue.removeFirst();
            }
        }
        void send(String op,String peer,String data) {send(new P(op,peer,data));}
        @Override public void close() {
            writer.interrupt();
            try {socket.close();} catch(IOException ignored){}
        }
    }
}
