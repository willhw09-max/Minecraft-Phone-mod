package dev.pocket;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import dev.pocket.Wire.P;

/** Local-only synthetic accounts. No sockets or real profile. */
public final class CloudHistoryTest {
    private static int checks;
    private static void check(boolean ok,String reason){if(!ok)throw new AssertionError(reason);checks++;}
    private static CloudHistory reopen(Path dir)throws IOException{
        return CloudHistory.open(dir,"Alex","fake-device","1245678");
    }
    public static void main(String[] args)throws Exception{
        Path dir=Files.createTempDirectory(Path.of("build"),"cloudhistory-");
        var h=reopen(dir);
        check(h.replay().isEmpty(),"new account");
        h.record(new P("AUDIO","","","",55,new byte[640]));
        h.record(new P("TEXT","Blair","other","Casey/m",3,Wire.NONE));
        h.record(new P("TEXT","Alex","self","Alex/n",3,Wire.NONE));
        h.record(new P("TEXT","Alex","wrong","Blair/p",3,new byte[8]));
        check(h.replay().isEmpty(),"unrelated chat, self, binary ignored");
        P item=new P("TEXT","Alex","test private text 🎲 :ore_hype::slime_love::holding_back_tears:","Blair/1",10,Wire.NONE);
        h.record(item);h.record(item);
        h.record(new P("TEXT","Blair","reply","Alex/2",20,Wire.NONE));
        h.record(new P("TEXT","Alex","unread","Blair/3",30,Wire.NONE));
        h.record(new P("TEXT","Alex","other","Casey/4",5,Wire.NONE));
        h.record(new P("SEEN","Blair","","",25,Wire.NONE));
        var list=reopen(dir).replay();
        check(list.size()==4&&list.getFirst().data().equals(item.data()),"text, Unicode and duplicate");
        check(list.getFirst().time()==-10&&list.get(1).time()==20&&list.get(2).time()==30&&list.getLast().time()==5,"incoming read scoped");
        h.record(new P("READ","Blair","","",25,Wire.NONE));
        check(reopen(dir).replay().get(1).time()==-20,"outgoing receipt");
        check(CloudHistory.open(dir,"Alex","other-device","1245678").replay().isEmpty(),"device scope");
        check(CloudHistory.open(dir,"alex","fake-device","1245678").replay().isEmpty(),"name scope");
        check(CloudHistory.open(dir,"Alex","fake-device","1245679").replay().isEmpty(),"number scope");
        check(reopen(dir.resolve("elsewhere")).replay().isEmpty(),"profile scope");
        Path saved;
        try(var files=Files.list(dir)){
            saved=files.filter(Files::isRegularFile).findFirst().orElseThrow();
        }
        String raw=Files.readString(saved,StandardCharsets.ISO_8859_1);
        check(!raw.contains("fake-device"),"no device key");
        if(SavedRelay.supported())check(!raw.contains("test private text"),"Windows protection");
        for(int i=0;i<281;i++)h.record(new P("TEXT","Blair","item "+i,"Alex/id"+i,100+i,Wire.NONE));
        list=reopen(dir).replay();
        check(list.size()==280&&list.getFirst().id().equals("Alex/id1")&&list.getLast().id().equals("Alex/id280"),"bounded retention");
        var queued=reopen(dir);
        var errors=new java.util.concurrent.atomic.AtomicInteger();
        for(int i=0;i<600;i++)queued.enqueue(new P("TEXT","Blair","item "+i,"Alex/async"+i,600+i,Wire.NONE),errors::incrementAndGet);
        queued.flush();
        list=reopen(dir).replay();
        check(errors.get()==0&&list.size()==280&&list.getFirst().id().equals("Alex/async320")&&
            list.getLast().id().equals("Alex/async599"),"coalesced writes flush latest snapshot");
        Files.write(saved,new byte[]{1,2,3});
        try{reopen(dir);throw new AssertionError("damaged file accepted");}
        catch(IOException expected){check(Files.size(saved)==3,"damaged data never overwritten on load");}
        System.out.println("CloudHistory PASS "+checks+" checks");
    }
}
