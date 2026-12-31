package dev.pocket;

import java.io.*;
import java.nio.file.*;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.*;
import dev.pocket.Wire.P;

/**
 * Local cloud chat snapshot. Called on the connection's serial reader worker.
 * Keeps text only. The signed timestamp follows Comms' existing read convention.
 */
final class CloudHistory {
    private static final int MAGIC=0x50434831, MAX=280, MAX_BYTES=2_000_000;
    private final String me,scope;
    private final Path file;
    private final LinkedHashMap<String,P> texts=new LinkedHashMap<>();

    private CloudHistory(Path dir,String me,String scope){
        this.me=me;
        this.scope=scope;
        file=dir.resolve("texts-"+scope+".bin");
    }

    static CloudHistory open(Path dir,String me,String deviceToken,String number)throws IOException{
        if(!Wire.name(me)||deviceToken==null||deviceToken.isBlank()||number==null||!number.matches("[1-9][0-9]{6}"))
            throw new IOException("Missing Cloud history identity");
        Files.createDirectories(dir);
        if(!Files.isDirectory(dir,LinkOption.NOFOLLOW_LINKS))throw new IOException("Invalid Cloud folder");
        String scope=Wire.key("Pocket Cloud history v1|"+me+"|"+number+"|"+deviceToken);
        CloudHistory history=new CloudHistory(dir,me,scope);
        if(!Files.notExists(history.file,LinkOption.NOFOLLOW_LINKS))history.load();
        return history;
    }

    List<P> replay(){return List.copyOf(texts.values());}

    private boolean valid(P p){
        int sep=p.id().indexOf('/');
        if(sep<=0||sep>=p.id().length()-1||!Wire.name(p.peer())||!p.op().equals("TEXT")
                ||p.time()==0||p.time()==Long.MIN_VALUE||p.bytes().length!=0||p.data().isBlank()
                ||p.data().length()>2000||p.id().length()>96)return false;
        String sender=p.id().substring(0,sep);
        return Wire.name(sender)&&(me.equals(sender)!=me.equals(p.peer()));
    }

    // Take a bounded snapshot on the reader. Coalesce updates while the disk is busy.
    private boolean dirty,writing,failed;
    synchronized void enqueue(P packet,Runnable onFailure){
        if(failed||!apply(packet))return;
        dirty=true;
        if(writing)return;
        writing=true;
        Thread.startVirtualThread(()->{
            try{
                for(;;){
                    Thread.sleep(12);
                    List<P> snapshot;
                    synchronized(this){snapshot=List.copyOf(texts.values());dirty=false;}
                    save(snapshot);
                    synchronized(this){
                        if(dirty)continue;
                        writing=false;notifyAll();return;
                    }
                }
            }catch(Exception ex){
                synchronized(this){failed=true;writing=false;notifyAll();}
                onFailure.run();
            }
        });
    }
    synchronized void flush()throws InterruptedException{
        while(writing)wait();
    }
    void record(P packet)throws IOException{
        if(apply(packet))save(List.copyOf(texts.values()));
    }
    private boolean apply(P packet){
        switch(packet.op()){
            case "TEXT" -> {
                if(!valid(packet)||packet.time()<0||texts.containsKey(packet.id()))return false;
                texts.put(packet.id(),packet);
                if(texts.size()>MAX)texts.pollFirstEntry();
            }
            case "READ","SEEN" -> {
                boolean outgoing=packet.op().equals("READ"),changed=false;
                if(!Wire.name(packet.peer())||me.equals(packet.peer())||packet.time()<=0)return false;
                String from=outgoing?me:packet.peer(),to=outgoing?packet.peer():me;
                for(var entry:texts.entrySet()){
                    P p=entry.getValue();
                    if(p.time()>0&&p.time()<=packet.time()&&p.peer().equals(to)&&p.id().startsWith(from+"/")){
                        entry.setValue(new P("TEXT",to,p.data(),p.id(),-p.time(),Wire.NONE));
                        changed=true;
                    }
                }
                if(!changed)return false;
            }
            default -> {return false;}
        }
        return true;
    }

    private void load()throws IOException{
        if(!Files.isRegularFile(file,LinkOption.NOFOLLOW_LINKS))throw new IOException("Invalid Cloud history");
        byte[] raw;
        try(var in=Files.newInputStream(file,LinkOption.NOFOLLOW_LINKS)){
            raw=in.readNBytes(MAX_BYTES+1);
        }
        if(raw.length==0||raw.length>MAX_BYTES)throw new IOException("Invalid Cloud history length");
        if(SavedRelay.supported())raw=SavedRelay.protect(raw,false);
        try(var in=new DataInputStream(new ByteArrayInputStream(raw))){
            if(in.readInt()!=MAGIC||!scope.equals(in.readUTF()))throw new IOException("Wrong Cloud history");
            int n=in.readUnsignedShort();
            if(n>MAX)throw new IOException("Too many saved texts");
            for(int i=0;i<n;i++){
                P p=P.read(in);
                if(!valid(p)||texts.putIfAbsent(p.id(),p)!=null)throw new IOException("Invalid saved text");
            }
            if(in.read()!=-1)throw new IOException("Invalid trailing data");
        }finally{Arrays.fill(raw,(byte)0);}
    }

    private void save(List<P> snapshot)throws IOException{
        var bytes=new ByteArrayOutputStream();
        try(var out=new DataOutputStream(bytes)){
            out.writeInt(MAGIC);
            out.writeUTF(scope);
            out.writeShort(snapshot.size());
            for(P p:snapshot)p.write(out);
        }
        boolean windows=SavedRelay.supported();
        byte[] plain=bytes.toByteArray();
        Path tmp=null;
        try{
            byte[] saved=windows?SavedRelay.protect(plain,true):plain;
            if(saved.length==0||saved.length>MAX_BYTES)throw new IOException("Invalid snapshot size");
            Path dir=file.getParent();
            if(!Files.isDirectory(dir,LinkOption.NOFOLLOW_LINKS))throw new IOException("Invalid Cloud folder");
            tmp=windows?Files.createTempFile(dir,"texts-",".tmp"):
                Files.createTempFile(dir,"texts-",".tmp",
                    PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString("rw-------")));
            Files.write(tmp,saved,LinkOption.NOFOLLOW_LINKS,StandardOpenOption.WRITE);
            // Windows may briefly hold a just-written snapshot open. Retry on this
            // writer only and never delete the previous snapshot on failure.
            for(int attempt=0;;attempt++){
                try{
                    try{Files.move(tmp,file,StandardCopyOption.REPLACE_EXISTING,StandardCopyOption.ATOMIC_MOVE);}
                    catch(AtomicMoveNotSupportedException e){Files.move(tmp,file,StandardCopyOption.REPLACE_EXISTING);}
                    break;
                }catch(AccessDeniedException locked){
                    if(!windows||attempt>=5)throw locked;
                    try{Thread.sleep(12L<<attempt);}
                    catch(InterruptedException interrupted){
                        Thread.currentThread().interrupt();throw new InterruptedIOException("History interrupted");
                    }
                }
            }
        }finally{
            Arrays.fill(plain,(byte)0);
            if(tmp!=null)Files.deleteIfExists(tmp);
        }
    }
}
