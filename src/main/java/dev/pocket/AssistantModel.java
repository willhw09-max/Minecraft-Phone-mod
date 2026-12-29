package dev.pocket;

import com.google.gson.*;
import java.io.*;
import java.net.*;
import java.net.http.*;
import java.nio.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.nio.file.attribute.BasicFileAttributes;
import java.nio.channels.FileChannel;
import java.nio.channels.Channels;
import java.util.concurrent.atomic.AtomicBoolean;
import java.security.*;
import java.time.Duration;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.Flow;
import java.util.regex.Pattern;

/** Local Ollama transport. Call exclusively from a background worker; no downloads or cloud APIs. */
final class AssistantModel {
    static final int DEFAULT_PORT=11434;
    static final int MAX_MESSAGE_CHARS=8_000;
    private static final int MAX_BODY=512*1024,MAX_HISTORY_CHARS=10_000,MAX_HISTORY_MESSAGES=24;
    private static final long MAX_GGUF_BYTES=32L*1024*1024*1024;
    private static final Duration LIST_TIMEOUT=Duration.ofSeconds(6),
        CHAT_TIMEOUT=Duration.ofSeconds(120),IMPORT_TIMEOUT=Duration.ofMinutes(15);
    private static final Pattern NAME=Pattern.compile("[A-Za-z0-9][A-Za-z0-9._-]{0,127}(?:/[A-Za-z0-9][A-Za-z0-9._-]{0,127})?(?::[A-Za-z0-9][A-Za-z0-9._-]{0,127})?");
    private static final Set<String> ROLES=Set.of("system","user","assistant");
    private static final HttpClient HTTP=HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(3))
        .proxy(ProxySelector.of(null)).followRedirects(HttpClient.Redirect.NEVER)
        .version(HttpClient.Version.HTTP_1_1).build();
    record Message(String role,String content) {}
    record ModelInfo(String name,String parameters,String quantization,long bytes) {}
    private enum Mode {
        FAST(2048,256,4500,"20s"),BALANCED(4096,512,10000,"60s"),QUALITY(8192,768,18000,"60s");
        final int context,output,history;
        final String keepAlive;
        Mode(int context,int output,int history,String keepAlive){this.context=context;this.output=output;this.history=history;this.keepAlive=keepAlive;}
    }
    private static Mode mode(String mode){
        if(mode!=null)try{return Mode.valueOf(mode.strip().toUpperCase(Locale.ROOT));}catch(IllegalArgumentException ignored){}
        return Mode.BALANCED;
    }
    private AssistantModel(){}
    static boolean validPort(int port){return port>0&&port<=65535;}
    private static URI local(int port,String route){
        if(!validPort(port))throw new IllegalArgumentException("Enter a local Ollama port from 1 to 65535.");
        return URI.create("http://127.0.0.1:"+port+route);
    }
    private static boolean validName(String model){
        if(model==null||model.length()>256||!NAME.matcher(model).matches())return false;
        String lower=model.toLowerCase(Locale.ROOT);
        return !lower.endsWith(":cloud")&&!lower.endsWith("-cloud")&&!lower.contains(":cloud-");
    }
    private static HttpRequest.Builder request(int port,String route,Duration timeout){
        return HttpRequest.newBuilder(local(port,route)).timeout(timeout).header("Accept","application/json");
    }
    private static HttpRequest jsonRequest(int port,String route,JsonObject body,Duration timeout){
        return request(port,route,timeout).header("Content-Type","application/json")
            .POST(HttpRequest.BodyPublishers.ofString(body.toString(),StandardCharsets.UTF_8)).build();
    }
    /** Limit bytes before allocating a large body, and time-limit the entire response, not just headers. */
    private static final class BoundedBody implements HttpResponse.BodySubscriber<byte[]> {
        private final CompletableFuture<byte[]> done=new CompletableFuture<>();
        private final ByteArrayOutputStream bytes=new ByteArrayOutputStream();
        private Flow.Subscription subscription;
        public CompletionStage<byte[]> getBody(){return done;}
        public void onSubscribe(Flow.Subscription s){
            if(subscription!=null){s.cancel();return;}
            subscription=s;s.request(1);
        }
        public void onNext(List<ByteBuffer> items){
            if(done.isDone())return;
            for(ByteBuffer item:items){
                if(item.remaining()>MAX_BODY-bytes.size()){
                    subscription.cancel();done.completeExceptionally(new IOException("Local model response too large."));return;
                }
                byte[] part=new byte[item.remaining()];item.get(part);bytes.writeBytes(part);
            }
            subscription.request(1);
        }
        public void onError(Throwable ex){done.completeExceptionally(ex);}
        public void onComplete(){done.complete(bytes.toByteArray());}
    }
    private static HttpResponse<byte[]> send(HttpRequest request,Duration timeout)throws IOException,InterruptedException{
        CompletableFuture<HttpResponse<byte[]>> response=HTTP.sendAsync(request,ignored->new BoundedBody());
        try{return response.get(timeout.toMillis(),TimeUnit.MILLISECONDS);}
        catch(TimeoutException ex){response.cancel(true);throw new IOException("Local Ollama timed out. Try a smaller model or restart it.");}
        catch(InterruptedException ex){response.cancel(true);throw ex;}
        catch(ExecutionException ex){
            Throwable cause=ex.getCause();
            if(cause instanceof HttpTimeoutException)throw new IOException("Local Ollama timed out. Try again.");
            if(cause instanceof ConnectException)throw new IOException("Local Ollama is unavailable. Start Ollama and check the port.");
            if(cause instanceof IOException&&"Local model response too large.".equals(cause.getMessage()))
                throw new IOException("Local model response too large.");
            throw new IOException("Could not communicate with the local Ollama server.");
        }catch(CancellationException ex){throw new IOException("Local Ollama request cancelled.");}
    }
    private static void expect(HttpResponse<byte[]> response,int status)throws IOException{
        if(response.statusCode()==status)return;
        int actual=response.statusCode();
        if(actual==404)throw new IOException("Local model or Ollama API not found. Refresh installed models.");
        if(actual==401||actual==403)throw new IOException("The local Ollama server rejected the request.");
        if(actual>=300&&actual<400)throw new IOException("Ollama redirects are not allowed.");
        if(actual==503)throw new IOException("Local Ollama is busy. Try again.");
        throw new IOException("Local Ollama request failed (HTTP "+actual+").");
    }
    private static JsonObject object(byte[] bytes)throws IOException{
        try{
            JsonElement value=JsonParser.parseString(new String(bytes,StandardCharsets.UTF_8));
            if(value.isJsonObject())return value.getAsJsonObject();
        }catch(JsonParseException|IllegalStateException ignored){}
        throw new IOException("Invalid response from local Ollama.");
    }
    private static String string(JsonObject entry,String key){
        JsonElement v=entry.get(key);
        return v!=null&&v.isJsonPrimitive()&&v.getAsJsonPrimitive().isString()?v.getAsString():"";
    }
    private static boolean remote(JsonObject entry,String key){
        JsonElement v=entry.get(key);
        if(v==null||v.isJsonNull())return false;
        return !v.isJsonPrimitive()||!v.getAsJsonPrimitive().isString()||!v.getAsString().isBlank();
    }
    static List<String> models(int port)throws IOException,InterruptedException{
        return catalog(port).stream().map(ModelInfo::name).toList();
    }
    static List<ModelInfo> catalog(int port)throws IOException,InterruptedException{
        var response=send(request(port,"/api/tags",LIST_TIMEOUT).GET().build(),LIST_TIMEOUT);expect(response,200);
        JsonElement value=object(response.body()).get("models");
        if(value==null||!value.isJsonArray())throw new IOException("Local Ollama did not return a model list.");
        SortedMap<String,ModelInfo> names=new TreeMap<>(String.CASE_INSENSITIVE_ORDER);
        for(JsonElement item:value.getAsJsonArray()){
            if(!item.isJsonObject())continue;
            JsonObject entry=item.getAsJsonObject();
            String name=string(entry,"name");
            if(name.isEmpty())name=string(entry,"model");
            JsonElement size=entry.get("size");
            long bytes=0;
            try{if(size!=null&&size.isJsonPrimitive()&&size.getAsJsonPrimitive().isNumber())bytes=size.getAsLong();}
            catch(NumberFormatException ignored){}
            // A local Ollama service can proxy cloud models. Refuse cloud names, remote metadata and placeholders.
            if(bytes>0&&validName(name)&&!remote(entry,"remote_model")&&!remote(entry,"remote_host")){
                JsonElement details=entry.get("details");
                JsonObject info=details!=null&&details.isJsonObject()?details.getAsJsonObject():new JsonObject();
                names.putIfAbsent(name,new ModelInfo(name,label(string(info,"parameter_size")),label(string(info,"quantization_level")),bytes));
            }
            if(names.size()>=256)break;
        }
        return List.copyOf(names.values());
    }
    private static String label(String text){
        text=text.replaceAll("\\p{Cntrl}","").strip();
        int end=Math.min(32,text.length());
        if(end>0&&Character.isHighSurrogate(text.charAt(end-1)))end--;
        return text.substring(0,end);
    }
    /** Physical system memory only, not GPU VRAM or a claim of compatibility. */
    static long availableMemory(){
        var bean=java.lang.management.ManagementFactory.getOperatingSystemMXBean();
        if(bean instanceof com.sun.management.OperatingSystemMXBean os)return Math.max(0,os.getFreeMemorySize());
        return 0;
    }
    private static final long GIB=1024L*1024*1024;
    private static long budget(long available){
        long reserve=Math.max(3*GIB/2,available/5);
        return Math.max(0,available-reserve);
    }
    private static double footprint(ModelInfo model,Mode mode){
        // Reported on-disk weights, plus runtime overhead and a larger safety allowance for longer contexts.
        return model.bytes()*1.25+(mode==Mode.FAST?GIB/2:mode==Mode.BALANCED?GIB:2*GIB);
    }
    private static double parameters(ModelInfo model){
        if(model.parameters()==null)return 0;
        String text=model.parameters().strip().toUpperCase(Locale.ROOT);
        if(text.isEmpty())return 0;
        double factor=switch(text.charAt(text.length()-1)){case 'K' -> 1e3;case 'M' -> 1e6;case 'B' -> 1e9;case 'T' -> 1e12;default -> 0;};
        if(factor==0)return 0;
        try{
            double result=Double.parseDouble(text.substring(0,text.length()-1))*factor;
            return Double.isFinite(result)&&result>0?result:0;
        }catch(NumberFormatException ignored){return 0;}
    }
    static ModelInfo recommend(List<ModelInfo> catalog,long availableBytes,String preference){
        if(catalog==null||availableBytes<=0)return null;
        Mode mode=mode(preference);
        long budget=budget(availableBytes);
        var fits=catalog.stream().filter(Objects::nonNull).filter(m->validName(m.name())&&m.bytes()>0&&footprint(m,mode)<=budget).toList();
        if(fits.isEmpty())return null;
        Comparator<ModelInfo> memory=Comparator.comparingLong(ModelInfo::bytes).thenComparing(ModelInfo::name);
        if(mode==Mode.FAST)return fits.stream().min(memory).orElse(null);
        // Use actual parameter metadata where available; weights are only a rough fallback.
        Comparator<ModelInfo> capability=Comparator.comparingDouble((ModelInfo m)->parameters(m)>0?parameters(m):m.bytes()*2.0)
            .thenComparingLong(ModelInfo::bytes).thenComparing(ModelInfo::name);
        if(mode==Mode.QUALITY)return fits.stream().max(capability).orElse(null);
        var middle=fits.stream().filter(m->footprint(m,mode)<=budget*.65).max(capability);
        return middle.orElseGet(()->fits.stream().min(memory).orElse(null));
    }
    static String recommendationTip(ModelInfo model,long availableBytes,String preference){
        if(availableBytes<=0)return "Free system RAM is unknown; manually choose a small model and test.";
        if(model==null)return "No installed model meets the conservative RAM estimate; use a smaller local model or free RAM.";
        Mode mode=mode(preference);
        String speed=switch(mode){case FAST -> "Smallest estimated fit for speed.";case BALANCED -> "Midrange estimated fit for everyday chat.";case QUALITY -> "Larger estimated fit for quality.";};
        return speed+" Free RAM estimate only; GPU VRAM and actual compatibility may differ.";
    }
    private static JsonObject message(Message m){
        JsonObject data=new JsonObject();data.addProperty("role",m.role());data.addProperty("content",m.content());return data;
    }
    private static JsonArray history(List<Message> entries,int maxHistory){
        if(entries==null||entries.isEmpty()||entries.size()>256)
            throw new IllegalArgumentException("Enter a message first.");
        for(Message m:entries){
            if(m==null||!ROLES.contains(m.role())||m.content()==null||m.content().isBlank()||m.content().length()>MAX_MESSAGE_CHARS)
                throw new IllegalArgumentException("Invalid or overly long local chat message.");
        }
        if(!entries.getLast().role().equals("user"))
            throw new IllegalArgumentException("The last chat message must be from the user.");
        Message system=entries.getFirst().role().equals("system")?entries.getFirst():null;
        int used=system==null?0:system.content().length();
        int floor=system==null?0:1,index=entries.size();
        while(index>floor&&entries.size()-index<MAX_HISTORY_MESSAGES-floor){
            Message entry=entries.get(index-1);
            if(used+entry.content().length()>maxHistory)break;
            used+=entry.content().length();index--;
        }
        if(index==entries.size())throw new IllegalArgumentException("Local chat context is too long.");
        // If clipping history, avoid starting the remaining chat transcript with a stale assistant turn.
        while(index<entries.size()-1&&entries.get(index).role().equals("assistant"))index++;
        JsonArray result=new JsonArray();
        if(system!=null)result.add(message(system));
        for(int i=index;i<entries.size();i++)result.add(message(entries.get(i)));
        return result;
    }
    static String chat(int port,String model,List<Message> messages)throws IOException,InterruptedException{
        return chat(port,model,messages,"Balanced");
    }
    static String chat(int port,String model,List<Message> messages,String preference)throws IOException,InterruptedException{
        Mode mode=mode(preference);
        if(!validName(model))throw new IllegalArgumentException("Choose an installed local model.");
        JsonArray bounded=history(messages,mode.history);
        if(!models(port).contains(model))throw new IOException("That model is not installed locally. Refresh the model list.");
        JsonObject request=new JsonObject();request.addProperty("model",model);request.add("messages",bounded);
        request.addProperty("stream",false);request.addProperty("think",false);request.addProperty("keep_alive",mode.keepAlive);
        JsonObject options=new JsonObject();
        options.addProperty("num_ctx",mode.context);options.addProperty("num_predict",mode.output);options.addProperty("temperature",0.4);
        request.add("options",options);
        var response=send(jsonRequest(port,"/api/chat",request,CHAT_TIMEOUT),CHAT_TIMEOUT);expect(response,200);
        JsonObject data=object(response.body());
        JsonElement message=data.get("message");
        if(message==null||!message.isJsonObject())throw new IOException("Local model gave no chat reply.");
        JsonObject reply=message.getAsJsonObject();
        String content=string(reply,"content").strip();
        if(content.isEmpty())throw new IOException("Local model returned no text. Try another model.");
        if(content.length()>MAX_MESSAGE_CHARS){
            int end=MAX_MESSAGE_CHARS;
            if(Character.isHighSurrogate(content.charAt(end-1)))end--;
            content=content.substring(0,end);
        }
        return content;
    }
    /** Import only a single local, user-selected GGUF with explicit confirmation. Never downloads or overwrites. */
    static String importGguf(int port,Path chosenFile,boolean confirmed)throws IOException,InterruptedException{
        return importGguf(port,chosenFile,confirmed,null);
    }
    /** When a bundled resource has an expected hash, independently enforce it across extraction and import. */
    static String importGguf(int port,Path chosenFile,boolean confirmed,String expectedSha256)throws IOException,InterruptedException{
        return importGguf(port,chosenFile,confirmed,expectedSha256,null);
    }
    record Registration(String template,String system,String license) {
        Registration {
            if(template==null||template.isBlank()||template.length()>8192||
                system==null||system.isBlank()||system.length()>8192||
                license==null||license.isBlank()||license.length()>32768)
                throw new IllegalArgumentException("Invalid bundled model registration metadata.");
        }
    }
    /** Only the verified model bundle supplies the exact upstream registration metadata. */
    static String importGguf(int port,Path chosenFile,boolean confirmed,String expectedSha256,Registration registration)throws IOException,InterruptedException{
        if(expectedSha256!=null&&!expectedSha256.matches("[a-f0-9]{64}"))throw new IOException("Invalid bundled model checksum.");
        if(!confirmed)throw new IllegalArgumentException("Confirm the local GGUF import first.");
        if(chosenFile==null)throw new IllegalArgumentException("Choose a local GGUF model file.");
        Path path=chosenFile.toAbsolutePath().normalize();
        String filename=path.getFileName()==null?"":path.getFileName().toString();
        String lower=filename.toLowerCase(Locale.ROOT);
        if(!lower.endsWith(".gguf")||lower.matches(".*-\\d{5}-of-\\d{5}\\.gguf")||
            path.toString().startsWith("\\\\")||!Files.isRegularFile(path,LinkOption.NOFOLLOW_LINKS))
            throw new IOException("Choose a single, regular local .gguf file (not a split model or network path).");
        Path original=path;
        ensureSafePath(original);
        path=path.toRealPath();
        if(!path.equals(original))throw new IOException("GGUF path contains a symbolic link or junction.");
        if(path.toString().startsWith("\\\\"))throw new IOException("Network model files are not supported.");
        BasicFileAttributes initial=attributes(path);
        long size=initial.size();
        if(size<24||size>MAX_GGUF_BYTES)throw new IOException("GGUF file size must be between 24 bytes and 32 GiB.");
        List<String> before=models(port);
        String digest;
        // Hold a single NOFOLLOW handle across hash and upload; path replacement cannot redirect its bytes.
        try(FileChannel channel=FileChannel.open(path,StandardOpenOption.READ,LinkOption.NOFOLLOW_LINKS)){
        verifyIdentity(original,path,initial);
        digest=hashGguf(Channels.newInputStream(channel),size);
        if(expectedSha256!=null&&!digest.equals("sha256:"+expectedSha256))
            throw new IOException("Bundled model checksum changed before local import.");
        verifyIdentity(original,path,initial);
        channel.position(0);
        String blob="/api/blobs/"+digest;
        var head=send(request(port,blob,LIST_TIMEOUT).method("HEAD",HttpRequest.BodyPublishers.noBody()).build(),LIST_TIMEOUT);
        if(head.statusCode()==404){
            verifyIdentity(original,path,initial);
            AtomicBoolean supplied=new AtomicBoolean();
            // No path is opened again. Ollama verifies the streamed bytes against the digest.
            var upload=request(port,blob,IMPORT_TIMEOUT).header("Content-Type","application/octet-stream")
                                .POST(HttpRequest.BodyPublishers.fromPublisher(HttpRequest.BodyPublishers.ofInputStream(
                    ()->supplied.compareAndSet(false,true)?Channels.newInputStream(channel):null),size)).build();
            expect(send(upload,IMPORT_TIMEOUT),201);
        }else expect(head,200);
        verifyIdentity(original,path,initial);
        } // A cancellation or failed identity check may leave a staged, unregistered blob in Ollama.
        String stem=lower.substring(0,lower.length()-5).replaceAll("[^a-z0-9]+","-").replaceAll("^-+|-+$","");
        if(stem.isEmpty())stem="model";
        stem=stem.substring(0,Math.min(32,stem.length()));
        String name="pocket-"+stem+"-"+UUID.randomUUID().toString().replace("-","")+":latest";
        if(before.contains(name)||models(port).contains(name))throw new IOException("Model name already exists. Try import again.");
        JsonObject files=new JsonObject();files.addProperty("model.gguf",digest);
        JsonObject create=new JsonObject();create.addProperty("model",name);create.add("files",files);create.addProperty("stream",false);
        if(registration!=null){
            if(expectedSha256==null)throw new IOException("Verified bundle checksum is required for registration metadata.");
            create.addProperty("template",registration.template());create.addProperty("system",registration.system());
            create.addProperty("license",registration.license());
        }
        verifyIdentity(original,path,initial);
        var response=send(jsonRequest(port,"/api/create",create,IMPORT_TIMEOUT),IMPORT_TIMEOUT);expect(response,200);
        if(!"success".equalsIgnoreCase(string(object(response.body()),"status")))
            throw new IOException("Local Ollama could not import this GGUF model.");
        if(!models(port).contains(name))throw new IOException("Import returned success but the model was not listed. Refresh Ollama models.");
        return name;
    }
    private static BasicFileAttributes attributes(Path path)throws IOException{
        BasicFileAttributes info=Files.readAttributes(path,BasicFileAttributes.class,LinkOption.NOFOLLOW_LINKS);
        if(!info.isRegularFile()||info.isSymbolicLink()||info.isOther())throw new IOException("GGUF file must be a regular local file.");
        return info;
    }
    private static void ensureSafePath(Path path)throws IOException{
        for(Path parent=path.getParent();parent!=null;parent=parent.getParent()){
            BasicFileAttributes info=Files.readAttributes(parent,BasicFileAttributes.class,LinkOption.NOFOLLOW_LINKS);
            if(!info.isDirectory()||info.isSymbolicLink()||info.isOther())
                throw new IOException("GGUF path contains a symbolic link or junction.");
        }
        attributes(path);
    }
    private static void verifyIdentity(Path original,Path real,BasicFileAttributes initial)throws IOException{
        ensureSafePath(original);
        if(!real.equals(original.toRealPath()))throw new IOException("GGUF path changed during import.");
        BasicFileAttributes current=attributes(real);
        if(!Objects.equals(initial.fileKey(),current.fileKey())||initial.size()!=current.size()||
            !initial.lastModifiedTime().equals(current.lastModifiedTime())||!initial.creationTime().equals(current.creationTime()))
            throw new IOException("GGUF changed during import.");
    }
    private static String hashGguf(InputStream stream,long expected)throws IOException,InterruptedException{
        final MessageDigest sha;
        try{sha=MessageDigest.getInstance("SHA-256");}
        catch(NoSuchAlgorithmException e){throw new IOException("SHA-256 unavailable.");}
        long total=0;
        {InputStream input=new BufferedInputStream(stream);
            byte[] header=input.readNBytes(4);
            if(!Arrays.equals(header,new byte[]{'G','G','U','F'}))throw new IOException("File is not a GGUF model.");
            sha.update(header);total=4;
            byte[] buffer=new byte[1024*1024];
            int n;
            while((n=input.read(buffer))!=-1){
                if(Thread.currentThread().isInterrupted())throw new InterruptedException();
                total+=n;if(total>expected)throw new IOException("GGUF changed during import.");
                sha.update(buffer,0,n);
            }
        }
        if(total!=expected)throw new IOException("GGUF changed during import.");
        return "sha256:"+HexFormat.of().formatHex(sha.digest());
    }
}
