package dev.pocket;

import java.awt.image.BufferedImage;
import java.util.*;
import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.PBEKeySpec;
import java.security.*;
import java.util.concurrent.*;
import static dev.pocket.Display.*;

final class PhoneShell {
    static final List<String> NEW=List.of("Game Center","Arcade","AirDrop","Find My","Wallet","Files","Voice Memos","Compass","Calendar","Shortcuts","Health","Circle","Widgets","Keybinds");
    private static final int[] RATES={60,90,120,144};
    private int orderPage,chosen=-1,mx,my,gesture=-1;
    private int lastFPS,draws,misses;
    private double cost;
    private long since;
    private boolean locked,moveFolder;
    private String pin="",confirm="",tip="",beforeEmoji="",emojiPeer="";
    private long freeze;
    private int attempts;
    private CompletableFuture<String> job;
    private int action;
    private boolean configured(Phone p){return !p.album.get("screen.pass","").isEmpty();}
    boolean guarded(Phone p){return locked;}
    void arm(Phone p){locked=configured(p);pin=confirm=tip="";job=null;}
    void unlock(Phone p){
        if(!locked||p.page.equals("Passcode"))return;
        p.stack.clear();p.go("Passcode");p.input="";
    }
    void hide(Phone p){
        p.links.dismiss();
        cancelDrag();gesture=-1;
        if(configured(p)&&!p.page.equals("Lock"))p.lock();
        else if(p.page.equals("Passcode")){pin=confirm="";p.lock();}
        if(!p.center.viewer().isEmpty())p.center.stop(p);
    }
    void tick(Phone p,boolean focus){
        if(!focus&&!p.lowering&&!(p.callInMenu&&p.page.equals("Call")&&p.net.active)&&!p.page.equals("Lock")&&(configured(p)||p.page.equals("Passcode")))hide(p);
        if(!focus&&p.page.equals("Passcode")){pin=confirm="";job=null;}
        if(job!=null&&job.isDone()){
            String answer;
            try{answer=job.join();}catch(CompletionException ex){answer="error";}
            job=null;pin="";
            if(!p.page.equals("Passcode")||!focus){confirm="";return;}
            if(answer.equals("error")){tip="Could not verify code";return;}
            if(answer.equals("wrong")){
                attempts++;if(attempts>=5){freeze=System.nanoTime()+30_000_000_000L;attempts=0;}
                tip="Incorrect passcode";return;
            }
            attempts=0;
            if(action==0){locked=false;p.home();}
            else if(action==1){p.album.set("screen.pass",answer);p.back();p.info("Screen lock enabled");}
            else{p.album.set("screen.pass","");p.back();p.info("Screen lock disabled");}
        }
    }
    static String derive(String digits,String encoded)throws GeneralSecurityException{
        byte[] salt;
        if(encoded.isEmpty()){salt=new byte[16];new SecureRandom().nextBytes(salt);}
        else salt=Base64.getDecoder().decode(encoded.split("[.]")[0]);
        var spec=new PBEKeySpec(digits.toCharArray(),salt,150000,256);
        try{
            var digest=SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).getEncoded();
            return Base64.getEncoder().encodeToString(salt)+"."+Base64.getEncoder().encodeToString(digest);
        }finally{spec.clearPassword();}
    }
    private void digit(Phone p,int value){
        if(job!=null||System.nanoTime()<freeze)return;
        if(value==-1){if(!pin.isEmpty())pin=pin.substring(0,pin.length()-1);return;}
        tip="";pin+=value;
        if(pin.length()!=6)return;
        String old=p.album.get("screen.pass","");
        if(old.isEmpty()){
            if(confirm.isEmpty()){confirm=pin;pin="";return;}
            if(!pin.equals(confirm)){pin=confirm="";tip="Codes did not match";return;}
        }
        action=locked?0:old.isEmpty()?1:2;
        String digits=pin;pin=confirm="";
        job=CompletableFuture.supplyAsync(()->{
            try{
                String hash=derive(digits,old);
                if(!old.isEmpty()&&!MessageDigest.isEqual(hash.getBytes(java.nio.charset.StandardCharsets.US_ASCII),old.getBytes(java.nio.charset.StandardCharsets.US_ASCII)))return "wrong";
                return hash;
            }catch(Exception e){return "error";}
        });
    }
    void passcode(Phone p){
        p.hits.clear();p.rect(0,0,360,640,0,0x10182c);
        p.mid(locked?"Unlock Pocket":configured(p)?"Disable passcode":confirm.isEmpty()?"Set a passcode":"Confirm passcode",180,90,-24,WHITE);
        p.mid(job!=null?"Checking…":System.nanoTime()<freeze?"Try again in a few seconds":!tip.isBlank()?tip:"Enter six digits",180,132,15,0xb8d2ff);
        for(int i=0;i<6;i++){p.dot(98+i*33,173,7,WHITE);if(pin.length()<=i)p.dot(98+i*33,173,5,0x10182c);}
        for(int i=0;i<10;i++){int d=(i+1)%10,x=i==9?180:89+i%3*91,y=240+i/3*82;p.dot(x,y,34,0x293856);p.mid(""+d,x,y,26,WHITE);p.hit(x-35,y-35,70,70,()->digit(p,d));}
        p.mid("Cancel",89,486,-14,WHITE);p.hit(49,451,80,69,p::back);p.mid("Delete",271,486,-14,WHITE);p.hit(231,451,80,69,()->digit(p,-1));
        p.mid("Screen lock only. Files remain on this PC.",180,558,14,0xb4c4de);
        p.mid("Your Hidden album uses a different password.",180,581,13,0xb4c4de);
    }
    void leave(Phone p,String next){
        cancelDrag();gesture=-1;
        if(p.page.equals("Passcode")){pin=confirm=tip="";job=null;}
        if(next.equals("Arrange")){orderPage=0;moveFolder=false;}
    }
    boolean back(Phone p){
        if(p.page.equals("Passcode")&&locked){p.lock();return true;}
        if(p.page.equals("Arrange")&&chosen>=0){cancelDrag();return true;}
        return false;
    }
    boolean key(Phone p,int key,boolean ctrl,String paste){
        if(p.page.equals("Passcode")){
            if(key>=48&&key<=57)digit(p,key-48);else if(key>=320&&key<=329)digit(p,key-320);else if(key==259)digit(p,-1);
            return true;
        }
        if(locked){if(key==257||key==32)unlock(p);return true;}
        return false;
    }
    private void cancelDrag(){chosen=-1;}
    boolean press(Phone p,int x,int y,int button){
        if(p.net.incoming||p.alarm||button!=0)return false;
        if(locked&&!p.page.equals("Passcode")){unlock(p);return true;}
        if(p.page.equals("Arrange")){
            int index=slot(x,y);
            if(index>=0&&index<all(p).size()){
                chosen=index;mx=x;my=y;return true;
            }
        }
        if(y<30&&x>=255&&!p.game()&&!Set.of("Arcade","Camera","Control Center","Passcode").contains(p.page)){
            gesture=y;return true;
        }
        return false;
    }
    boolean drag(Phone p,int x,int y){
        if(gesture>=0)return true;
        if(chosen<0)return false;
        mx=x;my=y;return true;
    }
    boolean release(Phone p,int x,int y){
        if(gesture>=0){
            int origin=gesture;gesture=-1;
            if(!p.alarm&&!p.net.incoming&&!locked&&y>=origin)p.open("Control Center");
            return true;
        }
        if(chosen<0)return false;
        int a=chosen,b=slot(x,y);cancelDrag();
        if(!p.page.equals("Arrange")||p.net.incoming||p.alarm)return true;
        List<String> list=all(p);if(a>=list.size())return true;
        if(!moveFolder&&y>=535&&y<577&&(x>=18&&x<71||x>=288&&x<342)){
            int pages=(list.size()+19)/20;
            if(pages<2)return true;
            orderPage=Math.floorMod(orderPage+(x<71?-1:1),pages);
            b=orderPage*20;
        }
        if(moveFolder){String app=list.get(a);p.album.set("group."+app,!p.album.yes("group."+app));}
        else if(a!=b&&b>=0&&b<list.size()){list.add(b,list.remove(a));p.album.set("launcher.order",String.join("|",list));}
        return true;
    }
    private int slot(int x,int y){
        if(x<14||x>=346||y<136||y>=511)return -1;
        return orderPage*20+(y-136)/75*4+(x-14)/83;
    }
    List<String> all(Phone p){
        var names=new LinkedHashSet<String>();
        var base=new ArrayList<>(Arrays.asList(Phone.APPS));base.addAll(p.community.keys());
        for(String app:p.album.get("launcher.order","").split("[|]"))if(base.contains(app)&&p.installed(app))names.add(app);
        for(String app:base)if(p.installed(app))names.add(app);
        return new ArrayList<>(names);
    }
    List<String> apps(Phone p){
        var a=all(p);if(a.removeIf(n->p.album.yes("group."+n)))a.addFirst("Folder");return a;
    }
    void background(Phone p){
        if(!p.album.yes("motion.wall")||p.album.yes("power.low"))return;
        for(int i=0;i<28;i++){
            double a=(p.now/45.0+i*21.6);
            int x=(int)(Math.floorMod(91*i,330)+15+Math.sin(a*.022)*10),y=635-(int)((a*(.55+i%4*.12)+i*91)%665);
            p.tint(x,y,3+i%4,3+i%4,8,i%3==0?0xffc560:0x9bffed,75+(int)(50*Math.sin(a*.09)));
        }
    }
    boolean paintedVideo;
    private static final Set<String> NO_PIP=Set.of("Camera","Call","Passcode","Webcam","Arcade","Lock","Keybinds","Contact");
    private boolean showVideo(Phone p){
        return !locked&&!p.alarm&&!p.net.incoming&&!p.game()&&p.net.active&&p.net.video&&p.album.yes("call.pip")&&
            !NO_PIP.contains(p.page)&&!PhotoAlbums.privatePage(p.page);
    }
    /** A frozen remote preview is static. Repaint for new frames or a visibility change, not their mere presence. */
    int pipStamp(Phone p){return showVideo(p)?System.identityHashCode(CallUI.remote(p)):0;}
    boolean animating(Phone p){
        return chosen>=0||p.page.equals("Arrange")||p.page.equals("Control Center")||
            p.album.yes("motion.wall")&&(p.page.equals("Home")||p.page.equals("Lock"))&&!p.album.yes("power.low")||
            p.page.equals("Game Center")&&p.center.motion();
    }
    int rate(Phone p,int base,boolean fast){
        if(base<=1)return base;
        if(p.album.yes("power.low"))return Math.min(30,base);
        if(!fast)return base;
        int target=RATES[Math.floorMod(p.number("fps.level",0),4)];
        if(p.page.equals("Arrange")||p.page.equals("Control Center")||p.page.equals("Game Center"))return Math.min(30,target);
        if(p.page.equals("Home")&&p.now-p.transition>360&&p.album.yes("motion.wall"))return 30;
        if(cost>1.0)return Math.min(target,Math.clamp((int)(815/cost),20,144));
        return target;
    }
    void painted(Phone p,long nanos){
        double ms=nanos/1e6;cost=cost==0?ms:cost*.91+ms*.09;
        if(ms>25)misses++;
        draws++;if(p.now-since>=1000){lastFPS=(int)(1000L*draws/Math.max(1,p.now-since));draws=0;since=p.now;}
    }
    void overlay(Phone p){
        paintedVideo=false;
        if(locked||p.alarm||p.net.incoming||p.game()||Set.of("Camera","Call","Passcode","Webcam","Arcade").contains(p.page))return;
        if(p.page.equals("Thread")){
            EmojiArt.draw(p.g,EmojiArt.CODES[0],257,587,28);
            p.hit(236,566,42,42,()->{beforeEmoji="chat."+p.peer;emojiPeer=p.peer;p.open("Emoji");});
        }
        if(!p.net.active&&!p.net.outgoing&&!p.page.equals("Home")&&!p.page.equals("Lock")&&!p.page.equals("Control Center")){
            p.hit(139,2,79,24,()->p.open("Control Center"));
        }
        if(p.tools.recording())p.dot(146,17,4,RED);
        if(showVideo(p)){
            var image=CallUI.remote(p);
            if(image!=null){
                paintedVideo=true;
                boolean left=p.album.yes("pip.left");int x=left?12:243;
                p.rect(x-2,92,109,133,16,BLACK);CallUI.sensor(p,image,x,94,105,129,14);
                p.hit(x,94,105,99,()->p.open("Call"));p.tint(x,192,105,31,10,BLACK,175);
                p.mid("Move",x+51,208,-13,WHITE);p.hit(x,193,105,31,()->p.album.set("pip.left",!left));
            }
        }
        if(p.page.equals("Home")){
            p.tint(16,503,61,28,14,BLACK,103);p.mid("Edit",46,517,-13,WHITE);p.hit(12,498,70,38,()->p.open("Arrange"));
            p.tint(278,503,67,28,14,BLACK,103);p.mid("Widgets",311,517,-12,WHITE);p.hit(272,498,78,38,()->p.open("Widgets"));
        }
        if(!p.center.viewer().isEmpty()){
            p.tint(82,34,196,26,13,0xb02f4d,220);p.mid("Stop game broadcast",180,47,-13,WHITE);p.hit(82,34,196,26,()->p.center.stop(p));
        }
    }
    void draw(Phone p){
        switch(p.page){
            case "Control Center"->controls(p);
            case "Passcode"->{if(!locked)passcode(p);}
            case "Arrange"->arrange(p);
            case "Emoji"->emoji(p);
            case "Performance"->performance(p);
            case "Widgets"->widgets(p);
            case "Folder"->folder(p);
            default->{
                p.title("Home & appearance");p.row(101,"Arrange icons","Drag",()->p.open("Arrange"));
                p.row(157,"Widgets","Open",()->p.open("Widgets"));
                p.toggle(213,"Firefly wallpaper","motion.wall");
                p.toggle(269,"FaceTime mini player","call.pip");
                p.row(325,"Wallpaper & case","",()->p.open("Wallpaper"));
                p.row(381,"Control Center","",()->p.open("Control Center"));
                p.row(437,"Refresh & battery","",()->p.open("Performance"));
                p.mid("Pull down from the battery to open controls.",180,532,14,p.sub);
            }
        }
    }
    private void controls(Phone p){
        p.rect(0,0,360,640,0,0x141c32);
        p.text("Control Center",22,70,-27,WHITE);p.right("Done",335,70,-15,0x93cfff);p.hit(270,42,82,54,p::back);
        tile(p,17,106,"Wi-Fi",p.net.online?"Connected":p.privacy.paused()?"Paused":"Set up",0x2469cc,()->p.open("Wi-Fi"));
        tile(p,184,106,"Focus",p.quiet()?"Quiet":"Off",0x675cc2,()->p.album.set("quiet",!p.quiet()));
        tile(p,17,226,"Volume",p.volume*25+"%",0x176b6f,()->{p.volume=(p.volume+1)%5;p.album.set("volume",p.volume);p.ping(1);});
        tile(p,184,226,"Appearance",p.dark?"Dark":"Light",0x4b597c,()->p.album.set("dark",!p.dark));
        tile(p,17,346,"Battery",p.album.yes("power.low")?"Low power":"Balanced",0x32734f,()->p.album.set("power.low",!p.album.yes("power.low")));
        tile(p,184,346,"Camera","Open",0x984a65,()->p.open("Camera"));
        p.button("Lock phone",18,483,157,45,0x333d5a,p::lock);
        p.button("Security",184,483,158,45,0x333d5a,()->p.open(PrivacyControls.PAGE));
        p.button("Notifications",18,540,324,45,0x333d5a,()->p.open("Notification Center"));
    }
    private static void tile(Phone p,int x,int y,String label,String value,int color,Runnable action){
        p.rect(x,y,157,109,21,color);p.text(label,x+15,y+30,-15,0xd3e7ff);p.text(p.fit(value,130,-20),x+15,y+72,-20,WHITE);p.hit(x,y,157,109,action);
    }
    void widgets(Phone p){
        p.title("Widgets");int c=GameCenter.coins(p);
        tile(p,17,103,"Local time",p.clock(),0x3550ac,()->p.open("Clock"));
        tile(p,184,103,"Messages",p.unread()+" unread",0x217553,()->p.open("Messages"));
        tile(p,17,228,"Arcade",c+" coins",0x6946ac,()->p.open("Wallet"));
        tile(p,184,228,"Friends",p.net.present.size()+" online",0xb24652,()->p.open("Contacts"));
        tile(p,17,353,"Library",p.album.pics.size()+" photos",0x176576,()->p.open("Library"));
        tile(p,184,353,"Calendar",java.time.LocalDate.now().getDayOfWeek().toString(),0x485570,()->p.open("Calendar"));
        p.row(485,"Shortcuts","Open",()->p.open("Shortcuts"));
        p.row(543,"Game Center","Open",()->p.open("Game Center"));
    }
    void performance(Phone p){
        p.title("Performance");int n=Math.floorMod(p.number("fps.level",0),4);
        p.rect(14,100,332,119,18,0x1e2843);p.text("DISPLAY TARGET",33,128,-13,0x91d2f7);
        p.text(RATES[n]+" Hz",31,177,-32,WHITE);p.right("Adaptive",324,177,16,WHITE);
        for(int i=0;i<4;i++){int k=i;int x=15+i*83;p.button(""+RATES[i],x,241,78,40,i==n?BLUE:0x777b88,()->p.album.set("fps.level",k));}
        p.toggle(303,"Low power · 30 Hz","power.low");p.row(359,"Resolution",Quality.name(p.density),()->p.open("Display"));
        p.text("Diagnostics",18,444,-19,p.ink);
        p.text(String.format(Locale.ROOT,"Recent UI paints   %d/s   ·   %.1f ms",lastFPS,cost),20,478,15,p.ink);
        p.text("Slow frames   "+misses+"     Relay   "+(p.net.online?"Online":"Offline"),20,504,15,p.ink);
        p.text("Free heap   "+Runtime.getRuntime().freeMemory()/1048576+" MiB",20,530,15,p.ink);
        p.text("Idle screens refresh on demand.",20,570,14,p.sub);
    }
    void arrange(Phone p){
        p.title("Arrange icons");
        var names=all(p);int pages=Math.max(1,(names.size()+19)/20);orderPage=Math.min(orderPage,pages-1);
        p.mid(moveFolder?"Tap apps to add or remove from Folder":"Drag onto a slot or a page arrow",180,111,15,p.ink);
        for(int i=0;i<20&&i+orderPage*20<names.size();i++){
            int n=i+orderPage*20;String app=names.get(n);int x=55+(i%4)*83,y=163+i/4*75;
            if(p.album.yes("group."+app))p.rect(x-29,y-29,58,58,16,BLUE);
            p.icon(app,x,y,48);p.mid(p.fit(p.community.label(app),79,12),x,y+35,12,p.ink);
        }
        if(chosen>=0&&chosen<names.size())p.icon(names.get(chosen),mx,my,62);
        p.button("‹",18,535,53,42,BLUE,()->orderPage=Math.floorMod(orderPage-1,pages));
        p.button(moveFolder?"Reorder":"Edit folder",78,535,203,42,0x596fb7,()->moveFolder=!moveFolder);
        p.button("›",288,535,54,42,BLUE,()->orderPage=(orderPage+1)%pages);
        p.mid((orderPage+1)+" / "+pages,180,597,13,p.sub);
    }
    void folder(Phone p){
        p.title("Folder");int n=0;
        for(String app:all(p))if(p.album.yes("group."+app)){
            int x=55+n%4*83,y=127+n/4*89-p.scroll;n++;
            if(y<111||y>553)continue;
            p.icon(app,x,y,56);p.mid(p.fit(p.community.label(app),78,12),x,y+41,12,p.ink);p.hit(x-34,y-31,68,80,()->p.open(app));
        }
        p.limit=Math.max(0,((n+3)/4)*89-455);
    }
    private int emojiPack;
    private void insertTag(Phone p,String tag){
        p.back();
        if(p.page.equals("Thread")&&emojiPeer.equals(p.peer)){
            p.input=beforeEmoji;
            if(!p.select&&p.get(beforeEmoji).length()+tag.length()>480)p.info("Message is full");
            else p.type(tag);
        }
    }
    void emoji(Phone p){
        p.title("Emoji");
        p.button("Classic",13,84,104,38,emojiPack==0?BLUE:0x626b81,()->emojiPack=0);
        p.button("Pixels",128,84,104,38,emojiPack==2?BLUE:0x626b81,()->emojiPack=2);
        p.button("Blocks",243,84,104,38,emojiPack==1?BLUE:0x626b81,()->emojiPack=1);
        if(emojiPack==2){
            for(int i=0;i<64;i++){
                int x=33+i%8*42,y=161+i/8*54;
                String tag=EmojiArt.tag(EmojiArt.BLOCKS.length+i);
                p.rect(x-19,y-20,38,41,10,p.tile);
                EmojiArt.pixel(p.g,i,x,y,32);
                p.hit(x-21,y-25,42,50,()->insertTag(p,tag));
            }
            p.mid("Pocket Pixels   •   64 reactions",180,590,15,p.sub);
            return;
        }
        if(emojiPack==1){
            for(int i=0;i<EmojiArt.BLOCKS.length;i++){
                int x=46+i%5*67,y=165+i/5*90;
                String tag=EmojiArt.tag(i);
                p.rect(x-30,y-32,60,78,13,p.tile);
                EmojiArt.drawBlock(p.g,i,x,y-2,52);
                p.mid(p.fit(EmojiArt.BLOCKS[i],58,-10),x,y+32,-10,p.ink);
                p.hit(x-30,y-32,60,78,()->insertTag(p,tag));
            }
            p.mid("Tap a block or type its name between colons",180,600,14,p.sub);
            return;
        }
        for(int i=0;i<EmojiArt.CODES.length;i++){
            String item=Character.toString(EmojiArt.CODES[i]);int x=45+i%5*67,y=158+i/5*58;
            p.rect(x-28,y-25,56,50,12,p.tile);
            EmojiArt.draw(p.g,EmojiArt.CODES[i],x,y,39);
            p.hit(x-28,y-25,56,50,()->{p.back();if(p.page.equals("Thread")&&emojiPeer.equals(p.peer)){p.input=beforeEmoji;p.type(item);}});
        }
    }
}
