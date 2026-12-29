package dev.pocket;
import java.nio.file.*;
import java.util.*;
/** Manual check against a full JAR and an already running local Ollama server. */
public class AssistantBundleRealCheck {
    public static void main(String[] args)throws Exception{
        int port=args.length>0?Integer.parseInt(args[0]):11434;
        Path cache=Files.createTempDirectory("pocket-bundle-live-check-");
        List<AssistantBundle.Bundled> models=AssistantBundle.available();
        if(models.size()!=2)throw new AssertionError("Both bundled GGUF resources must exist, got "+models.size());
        for(var item:models){
            try(var f=AssistantBundle.class.getResourceAsStream("/"+item.resource())){
                if(f==null||!Arrays.equals(f.readNBytes(4),new byte[]{'G','G','U','F'}))throw new AssertionError("Bundled GGUF resource missing");
            }
            if(args.length>1&&!args[1].equals("all")&&!args[1].equals(item.id()))continue;
            var name=AssistantBundle.load(port,item,cache);
            if(!AssistantModel.models(port).contains(name))throw new AssertionError("Local model not registered");
            System.out.println("Bundled "+item.id()+" "+item.bytes()+" bytes -> "+name);
        }
        System.out.println("Bundled JAR resources and local model registration verified");
    }
}
