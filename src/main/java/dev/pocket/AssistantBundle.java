package dev.pocket;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.nio.file.attribute.BasicFileAttributes;
import java.security.*;
import java.util.*;
import java.util.concurrent.locks.ReentrantLock;

/** Verified lazy import of the two model resources shipped in the Pocket mod JAR.
 * No network except the existing local model runner; resources are never executed.
 */
final class AssistantBundle {
    private static final String BASE="assets/pocket/models/";
    private static final String METADATA=BASE+"bundled-models.properties";
    private static final List<String> IDS=List.of("tiny","small");
    private static final Map<String,String> PATHS=Map.of("tiny",BASE+"qwen2.5-0.5b.gguf","small",BASE+"qwen2.5-1.5b.gguf");
    private static final Map<String,String> NAMES=Map.of("tiny","qwen2.5:0.5b","small","qwen2.5:1.5b");
    private static final long MAX_BYTES=32L*1024*1024*1024;
    private static final ReentrantLock IMPORT_LOCK=new ReentrantLock();
    record Bundled(String id,String resource,String sha256,long bytes,String modelName) {}
    record Layer(String resource,int bytes,String sha256) {}
    record Upstream(Layer template,Layer system,Layer license) {}
    // Exact layer digests from the verified official Qwen2.5 Ollama manifests.
    private static final Upstream OFFICIAL=new Upstream(
        new Layer(BASE+"upstream-template.txt",1482,"eb4402837c7829a690fa845de4d7f3fd842c2adee476d5341da8a46ea9255175"),
        new Layer(BASE+"upstream-system.txt",68,"66b9ea09bd5b7099cbb4fc820f31b575c0366fa439b08245566692c6784e281e"),
        new Layer(BASE+"LICENSE-Qwen2.5.txt",11343,"832dd9e00a68dd83b3c3fb9f5588dad7dcf337a0db50f7d9483f310cd292e92e")
    );
    interface Resources {
        InputStream open(String name)throws IOException;
        boolean contains(String name);
    }
    private static final Resources JAR=new Resources(){
        @Override public InputStream open(String name){return AssistantBundle.class.getResourceAsStream("/"+name);}
        @Override public boolean contains(String name){return AssistantBundle.class.getResource("/"+name)!=null;}
    };
    private AssistantBundle(){}
    static List<Bundled> available(){return available(JAR,OFFICIAL);}
    static List<Bundled> available(Resources resources){return available(resources,OFFICIAL);}
    static List<Bundled> available(Resources resources,Upstream upstream){
        // Discovery does not read or extract the (potentially large) GGUF members.
        try(InputStream input=resources.open(METADATA)){
            if(input==null)return List.of();
            byte[] contents=input.readNBytes(8193);
            if(contents.length>8192)return List.of();
            Properties p=new Properties();p.load(new ByteArrayInputStream(contents));
            registration(resources,upstream);
            List<Bundled> result=new ArrayList<>();
            for(String id:IDS){
                try{
                    String resource=p.getProperty(id+".resource","").strip();
                    if(resource.startsWith("/"))resource=resource.substring(1);
                    String hash=p.getProperty(id+".sha256","").strip().toLowerCase(Locale.ROOT);
                    if(hash.startsWith("sha256:"))hash=hash.substring(7);
                    long bytes=Long.parseLong(p.getProperty(id+".bytes","0").strip());
                    String model=p.getProperty(id+".modelName","").strip();
                    if(!PATHS.get(id).equals(resource)||!NAMES.get(id).equals(model)||
                        !hash.matches("[a-f0-9]{64}")||bytes<24||bytes>MAX_BYTES||!resources.contains(resource))continue;
                    result.add(new Bundled(id,resource,hash,bytes,model));
                }catch(IllegalArgumentException ignored){}
            }
            return List.copyOf(result);
        }catch(IOException|IllegalArgumentException ex){return List.of();}
    }
    static String load(int port,Bundled choice,Path cacheDir)throws IOException,InterruptedException{
        return load(port,choice,cacheDir,JAR,OFFICIAL);
    }
    static String load(int port,Bundled choice,Path cacheDir,Resources resources)throws IOException,InterruptedException{
        return load(port,choice,cacheDir,resources,OFFICIAL);
    }
    static String load(int port,Bundled choice,Path cacheDir,Resources resources,Upstream upstream)throws IOException,InterruptedException{
        if(choice==null||!available(resources,upstream).contains(choice))throw new IOException("This bundled GGUF model or its upstream registration layers are unavailable or invalid.");
        AssistantModel.Registration registration=registration(resources,upstream);
        IMPORT_LOCK.lockInterruptibly();
        try{
            List<String> installed=AssistantModel.models(port);
            if(installed.contains(choice.modelName()))return choice.modelName();
            Path dir=safeDirectory(cacheDir);
            BasicFileAttributes identity=directoryAttributes(dir);
            String cached=lookup(dir,choice,installed);
            if(cached!=null)return cached;
            long free=Files.getFileStore(dir).getUsableSpace();
            if(free<choice.bytes()+128L*1024*1024)throw new IOException("Not enough free disk space to unpack this bundled model.");
            verifyDir(dir,identity);
            Path temp=Files.createTempFile(dir,"pocket-bundled-"+choice.id()+"-", ".gguf");
            BasicFileAttributes own=fileAttributes(temp);
            try{
                verifyDir(dir,identity);
                if(!sameFile(own,fileAttributes(temp)))throw new IOException("Bundled model temporary file changed.");
                extract(resources,choice,temp);
                verifyDir(dir,identity);
                if(!sameFile(own,fileAttributes(temp)))throw new IOException("Bundled model temporary file changed.");
                // A different app might have just installed the official model while extraction was running.
                installed=AssistantModel.models(port);
                if(installed.contains(choice.modelName()))return choice.modelName();
                cached=lookup(dir,choice,installed);
                if(cached!=null)return cached;
                String imported=AssistantModel.importGguf(port,temp,true,choice.sha256(),registration);
                // Import succeeded. Best-effort cache only the returned local identity; never replace an existing file.
                try{remember(dir,identity,choice,imported);}catch(IOException ignored){}
                return imported;
            }finally{
                // Only remove our own extraction, not any replaced path or other temporary/model files.
                deleteOwned(dir,identity,temp,own);
            }
        }finally{IMPORT_LOCK.unlock();}
    }
    private static AssistantModel.Registration registration(Resources resources,Upstream upstream)throws IOException{
        return new AssistantModel.Registration(verifiedLayer(resources,upstream.template()),verifiedLayer(resources,upstream.system()),verifiedLayer(resources,upstream.license()));
    }
    private static String verifiedLayer(Resources resources,Layer layer)throws IOException{
        if(layer==null||layer.bytes()<1||layer.bytes()>32768||!layer.sha256().matches("[a-f0-9]{64}"))
            throw new IOException("Invalid upstream registration metadata.");
        try(InputStream in=resources.open(layer.resource())){
            if(in==null)throw new IOException("Missing upstream model layer.");
            byte[] bytes=in.readNBytes(layer.bytes()+1);
            if(bytes.length!=layer.bytes())throw new IOException("Unexpected upstream model layer size.");
            final MessageDigest sha;
            try{sha=MessageDigest.getInstance("SHA-256");}
            catch(NoSuchAlgorithmException ex){throw new IOException("SHA-256 unavailable.");}
            if(!layer.sha256().equals(HexFormat.of().formatHex(sha.digest(bytes))))
                throw new IOException("Upstream model layer checksum did not match.");
            return new String(bytes,StandardCharsets.UTF_8);
        }
    }
    private static Path safeDirectory(Path proposed)throws IOException{
        if(proposed==null)throw new IOException("Bundled model cache directory unavailable.");
        Path abs=proposed.toAbsolutePath().normalize();
        if(abs.toString().startsWith("\\\\"))throw new IOException("Network model cache is unsupported.");
        Path p=abs.getRoot();
        if(p==null)throw new IOException("Invalid local model cache path.");
        directoryAttributes(p);
        for(Path part:abs){
            p=p.resolve(part);
            if(!Files.exists(p,LinkOption.NOFOLLOW_LINKS)){
                try{Files.createDirectory(p);}catch(FileAlreadyExistsException ignored){}
            }
            directoryAttributes(p);
        }
        if(!abs.equals(abs.toRealPath()))throw new IOException("Model cache contains a symbolic link or junction.");
        return abs;
    }
    private static BasicFileAttributes directoryAttributes(Path path)throws IOException{
        BasicFileAttributes attr=Files.readAttributes(path,BasicFileAttributes.class,LinkOption.NOFOLLOW_LINKS);
        if(!attr.isDirectory()||attr.isSymbolicLink()||attr.isOther())throw new IOException("Model cache must be a regular local directory.");
        return attr;
    }
    private static BasicFileAttributes fileAttributes(Path path)throws IOException{
        BasicFileAttributes attr=Files.readAttributes(path,BasicFileAttributes.class,LinkOption.NOFOLLOW_LINKS);
        if(!attr.isRegularFile()||attr.isSymbolicLink()||attr.isOther())throw new IOException("Model cache file changed.");
        return attr;
    }
    private static boolean sameFile(BasicFileAttributes a,BasicFileAttributes b){
        return Objects.equals(a.fileKey(),b.fileKey())&&a.creationTime().equals(b.creationTime());
    }
    private static void verifyDir(Path dir,BasicFileAttributes expected)throws IOException{
        for(Path p=dir;p!=null;p=p.getParent())directoryAttributes(p);
        if(!dir.equals(dir.toRealPath())||!sameFile(expected,directoryAttributes(dir)))
            throw new IOException("Model cache directory changed.");
    }
    private static String prefix(Bundled choice){return "bundled-qwen-upstream-v1-"+choice.id()+"-"+choice.sha256()+"-";}
    private static String lookup(Path dir,Bundled choice,List<String> installed)throws IOException{
        try(var paths=Files.list(dir)){
            for(Path p:paths.filter(f->f.getFileName().toString().startsWith(prefix(choice))&&f.getFileName().toString().endsWith(".map")).limit(100).toList()){
                try{
                    if(fileAttributes(p).size()>512)continue;
                    try(InputStream in=Files.newInputStream(p,LinkOption.NOFOLLOW_LINKS)){
                        byte[] b=in.readNBytes(513);
                        if(b.length>512)continue;
                        String model=new String(b,StandardCharsets.UTF_8).strip();
                        if(model.startsWith("pocket-pocket-bundled-"+choice.id()+"-")&&model.endsWith(":latest")&&installed.contains(model))return model;
                    }
                }catch(IOException ignored){}
            }
        }
        return null;
    }
    private static void remember(Path dir,BasicFileAttributes dirIdentity,Bundled choice,String model)throws IOException{
        verifyDir(dir,dirIdentity);
        Path map=Files.createTempFile(dir,prefix(choice),".map");
        BasicFileAttributes own=fileAttributes(map);
        try(OutputStream out=Files.newOutputStream(map,StandardOpenOption.WRITE,LinkOption.NOFOLLOW_LINKS)){
            out.write(model.getBytes(StandardCharsets.UTF_8));
        }catch(IOException ex){deleteOwned(dir,dirIdentity,map,own);throw ex;}
    }
    private static void deleteOwned(Path dir,BasicFileAttributes identity,Path file,BasicFileAttributes owned){
        try{
            verifyDir(dir,identity);
            if(file.getParent().equals(dir)&&sameFile(owned,fileAttributes(file)))Files.deleteIfExists(file);
        }catch(IOException ignored){}
    }
    private static void extract(Resources resources,Bundled choice,Path temp)throws IOException,InterruptedException{
        final MessageDigest sha;
        try{sha=MessageDigest.getInstance("SHA-256");}catch(NoSuchAlgorithmException e){throw new IOException("SHA-256 unavailable.");}
        long total=0;
        try(InputStream in=resources.open(choice.resource());
            OutputStream out=new BufferedOutputStream(Files.newOutputStream(temp,StandardOpenOption.WRITE,LinkOption.NOFOLLOW_LINKS))){
            if(in==null)throw new IOException("Bundled model resource is missing.");
            byte[] buffer=new byte[1024*1024];
            while(true){
                if(Thread.currentThread().isInterrupted())throw new InterruptedException();
                int n=in.read(buffer);
                if(n<0)break;
                total+=n;if(total>choice.bytes())throw new IOException("Bundled model has an unexpected size.");
                sha.update(buffer,0,n);out.write(buffer,0,n);
            }
        }
        if(total!=choice.bytes())throw new IOException("Bundled model resource is incomplete.");
        if(!choice.sha256().equals(HexFormat.of().formatHex(sha.digest())))throw new IOException("Bundled model checksum did not match.");
    }
}
