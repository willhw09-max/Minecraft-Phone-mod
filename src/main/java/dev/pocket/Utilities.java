package dev.pocket;

import java.util.*;
import java.util.List;
import java.util.concurrent.*;
import java.time.*;
import java.time.format.DateTimeFormatter;
import java.nio.file.*;
import java.io.*;
import javax.sound.sampled.*;
import net.minecraft.client.Minecraft;
import static dev.pocket.Display.*;

final class Utilities implements AutoCloseable {
    private static final List<String> actions=List.of("Camera","Messages","Maps","Game Center","Calendar","Voice Memos","Notification Center","Arcade","Compass","Clock","Wallet","AirDrop","Control Center","Toggle quiet","Toggle dark","Lock");
    private static final DateTimeFormatter TIME=DateTimeFormatter.ofPattern("HH:mm");
    private static final AudioFormat PCM=new AudioFormat(16000f,16,1,true,false);
    private int health,food,deaths,minutes;
    private float yaw;
    private double x,z,distance;
    private boolean known,alive;
    private Object level;
    private String scope="";
    private long next,played,scanAt,clockAt;
    private int fileTab,delay=1,editing=-1,selection;
    private Path memo;
    private List<Path> memos=List.of();
    private boolean loaded,confirmDelete;
    private byte[] sample;
    private volatile boolean recording;
    private volatile TargetDataLine line;
    private volatile int serial,amount;
    private final Queue<Runnable> replies=new ConcurrentLinkedQueue<>();
    private final ExecutorService io=Executors.newSingleThreadExecutor(Thread.ofVirtual().factory());
    private Path memoDir;
    void world(Phone p,Minecraft mc){
        if(mc.player==null||mc.level==null){level=null;known=false;return;}
        var player=mc.player;
        long now=System.currentTimeMillis();
        if(level!=mc.level){
            level=mc.level;scope=MapsWorld.scope(mc,mc.level);known=false;clockAt=now;
            if(next==0){deaths=p.number("health.deaths",0);distance=p.number("health.blocks",0);minutes=p.number("health.minutes",0);}
            next=now+30000;
        }
        double a=player.getX(),b=player.getZ();
        if(known){
            double step=Math.hypot(a-x,b-z);if(step<12&&alive&&player.isAlive())distance+=step;
            if(alive&&!player.isAlive())deaths++;
            played+=Math.clamp(now-clockAt,0,250);if(played>=60000){minutes++;played-=60000;}
        }
        alive=player.isAlive();known=true;clockAt=now;
        x=a;z=b;yaw=player.getYRot();health=Math.round(player.getHealth());food=player.getFoodData().getFoodLevel();
        if(now>=next){persist(p);next=now+30000;}
    }
    private void persist(Phone p){
        if(next==0)return;
        if(p.number("health.blocks",0)!=(int)distance)p.album.set("health.blocks",(int)distance);
        if(p.number("health.deaths",0)!=deaths)p.album.set("health.deaths",deaths);
        if(p.number("health.minutes",0)!=minutes)p.album.set("health.minutes",minutes);
    }
    boolean recording(){return recording;}
    void leave(Phone p,String name){
        if(p.page.equals("Voice Memos")){cancel();memo=null;sample=null;confirmDelete=false;}
        if(p.page.equals("Shortcuts"))editing=-1;
    }
    boolean back(Phone p){
        if(p.page.equals("Voice Memos")){
            if(recording){cancel();return true;}
            if(confirmDelete){confirmDelete=false;return true;}
            if(memo!=null){memo=null;sample=null;return true;}
        }
        if(p.page.equals("Shortcuts")&&editing>=0){editing=-1;p.scroll=0;return true;}
        return false;
    }
    void suspend(Phone p){cancel();persist(p);}
    void tick(Phone p,boolean focus){
        if(recording&&(!focus||p.alarm||p.calling()||p.net.recording||!p.page.equals("Voice Memos")))cancel();
        for(int i=0;i<4;i++){Runnable work=replies.poll();if(work==null)break;work.run();}
        if(!loaded&&(p.page.equals("Voice Memos")||p.page.equals("Files"))){memoDir=p.album.dir.resolve("memos");list();}
        if(p.now>=scanAt){
            scanAt=p.now+1000;
            for(int i=0;i<16;i++){
                long when=event(p,i);
                if(when>0&&when<=p.now&&!p.album.yes("event.seen"+i)){
                    p.album.set("event.seen"+i,true);
                    p.notify("","Calendar reminder","Calendar");if(!p.quiet())p.ping(4);break;
                }
            }
        }
    }
    private void list(){
        loaded=true;
        io.submit(()->{
            try{
                Files.createDirectories(memoDir);
                if(Files.isSymbolicLink(memoDir))throw new IOException();
                try(var stream=Files.list(memoDir)){
                    var found=stream.filter(f->Files.isRegularFile(f,LinkOption.NOFOLLOW_LINKS)&&f.getFileName().toString().matches("[0-9]{13}-[a-f0-9-]{36}[.]pcm"))
                            .sorted(Comparator.reverseOrder()).limit(200).toList();
                    replies.add(()->memos=found);
                }
            }catch(IOException ex){replies.add(()->memos=List.of());}
        });
    }
    private void cancel(){
        if(!recording)return;
        serial++;recording=false;var old=line;
        if(old!=null)Thread.startVirtualThread(old::close);
    }
    private void begin(Phone p){
        if(recording||p.net.recording||p.calling()||p.recorder.active()||!p.focused){p.info("Finish calls and recordings first");return;}
        int id=++serial;amount=0;recording=true;
        Thread.ofPlatform().daemon().name("Pocket Memo").start(()->{
            try(var input=AudioSystem.getTargetDataLine(PCM);var data=new ByteArrayOutputStream()){
                if(id!=serial||!recording)return;
                line=input;input.open(PCM,6400);
                if(id!=serial||!recording)return;input.start();
                byte[] frame=new byte[640];
                while(recording&&id==serial&&data.size()<576000){
                    int read=input.read(frame,0,frame.length);
                    if(read<=0)break;data.write(frame,0,read);amount=data.size();
                }
                if(id==serial&&data.size()>0){
                    byte[] bytes=data.toByteArray();
                    io.submit(()->save(p,bytes));
                }
            }catch(Exception ex){if(id==serial)replies.add(()->p.info("Microphone unavailable"));}
            finally{if(id==serial){recording=false;line=null;}}
        });
    }
    void save(Phone p,byte[] data){
        if(data==null||data.length<2||data.length>600000||data.length%2!=0)return;
        try{
            Path dir=p.album.dir.resolve("memos");Files.createDirectories(dir);
            if(Files.isSymbolicLink(dir))throw new IOException();
            Files.write(dir.resolve(System.currentTimeMillis()+"-"+UUID.randomUUID()+".pcm"),data,StandardOpenOption.CREATE_NEW);
            replies.add(()->{loaded=false;p.info("Memo saved");});
        }catch(IOException e){replies.add(()->p.info("Could not save memo"));}
    }
    void openMemo(Phone p,Path path){
        if(!memos.contains(path))return;
        p.open("Voice Memos");memo=path;sample=null;confirmDelete=false;p.scroll=0;
        io.submit(()->{
            try(var in=Files.newInputStream(Album.checkedMedia(p.album.dir,"memos",path,".pcm"),LinkOption.NOFOLLOW_LINKS)){
                byte[] bytes=in.readNBytes(600001);if(bytes.length<2||bytes.length>600000||bytes.length%2!=0)throw new IOException();
                replies.add(()->{if(path.equals(memo))sample=bytes;});
            }catch(IOException e){replies.add(()->{memo=null;p.info("Memo unavailable");});}
        });
    }
    private void voice(Phone p){
        p.title("Voice Memos");
        if(memo==null){
            p.button(recording?"Stop & save   "+amount/32000+" s":"Record memo",18,100,324,46,RED,()->{if(recording)recording=false;else begin(p);});
            p.mid("Uses your mic · 18 seconds max · Back cancels",180,172,13,p.sub);
            if(recording){p.mid("Recording",180,280,-24,RED);p.mid(amount/32000+" / 18 sec",180,330,16,p.ink);return;}
            int y=202-p.scroll;
            for(var m:memos){if(y>=190&&y<560)p.row(y,"Memo",memoLabel(m),()->openMemo(p,m));y+=54;}
            p.limit=Math.max(0,y+p.scroll-575);
            if(memos.isEmpty())p.mid("No voice memos yet",180,319,16,p.sub);return;
        }
        Path f=memo;byte[] b=sample;
        if(b==null){p.mid("Opening…",180,250,16,p.sub);return;}
        p.mid(memoLabel(f),180,112,-19,p.ink);
        for(int i=0;i<79;i++){int h=2+Math.abs((int)b[Math.min(b.length-1,(int)((long)i*b.length/79)|1)])/3;p.rect(23+i*4,181-h,3,2*h,2,RED);}
        p.button("Play",17,243,156,44,BLUE,()->p.net.play(b));
        p.button(confirmDelete?"Delete now":"Delete",184,243,158,44,RED,()->{
            if(!confirmDelete){confirmDelete=true;return;}
            memo=null;sample=null;
            io.submit(()->{try{Files.delete(Album.checkedMedia(p.album.dir,"memos",f,".pcm"));replies.add(()->loaded=false);}
                catch(IOException ex){replies.add(()->p.info("Could not delete memo"));}});
        });
        p.text("Send voice message",20,322,-18,p.ink);int y=354-p.scroll;
        for(String to:p.net.contacts){if(y>=340&&y<553)p.row(y,to,"Send",()->p.info(p.net.sendMemo(to,b)?"Sent to relay":"Connect first"));y+=54;}
        p.limit=Math.max(0,y+p.scroll-560);
    }
    static String memoLabel(Path p){
        return Instant.ofEpochMilli(Long.parseLong(p.getFileName().toString().substring(0,13))).atZone(ZoneId.systemDefault()).format(DateTimeFormatter.ofPattern("MMM d, HH:mm:ss"));
    }
    private void files(Phone p){
        p.title("Files");String[] tabs={"Photos","Videos","Memos","Notes"};
        for(int i=0;i<4;i++){int n=i;p.button(tabs[i],13+i*84,99,79,35,i==fileTab?BLUE:0x76798a,()->{fileTab=n;p.scroll=0;});}
        int y=157-p.scroll;
        List<?> items=fileTab==0?p.album.pics:fileTab==1?p.recorder.clips():fileTab==2?memos:List.of("Notes");
        int count=0;
        for(Object item:items){
            count++;
            if(y>=148&&y<566){
                if(item instanceof java.awt.image.BufferedImage image){
                    p.row(y,"               Photo "+count,image.getWidth()+" × "+image.getHeight(),()->{if(p.album.pics.contains(image)){p.photo=image;p.photoOrigin="";p.open("Photo");}});
                    p.cover(image,23,y+4,44,38,8);
                }else if(item instanceof Path file){
                    if(fileTab==1)p.row(y,"Video "+count,"Play",()->{if(p.recorder.clips().contains(file)){p.open("Video");p.videoPlayer.open(file);}});
                    else p.row(y,"Voice memo",memoLabel(file),()->openMemo(p,file));
                }else p.row(y,"Notes","Browse",()->p.open("Notes"));
            }
            y+=52;
        }
        p.limit=Math.max(0,y+p.scroll-570);if(items.isEmpty())p.mid("No files here yet",180,320,16,p.sub);
    }
    private void compass(Phone p){
        p.title("Compass");int degrees=Math.floorMod(Math.round(yaw)+180,360);
        p.mid(degrees+"°    "+new String[]{"N","NE","E","SE","S","SW","W","NW","N"}[(degrees+22)/45],180,120,-31,p.ink);
        p.dot(180,292,138,0x152438);
        for(int i=0;i<72;i++){
            double a=Math.toRadians(5*i-degrees);
            int px=180+(int)(121*Math.sin(a)),py=292-(int)(121*Math.cos(a));
            p.dot(px,py,i%9==0?3:1,i==0?RED:WHITE);
            if(i%18==0)p.mid("NESW".substring(i/18,i/18+1),180+(int)(97*Math.sin(a)),292-(int)(97*Math.cos(a)),-20,i==0?RED:WHITE);
        }
        p.rect(178,213,4,79,4,0xffb834);p.dot(180,292,8,WHITE);
        var dest=p.maps.destination;String hint="Choose a waypoint in Maps";
        if(known&&dest!=null&&scope.equals(p.maps.loadedKey)){
            double angle=Math.atan2(dest.x()+.5-x,z-dest.z()-.5)-Math.toRadians(degrees);
            p.dot(180+(int)(69*Math.sin(angle)),292-(int)(69*Math.cos(angle)),9,0x44eda4);
            hint="Green marker   ·   "+Math.round(MapsUI.distance(x,z,dest))+" blocks";
        }
        p.mid(p.location.get(),180,466,-18,p.ink);p.mid(hint,180,508,15,p.sub);
        p.button("Open Maps",32,551,296,44,BLUE,()->p.open("Maps"));
    }
    private void health(Phone p){
        p.title("Health");p.rect(16,93,328,142,22,0x932147);p.text("DISTANCE TRAVELLED",36,126,-15,0xffcfe2);
        p.text((long)distance+" blocks",36,179,-29,WHITE);
        String[] headings={"Health","Food","Deaths","Time in worlds","Milestones"};
        String[] values={health+" HP",food+" / 20",""+deaths,minutes+" min",((distance>=1000?1:0)+(minutes>=60?1:0)+(distance>=10000?1:0))+" / 3"};
        for(int i=0;i<5;i++){p.rect(16,257+i*55,328,49,14,p.tile);p.text(headings[i],32,281+i*55,16,p.ink);p.right(values[i],326,281+i*55,-16,p.accent);}
        p.mid("Walk 1k and 10k blocks · Play for an hour",180,554,13,p.sub);p.mid("Tracked locally since installing Pocket 1.9",180,581,13,p.sub);
    }
    private long event(Phone p,int i){try{return Long.parseLong(p.album.get("event.when"+i,"0"));}catch(NumberFormatException e){return 0;}}
    boolean schedule(Phone p,String title,long when){
        if(title.isBlank()||when<=p.now)return false;
        for(int i=0;i<16;i++)if(event(p,i)<=0){
            p.album.set("event.title"+i,title.strip());p.album.set("event.seen"+i,false);p.album.set("event.when"+i,when);return true;
        }
        return false;
    }
    private void calendar(Phone p){
        p.title("Calendar");p.mid(LocalDate.now().format(Phone.DATE),180,109,-20,p.ink);
        p.field("event","Reminder title",17,143,326);
        int[] times={1,5,15,30,60,180,720,1440,10080};int min=times[delay];
        p.row(200,"Remind me in",min>=1440?min/1440+" days":min>=60?min/60+" h":min+" min",()->delay=(delay+1)%times.length);
        p.button("Add reminder",17,260,326,42,BLUE,()->{
            if(schedule(p,p.get("event"),p.now+times[delay]*60000L)){p.inputs.remove("event");p.input="";p.info("Reminder scheduled");}
            else p.info("Enter a title or clear an old reminder");
        });
        int y=342-p.scroll;var slots=new ArrayList<Integer>();
        for(int i=0;i<16;i++)if(event(p,i)>0)slots.add(i);slots.sort(Comparator.comparingLong(i->event(p,i)));
        for(int i:slots){
            if(y>=325&&y<555){
                long when=event(p,i);p.rect(15,y,330,56,14,p.tile);p.text(p.fit(p.album.get("event.title"+i,""),246,-16),31,y+18,-16,p.ink);
                p.text(Instant.ofEpochMilli(when).atZone(ZoneId.systemDefault()).format(DateTimeFormatter.ofPattern("EEE, MMM d  HH:mm")),31,y+40,14,when<=p.now?RED:p.sub);
                p.mid("×",312,y+28,-22,RED);p.hit(284,y,60,56,()->{p.album.set("event.when"+i,0);p.album.set("event.title"+i,"");});
            }y+=63;
        }
        p.limit=Math.max(0,y+p.scroll-561);
    }
    private void shortcuts(Phone p){
        p.title("Shortcuts");
        if(editing>=0){
            int i=editing;int y=98-p.scroll;
            for(String a:actions){if(y>=82&&y<558)p.row(y,a,"Set",()->{p.album.set("shortcut."+i,a);editing=-1;p.scroll=0;});y+=52;}p.limit=Math.max(0,y+p.scroll-570);return;
        }
        for(int i=0;i<8;i++){
            int n=i;String a=p.album.get("shortcut."+i,actions.get(i));if(!actions.contains(a))continue;
            int x=15+(i%2)*170,y=100+i/2*122;
            p.rect(x,y,160,107,18,new int[]{0x364bb0,0x9145b8,0x196764,0xbb4b43}[i%4]);p.text(p.fit(a,143,-16),x+10,y+32,-16,WHITE);
            p.text("Run",x+12,y+81,-14,WHITE);p.right("Edit",x+146,y+81,-14,WHITE);
            p.hit(x,y,160,107,()->{switch(a){case "Toggle quiet"->p.album.set("quiet",!p.quiet());case "Toggle dark"->p.album.set("dark",!p.dark);case "Lock"->p.lock();default->p.open(a);}});
            p.hit(x+84,y+61,76,46,()->{editing=n;p.scroll=0;});
        }
    }
    void draw(Phone p){
        switch(p.page){case "Voice Memos"->voice(p);case "Health"->health(p);case "Compass"->compass(p);case "Calendar"->calendar(p);case "Files"->files(p);case "Shortcuts"->shortcuts(p);}
    }
    @Override public void close(){cancel();io.shutdown();}
}