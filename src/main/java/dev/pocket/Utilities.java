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
    private final long[] chimedAt=new long[16];
    private boolean lastScanLocked;
    private int fileTab,delay=1,editing=-1,deleteEvent=-1;
    private long deleteBefore;
    private Path memo;
    private String memoPeer="";
    private Object memoBinding;
    private List<Path> memos=List.of();
    private boolean loaded,confirmDelete;
    private byte[] sample;
    private volatile boolean recording;
    private volatile TargetDataLine line;
    private volatile int serial,amount;
    private final Queue<Runnable> replies=new ConcurrentLinkedQueue<>();
    private final ExecutorService io=Executors.newSingleThreadExecutor(Thread.ofVirtual().factory());
    private Path memoDir;
    void leftWorld(){level=null;known=false;scope="";}
    void world(Phone p,Minecraft mc){
        if(mc.player==null||mc.level==null){leftWorld();return;}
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
        if(p.page.equals("Voice Memos")){cancel();clearRecipient();memo=null;sample=null;confirmDelete=false;}
        if(p.page.equals("Shortcuts"))editing=-1;
        if(p.page.equals("Calendar"))deleteEvent=-1;
    }
    boolean back(Phone p){
        if(p.page.equals("Voice Memos")){
            if(recording){cancel();return true;}
            if(!memoPeer.isEmpty()){clearRecipient();return true;}
            if(confirmDelete){confirmDelete=false;return true;}
            if(memo!=null){memo=null;sample=null;return true;}
        }
        if(p.page.equals("Shortcuts")&&editing>=0){editing=-1;p.scroll=0;return true;}
        return false;
    }
    private void clearRecipient(){memoPeer="";memoBinding=null;}
    void suspend(Phone p){cancel();clearRecipient();persist(p);}
    void tick(Phone p,boolean focus){
        if(!memoPeer.isEmpty()&&(!focus||p.alarm||p.net.incoming||!p.net.cloudMode||
            !p.net.mediaReady(memoPeer)||memoBinding!=p.net.mediaBinding(memoPeer)))clearRecipient();
        if(recording&&(!focus||p.alarm||p.calling()||p.net.recording||!p.page.equals("Voice Memos")))cancel();
        for(int i=0;i<4;i++){Runnable work=replies.poll();if(work==null)break;work.run();}
        if(!loaded&&(p.page.equals("Voice Memos")||p.page.equals("Files"))){memoDir=p.album.dir.resolve("memos");list();}
    }
    void reminders(Phone p){
        boolean locked=p.shell.guarded(p);
        if(p.alarm||p.net.incoming||p.links.visible()||p.now<p.noteUntil)return;
        if(locked==lastScanLocked&&p.now<scanAt)return;
        lastScanLocked=locked;scanAt=p.now+1000;
        for(int i=0;i<chimedAt.length;i++){
            long when=event(p,i);
            if(when<=0||when>p.now||p.album.yes("event.seen"+i))continue;
            // Chime once while locked. The visual reminder stays pending until it can be shown.
            if(locked&&chimedAt[i]==when)continue;
            if(!p.quiet()&&p.volume>0&&chimedAt[i]!=when){p.ping(4);chimedAt[i]=when;}
            if(!locked){
                p.notify("","Calendar reminder","Calendar");
                p.album.set("event.seen"+i,true);
            }
            break;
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
        p.open("Voice Memos");clearRecipient();memo=path;sample=null;confirmDelete=false;p.scroll=0;
        io.submit(()->{
            try(var in=Files.newInputStream(Album.checkedMedia(p.album.dir,"memos",path,".pcm"),LinkOption.NOFOLLOW_LINKS)){
                byte[] bytes=in.readNBytes(600001);if(bytes.length<2||bytes.length>600000||bytes.length%2!=0)throw new IOException();
                replies.add(()->{if(path.equals(memo))sample=bytes;});
            }catch(IOException e){replies.add(()->{memo=null;p.info("Memo unavailable");});}
        });
    }
    private void voice(Phone p){
        if(memo==null){
            AppPanel.title(p,"Voice Memos");
            if(recording){
                p.limit=p.scroll=0;
                p.rect(16,147,328,198,20,p.tile);
                p.dot(134,188,5,RED);p.text("Recording",148,188,-16,p.ink);
                p.mid("0:%02d".formatted(Math.min(18,amount/32000)),180,242,-43,p.ink);
                AppPanel.progress(p,37,288,286,amount/576000.0,RED);
                p.mid("18 seconds maximum",180,317,14,p.sub);
                p.button("Stop & save",45,381,270,48,0xd42c38,()->recording=false);
                AppPanel.action(p,"Cancel",45,443,270,p.sub,this::cancel);
                return;
            }
            if(memos.isEmpty()){
                AppPanel.empty(p,"Voice Memos",264,"No recordings yet","Tap Record memo to use your microphone.","Each memo can be up to 18 seconds.");
            }else{
                p.text(memos.size()==1?"1 recording":memos.size()+" recordings",19,134,-15,p.sub);
                p.right("On this device",339,134,14,p.sub);
            }
            AppPanel.group(p,157,489,memos.size(),59,(i,y)->{
                Path recordingPath=memos.get(i);
                if(i>0)p.rect(68,y,276,1,0,p.line);
                for(int k=0;k<5;k++){
                    int h=switch(k){case 0->8;case 1->17;case 2->25;case 3->15;default->6;};
                    p.rect(31+5*k,y+29-h/2,3,h,2,RED);
                }
                p.text("Memo "+(memos.size()-i),68,y+20,-16,p.ink);
                p.text(memoLabel(recordingPath),68,y+41,14,p.sub);
                AppPanel.chevron(p,325,y+29);
                AppPanel.tap(p,16,y,328,59,157,489,()->openMemo(p,recordingPath));
            });
            p.button("Record memo",36,513,288,49,0xd42c38,()->begin(p));
            p.mid(memos.isEmpty()?"Back cancels a recording.":"Microphone on while recording  ·  18 sec max",180,588,14,p.sub);
            return;
        }
        p.title("Voice Memos");
        Path f=memo;byte[] b=sample;
        if(b==null){p.mid("Opening…",180,250,16,p.sub);return;}
        p.mid(memoLabel(f),180,112,-19,p.ink);
        for(int i=0;i<79;i++){int h=2+Math.abs((int)b[Math.min(b.length-1,(int)((long)i*b.length/79)|1)])/3;p.rect(23+i*4,181-h,3,2*h,2,RED);}
        p.button("Play",17,243,156,44,BLUE,()->p.net.play(b));
        p.button(confirmDelete?"Delete now":"Delete",184,243,158,44,RED,()->{
            clearRecipient();
            if(!confirmDelete){confirmDelete=true;return;}
            memo=null;sample=null;
            io.submit(()->{try{Files.delete(Album.checkedMedia(p.album.dir,"memos",f,".pcm"));replies.add(()->loaded=false);}
                catch(IOException ex){replies.add(()->p.info("Could not delete memo"));}});
        });
        if(!memoPeer.isEmpty()){
            p.limit=p.scroll=0;
            String to=memoPeer;
            p.mid(p.fit("Send to "+p.displayPeer(to)+"?",312,-20),180,352,-20,p.ink);
            p.mid("This recording will appear in Messages.",180,388,15,p.sub);
            p.button("Send recording",37,431,286,46,BLUE,()->{
                boolean sent;
                synchronized(p.net){
                    sent=f.equals(memo)&&sample==b&&to.equals(memoPeer)&&p.net.cloudMode&&
                        memoBinding!=null&&memoBinding==p.net.mediaBinding(to)&&p.net.sendMemo(to,b);
                }
                clearRecipient();p.info(sent?"Sending recording…":"Recording not sent");
            });
            AppPanel.action(p,"Cancel",37,491,286,p.sub,this::clearRecipient);
            return;
        }
        List<String> contacts=p.net.contacts.stream().filter(to->!p.net.blocked.contains(to)&&(!p.net.cloudMode||Circle.online(p,to))).sorted().toList();
        if(!p.net.online||contacts.isEmpty()){
            p.limit=p.scroll=0;
            p.mid("Saved on this phone",180,338,-18,p.ink);
            p.mid(p.net.online?Circle.emptyHint(p):"Connect to Pocket Cloud to share it.",180,373,15,p.sub);
            AppPanel.action(p,p.net.online?"Open Contacts":"Wi-Fi settings",40,418,280,p.accent,()->p.open(p.net.online?"Contacts":"Wi-Fi"));
            return;
        }
        p.text("Send voice message",20,322,-18,p.ink);
        AppPanel.group(p,351,605,contacts.size(),52,(i,y)->{
            String to=contacts.get(i);
            if(i>0)p.rect(31,y,313,1,0,p.line);
            p.text(p.fit(p.displayPeer(to),225,16),31,y+26,16,p.ink);p.right(p.net.cloudMode?"Choose":"Send",328,y+26,-15,p.accent);
            AppPanel.tap(p,16,y,328,52,351,605,()->{
                if(!p.net.online||!p.net.contacts.contains(to)||!p.net.mediaReady(to)){p.info("Contact unavailable");return;}
                if(p.net.cloudMode){
                    Object binding=p.net.mediaBinding(to);
                    if(binding==null){p.info("Contact unavailable");return;}
                    memoPeer=to;memoBinding=binding;confirmDelete=false;
                }else p.info(p.net.sendMemo(to,b)?"Sending recording…":"Connect first");
            });
        });
    }
    static String memoLabel(Path p){
        return Instant.ofEpochMilli(Long.parseLong(p.getFileName().toString().substring(0,13))).atZone(ZoneId.systemDefault()).format(DateTimeFormatter.ofPattern("MMM d, HH:mm:ss"));
    }
    private void files(Phone p){
        AppPanel.title(p,"Files");
        AppPanel.link(p,"Folder",338,89,p.accent,p.openFolder);
        String[] tabs={"Photos","Videos","Memos","Notes"};
        AppPanel.tabs(p,119,tabs,fileTab,n->fileTab=n);
        List<?> items=fileTab==0?List.copyOf(p.album.pics):fileTab==1?p.recorder.clips():fileTab==2?memos:List.of("Notes");
        if(items.isEmpty()){
            String[] icons={"Library","Camera","Voice Memos","Notes"};
            String[] titles={"No photos yet","No videos yet","No memos yet","No notes yet"};
            String[] hints={"Take a photo or drop one here.","Record a clip or drop an MJPEG AVI here.","Open Voice Memos to make a recording.","Write your first note in Notes."};
            AppPanel.empty(p,icons[fileTab],258,titles[fileTab],hints[fileTab],"");
            String target=fileTab==2?"Voice Memos":"Camera";
            AppPanel.action(p,"Open "+target,64,396,232,p.accent,()->p.open(target));
        }else{
            p.text("On this device",19,192,-19,p.ink);
            if(fileTab!=3)p.right(items.size()==1?"1 file":items.size()+" files",337,192,14,p.sub);
        }
        AppPanel.group(p,219,554,items.size(),62,(i,y)->{
            Object item=items.get(i);
            if(i>0)p.rect(79,y,265,1,0,p.line);
            String label,detail;
            Runnable open;
            if(item instanceof java.awt.image.BufferedImage image){
                p.cover(image,28,y+10,41,41,8);
                label="Photo "+(i+1);detail=image.getWidth()+" × "+image.getHeight();
                open=()->{if(p.album.pics.contains(image)){p.photo=image;p.photoOrigin="";p.open("Photo");}};
            }else if(item instanceof Path file){
                if(fileTab==1){
                    p.icon("Camera",48,y+31,36);label="Video "+(i+1);detail="Tap to play";
                    open=()->{if(p.recorder.clips().contains(file)){p.open("Video");p.videoPlayer.open(file);}};
                }else{
                    p.icon("Voice Memos",48,y+31,36);label="Voice memo";detail=memoLabel(file);open=()->openMemo(p,file);
                }
            }else{
                p.icon("Notes",48,y+31,36);label="Notes";detail="Browse saved notes";open=()->p.open("Notes");
            }
            p.text(label,80,y+21,-16,p.ink);p.text(p.fit(detail,211,14),80,y+43,14,p.sub);
            AppPanel.chevron(p,323,y+31);
            AppPanel.tap(p,16,y,328,62,219,554,open);
        });
        p.mid("Drop photos, audio or MJPEG AVI here.",180,587,14,p.sub);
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
        p.rect(16,446,328,81,16,p.tile);
        p.mid(p.fit(Objects.toString(p.location.get(),""),298,-17),180,471,-17,p.ink);p.mid(hint,180,501,15,p.sub);
        p.button("Open Maps",32,551,296,44,BLUE,()->p.open("Maps"));
    }
    private void health(Phone p){
        AppPanel.title(p,"Health");
        int pink=p.dark?0xff738e:0xc3264b;
        p.rect(16,120,328,139,19,p.tile);
        p.text("Distance travelled",33,151,-16,pink);
        String steps=java.text.NumberFormat.getIntegerInstance().format((long)distance);
        int numberSize=p.width(steps,-35)>179?-24:-35;
        p.text(steps,32,193,numberSize,p.ink);p.text("blocks",34,228,15,p.sub);
        java.awt.Graphics2D ring=(java.awt.Graphics2D)p.g.create();
        int[] colors={0xf3395f,0x38b773,0x158ae4};
        double[] goals={distance/1000.0,minutes/60.0,distance/10000.0};
        ring.setStroke(new java.awt.BasicStroke(7.5f,java.awt.BasicStroke.CAP_ROUND,java.awt.BasicStroke.JOIN_ROUND));
        for(int i=0;i<3;i++){
            int r=46-i*11;
            ring.setColor(new java.awt.Color(colors[i]|0x30000000,true));ring.drawOval(273-r,190-r,r*2,r*2);
            ring.setColor(new java.awt.Color(colors[i]));
            ring.drawArc(273-r,190-r,r*2,r*2,90,-(int)Math.round(360*Math.clamp(goals[i],0.0,1.0)));
        }
        ring.dispose();
        p.text("In your worlds",19,287,-19,p.ink);
        String[] headings={"Health","Food","Deaths","Time played"};
        String time=minutes<60?minutes+" min":(minutes/60)+" h "+(minutes%60)+" min";
        String[] values={known?health+" HP":"—",known?food+" / 20":"—",""+deaths,time};
        p.rect(16,309,328,164,16,p.tile);
        for(int i=0;i<4;i++){
            int y=329+i*41;
            if(i>0)p.rect(31,y-20,312,1,0,p.line);
            p.text(headings[i],31,y,16,p.ink);p.right(values[i],327,y,-16,p.ink);
        }
        p.text("Milestones",19,501,-19,p.ink);
        p.right((int)java.util.Arrays.stream(goals).filter(v->v>=1).count()+" of 3",337,502,14,p.sub);
        String[] labels={"1k blocks","1 hour","10k blocks"};
        p.rect(16,521,328,52,15,p.tile);
        for(int i=0;i<3;i++){
            int x=29+i*106;p.dot(x+3,547,5,colors[i]);p.text(labels[i],x+15,547,14,p.ink);
        }
        p.mid("Saved on this device",180,598,13,p.sub);
    }
    private long event(Phone p,int i){try{return Long.parseLong(p.album.get("event.when"+i,"0"));}catch(NumberFormatException e){return 0;}}
    boolean schedule(Phone p,String title,long when){
        if(title.isBlank()||when<=p.now)return false;
        for(int i=0;i<16;i++)if(event(p,i)<=0){
            chimedAt[i]=0;p.album.set("event.title"+i,title.strip());p.album.set("event.seen"+i,false);p.album.set("event.when"+i,when);return true;
        }
        return false;
    }
    private void calendar(Phone p){
        AppPanel.title(p,"Calendar");
        String shortDate=LocalDate.now().format(DateTimeFormatter.ofPattern("EEE, MMM d"));
        p.right(shortDate,338,91,-15,p.dark?0xff8079:0xc1272d);
        p.field("event","Reminder title",16,124,328);
        int[] times={1,5,15,30,60,180,720,1440,10080};int min=times[delay];
        String duration=min==1440?"1 day":min>1440?min/1440+" days":min>=60?min/60+" h":min+" min";
        p.row(179,"Remind me in",duration,()->delay=(delay+1)%times.length);
        p.button("Add reminder",16,239,328,45,0x076fe0,()->{
            if(p.get("event").isBlank()){p.input="event";p.select=false;p.info("Enter a reminder title");return;}
            if(schedule(p,p.get("event"),p.now+times[delay]*60000L)){p.inputs.remove("event");p.input="";p.scroll=0;p.info("Reminder scheduled");}
            else p.info("Remove an old reminder first");
        });
        var slots=new ArrayList<Integer>();
        for(int i=0;i<16;i++)if(event(p,i)>0)slots.add(i);
        slots.sort(Comparator.comparingLong(i->event(p,i)));
        if(slots.isEmpty()){
            AppPanel.empty(p,"Calendar",389,"No reminders yet","Enter a title, then tap Remind me in","to choose when to get a reminder.");
        }else{
            p.text("Reminders",19,319,-21,p.ink);
            p.right(slots.size()+" / 16",338,321,14,p.sub);
        }
        AppPanel.group(p,344,603,slots.size(),65,(index,y)->{
            int i=slots.get(index);
            if(index>0)p.rect(31,y,313,1,0,p.line);
            long when=event(p,i);
            p.text(p.fit(p.album.get("event.title"+i,""),235,-16),31,y+21,-16,p.ink);
            String fmt=p.album.yes("clock24")?"EEE, MMM d   HH:mm":"EEE, MMM d   h:mm a";
            p.text(Instant.ofEpochMilli(when).atZone(ZoneId.systemDefault()).format(DateTimeFormatter.ofPattern(fmt)),31,y+44,14,when<=p.now?RED:p.sub);
            boolean ask=deleteEvent==i&&p.now<deleteBefore;
            if(ask)p.right("Remove",333,y+32,-14,p.dark?0xff8079:0xc1272d);
            else{p.dot(314,y+32,11,p.line);p.mid("×",314,y+31,-17,p.sub);}
            AppPanel.tap(p,ask?271:288,y,ask?73:56,65,344,603,()->{
                if(!ask||p.now>=deleteBefore){deleteEvent=i;deleteBefore=p.now+4000;return;}
                if(event(p,i)==when){p.album.set("event.when"+i,0);p.album.set("event.title"+i,"");}
                deleteEvent=-1;
            });
        });
    }
    private void shortcuts(Phone p){
        AppPanel.title(p,editing>=0?"Choose an action":"Shortcuts");
        if(editing>=0){
            int i=editing;
            String active=p.album.get("shortcut."+i,actions.get(i));
            p.text("For shortcut "+(i+1),19,124,14,p.sub);
            AppPanel.group(p,150,605,actions.size(),48,(idx,y)->{
                String action=actions.get(idx);
                if(idx>0)p.rect(32,y,312,1,0,p.line);
                p.text(action,32,y+24,16,p.ink);
                p.right(action.equals(active)?"Current":"Set",327,y+24,14,action.equals(active)?p.sub:p.accent);
                AppPanel.tap(p,16,y,328,48,150,605,()->{p.album.set("shortcut."+i,action);editing=-1;p.scroll=0;});
            });
            return;
        }
        p.limit=p.scroll=0;
        int[] colors={0x3657be,0x157a51,0x07748b,0x7441a9,0xac4139,0x833f5b,0x4e5575,0xa25219};
        for(int i=0;i<8;i++){
            int n=i;String a=p.album.get("shortcut."+i,actions.get(i));if(!actions.contains(a))continue;
            int x=16+(i%2)*169,y=119+i/2*124;
            p.rect(x,y,159,113,17,colors[i]);p.tint(x,y,159,112,17,0,18);
            String icon=switch(a){case "Toggle quiet","Toggle dark","Lock","Control Center","Notification Center"->"Settings";default->a;};
            p.icon(icon,x+27,y+26,29);
            p.tint(x+89,y+12,58,28,14,WHITE,37);
            p.mid("Edit",x+118,y+26,-14,WHITE);
            String caption=a.equals("Notification Center")?"Notifications":a;
            int size=p.width(caption,-17)>135?-15:-17;
            p.text(p.fit(caption,135,size),x+12,y+62,size,WHITE);
            p.text("Run",x+13,y+92,14,WHITE);
            p.g.setColor(java.awt.Color.WHITE);
            p.g.fillPolygon(new int[]{x+135,x+135,x+144},new int[]{y+86,y+98,y+92},3);
            p.hit(x,y,159,113,()->{switch(a){case "Toggle quiet"->{p.album.set("quiet",!p.quiet());p.info(p.quiet()?"Do Not Disturb on":"Do Not Disturb off");}case "Toggle dark"->p.album.set("dark",!p.dark);case "Lock"->p.lock();default->p.open(a);}});
            p.hit(x+81,y,78,47,()->{editing=n;p.scroll=0;});
        }
    }
    void draw(Phone p){
        switch(p.page){case "Voice Memos"->voice(p);case "Health"->health(p);case "Compass"->compass(p);case "Calendar"->calendar(p);case "Files"->files(p);case "Shortcuts"->shortcuts(p);}
    }
    @Override public void close(){cancel();io.shutdown();}
}
