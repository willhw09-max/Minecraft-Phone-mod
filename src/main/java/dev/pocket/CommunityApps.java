package dev.pocket;

import com.google.gson.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;
import static dev.pocket.Display.*;

/** Local, declarative apps only. No plugin class loader, scripts, commands or external actions. */
final class CommunityApps {
    static final int MAX=32768;
    static final Gson JSON=new GsonBuilder().setStrictness(Strictness.STRICT).create();
    record Block(String id,String type,String label,String value) {}
    record App(int format,String id,String name,String author,String color,String icon,List<Block> blocks){
        String key(){return "@"+id;}
        int rgb(){return Integer.parseInt(color.substring(1),16);}
    }
    record Catalog(Map<String,App> apps,int skipped){}
    private final Path apps,mods;
    private final Queue<Runnable> replies=new ConcurrentLinkedQueue<>();
    private long next;
    private boolean scanning,working;
    private Catalog catalog=new Catalog(Map.of(),0);
    private final Map<String,String> transientValues=new HashMap<>();
    CommunityApps(Path root){
        apps=root.resolve("apps");
        mods=root.endsWith("pocket")?root.toAbsolutePath().resolveSibling("mods"):null;
    }
    static boolean clean(String s,int max){
        return s!=null&&!s.isBlank()&&s.length()<=max&&s.codePoints().noneMatch(c->Character.isISOControl(c)||
            c>=0xd800&&c<=0xdfff||c>=0x202a&&c<=0x202e||c>=0x2066&&c<=0x2069);
    }
    static void require(boolean ok){if(!ok)throw new IllegalArgumentException("Invalid Pocket app");}
    static App parse(byte[] bytes){
        require(bytes.length<=MAX);
        App a=JSON.fromJson(new String(bytes,StandardCharsets.UTF_8),App.class);
        require(a!=null&&a.format==1&&clean(a.id,40)&&a.id.matches("[a-z][a-z0-9_-]{1,39}")&&
            clean(a.name,24)&&clean(a.author,24)&&clean(a.icon,3)&&a.icon.matches("[A-Za-z0-9]{1,3}")&&
            clean(a.color,7)&&a.color.matches("#[0-9a-fA-F]{6}")&&a.blocks!=null&&a.blocks.size()>=1&&a.blocks.size()<=32);
        Set<String> ids=new HashSet<>();
        for(Block b:a.blocks){
            require(b!=null&&clean(b.id,24)&&b.id.matches("[a-z][a-z0-9_-]*")&&ids.add(b.id)&&clean(b.label,48)&&clean(b.type,12));
            switch(b.type){
                case "text","card" -> require(clean(b.value,180));
                case "goal","dice" -> require(clean(b.value,5)&&b.value.matches("[1-9][0-9]{0,4}"));
                case "check","counter","note" -> require(b.value==null||b.value.isEmpty());
                default -> require(false);
            }
        }
        return a;
    }
    static byte[] read(Path f)throws IOException{
        require(f.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(".pocketapp")&&Files.isRegularFile(f,LinkOption.NOFOLLOW_LINKS));
        try(var input=Files.newInputStream(f,LinkOption.NOFOLLOW_LINKS)){return input.readNBytes(MAX+1);}
    }
    private void prepare()throws IOException{
        Files.createDirectories(apps);
        if(!Files.isDirectory(apps,LinkOption.NOFOLLOW_LINKS)||!apps.toRealPath().equals(apps.getParent().toRealPath().resolve("apps")))throw new IOException();
    }
    private Catalog scan(){
        var found=new LinkedHashMap<String,App>();int skipped=0;
        try{prepare();}catch(IOException e){skipped++;}
        for(Path dir:new Path[]{apps,mods}){
            if(dir==null||!Files.isDirectory(dir,LinkOption.NOFOLLOW_LINKS))continue;
            try(var paths=Files.list(dir)){
                var files=paths.filter(f->f.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(".pocketapp")).sorted().limit(65).toList();
                int n=0;
                for(Path f:files){
                    if(++n>64||found.size()>=64){skipped++;break;}
                    try{
                        App a=parse(read(f));
                        if(found.putIfAbsent(a.key(),a)!=null)skipped++;
                    }catch(IOException|RuntimeException ex){skipped++;}
                }
            }catch(IOException|RuntimeException ex){skipped++;}
        }
        return new Catalog(Collections.unmodifiableMap(found),skipped);
    }
    void refresh(){next=0;}
    void tick(Phone p){
        for(Runnable r;(r=replies.poll())!=null;)r.run();
        if(scanning||p.now<next)return;
        next=p.now+(p.page.equals("App Store")||p.page.equals("My Apps")?1600:6000);
        scanning=true;
        p.album.io.execute(()->{
            Catalog fresh=scan();
            replies.add(()->{
                scanning=false;
                if(!catalog.equals(fresh)){
                    catalog=fresh;p.ready=false;
                    if(p.page.startsWith("@")&&!keys().contains(p.page))p.home();
                }
            });
        });
    }
    Set<String> keys(){return catalog.apps.keySet();}
    String label(String key){App a=catalog.apps.get(key);return a==null?key:a.name;}
    static int contrast(int rgb){return ((rgb>>16)*299+((rgb>>8)&255)*587+(rgb&255)*114)>148000?BLACK:WHITE;}
    boolean icon(Phone p,String key,int x,int y,int size){
        App a=catalog.apps.get(key);if(a==null)return false;
        p.rect(x-size/2,y-size/2,size,size,size/4,a.rgb());
        p.mid(a.icon,x,y,-Math.max(6,size/(a.icon.length()==3?3:2)),contrast(a.rgb()));
        return true;
    }
    void drop(Phone p,List<Path> files){
        if(working||files.size()!=1){p.info("Drop one .pocketapp at a time");return;}
        Path source=files.getFirst();working=true;
        p.album.io.execute(()->{
            String message;
            try{
                byte[] data=read(source);App a=parse(data);prepare();
                Path dest=apps.resolve(a.id+".pocketapp");
                if(scan().apps.containsKey(a.key()))message="ID in use. Replace the original file.";
                else{Files.write(dest,data,StandardOpenOption.CREATE_NEW);message="Added "+a.name+" · tap GET";}
            }catch(Exception ex){message="Cannot add this .pocketapp";}
            String result=message;
            replies.add(()->{working=false;refresh();p.info(result);});
        });
    }
    void local(Phone p,boolean builder){
        if(!builder){p.folders.request(PocketFolders.Folder.APPS);return;}
        if(working)return;
        working=true;
        p.album.io.execute(()->{
            String message="";
            try{
                prepare();Path target=apps;
                if(builder){
                    try(var in=CommunityApps.class.getResourceAsStream("/assets/pocket/Pocket-Builder.html")){
                        if(in==null)throw new IOException();
                        target=Files.createTempFile("Pocket-Builder-",".html");
                        Files.write(target,in.readAllBytes());target.toFile().deleteOnExit();
                    }
                }
                if(!BrowserLinks.openLocal(target))throw new IOException();
            }catch(Exception|LinkageError e){message=builder?"Open Pocket-Builder.html manually":"Open pocket/apps in your profile";}
            String result=message;
            replies.add(()->{working=false;if(!result.isEmpty())p.info(result);});
        });
    }
    void store(Phone p){
        p.title("My Apps");
        p.button("Builder",17,91,153,40,BLUE,()->local(p,true));
        p.button("Apps folder",186,91,157,40,0x48546b,()->local(p,false));
        p.mid("Drop one .pocketapp onto this screen",180,154,15,p.ink);
        p.mid(catalog.skipped>0?catalog.skipped+" skipped · check files and duplicate IDs":"Also reads pocket/apps and mods",180,176,13,catalog.skipped>0?RED:p.sub);
        if(keys().isEmpty()){
            p.mid("Build your first app",180,294,-21,p.ink);
            p.mid("Open Builder, pick a template and export.",180,331,15,p.sub);
            p.mid("Drop the file here, then tap GET.",180,355,15,p.sub);
        }
        int y=200-p.scroll;
        for(App a:catalog.apps.values()){
            String k=a.key();
            if(y>=190&&y<=550){
                p.rect(14,y,332,62,14,p.tile);icon(p,k,48,y+31,44);
                p.text(p.fit(a.name,156,-15),81,y+21,-15,p.ink);
                p.text(p.fit(a.author+" · "+a.id,156,12),81,y+43,12,p.sub);
                boolean has=p.installed(k);
                p.button(has?"OPEN":"GET",246,y+14,65,34,BLUE,()->{
                    if(has)p.open(k);else{p.album.set("hide."+k,false);p.info(a.name+" installed");}
                });
                if(has){p.mid("−",329,y+31,-20,RED);p.hit(313,y+7,32,48,()->p.album.set("hide."+k,true));}
            }
            y+=69;
        }
        p.limit=Math.max(0,y+p.scroll-603);p.scroll=Math.min(p.scroll,p.limit);
    }
    private List<String> lines(Phone p,String s){
        var list=new ArrayList<String>();
        while(!s.isEmpty()){
            int cut=0,space=0;
            while(cut<s.length()){
                int end=EmojiArt.next(s,cut);
                if(cut>0&&p.width(s.substring(0,end),15)>288)break;
                if(s.charAt(cut)==' ')space=cut;
                cut=end;
            }
            if(cut<s.length()&&space>0)cut=space;
            list.add(s.substring(0,cut));s=s.substring(cut).stripLeading();
        }
        return list;
    }
    void draw(Phone p){
        App a=catalog.apps.get(p.page);
        if(a==null||!p.installed(p.page)){p.title("Unavailable");return;}
        p.title(p.fit(a.name,183,-19));icon(p,p.page,318,54,35);
        p.mid(p.fit("Local app  /  "+a.author,310,13),180,90,13,p.sub);
        var clip=p.g.getClip();p.g.clipRect(0,108,360,502);
        int y=112-p.scroll;
        for(Block b:a.blocks){
            String key="custom."+a.id+"."+b.type+"."+b.id;
            boolean card=b.type.equals("card"),revealed=transientValues.containsKey(key);
            var body=b.type.equals("text")||card&&revealed?lines(p,b.value):List.<String>of();
            int h=switch(b.type){case "text","card"->54+body.size()*20;case "note"->90;case "check"->56;default->86;};
            if(y>=610||y+h<=108){y+=h+10;continue;}
            int top=y;
            p.rect(15,y,330,h,15,p.tile);
            p.text(p.fit(b.label,card?201:b.type.equals("check")?239:294,-16),31,y+25,-16,p.ink);
            int start=p.hits.size();
            switch(b.type){
                case "card","text" -> {
                    if(card)p.button(revealed?"Hide":"Reveal",241,y+10,89,32,BLUE,()->{
                        if(revealed)transientValues.remove(key);else transientValues.put(key,"yes");});
                    for(int i=0;i<body.size();i++)p.text(body.get(i),31,y+51+i*20,15,p.sub);
                }
                case "check" -> {
                    boolean on=p.album.yes(key);
                    p.dot(311,y+28,16,on?0x158753:p.line);
                    if(on)p.mid("✓",311,y+28,-19,WHITE);
                    p.hit(15,y,330,h,()->p.album.set(key,!on));
                }
                case "note" -> {
                    p.inputs.putIfAbsent(key,p.album.get(key,""));
                    p.field(key,"Type here",28,y+38,227);
                    p.button("Save",262,y+40,71,37,BLUE,()->{p.album.set(key,p.get(key));p.input="";p.info("Saved on this phone");});
                }
                case "dice" -> {
                    p.text(transientValues.getOrDefault(key,"—"),31,y+60,-22,p.ink);
                    p.button("Roll d"+b.value,193,y+41,137,34,BLUE,()->transientValues.put(key,""+ThreadLocalRandom.current().nextInt(1,Integer.parseInt(b.value)+1)));
                }
                default -> {
                    boolean goal=b.type.equals("goal");int cap=goal?Integer.parseInt(b.value):99999;
                    int n=Math.clamp(p.number(key,0),0,cap);
                    p.text(n+(goal?" / "+cap:""),31,y+58,-18,p.ink);
                    p.button("−",190,y+40,44,34,0x525d76,()->p.album.set(key,Math.max(0,n-1)));
                    p.button("+",239,y+40,44,34,BLUE,()->p.album.set(key,Math.min(cap,n+1)));
                    p.button("0",288,y+40,44,34,0x525d76,()->p.album.set(key,0));
                    if(goal){p.rect(31,y+75,142,5,3,p.line);p.rect(31,y+75,142*n/cap,5,3,a.rgb());}
                }
            }
            for(int i=start;i<p.hits.size();i++){
                var hit=p.hits.get(i);hit.box().setBounds(hit.box().intersection(new java.awt.Rectangle(0,108,360,502)));
            }
            y=top+h+10;
        }
        p.g.setClip(clip);
        p.limit=Math.max(0,y+p.scroll-607);p.scroll=Math.min(p.limit,p.scroll);
    }
}
