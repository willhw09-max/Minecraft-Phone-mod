package dev.pocket;

import java.io.*;
import java.nio.file.*;
import java.util.UUID;
import java.util.concurrent.*;
import static java.nio.file.LinkOption.NOFOLLOW_LINKS;

/** One explicitly accepted clip at a time. Cloud consent expires with the verified peer session. */
final class AirPipe {
    static final int MAX=24*1024*1024;
    private volatile Job current;
    private volatile String result="";
    private long nextCheck;
    private static final class Job {
        final String peer,id;
        final long epoch,size;
        final Comms net;
        final Object binding;
        final Path source;
        final ArrayBlockingQueue<Wire.P> queue=new ArrayBlockingQueue<>(16);
        volatile long count;
        volatile Thread thread;
        Job(Phone p,String who,String nonce,long length,Path file,Object binding){
            net=p.net;peer=who;id=nonce;epoch=net.connectionEpoch;size=length;source=file;
            this.binding=binding;
        }
        boolean connected(){
            return epoch==net.connectionEpoch&&net.dropSupported&&net.online&&net.contacts.contains(peer)
                &&net.present.contains(peer)&&!net.blocked.contains(peer)&&net.mediaReady(peer)
                &&(!net.cloudMode||binding!=null&&net.mediaBinding(peer)==binding);
        }
        boolean eligible(Phone p){
            return connected()&&(net.cloudMode||p.photoShare.nearby.get().contains(peer));
        }
    }
    boolean active(){return current!=null;}
    String status(){
        Job j=current;return j==null?result:(j.source!=null?"Sending ":"Receiving ")+(j.count*100/j.size)+"%";
    }
    void cancel(){stop(current,true,"Transfer cancelled");}
    void cancelledBy(String from,String id){
        Job j=current;
        if(j!=null&&j.peer.equals(from)&&j.id.equals(id))stop(j,false,"Transfer stopped by "+from);
    }
    private synchronized void stop(Job j,boolean notifyPeer,String reason){
        if(j==null||j!=current)return;
        current=null;result=reason;
        if(j.thread!=null&&j.thread!=Thread.currentThread())j.thread.interrupt();
        j.net.stopMedia(j.peer,j.id,j.epoch,notifyPeer);
    }
    void tick(Phone p){
        Job j=current;
        if(j!=null&&p.now>=nextCheck){nextCheck=p.now+250;if(!j.eligible(p))stop(j,true,"Transfer cancelled");}
    }
    void offer(Wire.P packet){
        Job j=current;
        if(j!=null&&j.connected()&&packet.peer().equals(j.peer)&&packet.id().equals(j.id)&&packet.bytes().length<=65536)j.queue.offer(packet);
    }
    boolean send(Phone p,String who,String id,Path clip,long expectedSize,Object binding){
        if(clip==null||!p.recorder.clips().contains(clip))return false;
        try{
            Path source=Album.checkedMedia(p.album.dir,"videos",clip,".avi");
            return Files.size(source)==expectedSize&&begin(p,new Job(p,who,id,expectedSize,source,binding));
        }catch(IOException|RuntimeException ex){return false;}
    }
    boolean accept(Phone p,String who,String id,long length){
        return !p.net.cloudMode&&accept(p,who,id,length,null);
    }
    boolean accept(Phone p,String who,String id,long length,Object binding){
        return begin(p,new Job(p,who,id,length,null,binding));
    }
    private synchronized boolean begin(Phone p,Job j){
        if(active()||j.id==null||!j.id.matches("[a-zA-Z0-9_-]{8,48}")||j.size<16||j.size>MAX||!j.eligible(p))return false;
        current=j;result="";nextCheck=0;
        j.thread=Thread.startVirtualThread(()->{
            String end="Transfer interrupted";
            try{
                if(j.source==null){receive(p,j);end="Video saved to Library";}
                else{transmit(p,j);end="Video received by "+p.displayPeer(j.peer);}
            }catch(IOException|RuntimeException|InterruptedException failure){
                stop(j,true,end);return;
            }
            synchronized(AirPipe.this){if(j==current){result=end;current=null;}}
        });
        return true;
    }
    private void send(Phone p,Job j,byte[] bytes)throws IOException{
        synchronized(p.net){
            if(j!=current||!j.connected()||!p.net.sendMedia(j.peer,j.id,(int)j.count,bytes))throw new IOException();
        }
    }
    private void transmit(Phone p,Job j)throws IOException,InterruptedException{
        try(var clip=new VideoPlayer.Clip(j.source)){clip.decode(0);}
        try(InputStream input=Files.newInputStream(j.source,NOFOLLOW_LINKS)){
            while(j.count<j.size){
                int n=(int)Math.min(65536,j.size-j.count);
                byte[] chunk=input.readNBytes(n);if(chunk.length!=n)throw new EOFException();
                send(p,j,chunk);j.count+=n;
                Thread.sleep(p.net.active?125:62);
            }
            var ack=j.queue.poll(12,TimeUnit.SECONDS);
            if(ack==null||ack.time()!=j.size||ack.bytes().length!=0)throw new IOException();
        }
    }
    private void receive(Phone p,Job j)throws IOException,InterruptedException{
        Path base=p.album.dir.resolve("videos");
        Files.createDirectories(base);
        if(!Files.isDirectory(base,NOFOLLOW_LINKS)||!base.toRealPath().equals(p.album.dir.toRealPath().resolve("videos")))throw new IOException();
        Path staging=Files.createTempDirectory(base,"incoming-"),tmp=staging.resolve("data.avi");
        try{
            try(OutputStream out=Files.newOutputStream(tmp,StandardOpenOption.CREATE_NEW)){
                while(j.count<j.size){
                    Wire.P packet=j.queue.poll(12,TimeUnit.SECONDS);
                    if(packet==null||current!=j||packet.time()!=j.count||packet.bytes().length==0
                            ||packet.bytes().length>j.size-j.count)throw new IOException();
                    out.write(packet.bytes());j.count+=packet.bytes().length;
                }
            }
            try(var video=new VideoPlayer.Clip(tmp)){video.decode(0);video.decode(video.count()-1);}
            synchronized(this){
                if(j!=current||!j.connected())throw new IOException();
                Files.move(tmp,base.resolve("Pocket-Shared-"+UUID.randomUUID()+".avi"));
            }
            p.recorder.refresh();send(p,j,new byte[0]);
        }finally{Files.deleteIfExists(tmp);Files.deleteIfExists(staging);}
    }
}
