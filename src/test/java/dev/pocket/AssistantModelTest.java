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

public final class AssistantModelTest {
    static int checks;
    static void check(boolean ok,String reason){if(!ok)throw new AssertionError(reason);checks++;}
    interface Run {void run()throws Exception;}
    static void rejects(Run action,String reason)throws Exception{
        try{action.run();throw new AssertionError("Expected failure: "+reason);}
        catch(IOException|IllegalArgumentException expected){checks++;}
    }
    static void reply(HttpExchange e,int status,String body)throws IOException{
        byte[] bytes=body.getBytes(StandardCharsets.UTF_8);
        e.getResponseHeaders().set("Content-Type","application/json");
        e.sendResponseHeaders(status,bytes.length);try(OutputStream out=e.getResponseBody()){out.write(bytes);}
    }
    static JsonObject body(HttpExchange e)throws IOException{
        return JsonParser.parseString(new String(e.getRequestBody().readAllBytes(),StandardCharsets.UTF_8)).getAsJsonObject();
    }
    static JsonObject row(String name,long size){
        JsonObject object=new JsonObject();object.addProperty("name",name);object.addProperty("size",size);
        JsonObject details=new JsonObject();details.addProperty("parameter_size",name.startsWith("qwen")?"1.5B":"700M");
        details.addProperty("quantization_level","Q4_K_M");object.add("details",details);return object;
    }
    public static void main(String[] args)throws Exception{
        AtomicInteger chats=new AtomicInteger(),creates=new AtomicInteger(),uploads=new AtomicInteger(),redirects=new AtomicInteger();
        AtomicReference<JsonObject> lastChat=new AtomicReference<>(),lastCreate=new AtomicReference<>();
        AtomicReference<String> imported=new AtomicReference<>(),uploadedDigest=new AtomicReference<>();
        AtomicBoolean oversized=new AtomicBoolean(),redirect=new AtomicBoolean(),slow=new AtomicBoolean();
        AtomicReference<Path> mutateOnHead=new AtomicReference<>(),mutateOnUpload=new AtomicReference<>();
        CountDownLatch chatStarted=new CountDownLatch(1);
        HttpServer server=HttpServer.create(new InetSocketAddress(InetAddress.getByName("127.0.0.1"),0),0);
        try(var workers=Executors.newVirtualThreadPerTaskExecutor()){
            server.setExecutor(workers);
            server.createContext("/api/tags",e->{
                try(e){
                    JsonArray rows=new JsonArray();
                    rows.add(row("qwen2.5:1.5b",1_000_000_000L));rows.add(row("local-alt:latest",2_000_000L));
                    rows.add(row("gpt:cloud",1L));rows.add(row("gpt-cloud:cloud",5000L));
                    JsonObject cloud=row("alias:latest",1000L);cloud.addProperty("remote_model","remote");cloud.addProperty("remote_host","ollama.com");rows.add(cloud);
                    rows.add(row("placeholder:latest",0));rows.add(row("https://evil.example/x",5000L));
                    if(imported.get()!=null)rows.add(row(imported.get(),9000L));
                    JsonObject response=new JsonObject();response.add("models",rows);reply(e,200,response.toString());
                }
            });
            server.createContext("/api/chat",e->{
                try(e){
                    chats.incrementAndGet();lastChat.set(body(e));chatStarted.countDown();
                    if(redirect.get()){e.getResponseHeaders().set("Location","http://127.0.0.1:"+server.getAddress().getPort()+"/redirect-target");reply(e,302,"{}");return;}
                    if(slow.get())try{Thread.sleep(2_000);}catch(InterruptedException interrupted){Thread.currentThread().interrupt();}
                    if(oversized.get()){reply(e,200,"a".repeat(600_000));return;}
                    reply(e,200,"{\"message\":{\"role\":\"assistant\",\"thinking\":\"not shown\",\"content\":\"Hello from local Ollama.\"},\"done\":true}");
                }catch(IOException ignored){}
            });
            server.createContext("/redirect-target",e->{try(e){redirects.incrementAndGet();reply(e,200,"{}");}});
            server.createContext("/api/blobs/",e->{
                try(e){
                    String digest=e.getRequestURI().getPath().substring("/api/blobs/".length());
                    if("HEAD".equals(e.getRequestMethod())){
                        Path change=mutateOnHead.getAndSet(null);
                        if(change!=null)Files.write(change,new byte[]{42},StandardOpenOption.APPEND);
                        e.sendResponseHeaders(Objects.equals(digest,uploadedDigest.get())?200:404,-1);return;
                    }
                    if(!"POST".equals(e.getRequestMethod())){reply(e,405,"{}");return;}
                    byte[] bytes=e.getRequestBody().readAllBytes();
                    try{
                        String actual="sha256:"+HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
                        if(!actual.equals(digest)){reply(e,400,"{}");return;}
                    }catch(Exception hash){reply(e,500,"{}");return;}
                    uploadedDigest.set(digest);uploads.incrementAndGet();
                    Path change=mutateOnUpload.getAndSet(null);
                    if(change!=null)Files.write(change,new byte[]{42},StandardOpenOption.APPEND);
                    reply(e,201,"{}");
                }
            });
            server.createContext("/api/create",e->{
                try(e){
                    JsonObject data=body(e);lastCreate.set(data);creates.incrementAndGet();
                    imported.set(data.get("model").getAsString());reply(e,200,"{\"status\":\"success\"}");
                }
            });
            server.start();
            int port=server.getAddress().getPort();
            try{
                check(AssistantModel.DEFAULT_PORT==11434,"default Ollama port");
                check(AssistantModel.models(port).equals(List.of("local-alt:latest","qwen2.5:1.5b")),"only present local models");
                var table=AssistantModel.catalog(port);
                check(table.get(1).parameters().equals("1.5B")&&table.get(1).quantization().equals("Q4_K_M")&&table.get(1).bytes()>0,"model metadata");
                long gib=1024L*1024*1024;
                var tiny=new AssistantModel.ModelInfo("tiny:latest","1B","Q4",gib);
                var middle=new AssistantModel.ModelInfo("middle:latest","3B","Q4",2*gib);
                var big=new AssistantModel.ModelInfo("big:latest","7B","Q4",5*gib);
                var huge=new AssistantModel.ModelInfo("huge:latest","70B","Q4",40*gib);
                var candidates=List.of(big,tiny,huge,middle);
                check(AssistantModel.recommend(candidates,12*gib,"Fast").equals(tiny),"fast picks small weights");
                check(AssistantModel.recommend(candidates,12*gib,"Balanced").equals(middle),"balanced avoids consuming memory");
                check(AssistantModel.recommend(candidates,12*gib,"Quality").equals(big),"quality picks highest fitting parameters");
                check(AssistantModel.recommend(candidates,gib,"Balanced")==null,"no false fit on limited RAM");
                check(AssistantModel.recommend(candidates,0,"Quality")==null&&AssistantModel.recommendationTip(null,0,"Quality").contains("unknown"),"unknown RAM");
                var msgs=List.of(new AssistantModel.Message("system","Be concise."),new AssistantModel.Message("user","Hello"));
                check(AssistantModel.chat(port,"qwen2.5:1.5b",msgs).equals("Hello from local Ollama."),"chat reply");
                JsonObject sent=lastChat.get();check(!sent.get("stream").getAsBoolean()&&!sent.get("think").getAsBoolean(),"non-stream concise generation");
                check(sent.getAsJsonObject("options").get("num_ctx").getAsInt()==4096&&sent.getAsJsonObject("options").get("num_predict").getAsInt()==512,"bounded context and output");
                check(sent.getAsJsonArray("messages").size()==2&&!sent.has("tools"),"no tool execution");
                AssistantModel.chat(port,"qwen2.5:1.5b",msgs,"Fast");
                check(lastChat.get().getAsJsonObject("options").get("num_ctx").getAsInt()==2048&&lastChat.get().getAsJsonObject("options").get("num_predict").getAsInt()==256,"fast options");
                AssistantModel.chat(port,"qwen2.5:1.5b",msgs,"Quality");
                check(lastChat.get().getAsJsonObject("options").get("num_ctx").getAsInt()==8192&&lastChat.get().getAsJsonObject("options").get("num_predict").getAsInt()==768,"quality options");
                int n=chats.get();
                rejects(()->AssistantModel.chat(port,"gpt:cloud",msgs),"reject cloud tag");
                rejects(()->AssistantModel.chat(port,"alias:latest",msgs),"reject remote metadata alias");
                rejects(()->AssistantModel.chat(port,"missing:latest",msgs),"no auto-pull");
                rejects(()->AssistantModel.chat(port,"https://example.com",msgs),"no arbitrary URL");
                rejects(()->AssistantModel.chat(port,"local-alt:latest",List.of(new AssistantModel.Message("tool","bad"))),"role validation");
                check(chats.get()==n,"rejected models get no prompt");
                rejects(()->AssistantModel.models(70000),"port validation");
                ArrayList<AssistantModel.Message> longHistory=new ArrayList<>();
                longHistory.add(new AssistantModel.Message("system","System"));
                for(int i=0;i<20;i++){
                    longHistory.add(new AssistantModel.Message("user","x".repeat(400)));
                    longHistory.add(new AssistantModel.Message("assistant","y".repeat(400)));
                }
                longHistory.add(new AssistantModel.Message("user","latest"));
                AssistantModel.chat(port,"local-alt:latest",longHistory);
                JsonArray bounded=lastChat.get().getAsJsonArray("messages");
                check(bounded.size()<=24&&bounded.get(0).getAsJsonObject().get("role").getAsString().equals("system")&&
                    bounded.get(bounded.size()-1).getAsJsonObject().get("content").getAsString().equals("latest"),"bounded history preserves system/latest");
                redirect.set(true);rejects(()->AssistantModel.chat(port,"local-alt:latest",msgs),"redirect rejection");
                check(redirects.get()==0,"redirect target never contacted");redirect.set(false);
                oversized.set(true);rejects(()->AssistantModel.chat(port,"local-alt:latest",msgs),"large response capped");oversized.set(false);
                slow.set(true);AtomicBoolean cancelled=new AtomicBoolean();
                Thread worker=Thread.startVirtualThread(()->{try{AssistantModel.chat(port,"local-alt:latest",msgs);}catch(InterruptedException expected){cancelled.set(true);}catch(IOException ignored){}});
                Thread.sleep(100);worker.interrupt();worker.join(1500);check(!worker.isAlive()&&cancelled.get(),"interrupt cancels worker");slow.set(false);
                Path dir=Files.createTempDirectory(Path.of("build"),"assistant-model-test-");
                Path model=dir.resolve("sample.gguf");byte[] fixture=new byte[128];System.arraycopy(new byte[]{'G','G','U','F'},0,fixture,0,4);Files.write(model,fixture);
                Path invalid=dir.resolve("fake.gguf");Files.write(invalid,new byte[64]);
                rejects(()->AssistantModel.importGguf(port,model,false),"import confirmation");
                rejects(()->AssistantModel.importGguf(port,invalid,true),"magic validation");
                rejects(()->AssistantModel.importGguf(port,model,true,"0".repeat(64)),"bundle expected hash rejects changed file before upload");
                check(uploads.get()==0&&creates.get()==0,"invalid files not uploaded");
                String added=AssistantModel.importGguf(port,model,true);
                check(uploads.get()==1&&creates.get()==1&&AssistantModel.models(port).contains(added),"create model from streamed blob");
                JsonObject made=lastCreate.get();check(!made.has("from")&&!made.has("template")&&!made.has("system")&&!made.has("license")&&!made.get("stream").getAsBoolean()&&made.getAsJsonObject("files").get("model.gguf").getAsString().equals(uploadedDigest.get()),"no download or inherited model");
                String second=AssistantModel.importGguf(port,model,true);
                check(!second.equals(added)&&uploads.get()==1&&creates.get()==2,"unique model id and blob deduplication");
                Path changing=dir.resolve("changing.gguf");byte[] changed=fixture.clone();changed[5]=32;Files.write(changing,changed);
                mutateOnHead.set(changing);
                rejects(()->AssistantModel.importGguf(port,changing,true),"file changed after digest");
                check(uploads.get()==1&&creates.get()==2,"changed file not uploaded or registered");
                Files.write(changing,changed);mutateOnUpload.set(changing);
                rejects(()->AssistantModel.importGguf(port,changing,true),"file changed during upload");
                check(uploads.get()==2&&creates.get()==2,"uploaded change not registered");
            }finally{server.stop(0);}
        }
        int closedPort=0;
        try(ServerSocket socket=new ServerSocket(0,1,InetAddress.getByName("127.0.0.1"))){closedPort=socket.getLocalPort();}
        final int stopped=closedPort;
        rejects(()->AssistantModel.models(stopped),"runner unavailable");
        System.out.println("Local Assistant Ollama API PASS "+checks+" checks");
    }
}
