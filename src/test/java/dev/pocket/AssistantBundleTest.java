package dev.pocket;

import com.google.gson.*;
import com.sun.net.httpserver.*;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.security.MessageDigest;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;

/** Verify lazy bundled extraction/import using only tiny in-memory GGUF fixtures and a fake local runner. */
public final class AssistantBundleTest {
    static int checks;
    static void check(boolean b,String reason){if(!b)throw new AssertionError(reason);checks++;}
    interface Run {void run()throws Exception;}
    static void rejects(Run run,String reason)throws Exception{
        try{run.run();throw new AssertionError("Expected rejection: "+reason);}
        catch(IOException e){checks++;}
    }
    static final String BASE="assets/pocket/models/",META=BASE+"bundled-models.properties",
        TINY=BASE+"qwen2.5-0.5b.gguf",SMALL=BASE+"qwen2.5-1.5b.gguf";
    static final class FakeResources implements AssistantBundle.Resources {
        final Map<String,byte[]> files=new HashMap<>();
        final AtomicInteger modelOpens=new AtomicInteger();
        public InputStream open(String name){
            if(name.endsWith(".gguf"))modelOpens.incrementAndGet();
            byte[] data=files.get(name);return data==null?null:new ByteArrayInputStream(data);
        }
        public boolean contains(String name){return files.containsKey(name);}
        void metadata(byte[] tiny,byte[] small)throws Exception{
            String text="tiny.resource="+TINY+"\ntiny.sha256="+digest(tiny)+"\ntiny.bytes="+tiny.length+
                "\ntiny.modelName=qwen2.5:0.5b\nsmall.resource="+SMALL+"\nsmall.sha256="+digest(small)+
                "\nsmall.bytes="+small.length+"\nsmall.modelName=qwen2.5:1.5b\n";
            files.put(META,text.getBytes(StandardCharsets.UTF_8));
        }
    }
    static String digest(byte[] bytes)throws Exception{return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));}
    static void reply(HttpExchange e,int status,String body)throws IOException{
        byte[] bytes=body.getBytes(StandardCharsets.UTF_8);e.sendResponseHeaders(status,bytes.length);
        try(OutputStream out=e.getResponseBody()){out.write(bytes);}
    }
    static boolean noGguf(Path dir)throws IOException{
        if(!Files.exists(dir))return true;
        try(var list=Files.list(dir)){return list.noneMatch(p->p.getFileName().toString().endsWith(".gguf"));}
    }
    public static void main(String[] args)throws Exception{
        FakeResources resources=new FakeResources();
        String template="{{ .Prompt }}",system="Fixture system",license="Fixture license";
        byte[] t=template.getBytes(StandardCharsets.UTF_8),s=system.getBytes(StandardCharsets.UTF_8),l=license.getBytes(StandardCharsets.UTF_8);
        var upstream=new AssistantBundle.Upstream(
            new AssistantBundle.Layer(BASE+"upstream-template.txt",t.length,digest(t)),
            new AssistantBundle.Layer(BASE+"upstream-system.txt",s.length,digest(s)),
            new AssistantBundle.Layer(BASE+"LICENSE-Qwen2.5.txt",l.length,digest(l)));
        resources.files.put(upstream.template().resource(),t);
        resources.files.put(upstream.system().resource(),s);
        resources.files.put(upstream.license().resource(),l);
        check(AssistantBundle.available(resources,upstream).isEmpty(),"absent metadata is harmless");
        byte[] tiny=new byte[64],small=new byte[128];System.arraycopy(new byte[]{'G','G','U','F'},0,tiny,0,4);System.arraycopy(tiny,0,small,0,tiny.length);
        resources.metadata(tiny,small);resources.files.put(TINY,tiny);
        check(AssistantBundle.available(resources,upstream).size()==1,"one missing resource handled");
        resources.files.put(SMALL,small);
        List<AssistantBundle.Bundled> bundled=AssistantBundle.available(resources,upstream);
        check(bundled.size()==2&&bundled.getFirst().id().equals("tiny")&&bundled.getLast().id().equals("small"),"two bundles");
        check(resources.modelOpens.get()==0,"discovery never opens GGUF");
        check(AssistantBundle.available(resources).isEmpty(),"production rejects fake upstream layers");
        resources.files.put(upstream.system().resource(),new byte[s.length]);
        check(AssistantBundle.available(resources,upstream).isEmpty(),"modified upstream layer rejected");
        resources.files.put(upstream.system().resource(),s);
        Path cache=Files.createTempDirectory(Path.of("build"),"bundle-test-");
        Set<String> installed=ConcurrentHashMap.newKeySet();installed.add("qwen2.5:0.5b");
        Set<String> blobs=ConcurrentHashMap.newKeySet();AtomicInteger uploads=new AtomicInteger(),creates=new AtomicInteger();
        AtomicReference<JsonObject> created=new AtomicReference<>();
        HttpServer server=HttpServer.create(new InetSocketAddress(InetAddress.getByName("127.0.0.1"),0),0);
        try(var workers=Executors.newVirtualThreadPerTaskExecutor()){
            server.setExecutor(workers);
            server.createContext("/api/tags",e->{try(e){
                JsonArray rows=new JsonArray();
                for(String name:installed){JsonObject row=new JsonObject();row.addProperty("name",name);row.addProperty("size",3000);rows.add(row);}
                JsonObject data=new JsonObject();data.add("models",rows);reply(e,200,data.toString());
            }});
            server.createContext("/api/blobs/",e->{try(e){
                String key=e.getRequestURI().getPath().substring("/api/blobs/".length());
                if(e.getRequestMethod().equals("HEAD")){e.sendResponseHeaders(blobs.contains(key)?200:404,-1);return;}
                byte[] bytes=e.getRequestBody().readAllBytes();try{
                    if(!key.equals("sha256:"+digest(bytes))){reply(e,400,"{}");return;}
                }catch(Exception failure){reply(e,500,"{}");return;}
                blobs.add(key);uploads.incrementAndGet();reply(e,201,"{}");
            }});
            server.createContext("/api/create",e->{try(e){
                JsonObject data=JsonParser.parseString(new String(e.getRequestBody().readAllBytes(),StandardCharsets.UTF_8)).getAsJsonObject();
                created.set(data);
                installed.add(data.get("model").getAsString());creates.incrementAndGet();reply(e,200,"{\"status\":\"success\"}");
            }});
            server.start();
            try{
                int port=server.getAddress().getPort();
                check(AssistantBundle.load(port,bundled.getFirst(),cache,resources,upstream).equals("qwen2.5:0.5b"),"already installed official model reused");
                check(resources.modelOpens.get()==0&&uploads.get()==0,"official reuse requires no extraction or upload");
                String imported=AssistantBundle.load(port,bundled.getLast(),cache,resources,upstream);
                check(installed.contains(imported)&&imported.startsWith("pocket-")&&uploads.get()==1&&creates.get()==1,"embedded GGUF imported to unique model");
                check(created.get().get("template").getAsString().equals(template)&&created.get().get("system").getAsString().equals(system)&&
                    created.get().get("license").getAsString().equals(license),"exact upstream registration fields included");
                check(noGguf(cache),"successful extraction cleaned");
                check(AssistantBundle.load(port,bundled.getLast(),cache,resources,upstream).equals(imported)&&uploads.get()==1&&creates.get()==1,"existing bundled model reused");
                installed.remove(imported);
                byte[] corrupt=small.clone();corrupt[20]=42;resources.files.put(SMALL,corrupt);
                rejects(()->AssistantBundle.load(port,bundled.getLast(),cache,resources,upstream),"checksum mismatch");
                check(uploads.get()==1&&creates.get()==1&&noGguf(cache),"corruption rejected before upload and cleaned");
                resources.files.put(SMALL,new byte[small.length+1]);
                rejects(()->AssistantBundle.load(port,bundled.getLast(),cache,resources,upstream),"unexpected resource length");
                check(noGguf(cache),"oversized resource cleaned");
                resources.files.put(SMALL,small);
                AssistantBundle.Bundled forged=new AssistantBundle.Bundled("small","secret.txt",bundled.getLast().sha256(),small.length,"qwen2.5:1.5b");
                rejects(()->AssistantBundle.load(port,forged,cache,resources,upstream),"forged resource path ignored");
                AtomicBoolean interrupted=new AtomicBoolean();
                AtomicReference<Throwable> failure=new AtomicReference<>();
                Thread worker=Thread.startVirtualThread(()->{
                    Thread.currentThread().interrupt();
                    try{AssistantBundle.load(port,bundled.getLast(),cache,resources,upstream);throw new AssertionError("Interrupted load succeeded");}
                    catch(InterruptedException expected){interrupted.set(true);}
                    catch(Throwable e){failure.set(e);}
                });
                worker.join(3000);check(!worker.isAlive()&&interrupted.get()&&failure.get()==null&&noGguf(cache),"cancelled selection leaves no extraction");
                String retry=AssistantBundle.load(port,bundled.getLast(),cache,resources,upstream);
                check(!retry.equals(imported)&&creates.get()==2&&uploads.get()==1,"stale cache can import with deduplicated local blob");
            }finally{server.stop(0);}
        }
        System.out.println("Bundled assistant model import PASS "+checks+" checks");
    }
}
