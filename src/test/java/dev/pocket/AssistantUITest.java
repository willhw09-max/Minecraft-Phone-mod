package dev.pocket;

import java.net.URI;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.atomic.*;
import java.util.function.BooleanSupplier;

public final class AssistantUITest {
    static int checks;
    static void check(boolean b,String reason){if(!b)throw new AssertionError(reason);checks++;}
    static void tap(Phone p,int x,int y,String expected){p.transition=p.wake=0;p.noteUntil=0;p.render();p.click(x,y,0);check(p.page.equals(expected),"Expected "+expected+" got "+p.page);}
    static void wait(Phone p,BooleanSupplier test)throws Exception{
        long end=System.nanoTime()+8_000_000_000L;while(!test.getAsBoolean()&&System.nanoTime()<end){p.assistant.tick();Thread.sleep(10);}
        p.assistant.tick();check(test.getAsBoolean(),"Operation did not finish");
    }
    static final class FakeModel implements AssistantUI.ModelBackend{
        final List<AssistantModel.ModelInfo> catalog=List.of(new AssistantModel.ModelInfo("tiny:latest","1B","Q4",800_000_000),new AssistantModel.ModelInfo("bigger:latest","4B","Q4",2_500_000_000L));
        volatile List<AssistantModel.Message> transcript=List.of();volatile String mode="",model="";volatile int turns,imports;
        public List<AssistantModel.ModelInfo> catalog(int p){return catalog;}
        public String chat(int p,String m,List<AssistantModel.Message> messages,String mode){this.mode=mode;model=m;transcript=messages;return "Answer "+(++turns)+" from "+m;}
        public String importFile(int p,Path file){imports++;return "custom-test:latest";}
    }
    public static void main(String[] args)throws Exception{
        Path dir=Files.createTempDirectory("pocket-assistant-ui");FakeModel fake=new FakeModel();
        try(Phone p=new Phone(dir,"Alex")){
            p.assistant.backend=fake;p.assistant.ram=()->16L*1024*1024*1024;AtomicInteger contexts=new AtomicInteger();
            p.assistant.source=()->{contexts.incrementAndGet();return new AssistantWorld.Snapshot("Health: 9/20\nFood: 3/20\nXYZ: 87, 64, 12",List.of("/home [name]","/help [command]"));};
            AtomicReference<String> searched=new AtomicReference<>();
            p.assistant.searcher=q->{searched.set(q);return new AssistantSearch.Result(List.of(new AssistantSearch.Hit("Server guide",URI.create("https://example.com/guide"),"Use available server commands.")),"",URI.create("https://www.google.com/search?q=test"));};
            AtomicReference<URI> opened=new AtomicReference<>();p.openWeb=opened::set;AtomicReference<String> copied=new AtomicReference<>();p.copy=copied::set;
            check(!p.installed("Assistant"),"optional app");
            p.home();tap(p,60,580,"App Store");p.render();p.scroll(-4);tap(p,281,553,"App Store");check(p.installed("Assistant"),"GET Assistant");tap(p,281,553,"Assistant");
            p.type("How should I start?");p.key(257,false,"");wait(p,()->!p.assistant.running);
            check(fake.turns==1,"first model turn");check(contexts.get()==0&&searched.get()==null,"no game or web without opt-in");
            check(fake.transcript.getLast().content().equals("How should I start?"),"explicit input only");
            tap(p,65,123,"Assistant");tap(p,175,123,"Assistant");
            p.type("How can I get back home?");p.key(257,false,"");wait(p,()->!p.assistant.running);
            check(fake.turns==2,"second model turn");check(contexts.get()==1,"context captured on explicit ask");
            check(searched.get().equals("How can I get back home?"),"web only typed query");
            check(fake.transcript.stream().anyMatch(m->m.role().equals("assistant")&&m.content().startsWith("Answer 1")),"conversation context retained");
            String newPrompt=fake.transcript.getLast().content();check(newPrompt.contains("Health: 9/20")&&newPrompt.contains("/home [name]")&&newPrompt.contains("Server guide"),"world, command and source context");
            check(!p.assistant.withWeb,"web opt-in resets per question");
            tap(p,140,521,"Assistant Sources");tap(p,150,205,"Assistant Sources");check(opened.get().equals(URI.create("https://example.com/guide")),"explicit clickable source");
            p.back();tap(p,290,123,"Assistant Commands");tap(p,100,106,"Assistant Commands");p.type("home");tap(p,190,183,"Assistant Commands");check(copied.get().equals("/home [name]"),"copy only command syntax");
            p.back();tap(p,305,54,"Assistant Models");tap(p,250,127,"Assistant Models");wait(p,()->!p.assistant.running);check(p.assistant.models.size()==2,"model detection");
            tap(p,290,193,"Assistant Models");check(p.assistant.mode.equals("Quality"),"performance mode selection");
            tap(p,180,400,"Assistant Models");check(p.assistant.configured.equals("tiny:latest"),"manual model chosen");
                        AtomicInteger bundleImports=new AtomicInteger();
            p.assistant.bundleBackend=new AssistantUI.BundleBackend(){
                public List<AssistantBundle.Bundled> list(){return List.of(new AssistantBundle.Bundled("tiny","assets/pocket/models/qwen2.5-0.5b.gguf","a".repeat(64),397807936L,"qwen2.5:0.5b"));}
                public String load(int port,AssistantBundle.Bundled choice,Path cache){bundleImports.incrementAndGet();return choice.modelName();}
            };
            tap(p,176,328,"Assistant Bundles");check(p.assistant.bundled.size()==1,"included models listed");
            tap(p,170,196,"Assistant Bundles");check(bundleImports.get()==0&&p.assistant.confirmBundle!=null,"bundle registration requires consent");
            tap(p,180,333,"Assistant Bundles");wait(p,()->p.page.equals("Assistant Models"));check(bundleImports.get()==1&&p.assistant.configured.equals("qwen2.5:0.5b"),"included model selected");
            Path modelDir=dir.resolve("models");Files.createDirectories(modelDir);Files.write(modelDir.resolve("example.gguf"),new byte[]{'G','G','U','F',0});
            tap(p,85,328,"Assistant Import");wait(p,()->!p.assistant.running);check(p.assistant.imports.size()==1,"local GGUF listed");
            tap(p,160,213,"Assistant Import");check(fake.imports==0&&p.assistant.confirmImport!=null,"import requires explicit confirmation");
            tap(p,170,329,"Assistant Import");wait(p,()->p.page.equals("Assistant Models"));check(fake.imports==1&&p.assistant.configured.equals("custom-test:latest"),"confirmed import selected");
            p.back();p.album.set("hide.Notes",false);tap(p,235,521,"Edit Note");check(p.get("notes.body").startsWith("Answer 2"),"explicit Notes draft");p.back();
            check(p.assistant.history.size()==4,"history held in phone session");p.home();p.open("Assistant");check(p.assistant.history.size()==4,"history reopens");
            tap(p,320,521,"Assistant Clear");tap(p,180,298,"Assistant");check(p.assistant.history.isEmpty(),"clear conversation");
            p.type("How many wooden planks are needed to craft a crafting table?");p.key(257,false,"");wait(p,()->!p.assistant.running);check(p.assistant.latest().contains("4 wooden planks")&&fake.turns==2,"exact factual recipe uses reliable local reference, not AI guesses");
            p.type("How do I make a pickaxe?");p.key(257,false,"");wait(p,()->!p.assistant.running);
            check(p.assistant.latest().contains("3 wooden planks")&&p.assistant.latest().contains("2 sticks")&&fake.turns==2,"basic pickaxe answer bypasses small model");
            p.type("What about iron?");p.key(257,false,"");wait(p,()->!p.assistant.running);
            check(p.assistant.latest().contains("3 iron ingots")&&fake.turns==2,"recipe followup uses correct material");
            p.type("What about netherite?");p.key(257,false,"");wait(p,()->!p.assistant.running);
            check(p.assistant.latest().contains("1 diamond pickaxe")&&p.assistant.latest().contains("smithing table, not a crafting table")&&fake.turns==2,"netherite is upgrade, not a fictional grid");
            p.type("How do I craft a fictional item?");p.key(257,false,"");wait(p,()->!p.assistant.running);
            check(p.assistant.latest().contains("don't have a verified exact vanilla recipe")&&fake.turns==2,"unknown recipe is not guessed");
            p.assistant.withGame=false;
            p.type("What commands do I have access to?");p.key(257,false,"");wait(p,()->!p.assistant.running);
            check(p.assistant.latest().contains("Turn on Game")&&fake.turns==2,"command question cannot invent access without opt-in");
            p.assistant.source=()->new AssistantWorld.Snapshot("Mode: survival",List.of("/help","/home","/home <name>","/tpa <player>","/msg <player> <message>"));
            p.assistant.withGame=true;
            p.type("What commands are available to me?");p.key(257,false,"");wait(p,()->!p.assistant.running);
            String available=p.assistant.latest();check(available.contains("/home")&&available.contains("/tpa")&&available.contains("/msg")&&!available.contains("/give")&&!available.contains("/gamemode")&&available.contains("not proof of permission")&&fake.turns==2,"multiplayer command list comes from actual fixture, not AI");
            p.assistant.source=()->new AssistantWorld.Snapshot("Mode: survival",List.of("/warp <name>"));
            p.type("What about /home?");p.key(257,false,"");wait(p,()->!p.assistant.running);
            check(p.assistant.latest().contains("did not advertise /home")&&!p.assistant.latest().contains("/home <name>")&&fake.turns==2,"new connection cannot leak stale command syntax");
            p.type("Which commands can I use?");p.key(257,false,"");wait(p,()->!p.assistant.running);
            check(p.assistant.latest().contains("/warp")&&!p.assistant.latest().contains("/home")&&fake.turns==2,"new connection only advertises its own roots");
            p.assistant.source=()->new AssistantWorld.Snapshot("No active Minecraft world.",List.of());
            p.type("What commands can I use?");p.key(257,false,"");wait(p,()->!p.assistant.running);
            check(p.assistant.latest().contains("No advertised command information")&&!p.assistant.latest().contains("/warp")&&fake.turns==2,"disconnected client cannot inherit old commands");
            check(AssistantUI.messages(List.of(new AssistantUI.Turn("user","Hi")),"",List.of(),List.of(),"Fast").getLast().content().equals("Hi"),"bounded input assembly");
        }
        System.out.println("Pocket Assistant UI PASS "+checks+" checks");
    }
}
