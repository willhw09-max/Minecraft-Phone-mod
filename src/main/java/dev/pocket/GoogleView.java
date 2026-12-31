package dev.pocket;

import com.google.gson.*;
import java.awt.image.BufferedImage;
import java.io.*;
import java.net.*;
import java.net.http.*;
import java.nio.file.*;
import java.time.Duration;
import java.util.*;
import java.util.concurrent.*;
import javax.imageio.ImageIO;

/** Private, isolated Chromium view. No user browser profile, screen recording or relay. */
final class GoogleView implements AutoCloseable {
    static final int WIDTH=360, HEIGHT=450;
    // Logical viewport remains unchanged; capture at 2x backing resolution so small text has real detail.
    static final int RASTER=2, CAPTURE_WIDTH=WIDTH*RASTER, CAPTURE_HEIGHT=HEIGHT*RASTER;
    static final int MAX_IMAGE_BYTES=3_000_000, MAX_IMAGE_BASE64=4_000_000;
    static final HttpClient HTTP=HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(4)).proxy(ProxySelector.of(null)).build();
    static URI searchUrl(String query){return URI.create("https://www.google.com/search?hl=en&q="+URLEncoder.encode(query.strip(),java.nio.charset.StandardCharsets.UTF_8));}
    /** Player commands have no text payload. They never enter the browser's typing path. */
    enum PlayerKey {
        TOGGLE("k","KeyK",75,0), SPACE(" ","Space",32,0),
        NEXT("N","KeyN",78,8), PREVIOUS("P","KeyP",80,8),
        FORWARD("l","KeyL",76,0), REWIND("j","KeyJ",74,0),
        UP("ArrowUp","ArrowUp",38,0), DOWN("ArrowDown","ArrowDown",40,0);
        final String key,code;
        final int vk,modifiers;
        PlayerKey(String key,String code,int vk,int modifiers){
            this.key=key;this.code=code;this.vk=vk;this.modifiers=modifiers;
        }
    }
    interface View extends AutoCloseable {
        void search(URI uri);
        void click(int x,int y);
        default void drag(int x,int y,int endX,int endY){click(endX,endY);}
        default long revision(){return 0;}
        void scroll(double n);
        BufferedImage frame();
        String status();
        default URI currentUrl(){return null;}
        default void back(){}
        default void reload(){}
        default boolean failed(){return false;}
        default void text(String value){}
        default void key(int key,boolean ctrl,String paste){}
        default boolean playerKey(PlayerKey key){return false;}
        default void zoom(int step){}
        default boolean highDetail(){return true;}
        default void toggleDetail(){}
        default void close(){}
    }
    // Match input to the view, navigation and coordinate map actually drawn on the phone.
    // Comparing image identity alone would reject every tap on a moving video.
    static final class Surface {
        private View painted;
        private long revision;
        private URI address;
        private int x,y;
        private boolean pressed;
        BufferedImage draw(View view){
            painted=null;
            if(view==null)return null;
            synchronized(view){
                BufferedImage img=view.frame();
                if(img!=null){
                    painted=view;revision=view.revision();address=view.currentUrl();
                }
                return img;
            }
        }
        boolean valid(View v){
            return v!=null&&v==painted&&v.frame()!=null&&revision==v.revision()&&Objects.equals(address,v.currentUrl());
        }
        void begin(Phone phone,View view,String field,int px,int py){
            pressed=false;
            if(!valid(view))return;
            x=px;y=py;pressed=true;phone.input=field;phone.select=false;phone.dragging=true;
            startView=view;startRevision=revision;startAddress=address;
        }
        private View startView;
        private long startRevision;
        private URI startAddress;
        void end(View v,int px,int py,boolean verticalSwipe){
            if(!pressed)return;
            pressed=false;
            if(v==null||v!=startView||startRevision!=revision||!Objects.equals(address,startAddress))return;
            synchronized(v){
                if(!valid(v)||px<0||px>=WIDTH||py<0||py>=HEIGHT)return;
                int dx=Math.abs(px-x),dy=Math.abs(py-y);
                if(verticalSwipe&&dy>24&&dy>dx)v.scroll(py<y?-3:3);
                else if(dx>=5||dy>=5)v.drag(x,y,px,py);
                else v.click(x,y);
            }
        }
        void clear(){painted=startView=null;pressed=false;address=startAddress=null;}
    }
    final Surface surface=new Surface();
    static final class Browser implements View {
        static final long MS=1_000_000L;
        final ArrayBlockingQueue<Command> commands=new ArrayBlockingQueue<>(128);
        // Invalidate old captures when replacing a page or changing its viewport.
        final java.util.concurrent.atomic.AtomicLong generation=new java.util.concurrent.atomic.AtomicLong();
        volatile String mainFrame="";
        volatile long lastPaint;
        private record Shot(long revision,long start,CDP.Request request){}
        final java.util.concurrent.atomic.AtomicInteger wheel=new java.util.concurrent.atomic.AtomicInteger();
        final java.util.concurrent.atomic.AtomicBoolean repaint=new java.util.concurrent.atomic.AtomicBoolean();
        record Command(String method,JsonObject params,long revision){}
        private volatile long layout;
        public long revision(){return layout;}
        volatile BufferedImage frame;
        volatile int sourceWidth,sourceHeight;
        volatile String status="Starting private browser...";
        volatile boolean closed,failed;
        volatile long nextShot,activeUntil;
        volatile URI current;
        final java.util.concurrent.atomic.AtomicReference<PushFrame> pushed=new java.util.concurrent.atomic.AtomicReference<>();
        final ArrayBlockingQueue<Integer> acknowledgments=new ArrayBlockingQueue<>(8);
        volatile boolean pushOverflow;
        record PushFrame(String data,double scale,long revision){}
        record CaptureMap(int left,int top,int width,int height,double scale,double offsetX,double offsetY){
            boolean contains(int x,int y){return x>=left&&y>=top&&x<left+width&&y<top+height;}
            double x(int value){return (value-left)*WIDTH/(double)width/scale+offsetX;}
            double y(int value){return (value-top)*HEIGHT/(double)height/scale+offsetY;}
        }
        volatile CaptureMap mapping=new CaptureMap(0,0,WIDTH,HEIGHT,1,0,0);
        volatile double visualScale=1,visualOffsetX,visualOffsetY;
        volatile boolean fitPending,manualZoom,detailMode=true;
        final Thread worker;
        final String service;
        final int shotDelay;
        final boolean video;
        final Path rememberedRoot;
        static Browser videoSite(String name){
            Browser b=new Browser(name,40);
            // The first navigation is queued after this factory returns.
            b.detailMode=false;
            return b;
        }
        Browser(){this("Google",78);}
        Browser(String service,int shotDelay){this(service,shotDelay,null);}
        Browser(String service,int shotDelay,Path rememberedRoot){
            this.service=service;video=service.startsWith("YouTube")||service.equals("TikTok");this.shotDelay=video?40:Math.clamp(shotDelay,75,500);
            this.rememberedRoot=rememberedRoot;
            worker=Thread.ofVirtual().name("Pocket "+service).start(this::run);
        }
        private void queue(String method,JsonObject args){
            if(closed||failed)return;
            if(!commands.offer(new Command(method,args,layout)))status="Browser busy. Try the last action again.";
            else if(status.startsWith("Browser busy"))status="";
        }
        public boolean failed(){return failed;}
        public void reload(){if(frame!=null)queue("Pocket.reload",obj());}
        private synchronized void invalidateFrame(){
            generation.incrementAndGet();layout++;pushed.set(null);frame=null;lastPaint=0;wheel.set(0);
        }
        public void search(URI uri){
            if(closed||failed)return;synchronized(commands){commands.clear();}wheel.set(0);invalidateFrame();manualZoom=false;status="Loading "+service+"...";current=uri;
            queue("Page.navigate",obj("url",uri.toString()));
        }
        public void click(int x,int y){
            if(frame==null||closed)return;
            // Keep each pointer click atomic: never render between press/release or drop half the pair.
            CaptureMap m=mapping;
            if(m.contains(x,y))queue("Pocket.click",obj("x",m.x(x),"y",m.y(y)));
        }
        public void drag(int x,int y,int endX,int endY){
            CaptureMap m=mapping;
            if(frame!=null&&!closed&&m.contains(x,y)&&m.contains(endX,endY))
                queue("Pocket.click",obj("x",m.x(x),"y",m.y(y),"toX",m.x(endX),"toY",m.y(endY)));
        }
        public void scroll(double n){
            if(frame==null||closed||!Double.isFinite(n))return;
            int amount=(int)Math.clamp(-n*120,-720,720);
            if(amount!=0)wheel.getAndUpdate(old->Math.clamp(old+amount,-1440,1440));
        }
        public BufferedImage frame(){return frame;}
        public String status(){return status;}
        public URI currentUrl(){return current;}
        public synchronized boolean playerKey(PlayerKey key){
            URI address=current;
            if(!video||closed||failed||frame==null||address==null)return false;
            if(service.equals("TikTok")?!TikTokUI.allowed(address):!YouTubeUI.youtubeUrl(address))return false;
            var args=obj("key",key.key,"code",key.code,"vk",key.vk,"modifiers",key.modifiers,
                    "address",address.toString());
            if(commands.offer(new Command("Pocket.player",args,layout)))return true;
            status="Browser busy. Try the last action again.";return false;
        }
        public void back(){if(frame!=null)queue("Pocket.back",obj());}
        public void text(String value){
            if(frame==null||closed||value==null)return;
            // Typed player shortcuts must also insert exactly one character in a focused form.
            if(video&&(value.equals(" ")||value.equals("k")||value.equals("K"))){
                boolean space=value.equals(" ");
                queue("Pocket.key",obj("key",value,"code",space?"Space":"KeyK","vk",space?32:75,"modifiers",value.equals("K")?8:0));
                return;
            }
            // Text is inserted only after the player selected a web page.
            String safe=value.replaceAll("\\p{Cntrl}","");
            if(safe.length()>8192)safe=safe.substring(0,Character.isHighSurrogate(safe.charAt(8191))?8191:8192);
            if(!safe.isEmpty())queue("Input.insertText",obj("text",safe));
        }
        public void key(int key,boolean ctrl,String paste){
            if(frame==null||closed)return;
            if(ctrl&&key==86){
                if(paste!=null){
                    String clip=paste.replaceAll("\\p{Cntrl}","");
                    if(clip.length()>8192)clip=clip.substring(0,Character.isHighSurrogate(clip.charAt(8191))?8191:8192);
                    if(!clip.isEmpty())queue("Input.insertText",obj("text",clip));
                }
                return;
            }
            String name=switch(key){case 257->"Enter";case 258->"Tab";case 259->"Backspace";
                case 260->"Insert";case 261->"Delete";case 262->"ArrowRight";case 263->"ArrowLeft";
                case 264->"ArrowDown";case 265->"ArrowUp";case 268->"Home";case 269->"End";
                case 65->ctrl?"a":"";default->"";};
            if(!name.isEmpty())queue("Pocket.key",obj("key",name,"code",key==65?"KeyA":name,
                "vk",switch(key){case 257->13;case 258->9;case 259->8;case 260->45;case 261->46;
                    case 262->39;case 263->37;case 264->40;case 265->38;case 268->36;case 269->35;default->key;},
                "modifiers",ctrl?2:0));
        }
        public void zoom(int step){if(frame!=null&&!closed)queue("Pocket.zoom",obj("step",Integer.signum(step)));}
        public boolean highDetail(){return detailMode;}
        public void toggleDetail(){if(!closed)queue("Pocket.quality",obj());}
        public void close(){if(closed)return;closed=true;synchronized(commands){commands.clear();}wheel.set(0);invalidateFrame();current=null;worker.interrupt();}
        private void activity(int duration){activeUntil=Math.max(activeUntil,System.nanoTime()+duration*MS);}
        private void url(String s){
            try{
                URI now=URI.create(s);
                if(closed)return;
                current=now;
                if(now.getHost()!=null&&(now.getHost().equals("google.com")||now.getHost().endsWith(".google.com"))&&now.getPath().startsWith("/sorry"))
                    status="Google requests human verification";
                else if(status.contains("human verification"))status="";
            }catch(IllegalArgumentException ignored){}
        }
        /** Events change only our local state; never send CDP commands from the WebSocket callback. */
        private void event(JsonObject message){
            if(closed||!message.has("method")||!message.has("params"))return;
            try{
                String method=message.get("method").getAsString();
                JsonObject params=message.getAsJsonObject("params");
                if(method.equals("Page.screencastFrame")){
                    int session=params.get("sessionId").getAsInt();
                    if(!acknowledgments.offer(session))pushOverflow=true;
                    String data=params.get("data").getAsString();
                    JsonObject meta=params.getAsJsonObject("metadata");double scale=visualScale;
                    if(meta!=null&&meta.has("pageScaleFactor"))scale=meta.get("pageScaleFactor").getAsDouble();
                    if(!Double.isFinite(scale)||scale<=0)scale=1;
                    if(data.length()<=MAX_IMAGE_BASE64)pushed.set(new PushFrame(data,scale,generation.get()));
                }else if(method.equals("Page.frameNavigated")){
                    JsonObject f=params.getAsJsonObject("frame");
                    if(f!=null&&!f.has("parentId")){
                        mainFrame=f.get("id").getAsString();
                        invalidateFrame();
                        url(f.get("url").getAsString());manualZoom=false;activity(4000);fitPending=true;repaint.set(true);
                    }
                }else if(method.equals("Page.navigatedWithinDocument")){
                    if(!params.has("frameId")||!params.get("frameId").getAsString().equals(mainFrame))return;
                    if(params.has("url"))url(params.get("url").getAsString());
                    activity(1500);fitPending=true;repaint.set(true);
                }else if(method.equals("Page.loadEventFired")||method.equals("Page.domContentEventFired")){
                    activity(2200);fitPending=true;repaint.set(true);
                }
            }catch(RuntimeException ignored){}
        }
        private synchronized void publish(BufferedImage img,double scale,long revision){
            if(closed||failed||generation.get()!=revision||img.getWidth()>CAPTURE_WIDTH||img.getHeight()>CAPTURE_HEIGHT)return;
            sourceWidth=img.getWidth();sourceHeight=img.getHeight();
            double ratio=Math.min(WIDTH/(double)img.getWidth(),HEIGHT/(double)img.getHeight());
            int width=(int)Math.round(img.getWidth()*ratio),height=(int)Math.round(img.getHeight()*ratio);
            CaptureMap next=new CaptureMap((WIDTH-width)/2,(HEIGHT-height)/2,width,height,Math.clamp(scale,0.1,5),visualOffsetX,visualOffsetY);
            if(!next.equals(mapping)){layout++;mapping=next;}
            frame=fitFrame(img);lastPaint=System.nanoTime();
            if(status.startsWith("Loading")||status.startsWith("Waiting"))status="";
        }
        private void run(){
            Path profile=null;Process process=null;CDP page=null,browser=null;SessionLease lease=null;
            String stage="profile";
            try {
                String executable=findBrowser();
                if(executable==null){failed=true;status="Edge or Chrome is required for the phone web view.";return;}
                if(rememberedRoot==null)profile=Files.createTempDirectory("pocket-web-");
                else{
                    status="Opening remembered Google session...";
                    lease=SessionLease.acquire(rememberedRoot,7000);
                    if(closed)return;
                    profile=lease.prepare();
                }
                stage="startup";process=launch(executable,profile);
                int p=awaitPort(profile,14_000);
                if(closed)return;
                if(p<=0)throw new IOException("Browser did not start");
                String base="http://127.0.0.1:"+p;
                stage="connection";browser=connectBrowser(base,p,profile);
                browser.call("Browser.setDownloadBehavior",obj("behavior","deny"));
                JsonArray pages=read(base+"/json/list").getAsJsonArray();
                for(JsonElement el:pages){JsonObject target=el.getAsJsonObject();if("page".equals(target.get("type").getAsString())&&"about:blank".equals(target.get("url").getAsString())){
                    page=new CDP(localSocket(target.get("webSocketDebuggerUrl").getAsString(),p),this::event);break;
                }}
                if(page==null){
                    // A fresh profile may expose the debugger before Chromium has finished opening its first tab.
                    for(int attempt=0;page==null&&attempt<14&&!closed;attempt++){
                        Thread.sleep(60);
                        for(JsonElement el:read(base+"/json/list").getAsJsonArray()){
                            var candidate=el.getAsJsonObject();
                            if("page".equals(candidate.get("type").getAsString())&&"about:blank".equals(candidate.get("url").getAsString())){
                                page=new CDP(localSocket(candidate.get("webSocketDebuggerUrl").getAsString(),p),this::event);break;
                            }
                        }
                    }
                    if(page==null)throw new IOException("No browser page");
                }
                page.call("Page.enable",obj());
                page.call("Emulation.setDeviceMetricsOverride",obj("width",WIDTH,"height",HEIGHT,"deviceScaleFactor",RASTER,"mobile",true,
                    "screenWidth",WIDTH,"screenHeight",HEIGHT));
                // New tabs stay in the isolated browser; normal links navigate the same tab.
                page.call("Page.addScriptToEvaluateOnNewDocument",obj("source",
                    "document.addEventListener('click',e=>{const a=e.target.closest?.('a[target]');if(a&&a.target==='_blank')a.target='_self'},true);"));
                // Chromium's screencast is in logical viewport pixels even on a high-DPI surface.
                // Default HD captures the native 2x surface; Fast is an explicit lower-detail compositor stream.
                boolean pushMode=false,started=false;
                byte[] lastCapture=null;
                stage="navigation";
                long nextHistory=0,nextCaptureFloor=0,pushStarted=0,nextFit=0;
                int missed=0;
                Shot pendingShot=null;long awaitingPaint=0,nextStream=0;
                CDP.Request navigation=null;
                long queuedAt=0;int fitAttempts=0;
                while(!closed){
                    long now=System.nanoTime();
                    boolean urgent=repaint.get()&&started;
                    long wait=pushMode?(pushed.get()!=null||!acknowledgments.isEmpty()?1:video?4:10):started?Math.clamp(TimeUnit.NANOSECONDS.toMillis(Math.max(nextCaptureFloor,urgent?now:nextShot)-now),1,40):100;
                    stage="input";
                    if(page.disconnected||browser.disconnected){stage="connection";throw new IOException("Browser closed");}
                    if(navigation!=null)wait=navigation.response().isDone()?0:8;
                    if(pendingShot!=null)wait=pendingShot.request.response.isDone()?0:3;
                    else if(wheel.get()!=0)wait=0;
                    // Chromium temporarily overrides surface metrics during a screenshot. Dispatch pointer and
                    // keyboard commands only between finished captures, otherwise hit tests can target a resized page.
                    Command action=null;
                    if(pendingShot==null)action=commands.poll(wait,TimeUnit.MILLISECONDS);
                    else if(wait>0)Thread.sleep(wait);
                    // Ack every frame promptly on the worker thread. Only the newest bounded frame is decoded.
                    if(pushMode){
                        Integer session;
                        while((session=acknowledgments.poll())!=null){
                            try{page.send("Page.screencastFrameAck",obj("sessionId",session),700);}
                            catch(IOException|TimeoutException|ExecutionException e){pushOverflow=true;break;}
                        }
                        if(pushOverflow){
                            pushMode=false;nextStream=System.nanoTime()+2000*MS;try{page.call("Page.stopScreencast",obj(),700);}catch(Exception ignored){}
                            pushed.set(null);acknowledgments.clear();repaint.set(true);
                        }
                    }
                    if(action!=null){
                        if(action.method().equals("Pocket.click")&&action.revision()!=layout)continue;
                        try{
                        switch(action.method()){
                            case "Pocket.reload" -> {
                                stage="refresh";invalidateFrame();status="Loading "+service+"...";
                                page.call("Page.reload",obj(),4500);
                                nextFit=nextShot=nextCaptureFloor=0;fitPending=true;activity(3000);repaint.set(true);
                            }
                            case "Pocket.back" -> {
                                JsonObject history=page.call("Page.getNavigationHistory",obj(),1800);
                                int index=history.get("currentIndex").getAsInt();
                                if(index>0){
                                    var item=history.getAsJsonArray("entries").get(index-1).getAsJsonObject();
                                    if("about:blank".equals(item.get("url").getAsString()))break;
                                    page.call("Page.navigateToHistoryEntry",obj("entryId",item.get("id").getAsInt()),3500);
                                    nextHistory=0;activity(3000);repaint.set(true);
                                }
                            }
                            case "Pocket.click" -> {
                                double x=action.params().get("x").getAsDouble(),y=action.params().get("y").getAsDouble();
                                double ex=action.params().has("toX")?action.params().get("toX").getAsDouble():x;
                                double ey=action.params().has("toY")?action.params().get("toY").getAsDouble():y;
                                page.call("Input.dispatchMouseEvent",obj("type","mouseMoved","buttons",0,"x",x,"y",y),3200);
                                if(action.revision()!=layout)break;
                                try{
                                    page.call("Input.dispatchMouseEvent",obj("type","mousePressed","button","left","buttons",1,"clickCount",1,"x",x,"y",y),3200);
                                    if(x!=ex||y!=ey)for(int step=1;step<=5&&action.revision()==layout;step++){
                                        page.call("Input.dispatchMouseEvent",obj("type","mouseMoved","button","left","buttons",1,
                                                "x",x+(ex-x)*step/5,"y",y+(ey-y)*step/5),3200);
                                    }
                                }finally{
                                    page.call("Input.dispatchMouseEvent",obj("type","mouseReleased","button","left","buttons",0,"clickCount",1,"x",ex,"y",ey),3200);
                                }
                                activity(1500);fitPending=true;repaint.set(true);nextHistory=Math.min(nextHistory,System.nanoTime()+300*MS);
                            }
                            case "Pocket.quality" -> {
                                if(pushMode)try{page.call("Page.stopScreencast",obj(),700);}catch(Exception ignored){}
                                pushMode=false;pushed.set(null);acknowledgments.clear();pushOverflow=false;
                                generation.incrementAndGet();detailMode=!detailMode;lastCapture=null;
                                nextStream=0;awaitingPaint=0;
                                nextCaptureFloor=nextShot=System.nanoTime();activity(1600);repaint.set(true);
                            }
                            case "Pocket.key","Pocket.player" -> {
                                boolean player=action.method().equals("Pocket.player");
                                if(player&&(frame==null||layout!=action.revision()||
                                        !action.params().get("address").getAsString().equals(String.valueOf(current))))break;
                                String key=action.params().get("key").getAsString(),code=action.params().get("code").getAsString();
                                int vk=action.params().get("vk").getAsInt(),mods=action.params().get("modifiers").getAsInt();
                                JsonObject down=obj("type",player?"rawKeyDown":"keyDown","key",key,"code",code,"windowsVirtualKeyCode",vk,"modifiers",mods);
                                if(!player&&(code.equals("Space")||code.equals("KeyK")))down.addProperty("text",key);
                                if(key.equals("Enter")&&mods==0)down.addProperty("text","\r");
                                try{page.call("Input.dispatchKeyEvent",down,3200);}
                                finally{page.call("Input.dispatchKeyEvent",obj("type","keyUp","key",key,"code",code,"windowsVirtualKeyCode",vk,"modifiers",mods),3200);}
                                activity(1400);repaint.set(true);
                            }
                            case "Pocket.zoom" -> {
                                generation.incrementAndGet();pushed.set(null);nextFit=0;
                                manualZoom=true;
                                int step=action.params().get("step").getAsInt();
                                double zoom=Math.clamp(visualScale*Math.pow(1.25,step),0.25,2.5);
                                page.call("Emulation.setPageScaleFactor",obj("pageScaleFactor",zoom),1200);
                                fitPending=true;repaint.set(true);activity(1400);
                            }
                            case "Input.insertText" -> {
                                // Coalesce queued characters without crossing an edit, click, navigation or Enter.
                                StringBuilder text=new StringBuilder(action.params().get("text").getAsString());
                                synchronized(commands){
                                    while(commands.peek()!=null&&commands.peek().method().equals("Input.insertText")
                                            &&text.length()+commands.peek().params().get("text").getAsString().length()<=8192)
                                        text.append(commands.remove().params().get("text").getAsString());
                                }
                                page.call(action.method(),obj("text",text.toString()),3200);activity(1400);repaint.set(true);
                            }
                            case "Page.navigate" -> {
                                // Search already clears pending commands. Never poll an unrelated input here.
                                stage="navigation";
                                invalidateFrame();lastCapture=null;missed=0;nextFit=nextCaptureFloor=0;
                                if(navigation!=null)page.discard(navigation);
                                // Keep the input worker responsive to a replacement search during a slow connection.
                                navigation=page.begin("Page.navigate",action.params(),1800);
                                queuedAt=System.nanoTime();fitAttempts=0;started=false;nextStream=0;
                                nextShot=queuedAt;nextHistory=0;fitPending=true;repaint.set(true);
                            }
                            default -> page.call(action.method(),action.params());
                        }
                        }catch(TimeoutException slow){
                            if(action.method().equals("Page.navigate")||frame==null)throw slow;
                            // A delayed input may already have executed. Never replay a form submission.
                            status="Browser busy. Check the page before retrying.";
                            nextHistory=nextShot=nextCaptureFloor=0;activity(1800);repaint.set(true);
                        }
                    }
                    if(navigation!=null){
                        stage="navigation";
                        if(!navigation.response().isDone()){
                            if(System.nanoTime()-queuedAt>20_000*MS)throw new IOException("Navigation timed out");
                            if(System.nanoTime()-queuedAt>3500*MS)status="Waiting for "+service+" to respond...";
                            continue;
                        }
                        JsonObject result=page.finish(navigation,0);navigation=null;
                        Command replacement=commands.peek();
                        if(replacement!=null&&"Page.navigate".equals(replacement.method()))continue;
                        if(result.has("errorText"))throw new IOException("Page failed to load");
                        started=true;activity(5000);nextShot=nextCaptureFloor=0;repaint.set(true);
                    }
                    if(!detailMode&&!pushMode&&started&&System.nanoTime()>=nextStream){
                        try{
                            acknowledgments.clear();pushed.set(null);pushOverflow=false;
                            page.call("Page.startScreencast",obj("format","jpeg","quality",81,"maxWidth",WIDTH,"maxHeight",HEIGHT,"everyNthFrame",1),1400);
                            pushMode=true;pushStarted=System.nanoTime();awaitingPaint=0;
                        }catch(IOException|TimeoutException|ExecutionException unavailable){nextStream=System.nanoTime()+8000*MS;}
                    }
                    int delta=pendingShot==null?wheel.getAndSet(0):0;
                    if(delta!=0&&started&&!closed){
                        // Burst wheel events are coalesced into one dispatch instead of blocking capture behind many stale scroll events.
                        CaptureMap m=mapping;
                        try{page.call("Input.dispatchMouseEvent",obj("type","mouseWheel","x",m.x(m.left()+m.width()/2),"y",m.y(m.top()+m.height()/2),"deltaX",0,"deltaY",delta),3200);}
                        catch(TimeoutException slow){status="Browser busy. Check the page before retrying.";}
                        if(manualZoom){fitPending=true;nextFit=0;}
                        activity(1600);repaint.set(true);
                    }
                    now=System.nanoTime();
                    // Normalize device zoom to fit the site's real layout viewport. Normal responsive pages stay at 1x;
                    // desktop-width layouts can remain naturally zoomed out. Never magnify a wide layout.
                    if(pendingShot==null&&started&&fitPending&&(frame==null||now>=nextFit)){
                        fitPending=false;nextFit=now+75*MS;
                        try{
                            JsonObject metrics=page.call("Page.getLayoutMetrics",obj(),1000);
                            JsonObject layout=metrics.getAsJsonObject("cssLayoutViewport"),visual=metrics.getAsJsonObject("cssVisualViewport");
                            if(layout!=null&&visual!=null){
                                double width=layout.get("clientWidth").getAsDouble(),scale=visual.get("scale").getAsDouble();
                                if(width>0&&Double.isFinite(width)&&Double.isFinite(scale)){
                                    double fit=Math.clamp(WIDTH/width,0.25,1.0);
                                    if(!manualZoom&&scale>fit+0.05&&fitAttempts++<2){
                                        page.call("Emulation.setPageScaleFactor",obj("pageScaleFactor",fit),1000);
                                        fitPending=true;scale=fit;repaint.set(true);
                                    }
                                    visualScale=Math.clamp(scale,0.1,5);
                                    visualOffsetX=visual.has("offsetX")?visual.get("offsetX").getAsDouble():0;
                                    visualOffsetY=visual.has("offsetY")?visual.get("offsetY").getAsDouble():0;
                                }
                            }
                        }catch(IOException|IllegalArgumentException|TimeoutException|ExecutionException ignored){}
                    }
                    now=System.nanoTime();
                    stage="capture";
                    // Keep one HD request in flight. Page events can invalidate a stale capture immediately.
                    if(pendingShot!=null&&pendingShot.revision()!=generation.get()){
                        page.discard(pendingShot.request());pendingShot=null;nextCaptureFloor=nextShot=0;repaint.set(true);
                    }
                    stage="capture";
                    if(pushMode){
                        if(awaitingPaint==0&&(repaint.get()||frame==null))awaitingPaint=now;
                        if(started&&now>=nextCaptureFloor){
                            PushFrame latest=pushed.getAndSet(null);
                            if(latest!=null&&latest.revision()==generation.get()){
                                try{
                                    BufferedImage img=decode(Base64.getDecoder().decode(latest.data()));
                                    if(img!=null){
                                        publish(img,latest.scale(),latest.revision());missed=0;
                                        if(latest.revision()==generation.get()){repaint.set(false);awaitingPaint=0;}
                                    }
                                }catch(IOException|IllegalArgumentException ignored){}
                                long finished=System.nanoTime();
                                nextCaptureFloor=Math.max(now+(video?33:50)*MS,finished+(finished-now)/4);
                            }
                        }
                        // Ack traffic is not proof of a healthy decoded picture. Switch to periodic snapshots
                        // if interaction did not paint, or if an active video stream stopped sending frames.
                        if(started&&(awaitingPaint!=0&&now-awaitingPaint>900*MS||
                                video&&now<activeUntil&&now-Math.max(lastPaint,pushStarted)>950*MS)){
                            pushMode=false;nextStream=now+2500*MS;
                            try{page.call("Page.stopScreencast",obj(),700);}catch(IOException|ExecutionException|TimeoutException ignored){}
                            pushed.set(null);acknowledgments.clear();repaint.set(true);nextCaptureFloor=0;
                        }
                    }else awaitingPaint=0;
                    if(pendingShot!=null&&(pendingShot.request().response().isDone()||now-pendingShot.start()>=1600*MS)){
                        Shot shot=pendingShot;pendingShot=null;
                        try{
                            JsonObject result=page.finish(shot.request(),0);
                            if(frame==null&&fitPending){repaint.set(true);continue;}
                            String base64=result.get("data").getAsString();
                            if(base64.length()>MAX_IMAGE_BASE64)throw new IOException("Oversized image");
                            byte[] bytes=Base64.getDecoder().decode(base64);
                            CaptureMap oldMap=mapping;
                            if(!Arrays.equals(lastCapture,bytes)||oldMap.scale()!=visualScale||
                                    oldMap.offsetX()!=visualOffsetX||oldMap.offsetY()!=visualOffsetY||frame==null){
                                BufferedImage img=decode(bytes);
                                if(img==null)throw new IOException("Invalid browser frame");
                                publish(img,visualScale,shot.revision());lastCapture=bytes;
                                activity(1000);nextShot=Math.min(nextShot,System.nanoTime()+shotDelay*MS);
                            }
                            missed=0;
                        }catch(IOException|TimeoutException|ExecutionException|IllegalArgumentException transientFailure){
                            if(frame==null)status="Waiting for "+service+" to load...";
                            if(++missed>=5)throw new IOException("Browser screenshot unavailable",transientFailure);
                            nextCaptureFloor=System.nanoTime()+Math.min(500,missed*90)*MS;repaint.set(true);
                        }
                    }
                    now=System.nanoTime();
                    if(started&&!pushMode&&pendingShot==null&&!closed&&commands.isEmpty()&&wheel.get()==0&&!(fitPending&&frame==null)&&
                            now>=nextCaptureFloor&&(repaint.get()||now>=nextShot)){
                        repaint.set(false);
                        boolean jpeg=video||!detailMode;
                        JsonObject capture=obj("format",jpeg?"jpeg":"png","fromSurface",true);
                        if(jpeg)capture.addProperty("quality",detailMode?88:76);
                        capture.addProperty("optimizeForSpeed",true);
                        long revision=generation.get();
                        var request=page.begin("Page.captureScreenshot",capture,1600);
                        pendingShot=new Shot(revision,now,request);
                        int cadence=now<activeUntil?(video?33:shotDelay):400;
                        nextCaptureFloor=now+(video?33:45)*MS;
                        nextShot=now+cadence*MS;
                    }
                    // Top-level events handle URL changes immediately. A cheap history refresh is only a periodic fallback,
                    // and won't delay an urgent screenshot. This also supports sites using same-document history.
                    now=System.nanoTime();
                    if(started&&pendingShot==null&&commands.isEmpty()&&acknowledgments.isEmpty()&&!repaint.get()&&now>=nextHistory){
                        try{
                            JsonObject hist=page.call("Page.getNavigationHistory",obj(),700);
                            JsonObject entry=hist.getAsJsonArray("entries").get(hist.get("currentIndex").getAsInt()).getAsJsonObject();
                            url(entry.get("url").getAsString());
                        }catch(IOException|IllegalArgumentException|TimeoutException|ExecutionException ignored){}
                        nextHistory=System.nanoTime()+TimeUnit.SECONDS.toNanos(2);
                    }
                }
            }catch(InterruptedException ignored){Thread.currentThread().interrupt();}
            catch(Exception e){if(!closed){failed=true;invalidateFrame();status=e instanceof SessionBusy?"Remembered session is busy. Close its browser and retry.":e instanceof SessionUnsafe?"Remembered profile is not safe to open. Switch Remember off.":"Browser "+stage+" failed. Retry or open externally.";System.err.println("Pocket "+service+" browser "+stage+" failed ("+e.getClass().getSimpleName()+")");}}
            finally{
                closePrivateBrowser(profile,process,browser,page);
                if(lease!=null)lease.close();
            }
        }
    }
    /** Clean up only a generated temporary browser, never a user's normal Chrome/Edge session. */
    static void closePrivateBrowser(Path profile,Process process,CDP browser,CDP page){
        boolean interrupted=Thread.interrupted();
        try{
            // On Windows Start-Process detaches Chromium. Closing during launch must wait for its own endpoint;
            // otherwise killing only the shell can leave the browser running.
            if(browser==null&&profile!=null&&process!=null){
                try{int port=awaitPort(profile,10_000);if(port>0)browser=connectBrowser("http://127.0.0.1:"+port,port,profile);}
                catch(InterruptedException e){interrupted=true;}catch(Exception ignored){}
            }
            if(browser!=null){try{browser.call("Browser.close",obj(),1500);}
                catch(InterruptedException e){interrupted=true;}catch(Exception ignored){}browser.close();}
            if(page!=null)page.close();
            if(process!=null&&process.isAlive()){
                try{process.waitFor(500,TimeUnit.MILLISECONDS);}catch(InterruptedException e){interrupted=true;}
                if(process.isAlive())process.destroy();
            }
            // Exact per-launch user-data-dir argument is checked on the actual Chromium process before terminating it.
            // The process handle may be unavailable on a hardened OS; do not kill anything unverified.
            if(profile!=null){
                boolean remembered="google-session".equals(profile.getFileName().toString());
                // The remembered profile must have time for Chromium to flush cookies and release its lock.
                // Never force-terminate immediately after requesting a normal Browser.close.
                if(remembered&&process!=null){
                    long deadline=System.nanoTime()+TimeUnit.SECONDS.toNanos(5);
                    while(profileActive(profile)&&System.nanoTime()<deadline)try{Thread.sleep(150);}
                    catch(InterruptedException e){interrupted=true;break;}
                }
                List<ProcessHandle> owned;
                try(var all=ProcessHandle.allProcesses()){owned=process!=null||browser!=null?all.filter(h->ownedByProfile(h,profile)).toList():List.of();}
                catch(RuntimeException e){owned=List.of();}
                for(ProcessHandle h:owned)if(h.isAlive()&&ownedByProfile(h,profile))try{h.destroy();}catch(RuntimeException ignored){}
                if(!owned.isEmpty())try{Thread.sleep(300);}catch(InterruptedException e){interrupted=true;}
                for(ProcessHandle h:owned)if(h.isAlive()&&ownedByProfile(h,profile))try{h.destroyForcibly();}catch(RuntimeException ignored){}
                // Chromium can close its debugging socket before Windows releases profile file locks.
                // Retry only the verified generated profile on this background worker, not the game thread.
                Path temp=Path.of(System.getProperty("java.io.tmpdir")).toAbsolutePath().normalize();
                Path generated=profile.toAbsolutePath().normalize();
                if(temp.equals(generated.getParent())&&generated.getFileName().toString().matches("pocket-(web|assistant)-[0-9]+")){
                    for(int attempt=0;attempt<12&&Files.exists(generated,LinkOption.NOFOLLOW_LINKS);attempt++){
                        try(var walk=Files.walk(generated)){
                            for(Path f:walk.sorted(Comparator.reverseOrder()).toList())try{Files.deleteIfExists(f);}catch(IOException ignored){}
                        }catch(IOException|RuntimeException ignored){}
                        if(Files.exists(generated,LinkOption.NOFOLLOW_LINKS))try{Thread.sleep(250);}catch(InterruptedException e){interrupted=true;}
                    }
                }
            }
        }finally{if(interrupted)Thread.currentThread().interrupt();}
    }
    static boolean ownedByProfile(ProcessHandle h,Path profile){
        try{
            var info=h.info();String command=info.command().orElse("");
            if(command.isEmpty())return false;
            String exe=Path.of(command).getFileName().toString().toLowerCase(Locale.ROOT);
            if(!Set.of("msedge.exe","chrome.exe","chromium.exe","google-chrome","chrome","chromium","chromium-browser","microsoft edge","google chrome").contains(exe))return false;
            String raw=profile.toAbsolutePath().normalize().toString();
            for(String arg:info.arguments().orElse(new String[0])){
                if(arg.equalsIgnoreCase("--user-data-dir="+raw)||arg.equalsIgnoreCase("--user-data-dir=\""+raw+"\""))return true;
            }
            String pattern="(?i)(?:^|\\s)--user-data-dir=(?:\""+java.util.regex.Pattern.quote(raw)+"\"|"+java.util.regex.Pattern.quote(raw)+")(?=\\s|$)";
            return java.util.regex.Pattern.compile(pattern).matcher(info.commandLine().orElse("")).find();
        }catch(RuntimeException e){return false;}
    }


    static final String REMEMBER="google.remember";
    static final String SESSION_MARKER="Pocket Google dedicated profile v1\n";
    static final class SessionBusy extends IOException{SessionBusy(){super("Dedicated Google session is already in use");}}
    static final class SessionUnsafe extends IOException{SessionUnsafe(){super("Dedicated Google session directory was not created by Pocket");}}
    /** Cross-instance lease held outside the browser directory so confirmed clearing can remove that exact directory. */
    static final class SessionLease implements AutoCloseable{
        final Path root,profile;
        final java.nio.channels.FileChannel channel;
        final java.nio.channels.FileLock lock;
        private SessionLease(Path root,java.nio.channels.FileChannel channel,java.nio.channels.FileLock lock){
            this.root=root;this.profile=root.resolve("google-session");this.channel=channel;this.lock=lock;
        }
        static SessionLease acquire(Path album,long waitMs)throws Exception{
            Path root=album.toAbsolutePath().normalize().toRealPath();
            if(!Files.isDirectory(root))throw new SessionUnsafe();
            Path marker=root.resolve(".google-session.lock");
            if(Files.exists(marker,LinkOption.NOFOLLOW_LINKS)&&(!Files.isRegularFile(marker,LinkOption.NOFOLLOW_LINKS)||!marker.toRealPath().equals(marker)))
                throw new SessionUnsafe();
            java.nio.channels.FileChannel channel=java.nio.channels.FileChannel.open(marker,StandardOpenOption.CREATE,StandardOpenOption.WRITE,LinkOption.NOFOLLOW_LINKS);
            boolean success=false;
            try{
                long end=System.nanoTime()+TimeUnit.MILLISECONDS.toNanos(waitMs);
                do{
                    try{
                        java.nio.channels.FileLock lock=channel.tryLock();
                        if(lock!=null){success=true;return new SessionLease(root,channel,lock);}
                    }catch(java.nio.channels.OverlappingFileLockException ignored){}
                    if(System.nanoTime()>=end)break;
                    Thread.sleep(100);
                }while(true);
                throw new SessionBusy();
            }finally{if(!success)channel.close();}
        }
        private boolean validate(boolean create)throws Exception{
            if(!Files.exists(profile,LinkOption.NOFOLLOW_LINKS)){
                if(!create)return false;
                Files.createDirectory(profile);
                Files.writeString(profile.resolve(".pocket-google-profile"),SESSION_MARKER,StandardOpenOption.CREATE_NEW,StandardOpenOption.WRITE);
            }
            // Reject symlinks/junctions, ordinary directories not created here, and marker substitution.
            if(!Files.isDirectory(profile,LinkOption.NOFOLLOW_LINKS)||!profile.toRealPath().equals(profile))throw new SessionUnsafe();
            Path marker=profile.resolve(".pocket-google-profile");
            if(!Files.isRegularFile(marker,LinkOption.NOFOLLOW_LINKS)||!marker.toRealPath().equals(marker)||Files.size(marker)>64||
                !Files.readString(marker).equals(SESSION_MARKER))throw new SessionUnsafe();
            return true;
        }
        Path prepare()throws Exception{
            validate(true);
            // A just-closed Chromium instance can still be flushing the cookie database. Wait briefly on its own
            // worker/lease, never on the game thread. A user-open verification window remains busy and is not killed.
            long deadline=System.nanoTime()+TimeUnit.SECONDS.toNanos(6);
            while(profileActive(profile)){
                if(System.nanoTime()>=deadline)throw new SessionBusy();
                Thread.sleep(180);
            }
            Path oldEndpoint=profile.resolve("DevToolsActivePort");
            if(Files.exists(oldEndpoint,LinkOption.NOFOLLOW_LINKS)){
                if(!Files.isRegularFile(oldEndpoint,LinkOption.NOFOLLOW_LINKS)||!oldEndpoint.toRealPath().equals(oldEndpoint))throw new SessionUnsafe();
                Files.deleteIfExists(oldEndpoint);
            }
            return profile;
        }
        void clear()throws Exception{
            if(!validate(false))return;
            if(profileActive(profile))throw new SessionBusy();
            // Visit only the generated directory, never following linked/junctioned directory trees.
            Files.walkFileTree(profile,new SimpleFileVisitor<>(){
                @Override public FileVisitResult preVisitDirectory(Path dir,java.nio.file.attribute.BasicFileAttributes attrs)throws IOException{
                    Path expected=dir.toAbsolutePath().normalize();
                    if(!expected.startsWith(profile)||!dir.toRealPath().equals(expected))throw new SessionUnsafe();
                    return FileVisitResult.CONTINUE;
                }
                @Override public FileVisitResult visitFile(Path file,java.nio.file.attribute.BasicFileAttributes attrs)throws IOException{
                    if(!file.toAbsolutePath().normalize().startsWith(profile))throw new SessionUnsafe();
                    // Keep the ownership marker until every other item was cleared successfully.
                    if(!file.equals(profile.resolve(".pocket-google-profile")))Files.delete(file);
                    return FileVisitResult.CONTINUE;
                }
                @Override public FileVisitResult postVisitDirectory(Path dir,IOException problem)throws IOException{
                    if(problem!=null)throw problem;
                    if(dir.equals(profile)){
                        Path marker=profile.resolve(".pocket-google-profile");
                        try(var remaining=Files.list(profile)){if(remaining.anyMatch(path->!path.equals(marker)))throw new SessionBusy();}
                        Files.delete(marker);
                        try{Files.delete(profile);}catch(IOException e){
                            if(Files.isDirectory(profile,LinkOption.NOFOLLOW_LINKS)&&profile.toRealPath().equals(profile)&&!Files.exists(marker,LinkOption.NOFOLLOW_LINKS))
                                Files.writeString(marker,SESSION_MARKER,StandardOpenOption.CREATE_NEW,StandardOpenOption.WRITE);
                            throw e;
                        }
                    }else Files.delete(dir);
                    return FileVisitResult.CONTINUE;
                }
            });
        }
        public void close(){try{lock.close();}catch(IOException ignored){}try{channel.close();}catch(IOException ignored){}}
    }
    static boolean profileActive(Path profile){
        try(var handles=ProcessHandle.allProcesses()){
            if(handles.anyMatch(h->h.isAlive()&&ownedByProfile(h,profile)))return true;
        }catch(RuntimeException ignored){}
        // A still-live debugging endpoint with the exact browser ID in this generated profile proves the window is active.
        Path endpoint=profile.resolve("DevToolsActivePort");
        try{
            if(Files.isRegularFile(endpoint,LinkOption.NOFOLLOW_LINKS)){
                List<String> lines=Files.readAllLines(endpoint);
                if(lines.size()>=2){
                    int port=Integer.parseInt(lines.getFirst());
                    if(port>0&&port<=65535){
                        JsonObject version=read("http://127.0.0.1:"+port+"/json/version").getAsJsonObject();
                        URI ws=localSocket(version.get("webSocketDebuggerUrl").getAsString(),port);
                        if(ws.getPath().equals(lines.get(1)))return true;
                    }
                }
            }
        }catch(InterruptedException e){Thread.currentThread().interrupt();return true;}catch(Exception ignored){}
        // Windows Chromium keeps a private profile lockfile open while the browser is running.
        Path lockfile=profile.resolve("lockfile");
        if(Files.exists(lockfile,LinkOption.NOFOLLOW_LINKS)){
            if(!Files.isRegularFile(lockfile,LinkOption.NOFOLLOW_LINKS))return true;
            try(var channel=java.nio.channels.FileChannel.open(lockfile,StandardOpenOption.WRITE,LinkOption.NOFOLLOW_LINKS)){
                try(var lock=channel.tryLock()){if(lock==null)return true;}
            }catch(IOException|java.nio.channels.OverlappingFileLockException e){return true;}
        }
        return false;
    }
    static void clearSession(Path album)throws Exception{
        try(SessionLease lease=SessionLease.acquire(album,5000)){lease.clear();}
    }
    @FunctionalInterface interface SessionAction{void run(Path album,URI url)throws Exception;}
    static void verifyVisible(Path album,URI url)throws Exception{
        if(!dedicatedGoogleUrl(url))throw new SessionUnsafe();
        String executable=findBrowser();
        if(executable==null)throw new IOException("Chrome or Edge not available");
        try(SessionLease lease=SessionLease.acquire(album,10_000)){
            Path profile=null;Process process=null;CDP browser=null,page=null;
            try{
                profile=lease.prepare();
                process=launch(executable,profile,true);
                int port=awaitPort(profile,14_000);
                if(port<=0)throw new IOException("Dedicated visible browser did not start");
                String base="http://127.0.0.1:"+port;
                browser=connectBrowser(base,port,profile);
                // Start blank, deny downloads before allowing the requested Google navigation.
                browser.call("Browser.setDownloadBehavior",obj("behavior","deny"));
                JsonArray pages=read(base+"/json/list").getAsJsonArray();
                for(JsonElement el:pages){JsonObject target=el.getAsJsonObject();
                    if("page".equals(target.get("type").getAsString())&&"about:blank".equals(target.get("url").getAsString())){
                        page=new CDP(localSocket(target.get("webSocketDebuggerUrl").getAsString(),port));break;
                    }
                }
                if(page==null)throw new IOException("Dedicated visible browser tab unavailable");
                page.call("Page.navigate",obj("url",url.toString()));
                // The user alone handles verification/sign-in/consent. No clicking, scripting or cookie copying.
                // Wait for them to close this dedicated window; do not close it merely because they leave the phone UI.
                while(!browser.disconnected){
                    Thread.sleep(1000);
                    try{
                        JsonArray tabs=read(base+"/json/list").getAsJsonArray();
                        boolean active=false;for(JsonElement el:tabs)if("page".equals(el.getAsJsonObject().get("type").getAsString())){active=true;break;}
                        if(!active)break;
                    }catch(InterruptedException e){throw e;}catch(Exception ignored){}
                }
            }finally{
                closePrivateBrowser(profile,process,browser,page);
            }
        }
    }

    private static BufferedImage decode(byte[] bytes)throws IOException{
        if(bytes.length>MAX_IMAGE_BYTES)return null;
        // Decode entirely in worker memory, not through ImageIO's default temporary disk cache.
        try(var stream=new javax.imageio.stream.MemoryCacheImageInputStream(new ByteArrayInputStream(bytes))){
            var readers=ImageIO.getImageReaders(stream);
            if(!readers.hasNext())return null;
            var reader=readers.next();
            try{
                reader.setInput(stream,true,true);
                if(reader.getWidth(0)>CAPTURE_WIDTH||reader.getHeight(0)>CAPTURE_HEIGHT)return null;
                return reader.read(0);
            }finally{reader.dispose();}
        }
    }
    static void drawFrame(Phone p,BufferedImage img,int top){
        var old=p.g.getRenderingHint(java.awt.RenderingHints.KEY_INTERPOLATION);
        p.g.setRenderingHint(java.awt.RenderingHints.KEY_INTERPOLATION,java.awt.RenderingHints.VALUE_INTERPOLATION_BILINEAR);
        try{p.g.drawImage(img,0,top,WIDTH,HEIGHT,null);}
        finally{p.g.setRenderingHint(java.awt.RenderingHints.KEY_INTERPOLATION,old);}
    }
    private static BufferedImage fitFrame(BufferedImage img){
        if(img.getWidth()==CAPTURE_WIDTH&&img.getHeight()==CAPTURE_HEIGHT)return img;
        // Preserve viewport proportions, rather than stretching arbitrary capture dimensions.
        BufferedImage fitted=new BufferedImage(CAPTURE_WIDTH,CAPTURE_HEIGHT,BufferedImage.TYPE_INT_RGB);
        var g=fitted.createGraphics();
        try{g.setColor(java.awt.Color.BLACK);g.fillRect(0,0,CAPTURE_WIDTH,CAPTURE_HEIGHT);
            g.setRenderingHint(java.awt.RenderingHints.KEY_INTERPOLATION,java.awt.RenderingHints.VALUE_INTERPOLATION_BILINEAR);
            double s=Math.min(CAPTURE_WIDTH/(double)img.getWidth(),CAPTURE_HEIGHT/(double)img.getHeight());
            int w=(int)Math.round(img.getWidth()*s),h=(int)Math.round(img.getHeight()*s);
            g.drawImage(img,(CAPTURE_WIDTH-w)/2,(CAPTURE_HEIGHT-h)/2,w,h,null);
        }finally{g.dispose();}
        return fitted;
    }
    private static CDP connectBrowser(String base,int port,Path profile)throws Exception{
        JsonObject version=read(base+"/json/version").getAsJsonObject();
        URI endpoint=localSocket(version.get("webSocketDebuggerUrl").getAsString(),port);
        List<String> marker=Files.readAllLines(profile.resolve("DevToolsActivePort"));
        if(marker.size()<2||!endpoint.getPath().equals(marker.get(1)))throw new IOException("Browser endpoint ownership changed");
        return new CDP(endpoint);
    }
    private static int awaitPort(Path profile,long timeoutMs)throws InterruptedException{
        Path file=profile.resolve("DevToolsActivePort");
        long end=System.nanoTime()+TimeUnit.MILLISECONDS.toNanos(timeoutMs);
        while(System.nanoTime()<end){
            try{
                if(Files.isRegularFile(file,LinkOption.NOFOLLOW_LINKS)){
                    List<String> lines=Files.readAllLines(file);
                    if(lines.size()>=2){int port=Integer.parseInt(lines.getFirst());if(port>0&&port<=65535)return port;}
                }
            }catch(IOException|NumberFormatException ignored){}
            Thread.sleep(45);
        }return -1;
    }

    static Process launch(String exe,Path profile)throws IOException{return launch(exe,profile,false);}
    private static Process launch(String exe,Path profile,boolean visible)throws IOException{
        List<String> args=new ArrayList<>();
        if(visible)args.addAll(List.of("--new-window","--start-maximized","--disable-background-mode"));
        else args.addAll(List.of("--headless=new","--disable-gpu","--disable-background-networking"));
        args.addAll(List.of("--no-first-run","--no-default-browser-check","--disable-extensions","--disable-default-apps","--disable-sync",
            "--remote-debugging-port=0","--user-data-dir="+profile,"about:blank"));
        ProcessBuilder pb;
        if(System.getProperty("os.name","").startsWith("Windows")){
            // Use Windows' hidden process launcher. It avoids Edge's compatibility
            // relaunch being tied to the Minecraft JVM's inherited window handles.
            StringBuilder script=new StringBuilder("Start-Process -FilePath "+psQuote(exe)+" -WindowStyle "+(visible?"Normal":"Hidden")+" -ArgumentList @(");
            for(int i=0;i<args.size();i++){
                if(i>0)script.append(',');
                String arg=args.get(i);
                if(arg.startsWith("--user-data-dir="))arg="--user-data-dir=\""+profile+"\"";
                script.append(psQuote(arg));
            }
            script.append(')');
            pb=new ProcessBuilder("powershell.exe","-NoProfile","-NonInteractive","-Command",script.toString());
        }else{
            var command=new ArrayList<String>();command.add(exe);command.addAll(args);pb=new ProcessBuilder(command);
        }
        return pb.redirectOutput(ProcessBuilder.Redirect.DISCARD).redirectError(ProcessBuilder.Redirect.DISCARD).start();
    }
    static String psQuote(String s){return "'"+s.replace("'","''")+"'";}
    static String findBrowser(){
        List<String> paths=new ArrayList<>();
        for(String key:List.of("ProgramFiles(x86)","ProgramFiles","LOCALAPPDATA")){
            String base=System.getenv(key);if(base!=null){
                paths.add(Path.of(base,"Microsoft","Edge","Application","msedge.exe").toString());
                paths.add(Path.of(base,"Google","Chrome","Application","chrome.exe").toString());
            }
        }
        paths.addAll(List.of("/usr/bin/google-chrome","/usr/bin/chromium","/usr/bin/chromium-browser","/Applications/Google Chrome.app/Contents/MacOS/Google Chrome","/Applications/Microsoft Edge.app/Contents/MacOS/Microsoft Edge"));
        for(String x:paths)if(Files.isRegularFile(Path.of(x)))return x;return null;
    }
    static URI localSocket(String url,int port)throws IOException{
        URI u=URI.create(url);
        if(!"ws".equals(u.getScheme())||!"127.0.0.1".equals(u.getHost())||u.getPort()!=port||u.getUserInfo()!=null||!u.getPath().startsWith("/devtools/"))throw new IOException("Invalid local browser endpoint");
        return u;
    }
    static JsonElement read(String url)throws Exception{
        var r=HTTP.send(HttpRequest.newBuilder(URI.create(url)).timeout(Duration.ofSeconds(5)).build(),HttpResponse.BodyHandlers.ofString());
        if(r.statusCode()!=200)throw new IOException("Browser endpoint unavailable");return JsonParser.parseString(r.body());
    }
    static JsonObject obj(Object... pairs){JsonObject j=new JsonObject();for(int i=0;i<pairs.length;i+=2){String k=(String)pairs[i];Object v=pairs[i+1];if(v instanceof Number n)j.addProperty(k,n);else if(v instanceof Boolean b)j.addProperty(k,b);else j.addProperty(k,v.toString());}return j;}
    static final class CDP implements WebSocket.Listener, AutoCloseable{
        final WebSocket socket;final ConcurrentHashMap<Integer,CompletableFuture<JsonObject>> pending=new ConcurrentHashMap<>();
        final StringBuilder parts=new StringBuilder();int id;
        volatile boolean disconnected;
        final java.util.function.Consumer<JsonObject> events;
        CDP(URI uri)throws Exception{this(uri,e->{});}
        CDP(URI uri,java.util.function.Consumer<JsonObject> events)throws Exception{
            this.events=events;socket=HTTP.newWebSocketBuilder().connectTimeout(Duration.ofSeconds(6)).buildAsync(uri,this).get(8,TimeUnit.SECONDS);
        }
        // Frame acknowledgments do not require a round-trip response before handling the next input/frame.
        void send(String method,JsonObject args,long timeoutMs)throws InterruptedException,ExecutionException,TimeoutException,IOException{
            if(disconnected)throw new IOException("Browser disconnected");
            JsonObject message=obj("id",++id,"method",method);message.add("params",args);
            socket.sendText(message.toString(),true).get(timeoutMs,TimeUnit.MILLISECONDS);
        }
        JsonObject call(String method,JsonObject args)throws Exception{return call(method,args,10_000);}
        record Request(int key,CompletableFuture<JsonObject> response){}
        Request begin(String method,JsonObject args,long timeoutMs)throws Exception{
            if(disconnected)throw new IOException("Browser disconnected");
            int key=++id;var f=new CompletableFuture<JsonObject>();pending.put(key,f);
            JsonObject message=obj("id",key,"method",method);message.add("params",args);
            try{
                socket.sendText(message.toString(),true).get(Math.min(timeoutMs,4000),TimeUnit.MILLISECONDS);
                return new Request(key,f);
            }catch(Exception e){pending.remove(key);throw e;}
        }
        void discard(Request request){pending.remove(request.key);}
        JsonObject finish(Request request,long timeoutMs)throws InterruptedException,ExecutionException,TimeoutException,IOException{
            try{
                var result=request.response.get(timeoutMs,TimeUnit.MILLISECONDS);
                if(result.has("error")||!result.has("result"))throw new IOException("Browser operation failed");
                return result.getAsJsonObject("result");
            }finally{discard(request);}
        }
        JsonObject call(String method,JsonObject args,long timeoutMs)throws Exception{
            return finish(begin(method,args,timeoutMs),timeoutMs);
        }
        public void onOpen(WebSocket ws){ws.request(1);}
        public CompletionStage<?> onText(WebSocket ws,CharSequence data,boolean last){
            parts.append(data);
            if(parts.length()>8_000_000){ws.abort();onError(ws,new IOException("Browser response too large"));return null;}
            if(last){try{JsonObject m=JsonParser.parseString(parts.toString()).getAsJsonObject();
                if(m.has("id")){var f=pending.get(m.get("id").getAsInt());if(f!=null)f.complete(m);}else if(m.has("method"))events.accept(m);
            }catch(Exception ignored){}finally{parts.setLength(0);}}
            ws.request(1);return null;
        }
        public void onError(WebSocket ws,Throwable t){disconnected=true;for(var f:pending.values())f.completeExceptionally(t);}
        public CompletionStage<?> onClose(WebSocket ws,int status,String reason){onError(ws,new IOException("Browser closed"));return null;}
        public void close(){socket.abort();}
    }
    java.util.function.Supplier<View> factory=Browser::new;
    java.util.function.Function<Path,View> rememberedFactory=root->new Browser("Google",78,root);
    SessionAction verification=GoogleView::verifyVisible;
    View view;
    URI last;
    Browser closing;
    volatile boolean busy;
    volatile String sessionMessage="";
    boolean confirmClear,confirmRemember,showChallengeFrame;
    volatile URI resumeAfterVerification;
    volatile long visitRevision;
    private long verificationAccount;
    private boolean resumeOnUnlock;
    void lockDuringVerification(){
        if(!busy&&resumeAfterVerification==null){close();return;}
        resumeOnUnlock=true;retire();last=null;confirmClear=confirmRemember=showChallengeFrame=false;
    }
    boolean challenge(){return view!=null&&view.status().contains("human verification");}
    boolean showingChallenge(){return challenge()&&!showChallengeFrame;}
    static boolean dedicatedGoogleUrl(URI url){return url!=null&&"https".equals(url.getScheme())&&
        "www.google.com".equals(url.getHost())&&url.getUserInfo()==null&&(url.getPort()==-1||url.getPort()==443);}
    boolean webFocused(){return !busy&&!confirmClear&&!confirmRemember&&!showingChallenge()&&view!=null&&view.frame()!=null;}
    void text(String typed){if(webFocused())view.text(typed);}
    void key(int key,boolean ctrl,String paste){if(webFocused())view.key(key,ctrl,paste);}
    boolean remember(Phone p){return p.album.yes(REMEMBER);}
    private boolean readyForSession(){
        if(!busy)return true;
        sessionMessage="Close the dedicated browser or wait for session cleanup.";
        return false;
    }
    private Browser retire(){
        surface.clear();
        if(view instanceof Browser browser)closing=browser;
        if(view!=null){view.close();view=null;}
        return closing;
    }
    private static void awaitClosed(Browser old)throws Exception{
        if(old==null)return;
        old.worker.join(18_000);
        if(old.worker.isAlive())throw new SessionBusy();
    }
    void search(Phone p){
        String q=p.get("google.query").strip();if(q.isEmpty()||!readyForSession()||confirmClear||confirmRemember)return;
        resumeAfterVerification=null;p.input="";navigate(p,searchUrl(q));
    }
    private void navigate(Phone p,URI url){
        resumeOnUnlock=false;last=url;showChallengeFrame=false;sessionMessage="";
        if(view!=null&&view.failed())retire();
        if(view==null)view=remember(p)?rememberedFactory.apply(p.album.dir):factory.get();
        view.search(last);
    }
    void toggle(Phone p){
        if(!readyForSession())return;
        confirmClear=confirmRemember=false;resumeAfterVerification=null;resumeOnUnlock=false;last=null;p.input="";retire();
        boolean enable=!remember(p);p.album.set(REMEMBER,enable);
        sessionMessage=enable?"Saved Google cookies stay on this PC.":"Future searches use fresh sessions; Clear erases old data.";
    }
    void requestClear(Phone p){
        if(!readyForSession())return;
        confirmClear=true;confirmRemember=false;p.input="";
    }
    void clearConfirmed(Phone p){
        if(!confirmClear||!readyForSession())return;
        confirmClear=false;resumeAfterVerification=null;resumeOnUnlock=false;last=null;Browser old=retire();busy=true;sessionMessage="Clearing dedicated Google data...";
        Path album=p.album.dir;
        Thread.ofVirtual().name("Pocket Google clear").start(()->{
            try{awaitClosed(old);clearSession(album);sessionMessage="Remembered Google data cleared.";}
            catch(SessionBusy e){sessionMessage="Close the dedicated Google browser first.";}
            catch(Exception e){sessionMessage="Could not safely clear the dedicated profile.";}
            finally{busy=false;}
        });
    }
    void openCurrent(Phone p){
        if(busy||confirmClear||confirmRemember)return;
        URI current=view==null?null:view.currentUrl();
        String q=p.get("google.query").strip();
        URI dest=!p.input.equals("google.query")&&BrowserLinks.valid(current)&&!challenge()?current:
                q.isEmpty()?URI.create("https://www.google.com/"):searchUrl(q);
        p.openWeb.accept(dest);
    }
    void external(Phone p){
        if(!readyForSession()||confirmClear||confirmRemember)return;
        p.input="";
        if(!remember(p)){confirmRemember=true;return;}
        openDedicated(p);
    }
    void rememberAndOpen(Phone p){
        if(!confirmRemember||busy)return;
        confirmRemember=false;p.album.set(REMEMBER,true);openDedicated(p);
    }
    private URI searchLink(Phone p){
        String q=p.get("google.query").strip();
        return q.isEmpty()?URI.create("https://www.google.com/"):searchUrl(q);
    }
    private void openDedicated(Phone p){
        URI url=searchLink(p);
        resumeAfterVerification=null;
        Browser old=retire();Path album=p.album.dir;busy=true;
        long visit=visitRevision;verificationAccount=p.net.accountEpoch;resumeOnUnlock=false;
        sessionMessage="Opening fullscreen private browser...";
        Thread.ofVirtual().name("Pocket Google verification").start(()->{
            try{
                awaitClosed(old);
                verification.run(album,url);
                sessionMessage="Browser closed. Return to Minecraft.";
                if(visitRevision==visit)resumeAfterVerification=url;
            }catch(SessionBusy e){sessionMessage="Close the dedicated Google browser first.";}
            catch(Exception e){sessionMessage="Could not open the dedicated browser. Try again.";}
            finally{busy=false;}
        });
    }
    void draw(Phone p){
        if(verificationAccount!=p.net.accountEpoch&&(resumeOnUnlock||resumeAfterVerification!=null)){
            resumeOnUnlock=false;resumeAfterVerification=null;last=null;sessionMessage="";
        }
        if(!busy&&resumeAfterVerification!=null){
            URI next=resumeAfterVerification;resumeAfterVerification=null;
            if(remember(p)&&verificationAccount==p.net.accountEpoch){
                if(resumeOnUnlock){last=next;sessionMessage="Browser closed. Resume when ready.";}
                else navigate(p,next);
            }else resumeOnUnlock=false;
        }
        p.title("Google");
        if(webFocused()){
            p.rect(83,31,141,49,0,p.paper);
            p.button("< Page",87,39,82,30,0x677789,view::back);
            reloadButton(p,view);
            zoomButtons(p,view);
        }
        p.field("google.query","Search Google",12,85,260);
        p.button("Go",278,86,70,40,Display.BLUE,()->search(p));
        BufferedImage img=surface.draw(webFocused()?view:null);
        if(showingChallenge()&&view!=null)img=view.frame();
        if(confirmClear){
            p.rect(0,138,360,450,0,p.tile);
            p.mid("Clear remembered session?",180,250,-20,p.ink);
            p.mid("Deletes only Pocket's Google browser data.",180,285,14,p.sub);
            p.mid("Cookies, site data and history will be lost.",180,310,14,p.sub);
            p.button("Clear Google data",68,348,224,42,0xd63042,()->clearConfirmed(p));
            p.button("Cancel",110,403,140,38,0x677789,()->confirmClear=false);
        }else if(confirmRemember){
            p.rect(0,138,360,450,0,p.tile);
            p.mid("Open a full-size browser?",180,227,-20,p.ink);
            p.mid("Pocket uses its own Google session.",180,264,15,p.sub);
            p.mid("To reuse verification, allow cookies",180,290,14,p.sub);
            p.mid("to remain on this PC. Your usual",180,312,14,p.sub);
            p.mid("browser profile is never used.",180,334,14,p.sub);
            p.button("Remember & open browser",43,374,274,46,Display.BLUE,()->rememberAndOpen(p));
            p.button("Cancel",110,438,140,38,0x677789,()->confirmRemember=false);
            p.mid("You can clear this session at any time.",180,503,13,p.sub);
            p.button("Copy search link",74,525,212,38,0x526782,()->p.links.copy(p,searchLink(p)));
        }else if(showingChallenge()&&!busy){
            p.rect(0,138,360,450,0,p.tile);
            p.icon("Google",180,224,76);
            p.mid("Google needs verification",180,287,-20,p.ink);
            p.mid("Use a normal-size browser window",180,320,15,p.sub);
            p.mid("to see and complete the check yourself.",180,344,14,p.sub);
            p.button("Verify in full-size browser",34,376,292,48,Display.BLUE,()->external(p));
            p.mid("Close its window when you're done.",180,450,14,p.sub);
            p.mid("Return to Minecraft to continue.",180,472,14,p.sub);
            if(img!=null)p.button("Continue on phone instead",62,510,236,37,0x677789,()->showChallengeFrame=true);
        }else if(img!=null&&!busy){drawFrame(p,img,138);busyHint(p,view);}
        else{
            p.rect(0,138,360,450,0,p.tile);
            p.icon("Google",180,222,84);p.mid("Search the web",180,287,-22,p.ink);
            String message=!sessionMessage.isEmpty()?sessionMessage:view==null?"Type a query above":view.status();
            if(!message.isEmpty()){
                p.mid(p.fit(message,332,14),180,327,14,p.sub);
                if(busy){p.mid("Complete the check in that window.",180,352,13,p.sub);
                    p.mid("Close the window and return to Minecraft.",180,372,13,p.sub);}
            }
            p.mid(remember(p)?"Dedicated Google session on this PC":"Private fresh browser session",180,406,14,p.sub);
            p.mid(remember(p)?"Cookies may persist; Clear erases session data.":"Remember is optional. Clear deletes saved data.",180,430,12,p.sub);
            if(!busy&&resumeOnUnlock&&last!=null&&verificationAccount==p.net.accountEpoch&&remember(p))
                p.button("Resume search",62,466,236,40,Display.BLUE,()->navigate(p,searchLink(p)));
            else if(!busy&&view!=null&&view.failed()&&last!=null)
                p.button("Retry search",62,466,236,40,Display.BLUE,()->navigate(p,last));
            if(!busy&&!p.get("google.query").isBlank())p.button("Copy search link",62,518,236,39,0x526782,()->p.links.copy(p,searchLink(p)));
        }
        p.button(remember(p)?"Remember: On":"Remember: Off",4,592,112,29,remember(p)?0x287e5b:0x677789,()->toggle(p));
        if(remember(p)||challenge()){
            p.button("Verify",120,592,74,29,0x677789,()->external(p));
            p.button(BrowserLinks.EDGE==null?"Browse":"Edge",198,592,74,29,0x677789,()->openCurrent(p));
        }else p.button(BrowserLinks.label(),120,592,152,29,0x677789,()->openCurrent(p));
        p.button("Clear",276,592,80,29,0x677789,()->requestClear(p));
    }
    static void busyHint(Phone p,View view){
        if(view.status().startsWith("Browser busy")){
            p.tint(10,541,340,34,16,0x17171a,226);
            p.mid(view.status(),180,557,14,Display.WHITE);
        }
    }
    static void reloadButton(Phone p,View view){
        p.rect(174,39,42,30,15,0x677789);
        var g=p.g;var stroke=g.getStroke();
        g.setColor(java.awt.Color.WHITE);g.setStroke(new java.awt.BasicStroke(1.7f));
        g.drawArc(187,46,15,15,42,283);g.setStroke(stroke);
        g.fillPolygon(new int[]{196,203,203},new int[]{51,51,44},3);
        p.hit(174,39,42,30,view::reload);
    }
    static void zoomButtons(Phone p,View view){
        if(view==null||view.frame()==null)return;
        p.button(view.highDetail()?"HD":"Fast",224,39,47,30,0x677789,view::toggleDetail);
        p.button("-",275,39,32,30,0x677789,()->view.zoom(-1));
        p.button("+",313,39,34,30,0x677789,()->view.zoom(1));
    }
    boolean click(Phone p,int x,int y){
        if(confirmClear||confirmRemember||busy||showingChallenge())return true;
        if(y>=138&&y<588&&x>=0&&x<360){surface.begin(p,view,"google.web",x,y-138);return true;}
        return false;
    }
    void scroll(double n){if(webFocused())view.scroll(n);}
    public void close(){visitRevision++;resumeOnUnlock=false;resumeAfterVerification=null;retire();last=null;confirmClear=confirmRemember=showChallengeFrame=false;}

}
