package dev.pocket;

import java.awt.*;
import java.awt.image.BufferedImage;
import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.List;
import java.nio.file.Path;
import java.util.function.*;

/** Retained, world-independent phone. All interaction and layout are on the client thread. */
final class Phone extends Display implements AutoCloseable {
    static final String[] APPS={"FaceTime","Phone","Contacts","Craftle","Checkers","Chess","Fence Wars","Flappy Cluck","Shipwrecked","Slime Trail","Clock","Pixel Paddle","Camera","Library","8 Block Pool","Stone Paper Scissors","Google","Maps","Snap","Notes","Weather","Music","YouTube","Assistant","TikTok","Game Center","Arcade","AirDrop","Find My","Wallet","Files","Voice Memos","Compass","Calendar","Shortcuts","Health","Circle","Widgets","Keybinds"};
    static final List<String> OPTIONAL_APPS=List.of("Google","Maps","Snap","Notes","Weather","Music","YouTube","Assistant","TikTok");
    static final String[] DOCK={"App Store","Settings","Messages","Rail Runners"};
    static final int[] CASES={0xd5333e,0x23c9de,0x363740,0xffc22e,0xad85ef,0x58c994};
    static final DateTimeFormatter SHORT=DateTimeFormatter.ofPattern("h:mm",Locale.ENGLISH);
    static final DateTimeFormatter DATE=DateTimeFormatter.ofPattern("EEEE, MMMM d",Locale.ENGLISH);
    BufferedImage portrait,landscape,body,side,alert;
    final Quality quality=new Quality();
    final KeybindsUI keybinds=new KeybindsUI();
    final ContactNames contactNames=new ContactNames();
    final SettingsUI settingsUI=new SettingsUI();
    final PrivacyControls privacy=new PrivacyControls();
    final AllowanceUI allowance=new AllowanceUI();
    final UserGuide userGuide=new UserGuide();
    final NetworkUI networkUI=new NetworkUI();
    final GoogleView google=new GoogleView();
    final YouTubeUI youtube=new YouTubeUI();
    final TikTokUI tiktok=new TikTokUI();
    final AssistantUI assistant=new AssistantUI();
    final MapsUI maps=new MapsUI();
    final SnapUI snap=new SnapUI();
    final NotesUI notesUI=new NotesUI();
    final WeatherUI weatherUI=new WeatherUI();
    final MusicUI music;
    final Handset handset=new Handset();
    int density;
    void density(int scale){
        if(density==scale)return;
        handset.reset();density=scale;
        portrait=landscape=body=side=alert=null;
        portrait=canvas(360*scale,640*scale);paintedPage="";
        body=canvas(396*scale,680*scale);alert=canvas(360*scale,70*scale);
    }
    final Album album;
    final MatchChat sideChat=new MatchChat();
    final CommunityApps community;
    final LiveImports imports=new LiveImports();
    boolean callInMenu;
    final PhotoShare photoShare=new PhotoShare();
    final Drafts drafts=new Drafts();
    final Alerts alerts=new Alerts();
    private String paintedCall="";
    String paintedPage="";
    private boolean paintedAlarm,paintedBanner;
    private long paintedAccount;
    final PhotoAlbums photoAlbums;
    final VideoRecorder recorder;
    final VideoPlayer videoPlayer=new VideoPlayer();
    final Comms net;
    final Games games=new Games();
    final GameCenter center=new GameCenter();
    final ArcadeHub arcade=new ArcadeHub();
    final PhoneShell shell=new PhoneShell();
    final Utilities tools=new Utilities();
    final Circle circle=new Circle();
    final AirPipe drop=new AirPipe();
    final Motion motion=new Motion();
    boolean lowering,reverse;
    long noticeStart;
    String hudHint="Open phone";
    boolean heldPlay(){
        return switch(page){case "Rail Runners","Flappy Cluck","Pixel Paddle","Slime Trail" -> true;default -> false;};
    }
    void keyInHand(int key){
        if(!lowering||alarm||net.incoming||sideChat.active())return;
        if(heldPlay())games.key(key==265&&page.equals("Rail Runners")?32:key);
        else if(page.equals("Camera")&&key==265)take();
    }
    final LinkedHashMap<String,BufferedImage> recent=new LinkedHashMap<>();
    final Map<String,String> inputs=new HashMap<>();
    record Route(String name,String peer,NotesUI.Draft note){
        Route(String name,String peer){this(name,peer,null);}
    }
    final Deque<Route> stack=new ArrayDeque<>();
    private long invitationUntil;
    private String challengeTitle="";
    final Set<String> titles=new HashSet<>(Arrays.asList(Games.TITLES));
    String page="Lock",peer="",input="",note="",sender="",target="",match="",challenger="",selectedGame="",photoOrigin="";
    long noteUntil,lastRing,transition,wake=System.currentTimeMillis(),now=wake,stopStart,stopPast,timerEnd,shutter,flash;
    int homePage,scroll,limit,caseRgb,zoom=1,filter,delay,volume,ring;
    Comms.Retry retryPrompt;
    boolean sharePosition,outbound,selfie,ready=true,alarm,focused,select,dragging;
    volatile BufferedImage frame;
    private record CaptureBinding(BufferedImage image,PhotoDetails details){}
    private volatile CaptureBinding captureBinding;
    void bindCaptureDetails(BufferedImage image,PhotoDetails details){
        captureBinding=image==null||details==null?null:new CaptureBinding(image,details);
    }
    PhotoDetails captureDetails(BufferedImage image){
        var bound=captureBinding;
        return image!=null&&frame==image&&bound!=null&&bound.image()==image?bound.details():null;
    }
    void clearCaptureDetails(){captureBinding=null;}
    boolean directPreview,requestPhoto;
    BufferedImage photo;
    final PocketFolders folders;
    Runnable openFolder,openWifi=()->{},openVideos;
    Consumer<Path> playVideo=path->{};
    final BrowserLinks links=new BrowserLinks();
    Consumer<java.net.URI> openWeb=uri->links.open(this,uri);
    Supplier<String> clipboard=()->"";
    Consumer<String> copy=s->{};
    IntConsumer sound=n->{};
    Supplier<String> location=()->"";
    Phone(Path path,String name){
        folders=new PocketFolders(path);
        openFolder=()->folders.request(PocketFolders.Folder.ROOT);
        openVideos=()->folders.request(PocketFolders.Folder.VIDEOS);
        community=new CommunityApps(path);imports.start(path);album=new Album(path);photoAlbums=new PhotoAlbums(album);music=new MusicUI(path.resolve("music")); recorder=new VideoRecorder(path.resolve("videos"));net=new Comms(name);density(album.yes("standard")?1:2);
        privacy.load(this);quality.load(this);shell.arm(this);
        caseRgb=number("case",CASES[0]);volume=Math.clamp(number("volume",3),0,4);ring=Math.floorMod(number("ring",0),3);
        net.mediaPacket=drop::offer;
        games.finished=(game,score,won,player)->center.record(this,game,score,won,player);
        games.readStat=key->number("play."+key,0);
        games.writeStat=(key,value)->album.set("play."+key,value);
        games.share=text->center.share(this,text);
        games.chooseRival=()->{
            if(!game())return;
            challengeTitle=page;
            open("Choose player");
        };
        games.publish=data->{
            if(games.friend.isEmpty())return;
            if(data.startsWith("INVITE:")&&!match.isEmpty()&&challenger.equals(games.friend)
                    &&data.startsWith("INVITE:"+selectedGame+":")&&now<invitationUntil){
                // A friend already sent this exact challenge while our game was open.
                String pending=match;
                clearInvitation(false);
                games.receive(pending);
                return;
            }
            net.game(games.friend,data);
        };
    }
    int number(String key,int fallback){try{return Integer.parseInt(album.get(key,""));}catch(NumberFormatException e){return fallback;}}
    boolean game(){return titles.contains(page);}
    boolean wide(){return game()&&Games.wide(page);}
    boolean calling(){return net.incoming||net.active||net.outgoing;}
    boolean video(){return net.active&&net.video&&net.camera;}
    String webcamCall="";
    private Comms.CaptureScope webcamScope;
    BufferedImage webcamPreview;
    boolean callSelfie;
    Runnable minimizeCall=()->{};
    private String cameraCallId="";
    boolean callGameVideo(){return page.equals("Call")&&video()&&webcamCall.isEmpty();}
    boolean captureFront(){return page.equals("Camera")?selfie:callGameVideo()&&callSelfie;}
    boolean wantsCamera(){return webcamCall.isEmpty()&&(page.equals("Camera")||callGameVideo());}
    void syncCallCamera(){
        String id=net.callId;
        if(!cameraCallId.equals(id)){
            cameraCallId=id;callSelfie=false;
            if(page.equals("Call")||page.equals("Webcam")){frame=null;clearCaptureDetails();}
        }
    }
    void stopCallGameCamera(){
        if(webcamCall.isEmpty()&&net.camera)net.camera(false);
        if(page.equals("Call")||page.equals("Webcam")){frame=null;clearCaptureDetails();}
    }
    void toggleCallCamera(){
        if(!page.equals("Call")||!net.active||!net.video)return;
        syncCallCamera();
        if(!webcamCall.isEmpty()){endWebcam();frame=null;clearCaptureDetails();return;}
        if(net.camera){stopCallGameCamera();return;}
        frame=null;clearCaptureDetails();net.camera(true);
    }
    void flipCallCamera(){
        if(!page.equals("Call")||!net.active||!net.video||!webcamCall.isEmpty())return;
        syncCallCamera();
        boolean sharing=callGameVideo();
        // Revoke queued captures/JPEGs from the old lens before switching. No device access.
        if(sharing)net.camera(false);
        callSelfie=!callSelfie;frame=null;clearCaptureDetails();
        if(sharing)net.camera(true);
    }
    void stopSharedCapture(){
        synchronized(net){
            net.stopCapture();endWebcam();webcamScope=null;callSelfie=false;
            if(page.equals("Call")||page.equals("Webcam")){frame=null;clearCaptureDetails();}
        }
    }
    void openCallWebcam(){
        if(net.cloudMode){info("Cloud uses the Minecraft camera only");return;}
        if(!page.equals("Call")||!net.active||!net.video||!webcamCall.isEmpty())return;
        if(!Webcam.available()){info("Use Game video on Minecraft 1.21.11");return;}
        webcamScope=net.captureScope();
        stopCallGameCamera();open("Webcam");
    }
    boolean webcamValid(){
        return !net.cloudMode&&!webcamCall.isEmpty()&&net.currentCapture(webcamScope)&&net.video&&
                (page.equals("Webcam")||page.equals("Call")&&video());
    }
    void webcamFrame(BufferedImage image){
        synchronized(net){
            if(!webcamValid())return;
            webcamPreview=image;
            if(page.equals("Call")&&video())net.frame(image);
        }
    }
    void endWebcam(){
        synchronized(net){
            if(!webcamCall.isEmpty()&&net.currentCapture(webcamScope)&&net.camera)net.camera(false);
            webcamCall="";webcamPreview=null;
        }
    }
    void webcam(){
        title("Webcam");
        if(net.cloudMode){mid("Minecraft camera only on Cloud",180,300,-16,ink);return;}
        if(webcamPreview!=null)cover(webcamPreview,15,98,330,248,18);
        else{
            rect(15,98,330,248,18,0x1a212d);
            mid(webcamCall.isEmpty()?"Webcam off":"Waiting for permission…",180,220,-19,WHITE);
        }
        mid("Private preview",180,386,-19,ink);
        mid("Uses your computer’s first camera.",180,419,15,sub);
        mid("Sharing sends video to everyone in the call.",180,446,14,sub);
        mid("Leaving the call screen stops the webcam.",180,472,14,sub);
        var scope=webcamScope;
        if(webcamCall.isEmpty()){
            button("Start preview",44,505,272,46,BLUE,()->{
                synchronized(net){
                    if(page.equals("Webcam")&&!net.cloudMode&&net.video&&webcamCall.isEmpty()&&
                       scope==webcamScope&&net.currentCapture(scope)){
                        webcamScope=net.captureScope();
                        webcamCall=net.callId;
                    }
                }
            });
        }else if(webcamPreview!=null){
            button("Share webcam",44,505,272,46,GREEN,()->{
                synchronized(net){
                    if(!page.equals("Webcam")||scope!=webcamScope||webcamPreview==null||!webcamValid())return;
                    net.camera(true);back();
                }
            });
        }
        button("Cancel",104,566,152,40,0x6d7485,this::back);
    }
    boolean quiet(){return album.yes("quiet");}
    void ping(int n){if(volume>0&&(n!=2||!album.yes("alerts.silent")))sound.accept(n);}
    void info(String msg){notify("",msg,"");}
    void notify(String from,String msg,String link){
        note=msg;sender=from;target=link;noticeStart=now;noteUntil=now+3400;
    }
    void away(long elapsedNanos){
        allowance.dismiss();
        sideChat.close(this);if(arcade.round instanceof SoundRound sound)sound.stop(this);callInMenu=false;shell.hide(this);tools.suspend(this);tools.leftWorld();drop.cancel();circle.tick(this,false);
        // Keep relay history and allow a short world transfer without transmitting any media.
        assistant.onHide();photoAlbums.lockIfPrivate(this);youtube.close();tiktok.leave(this);music.close();maps.suspend();snap.leave(this);videoPlayer.pause();focused=lowering=false;shutter=0;frame=null;clearCaptureDetails();endWebcam();google.close();if(page.equals("Camera"))CameraUI.leave(this);
        net.presence(false,caseRgb);
        stopSharedCapture();
        if(net.outgoing||net.incoming||(net.active&&elapsedNanos>60_000_000_000L))net.hangup();
    }
    void tick(double dt,boolean focus){
        now=System.currentTimeMillis();focused=focus;sideChat.sync(this,focus);imports.tick(this);community.tick(this);drafts.sync(this);if(!focus||alarm||net.incoming)photoShare.reset();if(!focus||alarm||net.incoming)photoAlbums.lockIfPrivate(this);photoAlbums.tick(this);assistant.tick();snap.tick(this,focus);if(!focus&&!lowering||alarm||net.incoming){
            if(page.equals("Music"))music.pause();
            if(page.equals("Video"))videoPlayer.pause();
            if(page.equals("Keybinds")&&keybinds.listening())keybinds.leave(this);
        }
        if(recorder.withMic()&&(!focus||calling()||net.recording||net.mic||tools.recording()))recorder.stop();
        shell.tick(this,focus);links.tick(this);tools.tick(this,focus);center.tick(this);drop.tick(this);circle.tick(this,focus);
        allowance.tick(this);
        VideoRecorder.Result recorded=recorder.poll();
        if(recorded!=null){
            if(recorded.path()!=null)info(recorded.error().isEmpty()?"Video saved to Library":"Video saved - "+recorded.error());
            else info(recorded.error().isEmpty()?"No video saved":recorded.error());
        }
        networkUI.tick(this);folders.tick(this);drafts.sync(this);syncCallCamera();
        if(!webcamCall.isEmpty()&&(!focus&&!callInMenu||!webcamValid()))endWebcam();
        if(page.equals("Webcam")&&(!net.currentCapture(webcamScope)||!net.video))back();
        if(dt>0)advanceGame(dt,focus);
        if(!album.error.isEmpty()){info(album.error);album.error="";}
        if(timerEnd!=0&&now>=timerEnd){alarm=true;timerEnd=0;}
        if(shutter!=0&&now>=shutter){shutter=0;if(page.equals("Camera")&&(focus||lowering))snap();}
        if((alarm||net.incoming&&!quiet())&&now-lastRing>1750){lastRing=now;ping(4+(alarm?ring:ContactStyle.ring(this,net.caller)));}
        if((!focus||net.incoming||alarm)&&net.notePending())net.cancelNote();
        if(page.equals("Call")&&!calling()){
            if(endedAt==0)endedAt=now;
            if(now-endedAt>700)back();
        }else endedAt=0;
        if(net.outgoing&&!outbound){noteUntil=0;open("Call");}
        outbound=net.outgoing;
        var reconnect=net.reconnectOffer();
        if(reconnect==null&&retryPrompt!=null){
            retryPrompt=null;if(target.equals("Redial"))noteUntil=0;
        }else if(reconnect!=null&&retryPrompt!=reconnect&&focus&&!alarm&&!calling()&&!shell.guarded(this)&&!page.equals("Lock")&&now>=noteUntil){
            retryPrompt=reconnect;notify(reconnect.peer(),"Reconnected · Tap to call back","Redial");noteUntil=now+6500;
        }
        for(int i=0;i<40;i++){
            var event=net.events.poll();if(event==null)break;
            String a=event.from(),d=event.text();
            switch(event.type()){
                case "ack" -> drafts.ack(this,a,d);
                case "message" -> {
                    if(!net.online||!net.contacts.contains(a)||net.blocked.contains(a))break;
                    if(sideChat.received(this,a))break;
                    if(focus&&page.equals("Thread")&&peer.equals(a)){if(scroll>0)newBelow=true;}
                    else if(!quiet()&&!a.equals(net.me)){notify(a,d,"Thread");ping(2);}
                }
                case "snap" -> {if(!quiet()){notify(a,"New Snap",installed("Snap")?"Snap":"App Store");ping(2);}}
                case "request" -> {if(!quiet()){notify(a,d,"Contacts");ping(2);}}
                case "status" -> {
                    if(d.equals("Unknown contact"))notify("","Check the number in Contacts.","Wi-Fi");
                    else if(d.equals("Request sent if available"))notify("","Request sent if the number is available.","Wi-Fi");
                    else if(!d.equals("Connected")||!calling())notify(a,d,"");
                }
                case "rejectedInvite" -> {
                    if(!net.cloudMode)break;
                    if(arcade.round==null&&arcade.friend.equals(a)&&arcade.token.equals(d))arcade.disconnected(this);
                    for(Games.Game game:games.games)
                        if(game instanceof Games.Versus v&&v.waiting&&v.peer.equals(a)&&v.match.equals(d))v.reset();
                    ready=false;
                }
                case "game" -> {
                    if(!net.online||!net.contacts.contains(a)||net.blocked.contains(a))break;
                    if(d.startsWith("ARCADE:"))arcade.receive(this,a,d.substring(7));
                    else if(d.startsWith("GC:"))center.receive(this,a,d.substring(3));
                    else if(d.startsWith("C19:")){if(net.mediaReady(a))circle.receive(this,a,d.substring(4));}
                    else if(d.startsWith("INVITE:")){
                        String[] parts=d.split(":",3);
                        if(parts.length==3&&titles.contains(parts[1])&&parts[2].matches("[a-z0-9]{1,13}")&&net.online&&net.present.contains(a)){
                            if(parts[1].equals("Rail Runners")||parts[1].equals("Craftle"))break;
                            Games.Versus existing=games.versus(parts[1]);
                            if(existing!=null&&existing.remote()){
                                if(existing.peer.equals(a)&&existing.waiting){
                                    // Crossed invites represent two explicit choices. Both keep the smaller match ID.
                                    if(existing.match.compareTo(parts[2])>0){
                                        String prior=games.friend;
                                        existing.reset();existing.peer=a;existing.local=-1;existing.match=parts[2];existing.setupMatch();
                                        games.friend=games.current==existing?a:prior;
                                        net.game(a,"OK:"+parts[2]);ready=false;
                                    }
                                }else if(!existing.peer.equals(a)||!existing.match.equals(parts[2])){
                                    net.game(a,"QUIT:"+parts[2]);
                                }
                                break;
                            }
                            if(!match.isEmpty()&&(!challenger.equals(a)||!match.equals(d))){
                                net.game(a,"QUIT:"+parts[2]);break;
                            }
                            match=d;challenger=a;selectedGame=parts[1];invitationUntil=now+60000;ready=false;
                            if(!quiet()){notify(a,"Play "+selectedGame+"?","Invitation");ping(2);}
                        }
                    }else{
                        if(d.startsWith("QUIT:")&&a.equals(challenger)&&match.equals("INVITE:"+selectedGame+":"+d.substring(5)))
                            clearInvitation(false);
                        String previous=games.friend;
                        try{games.friend=a;games.receive(d);}finally{games.friend=previous;}
                        if(game()&&d.startsWith("QUIT:"))ready=false;
                    }
                }
            }
        }
        if(!match.isEmpty()&&(!net.online||!net.present.contains(challenger)))clearInvitation(false);
        if(!match.isEmpty()&&invitationUntil>0&&now>=invitationUntil)clearInvitation(true);
        games.checkPeers(net.online,net.present,net.accountEpoch);
        if(games.expireInvites(now,net::game))info("Game invite expired");
        arcade.service(this,dt);sideChat.sync(this,focus);
        tools.reminders(this);
    }
    void clearInvitation(boolean decline){
        if(decline&&!match.isEmpty()&&net.online&&net.present.contains(challenger))
            net.game(challenger,"QUIT:"+match.substring(match.lastIndexOf(':')+1));
        match=challenger=selectedGame="";invitationUntil=0;ready=false;
        if(target.equals("Invitation"))noteUntil=0;
    }
    boolean plays(boolean focus){
        return (game()||page.equals("Arcade"))&&(focus||lowering&&heldPlay())&&!net.incoming&&!alarm;
    }
    void advanceGame(double dt,boolean focus){
        if(!plays(focus)||dt<=0)return;
        if(page.equals("Arcade")){arcade.tick(this,dt);return;}
        games.tick(dt);int snd=games.pollSound();if(snd!=0)ping(snd);
        if(games.current.done&&games.current.best>number("best."+page,0))album.set("best."+page,games.current.best);
    }
    void remember(){
        if(!page.equals(paintedPage))return;
        // Never retain a private notification, interrupted screen, call history or remote video
        // as a screenshot in the app switcher. A later clean render may be remembered normally.
        if(shell.paintedVideo||paintedAlarm||paintedBanner||paintedCall.startsWith("ring:")||
                page.equals("Phone")||page.equals("FaceTime")){recent.remove(page);return;}
        if(page.equals("Arcade")&&arcade.round!=null&&(arcade.round.privateRound()||arcade.minimized)){
            recent.remove(page);return;
        }
        if((Arrays.asList(APPS).contains(page)||Arrays.asList(DOCK).contains(page))&&!page.equals("Camera")&&!Set.of("Library","Snap","YouTube","TikTok","Google","Assistant","AirDrop","Find My","Circle","Wallet","Voice Memos","Calendar","Files","Game Center","Thread","Messages","Contacts","Health","Shortcuts","Widgets","Keybinds").contains(page)){
            recent.remove(page);recent.putFirst(page,resized(wide()?landscape:portrait,wide()?224:126,wide()?126:224));
            if(recent.size()>10)recent.pollLastEntry();
        }
    }
    private BufferedImage cloudAttachment;
    private long attachmentAccount;
    private long endedAt;
    private String coveredMedia="";
    private static boolean mediaPage(String route){
        return switch(route){case "Google","YouTube","TikTok","Video"->true;default->false;};
    }
    private void leaveMedia(String current,String next){
        switch(current){
            case "YouTube" -> youtube.close();
            case "TikTok" -> tiktok.leave(this);
            case "Video" -> videoPlayer.close();
            case "Google" -> {if(next.equals("Lock"))google.lockDuringVerification();else google.close();}
        }
    }
    private void mediaTransition(String next){
        // Temporary controls do not end playback sessions. Any unrelated route still performs full cleanup.
        if(next.equals("Control Center")||next.equals("Recent")){
            if(mediaPage(page)){coveredMedia=page;if(page.equals("Video"))videoPlayer.pause();}
            return;
        }
        if(!coveredMedia.isEmpty()){
            if(!next.equals(coveredMedia))leaveMedia(coveredMedia,next);
            coveredMedia="";
        }
        if(mediaPage(page))leaveMedia(page,next);
    }
    void go(String name){
        displayedProof="";proofAfter=0;
        if(name.equals("Network"))name="Wi-Fi";
        if(net.cloudMode&&name.equals("New Contact"))name="Keypad";
        if(name.equals(page))return;
        sideChat.close(this);
        if(shell.guarded(this)&&!name.equals("Lock")&&!name.equals("Passcode")){shell.unlock(this);return;}
        links.dismiss();
        if(page.equals("Arcade"))arcade.switchAway(this);
        if(page.equals("Attach"))cloudAttachment=null;
        if(page.equals("Photo"))PhotoEditor.leave(this);
        shell.leave(this,name);tools.leave(this,name);center.leave(this,name);circle.leave(this,name);
        if(page.equals("Keybinds"))keybinds.leave(this);
        if(page.equals("Contact"))contactNames.cancel(this);
        if(page.equals("Wi-Fi"))networkUI.exit();
        alerts.leave(this,name);
        photoShare.leaving(page,name);
        if(page.equals("Call"))CallUI.leave(this);
        // Camera sharing is scoped to the call screen, just like physical webcam sharing.
        if(page.equals("Call")&&webcamCall.isEmpty())stopCallGameCamera();
        photoAlbums.leaving(this,name);
        assistant.leave(this,name);
        if(page.equals("Snap"))snap.leave(this);
        mediaTransition(name);
        if(page.equals("Music"))music.close();
        if(!webcamCall.isEmpty()&&!(page.equals("Webcam")&&name.equals("Call")&&video()))endWebcam();
        if(net.notePending())net.cancelNote();
        if(page.equals("Camera")){shutter=0;zoom=1;filter=0;frame=null;clearCaptureDetails();CameraUI.leave(this);}
        motion.begin(this,name,reverse);
        remember();
        sharePosition=false;page=name;input="";scroll=limit=0;select=false;transition=System.currentTimeMillis();dragging=false;ready=false;
        if(game()){
            games.open(page);
            games.current.best=Math.max(games.current.best,number("best."+page,0));
            games.friend=games.current instanceof Games.Versus v&&v.remote()?v.peer:"";
        }
        if(page.equals("Arcade"))arcade.resume(this);
        if(page.equals("Thread")){input="chat."+peer;newBelow=false;lastBubble=null;}
        if(page.equals("Search"))input="search";
        if(AssistantUI.family(page))assistant.enter(this,page);
        if(page.equals("Google"))input="google.query";
        if(page.equals("YouTube"))input="youtube.query";
        if(page.equals("TikTok"))input=TikTokUI.QUERY;
        if(page.equals("Music"))music.enter();
        if(page.equals("App Store")||page.equals("My Apps"))community.refresh();
        if(page.equals("New Contact"))input="username";
        if(page.equals("Keypad")){inputs.remove("digits");input="digits";}
    }
    void open(String name){openAs(name,peer);}
    void openAs(String name,String address){
        drafts.sync(this);
        if(shell.guarded(this)&&!name.equals("Passcode")){shell.unlock(this);return;}
        if(!page.equals(name)){
            if(stack.size()>=24)stack.removeLast();
            stack.push(new Route(page,peer,page.equals("Edit Note")?notesUI.snapshot(this):null));peer=address;go(name);
        }else if(!peer.equals(address)){
            if(page.equals("Contact"))contactNames.cancel(this);
            if(net.notePending())net.cancelNote();
            peer=address;select=false;scroll=limit=0;ready=false;
            if(name.equals("Thread")){input="chat."+peer;newBelow=false;lastBubble=null;}
        }
    }
    void back(){
        if(sideChat.active()){sideChat.close(this);return;}
        if(page.equals("Attach")&&cloudAttachment!=null){cloudAttachment=null;return;}
        if(links.visible()){links.dismiss();ready=false;return;}
        if(page.equals("Arcade")&&arcade.back(this))return;
        if(shell.back(this)||tools.back(this)||center.back(this)||circle.back(this))return;
        if(page.equals("Keybinds")&&keybinds.back(this))return;
        if(page.equals("Contact")&&contactNames.cancel(this))return;
        if(page.equals("Wi-Fi")&&networkUI.back())return;
        if(page.equals("Call")&&CallUI.back(this))return;
        if(page.equals("Lock"))return;
        Route route=stack.pollFirst();
        if(route==null){home();return;}
        peer=route.peer();reverse=true;try{go(route.name());}finally{reverse=false;}
        if(route.note()!=null&&page.equals("Edit Note"))notesUI.restore(this,route.note());
    }
    void home(){if(shell.guarded(this)){shell.unlock(this);return;}stack.clear();go("Home");}
    void lock(){allowance.dismiss();net.hideBalance();stack.clear();go("Lock");shell.arm(this);}
    void thread(String name){openAs("Thread",name);}
    void wake(){wake=System.currentTimeMillis();}
    String get(String key){return inputs.getOrDefault(key,"");}
    void type(String add){
        if(sideChat.active()&&!sideChat.valid(this)){sideChat.close(this);return;}
        if(links.visible())return;
        if(input.isEmpty()||net.incoming||alarm||shell.guarded(this))return;
        if(page.equals("Arcade")&&input.startsWith("party.")&&!arcade.active())return;
        if(page.equals("Google")&&input.equals("google.web")){google.text(add);return;}
        if(page.equals("YouTube")&&input.equals("youtube.web")){youtube.text(add);return;}
        if(page.equals("TikTok")&&input.equals(TikTokUI.WEB)){tiktok.text(add);return;}
        if(input.equals("digits"))add=add.replaceAll("[^0-9]","");
        String value=(select?"":get(input))+add.replaceAll("\\p{Cntrl}","");
        select=false;
        int max=input.equals(TikTokUI.QUERY)?2048:input.startsWith("party.")?80:input.equals("assistant.query")?700:input.equals("assistant.port")?5:input.equals(NotesUI.TITLE)?NotesUI.MAX_TITLE:input.equals(NotesUI.BODY)?NotesUI.MAX_BODY:input.startsWith("chat.")?480:input.equals("digits")?7:input.equals("username")?16:180;
        if(value.length()>max)value=value.substring(0,Character.isHighSurrogate(value.charAt(max-1))?max-1:max);
        inputs.put(input,value);if(input.startsWith("chat."))net.typing(input.substring(5));else if(input.equals("search")||input.equals("store.search")||input.equals("assistant.command"))scroll=0;
    }
    void key(int key,boolean ctrl,String paste){
        if(links.visible())return;
        if(net.incoming||alarm)return;
        if(shell.key(this,key,ctrl,paste))return;
        if(sideChat.active()){
            if(!sideChat.valid(this)||key==258){sideChat.close(this);return;}
            if(key==257){sideChat.send(this);return;}
            if(ctrl&&key==65)select=true;
            else if(ctrl&&key==86)type(paste);
            else if(key==259){
                String v=get(input);
                inputs.put(input,select||v.isEmpty()?"":v.substring(0,EmojiArt.previous(v,v.length())));select=false;
            }
            return;
        }
        if(page.equals("Arcade")){
            if(!arcade.active())return;
            if(input.startsWith("party.")){
                if(ctrl&&key==65)select=true;
                else if(ctrl&&key==86)type(paste);
                else if(key==259){
                    String v=get(input);
                    inputs.put(input,select||v.isEmpty()?"":v.substring(0,EmojiArt.previous(v,v.length())));select=false;
                }else if(key==257)arcade.key(this,key);
            }else arcade.key(this,key);
            return;
        }
        if(page.equals("Google")&&input.equals("google.web")){google.key(key,ctrl,paste);return;}
        if(page.equals("YouTube")&&input.equals("youtube.web")){youtube.key(key,ctrl,paste);return;}
        if(page.equals("TikTok")&&input.equals(TikTokUI.WEB)){tiktok.key(key,ctrl,paste);return;}
        if(key==258){if(!page.equals("Lock")){if(page.equals("Recent"))back();else open("Recent");}return;}
        if(game()){games.key(key);return;}
        if(key==257&&page.equals("Lock")){home();return;}
        if(key==32&&page.equals("Camera")){take();return;}
        if(key==32&&page.equals("Music")){music.toggle();return;}
        if(key==32&&page.equals("Video")){videoPlayer.toggle();return;}
        if(input.isEmpty())return;
        if(ctrl&&key==65)select=true;
        else if(ctrl&&key==86){if(input.equals("digits"))pasteNumber(paste);else type(paste);}
        else if(key==259){
            String v=get(input);
            inputs.put(input,select||v.isEmpty()?"":v.substring(0,EmojiArt.previous(v,v.length())));select=false;
        }else if(key==257){
            switch(page){
                case "Thread" -> send();
                case "Google" -> google.search(this);
                case "YouTube" -> youtube.search(this);
                case "TikTok" -> tiktok.search(this);
                case "Assistant" -> assistant.submit(this);
                case "Assistant Models" -> {if(input.equals("assistant.port"))assistant.detect(this);else if(assistant.applyPort(this)&&!get("assistant.model").isBlank())assistant.choose(this,get("assistant.model").strip());}
                case "Edit Note" -> notesUI.enter(this);
                case "New Album" -> photoAlbums.create(this);
                case "Hidden Gate","Hide Gate","Change Password" -> {if(input.equals("hidden.pass")&&(!photoAlbums.vault.configured()||page.equals("Change Password")))input="hidden.confirm";else photoAlbums.submit(this);}
                case "New Contact" -> request();
                case "Contact" -> contactNames.save(this);
                case "Keypad" -> callNumber(false);
                default -> input="";
            }
        }
    }
    void click(int x,int y,int button){
        if(!page.equals(paintedPage)||paintedAlarm!=alarm||paintedAccount!=net.accountEpoch||!paintedCall.equals(overlayCall())){ready=false;dragging=false;return;}
        if(!ready||(!net.incoming&&!alarm&&motion.running(System.currentTimeMillis()-transition)&&System.currentTimeMillis()-transition<112))return;
        if(sideChat.active()&&button==1){sideChat.close(this);return;}
        if(!sideChat.active()&&!links.visible()&&shell.press(this,x,y,button))return;
        if(button==1&&!game()){if(!net.incoming&&!alarm)back();return;}
        for(int i=hits.size()-1;i>=0;i--){
            Hit z=hits.get(i);
            if(z.box().contains(x,y)){ready=false;z.action().run();return;}
        }
        if(page.equals("Maps")&&!net.incoming&&!alarm&&maps.click(this,x,y))return;
        if(page.equals("TikTok")&&!net.incoming&&!alarm&&tiktok.click(this,x,y))return;
        if(page.equals("YouTube")&&!net.incoming&&!alarm&&youtube.click(this,x,y))return;
        if(page.equals("Google")&&!net.incoming&&!alarm&&google.click(this,x,y))return;
        if(page.equals("Arcade")&&!net.incoming&&!alarm){dragging=true;arcade.click(this,x,y,button);return;}
        if(game()&&!net.incoming&&!alarm){dragging=true;games.click(x,y,button);}
        else if(page.equals("Lock")&&!net.incoming&&!alarm)home();
    }
    void drag(int x,int y){if(shell.drag(this,x,y))return;if(page.equals("Arcade")&&dragging&&!net.incoming&&!alarm)arcade.drag(this,x,y);if(game()&&dragging&&!net.incoming&&!alarm)games.drag(x,y);}
    void release(int x,int y){
        if(shell.release(this,x,y))return;
        if(dragging&&!net.incoming&&!alarm&&!links.visible()&&paintedAccount==net.accountEpoch){
            if(page.equals("TikTok"))tiktok.release(x,y);
            if(page.equals("YouTube"))youtube.surface.end(youtube.view,x,y-YouTubeUI.TOP,false);
            if(page.equals("Google")&&google.webFocused())google.surface.end(google.view,x,y-138,false);
        }
        if(page.equals("Arcade")&&dragging&&!net.incoming&&!alarm)arcade.release(this,x,y);if(dragging&&game()&&!net.incoming&&!alarm)games.release(x,y);dragging=false;}
    void scroll(double n){if(links.visible())return;if(sideChat.active()){sideChat.scroll(n);return;}if(page.equals("Home")&&!net.incoming&&!alarm){int pages=Math.max(1,((int)shell.apps(this).size()+19)/20);if(n!=0)homePage=Math.clamp(homePage+(n<0?1:-1),0,pages-1);return;}if(page.equals("TikTok")&&!net.incoming&&!alarm){tiktok.scroll(n);return;}if(page.equals("YouTube")&&!net.incoming&&!alarm){youtube.scroll(n);return;}if(page.equals("Google")&&!net.incoming&&!alarm){google.scroll(n);return;}scroll=Math.clamp(scroll+(int)(n*(page.equals("Thread")?42:-42)),0,limit);}
    BufferedImage wall(){String name=album.get("wall",WALLS[0]);return name.equals("Custom")?(album.custom==null?art(WALLS[0]):album.custom):art(name);}
    static final DateTimeFormatter DAYTIME=DateTimeFormatter.ofPattern("HH:mm",Locale.ENGLISH);
    DateTimeFormatter timeStyle(){return album.yes("clock24")?DAYTIME:SHORT;}
    String clock(){return LocalTime.now().format(timeStyle());}
    static String duration(long t){long s=Math.max(t,0)/1000;return "%02d:%02d".formatted(s/60,s%60);}
    int unread(String p){return (int)net.messages(p).stream().filter(m->m.from().equals(p)&&!m.read()).count();}
    int unread(){return net.contacts.stream().mapToInt(this::unread).sum();}
    private String overlayCall(){
        if(net.incoming)return "ring:"+net.callId+":"+net.caller+":"+net.video;
        // A painted control belongs to its call screen and phase, including non-media
        // actions (Play, Message, People and preview). Reject an old room's hitset.
        if(page.equals("Call"))return (net.active?"active:":net.outgoing?"outgoing:":"ended:")
                +net.callId+":"+net.caller+":"+net.video;
        return "";
    }
    BufferedImage render(){return renderAt(System.currentTimeMillis());}
    BufferedImage renderAt(long timestamp){
        if((net.incoming||alarm)&&PhotoAlbums.privatePage(page))photoAlbums.lockIfPrivate(this);
        drafts.sync(this);
        paintedPage=page;paintedCall=overlayCall();paintedAlarm=alarm;paintedBanner=false;paintedAccount=net.accountEpoch;
        now=timestamp;boolean wide=wide();
        if(wide&&landscape==null){landscape=canvas(640*density,360*density);side=canvas(680*density,396*density);}
        if(!wide&&density>=3){landscape=null;side=null;}
        BufferedImage screen=wide?landscape:portrait;
        start(screen,album.yes("dark"),density);hits.clear();ready=true;
        rect(0,0,w,h,0,paper);
        boolean glass=Set.of("Lock","Home","Search","Recent","Notification Center").contains(page);
        if(glass){handset.background(this);shell.background(this);if(!page.equals("Home"))tint(0,0,w,h,0,BLACK,page.equals("Lock")?41:132);}
        if(game()){
            games.draw(g,w,h,now/1000.0);center.capture(this,screen);
            if(!center.viewer().isEmpty()){tint(w/2-48,3,96,28,12,0xbb193d,230);mid("Stop live",w/2,17,-13,WHITE);hit(w/2-48,3,96,28,()->center.stop(this));}
        }
        else if(page.startsWith("@"))community.draw(this);
        else switch(page){
            case "My Apps" -> community.store(this);
            case "Lock" -> lockscreen();
            case "Arcade" -> arcade.draw(this);
            case "Game Center","Wallet" -> center.draw(this);
            case "AirDrop","Circle","Find My" -> circle.draw(this);
            case "Files","Voice Memos","Compass","Calendar","Shortcuts","Health" -> tools.draw(this);
            case "Control Center","Appearance","Arrange","Widgets","Performance","Passcode","Folder","Emoji" -> shell.draw(this);
            case "Home" -> launcher();
            case "Search" -> search();
            case "Recent" -> recents();
            case "Notifications" -> Alerts.settings(this);
            case "Notification Center" -> alerts.center(this);
            case "Lock Screen" -> Alerts.customize(this);
            case "Settings" -> settings();
            case PrivacyControls.PAGE -> privacy.draw(this);
            case AllowanceUI.PAGE -> allowance.draw(this);
            case "Keybinds" -> keybinds.draw(this);
            case "User Guide" -> userGuide.index(this);
            case "Guide article" -> userGuide.article(this);
            case "Wallpaper" -> wallpaper();
            case "Wi-Fi" -> networkUI.draw(this);
            case "Display" -> quality.draw(this);
            case "Keypad" -> keypad();
            case "Clock" -> clockApp();
            case "App Store" -> store();
            case "Google" -> google.draw(this);
            case "YouTube" -> youtube.draw(this);
            case "TikTok" -> tiktok.draw(this);
            case "Assistant","Assistant Models","Assistant Import","Assistant Setup","Assistant Bundles","Assistant Commands","Assistant Context","Assistant Sources","Assistant Clear" -> assistant.draw(this);
            case "Maps" -> maps.draw(this);
            case "Snap" -> snap.draw(this);
            case "Notes","Edit Note" -> notesUI.draw(this);
            case "Weather" -> weatherUI.draw(this);
            case "Music" -> music.draw(this);
            case "Camera" -> camera();
            case "Webcam" -> webcam();
            case "Library","Attach" -> gallery();
            case "Albums" -> photoAlbums.albumIndex(this);
            case "New Album" -> photoAlbums.newAlbum(this);
            case "Photo Albums" -> photoAlbums.membership(this);
            case "Photo Album","Hidden" -> photoAlbums.grid(this);
            case "Hidden Gate","Hide Gate","Change Password" -> photoAlbums.gateDraw(this);
            case "Hidden Photo" -> photoAlbums.hiddenPhoto(this);
            case "Delete Photo","Delete Hidden Photo" -> photoAlbums.confirmDelete(this);
            case "Videos" -> videos();
            case "Video" -> videoPlayer.draw(this);
            case "Photo" -> view();
            case "Photo Share","Nearby Toss" -> photoShare.draw(this);
            case "Contacts","Messages","FaceTime","Phone","Invite","Share","Blocked" -> contacts();
            case "Contact" -> contact();
            case "Safety code" -> safety();
            case "New Contact" -> add();
            case "Thread" -> chat();
            case "Play","Invitation" -> challenge();
            case "Choose player" -> chooseRival();
            case "Call" -> call();
        }
        boolean black=Set.of("Arcade","Control Center","Camera","Call","Photo","Video","Photo Share","Nearby Toss").contains(page);
        if(!game()&&!page.equals("Camera"))status(glass||black?WHITE:ink);
        else if(net.active){tint(w/2-38,h-39,76,18,9,0x008b4b,205);mid(duration(now-net.callSince),w/2,h-30,-12,WHITE);hit(w/2-38,h-40,76,20,()->open("Call"));}
        rect(w/2-60,h-10,120,5,3,glass||game()||black?WHITE:ink);
        shell.overlay(this);sideChat.draw(this);
        hit(w/2-82,h-20,164,20,()->{if(page.equals("Home"))open("Recent");else home();});
        if(shell.guarded(this)&&!net.incoming&&!alarm){hits.clear();hit(0,0,w,h,()->shell.unlock(this));if(page.equals("Passcode"))shell.passcode(this);}
        else if(links.visible()&&!net.incoming&&!alarm)links.draw(this);
        else if(page.equals("Lock")&&!net.incoming&&!alarm&&(now>=noteUntil||Alerts.social(this))){
            Alerts.stack(this);
        }else if(banner()&&(net.incoming||alarm||!page.equals("Notification Center")||!Alerts.social(this))){
            int x=(w-340)/2,y=page.equals("Lock")?237:29;
            if(!net.incoming&&!alarm&&now<noteUntil&&!page.equals("Lock"))
                y-=(int)(100*(1-Math.min(Motion.ease((now-noticeStart)/220.0),Motion.ease((noteUntil-now)/190.0))));
            paintedBanner=true;if(net.incoming||alarm)maskInterrupt();
            notification(x,y);
        }
        if(allowance.warningVisible(this)){paintedBanner=true;allowance.warning(this);}
        int dim=(int)Math.max(0,200-(now-wake)*.69);
        if(dim>0)tint(0,0,w,h,0,BLACK,dim);
        g.dispose();
        return handset.present(this,screen,wide);
    }
    /** A RING may arrive during drawing, after the entry-time vault lock check.
     * Never composite a translucent alert over already painted private pixels. */
    void maskInterrupt(){
        hits.clear();
        if(PhotoAlbums.privatePage(paintedPage))rect(0,0,w,h,0,BLACK);
        else tint(0,0,w,h,0,BLACK,91);
    }
    void status(int c){handset.status(this,c);}
    boolean banner(){return net.incoming||alarm||!shell.guarded(this)&&now<noteUntil;}
    BufferedImage hud(){
        drafts.sync(this);
        start(alert,true,density);g.setComposite(AlphaComposite.Clear);g.fillRect(0,0,w,h);g.setComposite(AlphaComposite.SrcOver);
        int size=hits.size();var incoming=Alerts.incoming(this);
        if(incoming!=null){
            tint(10,3,340,64,18,WHITE,245);Alerts.incomingAvatar(this,incoming,42,35,21);
            text(fit(Alerts.incomingTitle(this,incoming),251,-16),75,22,-16,BLACK);
            text(fit((incoming.video()?"FaceTime":"Phone")+"  -  "+hudHint,259,13),75,46,13,0x474853);
        }else if(banner())notification(10,3);
        else if(net.active||net.outgoing){
            tint(66,6,228,57,24,BLACK,225);
            mid((net.mic?"Mic on  -  ":"Mic off  -  ")+(net.active?duration(now-net.callSince):"Calling."),180,34,-17,WHITE);
        }
        hits.subList(size,hits.size()).clear();g.dispose();return alert;
    }
    void notification(int x,int y){
        var incoming=Alerts.incoming(this);boolean inc=incoming!=null;
        String a=inc?Alerts.incomingTitle(this,incoming):alarm?"Timer":now>=noteUntil?"Messages":sender.isEmpty()?"Pocket":sender;
        String b=inc?(incoming.video()?"FaceTime Video":"Voice call"):alarm?"Time’s up":now>=noteUntil?unread()+" unread messages":note;
        if(!inc&&!alarm&&now<noteUntil&&Alerts.social(this)){a=Alerts.sender(this,a);b=Alerts.preview(this,b);}
        tint(x,y,340,64,19,0x16181f,239);
        if(inc)Alerts.incomingAvatar(this,incoming,x+34,y+32,21);else icon(alarm?"Clock":target.equals("Contacts")?"Contacts":"Messages",x+34,y+32,39);
        boolean named=!inc&&!alarm&&!sender.isEmpty()&&!album.yes("alerts.anonymous")&&Alerts.current(this);
        text(fit(named?displayPeer(a):a,inc?151:240,-16),x+64,y+21,-16,WHITE);text(fit(b,inc?151:alarm?149:258,14),x+64,y+43,14,0xdadce3);
        if(inc){
            dot(x+243,y+32,21,RED);CallUI.glyph(g,"end",x+243,y+32,WHITE);
            hit(x+218,y+7,50,50,()->Alerts.answer(this,incoming,false));
            dot(x+301,y+32,21,GREEN);CallUI.glyph(g,incoming.video()?"video":"answer",x+301,y+32,WHITE);
            hit(x+275,y+7,53,50,()->Alerts.answer(this,incoming,true));
        }else if(alarm)button("Stop",x+247,y+12,79,40,RED,()->alarm=false);
        else hit(x,y,340,64,()->{
            if(Alerts.social(this)&&!Alerts.current(this)){noteUntil=0;return;}
            if(now>=noteUntil)open("Messages");
            else if(target.equals("Redial"))net.redial(retryPrompt);
            else if(target.equals("Thread"))thread(sender);else if(!target.isEmpty())open(target);
            noteUntil=0;
        });
    }
    void lockscreen(){alerts.lock(this);}
    boolean installed(String name){if(name.startsWith("@"))return community.keys().contains(name)&&album.get("hide."+name,"true").equals("false");return !album.get("hide."+name,(name.equals("8 Block Pool")||name.equals("Stone Paper Scissors")||OPTIONAL_APPS.contains(name))?"true":"false").equals("true");}
    void app(String name,int x,int y,boolean dock){
        tint(x-30,y-29,60,60,13,BLACK,28);
        if(name.equals("Folder")){
            tint(x-30,y-30,60,60,15,0xb3c5e2,196);
            int count=0;
            for(String child:shell.all(this))if(album.yes("group."+child)){
                icon(child,x-17+count%3*17,y-17+count/3*17,15);
                if(++count==9)break;
            }
        }else icon(name,x,y,60);
        if(!dock){
            String s=name.equals("Stone Paper Scissors")?"RPS":community.label(name);
            handset.label(this,s,x,y+41,79,12);
        }
        int badge=name.equals("Messages")?unread():name.equals("Contacts")?net.requests.size():name.equals("Snap")?net.snapOffers().size():0;
        if(badge>0){dot(x+26,y-26,12,RED);mid(""+Math.min(99,badge),x+26,y-26,-12,WHITE);}
        hit(x-36,y-34,72,dock?68:84,()->open(name));
    }
    void launcher(){
        tint(0,0,w,h,0,BLACK,30);
        arcade.resumeButton(this);
        List<String> apps=shell.apps(this);
        int pages=Math.max(1,(apps.size()+19)/20);homePage=Math.clamp(homePage,0,pages-1);
        for(int j=homePage*20;j<Math.min(apps.size(),homePage*20+20);j++){int i=j%20;app(apps.get(j),55+(i%4)*83,97+(i/4)*85,false);}
        tint(92,503,176,28,14,BLACK,118);
        if(homePage>0){mid("‹",110,515,-20,WHITE);hit(84,498,45,38,()->homePage--);}
        if(homePage<pages-1){mid("›",250,515,-20,WHITE);hit(230,498,42,38,()->homePage++);}
        var pen=(Graphics2D)g.create();pen.setColor(Color.WHITE);pen.setStroke(new BasicStroke(1.65f));
        pen.drawOval(149,511,9,9);pen.drawLine(157,519,161,523);pen.dispose();
        handset.label(this,"Search",189,517,51,13);hit(130,498,100,38,()->open("Search"));
        handset.dock(this);
        for(int i=0;i<4;i++)if(installed(DOCK[i]))app(DOCK[i],60+80*i,580,true);
    }
    void search(){
        field("search","Search apps",18,48,324);
        int y=105-scroll;List<String> apps=new ArrayList<>(Arrays.asList(APPS));apps.addAll(Arrays.asList(DOCK));apps.addAll(community.keys());
        for(String name:apps)if(installed(name)&&community.label(name).toLowerCase(Locale.ROOT).contains(get("search").toLowerCase(Locale.ROOT))){
            if(y>=103&&y<565){tint(18,y,324,52,14,BLACK,148);icon(name,48,y+26,38);text(fit(community.label(name),240,-16),81,y+26,-16,WHITE);hit(18,y,324,52,()->open(name));}
            y+=57;
        }
        limit=Math.max(0,y+scroll-600);scroll=Math.min(limit,scroll);
    }
    void recents(){
        mid("Recently opened",180,67,-20,WHITE);
        if(recent.isEmpty())mid("Open an app to see it here",180,285,16,WHITE);
        int i=0;
        for(var item:recent.entrySet()){
            String name=item.getKey();int x=25+160*(i%2),y=120+(i++/2)*254-scroll;
            if(y<82||y>409)continue;
            icon(name,x+11,y-18,23);text(fit(name,93,-13),x+28,y-17,-13,WHITE);mid("×",x+137,y-18,-18,WHITE);
            rect(x,y,142,213,11,BLACK);cover(item.getValue(),x+4,y+4,134,205,8);
            hit(x,y,142,213,()->{back();open(name);});hit(x+122,y-33,30,30,()->{recent.remove(name);scroll=0;});
        }
        limit=Math.max(0,((i+1)/2-2)*254);
    }
    void title(String s){
        rect(0,28,w,60,0,paper);
        text("‹ Back",15,54,-16,accent);mid(s,180,54,-19,ink);hit(0,29,82,54,this::back);
    }
    void row(int y,String name,String value,Runnable action){
        row(y,name,value,0,h,action);
    }
    private void row(int y,String name,String value,int top,int bottom,Runnable action){
        rect(15,y,330,46,13,tile);text(name,31,y+23,16,ink);
        right(fit(value,Math.max(40,257-width(name,16)),15),312,y+23,15,sub);
        right("›",332,y+22,-22,sub);AppPanel.tap(this,15,y,330,46,top,bottom,action);
    }
    void toggle(int y,String name,String key){
        boolean b=album.yes(key);rect(15,y,330,46,13,tile);text(name,31,y+23,16,ink);
        rect(284,y+10,45,26,13,b?GREEN:0x9797a0);dot(b?316:297,y+23,11,WHITE);hit(15,y,330,46,()->album.set(key,!b));
    }
    void field(String key,String hint,int x,int y,int wi){
        boolean active=key.equals(input);
        rect(x,y,wi,42,13,active?BLUE:line);rect(x+2,y+2,wi-4,38,11,tile);
        String v=get(key);if(key.startsWith("hidden."))v="•".repeat(v.length());
        if(active&&select&&!v.isEmpty())tint(x+10,y+7,wi-20,28,2,BLUE,65);
        if(width(v,16)>wi-36){
            // Only measure the short, visible tail. Never split an emoji or a block tag.
            int i=v.length();
            while(i>0){
                int prev=EmojiArt.previous(v,i);
                if(width(v.substring(prev),16)>wi-36)break;
                i=prev;
            }
            v=v.substring(i);
        }
        boolean empty=v.isEmpty();text(empty?hint:v,x+14,y+21,16,empty?sub:ink);
        if(active&&now%1050<620)rect(x+14+width(v,16),y+10,2,22,0,BLUE);
        hit(x,y,wi,42,()->{input=key;select=false;});
    }
    void settings(){settingsUI.draw(this);}
    void wallpaper(){
        title("Wallpaper & case");
        for(int i=0;i<3;i++){
            String name=WALLS[i];int x=15+i*112;boolean on=album.get("wall",WALLS[0]).equals(name);
            rect(x,95,105,184,15,on?BLUE:line);cover(art(name),x+3,98,99,178,12);mid(name,x+52,298,-13,on?accent:ink);
            hit(x,95,105,210,()->album.set("wall",name));
        }
        text("Case color",19,344,-17,ink);
        for(int i=0;i<CASES.length;i++){
            int rgb=CASES[i],x=42+i*55;if(rgb==caseRgb)dot(x,391,24,ink);dot(x,391,21,paper);dot(x,391,19,rgb);
            hit(x-23,365,46,52,()->{caseRgb=rgb;album.set("case",rgb);});
        }
        row(444,"Use a photo","Library",()->open("Library"));
        row(495,"Load wallpaper.png","",()->{album.reload();if(album.custom!=null)album.set("wall","Custom");else info("Place wallpaper.png in the phone folder");});
        row(546,"Open phone folder","",openFolder);
    }
    void clockApp(){
        Everyday.clock(this,stopPast+(stopStart==0?0:now-stopStart),timerEnd,
            ()->{stopStart=stopPast=0;},
            ()->{if(stopStart==0)stopStart=now;else{stopPast+=now-stopStart;stopStart=0;}},
            ()->timerEnd=0,m->timerEnd=now+m*60000L,stopStart!=0);
    }
    void store(){Everyday.store(this);}
    void camera(){CameraUI.draw(this);}
    void take(){if(shutter!=0)shutter=0;else if(delay==0)snap();else shutter=now+delay*1000;}
    void snap(){
        if(directPreview){requestPhoto=true;return;}
        saveShot();
    }
    void saveShot(){
        requestPhoto=false;now=System.currentTimeMillis();
        if(frame==null){info("Camera not ready");return;}
        PhotoDetails details=captureDetails(frame);
        BufferedImage result=CameraUI.shot(this);if(result==null)return;
        photoShare.capture(this,result,details);flash=now+115;ping(3);
    }
    void sharing(){
        rect(15,81,330,42,12,tile);
        text("Include current XYZ",31,102,16,ink);
        rect(284,89,45,26,13,sharePosition?GREEN:0x9797a0);
        dot(sharePosition?316:297,102,11,WHITE);
        hit(15,81,330,42,()->sharePosition=!sharePosition);
    }
    boolean sendPhoto(String to,BufferedImage pic){
        if(net.cloudMode&&!net.present.contains(to)){info("Friend offline");return false;}
        if(!net.online){info("Connect to send photos");return false;}
        if(pic==null||!net.contacts.contains(to)){info("Choose a contact");return false;}
        String coords=!net.cloudMode&&sharePosition?location.get():"";
        net.photo(to,pic,coords);sharePosition=false;return true;
    }
    void gallery(){
        boolean attach=page.equals("Attach");
        title(attach?"Choose a photo":"");
        if(attach&&net.cloudMode){
            if(cloudAttachment!=null&&attachmentAccount!=net.accountEpoch)cloudAttachment=null;
            if(cloudAttachment!=null){
                BufferedImage pic=cloudAttachment;
                double scale=Math.min(312d/pic.getWidth(),330d/pic.getHeight());
                int w=Math.max(1,(int)(pic.getWidth()*scale)),h=Math.max(1,(int)(pic.getHeight()*scale));
                mid(fit("Send to "+displayPeer(peer)+"?",312,-20),180,105,-20,ink);
                g.drawImage(pic,180-w/2,303-h/2,w,h,null);
                mid("End-to-end encrypted when sent",180,496,15,sub);
                mid("No coordinates attached",180,518,14,sub);
                button("Cancel",19,550,150,44,0x667486,()->cloudAttachment=null);
                button("Send photo",191,550,150,44,BLUE,()->{
                    if(net.cloudMode&&attachmentAccount==net.accountEpoch&&cloudAttachment==pic&&sendPhoto(peer,pic)){
                        cloudAttachment=null;back();scroll=0;
                    }
                });
                return;
            }
            mid("Tap a photo to preview it.",180,104,15,sub);
        }else if(attach)sharing();
        int columns=attach?4:Math.clamp(number("gallery.columns",3),3,5);
        if(!attach){
            mid("Library",180,45,-19,ink);
            button("Videos",43,65,107,34,BLUE,()->open("Videos"));
            button("Albums",156,65,105,34,BLUE,()->open("Albums"));
            button("Folder",267,65,81,34,BLUE,()->folders.request(PocketFolders.Folder.PHOTOS));
            for(int n=3;n<=5;n++){
                int cx=267+(n-3)*33,col=n;
                dot(cx,46,15,columns==n?BLUE:line);
                mid(""+n,cx,46,-14,columns==n?WHITE:ink);
                hit(cx-16,29,32,34,()->{scroll=0;album.set("gallery.columns",col);});
            }
        }
        if(album.pics.isEmpty()){
            mid("No photos yet",180,265,-22,ink);button("Open camera",94,311,172,42,BLUE,()->open("Camera"));
        }
        int top=attach?132:106,step=344/columns,size=step-4;
        Shape before=g.getClip();g.clipRect(0,top,360,614-top);
        int i=0;
        for(BufferedImage b:album.pics){
            int x=10+i%columns*step,y=top+(i++/columns)*step-scroll;
            if(y+size<top||y>=614)continue;
            cover(b,x,y,size,size,5);
            int y0=Math.max(top,y),y1=Math.min(614,y+size);
            hit(x,y0,size,y1-y0,()->{if(attach){if(net.cloudMode){cloudAttachment=b;attachmentAccount=net.accountEpoch;}else if(sendPhoto(peer,b)){back();scroll=0;}}else {photo=b;photoOrigin="";open("Photo");}});
        }
        g.setClip(before);
        limit=Math.max(0,((i+columns-1)/columns)*step-(614-top));
        scroll=Math.min(scroll,limit);
    }
    void videos(){
        title("Videos");
        button("Open folder",205,66,143,34,BLUE,openVideos);
        var files=recorder.clips();
        if(files.isEmpty()){
            mid("No videos yet",180,265,-22,ink);
            button("Open camera",94,311,172,42,BLUE,()->open("Camera"));
        }
        int top=106,step=57;
        Shape before=g.getClip();g.clipRect(0,top,360,614-top);
        for(int n=0;n<files.size();n++){
            Path file=files.get(n);int y=top+n*step-scroll;
            if(y+46<top||y>=614)continue;
            String name=file.getFileName().toString();
            row(y,"Video "+(n+1),name.startsWith("Pocket-")?name.substring(7,Math.min(name.length(),22)):fit(name,150,15),top,614,()->{open("Video");videoPlayer.open(file);});
        }
        g.setClip(before);limit=Math.max(0,files.size()*step-(614-top));scroll=Math.min(limit,scroll);
    }
    void view(){photoShare.view(this);PhotoEditor.draw(this);}
    void request(){
        if(net.cloudMode){open("Keypad");return;}
        String name=get("username").strip();
        if(!Wire.name(name)||name.equalsIgnoreCase(net.me)){info("Enter a different Minecraft username");return;}
        net.request(name);inputs.remove("username");back();
    }
    void trustedWarning(int y){
        mid("Only add trusted friends.",180,y,-14,RED);
        mid(net.cloudMode?"Confirm their number before accepting.":"Adding strangers could expose your IP address.",180,y+18,13,sub);
    }
    void add(){
        if(!net.online){title("New Contact");Everyday.empty(this,"Contacts",false);return;}
        title("New Contact");text("Minecraft username",20,133,-19,ink);
        field("username","Username",17,163,326);button("Send request",17,232,326,45,BLUE,this::request);
        trustedWarning(291);
        mid("You can also use their Pocket number.",180,338,14,sub);
        if(!net.online)row(361,"Wi-Fi & calling","Set up",()->open("Wi-Fi"));
        else row(361,"Add by Pocket number","Keypad",()->open("Keypad"));
        row(417,"Wi-Fi & calling","Open",()->open("Wi-Fi"));
        mid("Check the number with your friend.",180,497,14,sub);
    }
    void dial(String name,boolean video){
        if(calling()){open("Call");return;}
        if(!net.online||!net.present.contains(name)){info(displayPeer(name)+" is offline");return;}
        net.call(name,video);info("Calling "+displayPeer(name)+"…");
    }
    // Keep the server ID for contact lookups, storage, blocking and routing.
    String displayPeer(String id){
        String saved=ContactNames.label(this,id);
        return saved.isEmpty()?originalPeer(id):saved;
    }
    String originalPeer(String id){
        if(id==null)return "";
        if(net.cloudMode&&id.length()==8&&(id.charAt(0)=='P'||id.charAt(0)=='N')){
            for(int i=1;i<8;i++)if(id.charAt(i)<'0'||id.charAt(i)>'9')return id;
            return formatNumber(id.substring(1));
        }
        return id;
    }
    static String formatNumber(String digits){
        if(digits==null||digits.isEmpty())return "";
        return digits.length()>3?digits.substring(0,3)+"-"+digits.substring(3):digits;
    }
    String contactByNumber(){
        String n=get("digits");
        for(var entry:net.numbers.entrySet())if(entry.getValue().equals(n)&&net.contacts.contains(entry.getKey()))return entry.getKey();
        return "";
    }
    void callNumber(boolean video){
        if(!net.online){open("Wi-Fi");return;}
        String digits=get("digits"),who=contactByNumber();
        if(!digits.matches("[0-9]{7}")){info("Enter a 7-digit Pocket number");return;}
        if(digits.equals(net.number)){info("That’s your number");return;}
        if(who.isEmpty()){info("Send a contact request first");return;}
        dial(who,video);
    }
    void pasteNumber(String value){
        if(!page.equals("Keypad")||alarm||net.incoming)return;
        if(value==null||value.length()>32||!value.strip().matches("[1-9][0-9]{2}[- ]?[0-9]{4}")){
            info("Paste one 7-digit Pocket number");return;
        }
        input="digits";select=false;
        inputs.put("digits",value.strip().replace("-","").replace(" ",""));
    }
    void copyNumber(){
        String number=net.number;
        if(!net.online||!number.matches("[1-9][0-9]{6}"))return;
        try{copy.accept(number);info("Pocket number copied");}
        catch(RuntimeException ex){info("Clipboard unavailable");}
    }
    void keypad(){
        title("Keypad");
        String digits=get("digits"),name=contactByNumber();
        if(net.number.isEmpty()){
            mid("Set up Wi-Fi & calling",180,89,-15,accent);
            hit(55,73,250,32,()->open("Wi-Fi"));
        }else{
            mid("My number   "+formatNumber(net.number)+"    Copy",180,89,-15,accent);
            hit(55,73,250,32,this::copyNumber);
        }
        mid(net.cloudMode?"Your friend must approve the request.":"Only add people you know.",180,116,13,sub);
        mid(digits.isEmpty()?"Enter number":formatNumber(digits),180,150,digits.isEmpty()?25:35,digits.isEmpty()?sub:ink);
        if(!name.isEmpty()){
            String label=net.cloudMode&&ContactNames.label(this,name).isEmpty()?"View contact":displayPeer(name);
            mid(fit(label,196,-15)+"  ·  "+(net.present.contains(name)?"Online":"Offline"),180,187,-15,accent);
            hit(36,169,288,36,()->{if(net.contacts.contains(name))openAs("Contact",name);});
        }else if(digits.length()==7&&!digits.equals(net.number)&&net.online){
            mid("Send contact request",180,186,-16,accent);
            hit(67,167,226,38,()->{if(digits.equals(get("digits"))&&net.online)net.requestNumber(digits);});
        }else mid(digits.equals(net.number)&&!digits.isEmpty()?"That's your number":net.cloudMode?"Enter a friend’s seven-digit number.":"Only add trusted friends. Your IP may be visible.",180,186,13,sub);
        String[] letters={"","ABC","DEF","GHI","JKL","MNO","PQRS","TUV","WXYZ","+"};
        for(int i=0;i<10;i++){
            String digit=""+((i+1)%10);
            int x=i==9?180:89+i%3*91,y=244+i/3*74;
            dot(x,y,32,dark?0x2c2c2e:0xe3e3e8);
            mid(digit,x,y-(i==0?0:6),28,ink);
            mid(letters[i],x,y+14,-10,ink);
            hit(x-35,y-35,70,70,()->{input="digits";type(digit);});
        }
        mid("Paste",89,466,-15,accent);
        hit(47,438,84,57,()->{
            try{pasteNumber(clipboard.get());}catch(RuntimeException ex){info("Clipboard unavailable");}
        });
        if(!digits.isEmpty()){
            mid("Delete",273,466,-15,accent);hit(230,438,88,57,()->key(259,false,""));
        }
        dot(134,551,32,GREEN);CallUI.glyph(g,"answer",134,551,WHITE);
        dot(226,551,32,BLUE);CallUI.glyph(g,"video",226,551,WHITE);
        hit(98,515,72,72,()->callNumber(false));hit(190,515,72,72,()->callNumber(true));
        mid("Audio",134,600,-13,sub);mid("Video",226,600,-13,sub);
    }
    void contacts(){
        title(page);
        if(net.cloudMode&&page.equals("Invite")){
            mid("Pocket Cloud",180,220,-19,ink);
            mid("Cloud calls are one-to-one.",180,263,15,sub);
            mid("Choose a friend from Contacts.",180,285,15,sub);
            button("Open Contacts",37,335,286,44,BLUE,()->open("Contacts"));
            button("Wi-Fi settings",37,390,286,44,0x667486,()->open("Wi-Fi"));
            return;
        }
        boolean isBlocked=page.equals("Blocked"),isContacts=page.equals("Contacts"),isChat=page.equals("Messages"),isPhone=page.equals("Phone")||page.equals("FaceTime");
        if(isContacts||isChat||isPhone){
            tint(306,37,34,34,17,accent,dark?54:22);mid("+",323,52,25,accent);
            hit(294,29,61,52,()->open(net.online?"New Contact":"Wi-Fi"));
        }
        if(net.contacts.isEmpty()&&(!isContacts||net.requests.isEmpty())&&(!isPhone||!net.recent.iterator().hasNext())
            &&(!isChat||match.isEmpty()&&!arcade.pending(this))&&(isBlocked?net.blocked.isEmpty():isContacts||isChat||isPhone)){
            Everyday.empty(this,page,isBlocked);limit=scroll=0;return;
        }
        int start=88;
        if(page.equals("Share")){if(net.cloudMode)mid("Tap a friend to preview the photo.",180,106,14,sub);else sharing();start=133;}
        if(!net.online){row(start,"Wi-Fi & calling","Set up",()->open("Wi-Fi"));start+=55;}
        else if(isPhone){row(start,"Keypad",formatNumber(net.number),()->open("Keypad"));start+=55;}
        if(isChat&&!match.isEmpty()){row(start,"Game invite",displayPeer(challenger),()->open("Invitation"));start+=55;}
        if(isChat&&arcade.pending(this)){row(start,"Arcade invite",displayPeer(arcade.inviter),()->open("Arcade"));start+=55;}
        List<String> requests=isContacts?List.copyOf(net.requests):List.of();
        List<Comms.Call> history=isPhone?net.recent.stream().filter(c->c.video()==page.equals("FaceTime")).toList():List.of();
        List<String> list=new ArrayList<>(isBlocked?net.blocked:net.contacts);
        if(isContacts){
            Map<String,String> sortNames=new HashMap<>();
            for(String id:list)sortNames.put(id,displayPeer(id));
            list.sort(Comparator.comparing(sortNames::get,String.CASE_INSENSITIVE_ORDER));
        }
        if(isChat)list.sort(Comparator.comparingLong((String p)->{var m=net.messages(p);return m.isEmpty()?0:m.getLast().time();}).reversed());
        int bottom=606,total=95*requests.size()+58*(history.size()+list.size());
        limit=Math.max(0,total-(bottom-start));scroll=Math.clamp(scroll,0,limit);
        Rectangle viewport=new Rectangle(0,start,360,bottom-start);
        Shape previousClip=g.getClip();g.clip(viewport);
        int firstHit=hits.size(),y=start-scroll;
        for(String p:requests){
            if(y+89>start&&y<bottom){
                rect(14,y,332,89,12,tile);
                if(net.cloudMode){
                    text(fit(originalPeer(p),79,-15),22,y+26,-15,ink);
                    button("Block",104,y+8,64,36,RED,()->net.block(p,true));
                    button("Decline",172,y+8,78,36,0x667486,()->net.declineCloud(p));
                }else{
                    text(fit(p,146,-15),25,y+26,-15,ink);
                    button("Block",177,y+8,70,36,RED,()->net.block(p,true));
                }
                button("Accept",253,y+8,86,36,BLUE,()->net.accept(p));
                trustedWarning(y+60);
            }y+=95;
        }
        for(Comms.Call c:history){
            if(y+52>start&&y<bottom){
                rect(14,y,332,52,12,tile);person(c.peer(),44,y+26,19);
                String time=Instant.ofEpochMilli(c.time()).atZone(ZoneId.systemDefault()).format(timeStyle());
                int room=328-width(time,14)-12-76;
                boolean missed=c.state().equals("Missed");
                text(fit(displayPeer(c.peer()),room,-15),76,y+17,-15,missed?RED:ink);
                text(fit(c.state(),room,13),76,y+36,13,missed?RED:sub);
                right(time,328,y+26,14,sub);
                hit(14,y,332,52,()->dial(c.peer(),c.video()));
            }y+=58;
        }
        for(String p:list){
            if(y+52>start&&y<bottom){
                rect(14,y,332,52,12,tile);person(p,44,y+26,19);
                boolean available=net.online&&net.present.contains(p);
                if(!isBlocked){dot(57,y+39,8,tile);dot(57,y+39,6,available?GREEN:0x8e8e93);}
                String display=displayPeer(p);
                text(fit(display,222,-15),76,y+17,-15,ink);
                var ms=net.messages(p);
                String label=isBlocked?"Unblock":available?"Online":"Offline";
                if((isPhone||isContacts)&&net.numbers.containsKey(p)){
                    String formatted=formatNumber(net.numbers.get(p));
                    if(!formatted.equals(display))label=formatted+"  ·  "+label;
                }
                if(isChat&&!ms.isEmpty()){
                    var m=ms.getLast();label=m.photo()!=null?"Photo":m.voice()!=null?"Voice message":m.text();
                }
                boolean verify=net.cloudMode&&!isBlocked&&!available&&!net.safetyCode(p).isEmpty();
                if(verify)label=net.verifiedLocally(p)?"Waiting for friend":"Compare safety code";
                text(fit(label,222,13),76,y+36,13,verify?accent:sub);
                if(isChat&&unread(p)>0)dot(318,y+26,6,BLUE);else right("›",329,y+26,-19,sub);
                hit(14,y,332,52,()->{
                    if(verify&&!isContacts){openAs("Safety code",p);return;}
                    switch(page){
                        case "Blocked" -> net.block(p,false);
                        case "Share" -> {
                            if(net.cloudMode){thread(p);open("Attach");cloudAttachment=photo;attachmentAccount=net.accountEpoch;}
                            else if(sendPhoto(p,photo))thread(p);
                        }
                        case "Invite" -> {net.invite(p);back();}
                        case "Contacts" -> openAs("Contact",p);
                        case "Messages" -> thread(p);
                        default -> dial(p,page.equals("FaceTime"));
                    }
                });
            }y+=58;
        }
        g.setClip(previousClip);
        // The actual visible row fragment is tappable. The off-screen remainder cannot
        // cover the header, keypad or home affordance.
        for(int i=hits.size()-1;i>=firstHit;i--){
            Hit old=hits.get(i);Rectangle clipped=old.box().intersection(viewport);
            if(clipped.isEmpty())hits.remove(i);else hits.set(i,new Hit(clipped,old.action()));
        }
        if(total==0){
            mid(isBlocked?(net.online?"Nobody blocked":"Connect to check blocks"):"No contacts yet",180,270,-20,ink);
            if(!isBlocked)button("Add contact",100,316,160,42,BLUE,()->open("New Contact"));
        }
        if(limit>0){
            int size=Math.max(16,(bottom-start)*(bottom-start)/total);
            tint(352,start+(bottom-start-size)*scroll/limit,3,size,2,sub,120);
        }
    }
    private String displayedProof="";
    private long proofAfter;
    private void safety(){
        title("Safety code");
        mid(fit(originalPeer(peer),310,-20),180,116,-20,ink);
        String code=net.safetyCode(peer);
        if(!displayedProof.equals(code)){
            displayedProof=code;proofAfter=System.nanoTime()+1_000_000_000L;
        }
        if(code.isEmpty()||!net.cloudMode||!net.contacts.contains(peer)){
            mid("Both phones need to be online.",180,245,16,ink);
            mid("Reconnect to Cloud and try again.",180,278,15,sub);
        }else{
            mid("Compare this code in person or",180,162,16,ink);
            mid("through another trusted app.",180,184,16,ink);
            rect(24,211,312,102,17,tile);
            String upper=code.toUpperCase(java.util.Locale.ROOT);
            for(int i=0;i<2;i++){
                int k=16*i;
                String line=upper.substring(k,k+4)+"  "+upper.substring(k+4,k+8)+"  "+
                    upper.substring(k+8,k+12)+"  "+upper.substring(k+12,k+16);
                mid(line,180,243+i*37,-19,ink);
            }
            boolean mine=net.verifiedLocally(peer),both=net.present.contains(peer);
            mid(both?"End-to-end encrypted":mine?"Waiting for your friend":"Do all eight groups match?",180,348,-17,both?GREEN:ink);
            mid("If the codes differ, do not continue.",180,380,14,sub);
            mid("Verify again after a device change.",180,402,14,sub);
            if(!mine){
                boolean enabled=System.nanoTime()>=proofAfter;
                String friend=peer;
                button("The codes match",29,435,302,46,enabled?BLUE:0x667486,()->{
                    if(enabled&&page.equals("Safety code")&&friend.equals(peer)&&focused&&!shell.guarded(this)&&
                        !net.verifyPeer(friend,code))info("Code changed. Please compare again.");
                });
            }else button("Done",29,435,302,46,BLUE,this::back);
        }
        button("Block contact",80,526,200,44,RED,()->{net.block(peer,true);home();open("Contacts");});
    }
    void contact(){
        if(contactNames.editing()){contactNames.editor(this);return;}
        contactNames.heading(this);
        boolean available=net.online&&net.present.contains(peer);
        if(net.cloudMode&&!net.safetyCode(peer).isEmpty()){
            mid(available?"Encrypted  ·  View safety code":"Compare safety code",180,251,-15,accent);
            hit(30,231,300,43,()->open("Safety code"));
        }else{
            dot(132,250,5,available?GREEN:0x8e8e93);mid(available?"Online":"Offline",180,250,-15,available?GREEN:sub);
        }
        row(291,"Message","",()->thread(peer));row(345,"Call","",()->dial(peer,false));
        row(399,"FaceTime",net.cloudMode?"Minecraft camera":"",()->dial(peer,true));
        row(453,"Play together","",()->open("Play"));
        ContactStyle.chooser(this,peer,506);
        button("Block contact",83,565,194,43,RED,()->{net.block(peer,true);home();open("Contacts");});
    }
    void chooseRival(){
        title("Invite a friend");
        String title=challengeTitle;
        mid(fit(title,306,-20),180,111,-20,ink);
        if(!net.online){
            mid("Connect to invite a friend.",180,226,16,sub);
            button("Wi-Fi settings",32,265,296,44,BLUE,()->open("Wi-Fi"));return;
        }
        var names=net.contacts.stream().filter(n->net.present.contains(n)&&!net.blocked.contains(n)).sorted().toList();
        if(names.isEmpty()){
            mid("No friends online",180,227,-19,ink);
            button("Open Contacts",32,266,296,44,BLUE,()->open("Contacts"));return;
        }
        int y=152-scroll;
        for(String name:names){
            if(y>=130&&y<=539)row(y,fit(displayPeer(name),192,16),"Invite",()->{
                if(!net.online||!net.contacts.contains(name)||!net.present.contains(name)||net.blocked.contains(name)){
                    info("Friend offline");return;
                }
                if(!title.equals(challengeTitle))return;
                back();
                if(page.equals(title)&&games.current instanceof Games.Versus v&&!v.remote()){
                    games.friend=name;peer=name;v.invite();
                }
            });
            y+=57;
        }
        limit=Math.max(0,y+scroll-590);
    }
    void challenge(){
        title(page.equals("Play")?"Play together":"Game invite");
        if(page.equals("Invitation")){
            if(match.isEmpty()){mid("No pending invitation",180,246,-17,ink);return;}
            mid(fit(displayPeer(challenger),198,-19)+" invited you",180,176,-19,ink);icon(selectedGame,180,268,90);mid(selectedGame,180,345,-20,ink);
            String invitation=match,player=challenger;
            button("Join",47,420,125,42,BLUE,()->{
                if(!invitation.equals(match)||!player.equals(challenger))return;
                if(!net.present.contains(challenger)){info("Player is offline");return;}
                if(invitationUntil>0&&System.currentTimeMillis()>=invitationUntil){clearInvitation(true);info("Game invite expired");return;}
                var existing=games.versus(selectedGame);
                if(existing!=null&&existing.remote()){clearInvitation(true);info("Finish your current match first");return;}
                openAs(selectedGame,player);
                games.friend=player;games.receive(invitation);clearInvitation(false);});
            button("Dismiss",186,420,125,42,0x737381,()->{
                if(invitation.equals(match)&&player.equals(challenger)){clearInvitation(true);back();}
            });
        }else{
            text(fit("Play with "+displayPeer(peer),314,-18),22,125,-18,ink);int y=164-scroll;limit=190;
            for(String game:List.of("Chess","Checkers","Fence Wars","Shipwrecked","8 Block Pool","Stone Paper Scissors","Pixel Paddle","Flappy Cluck","Slime Trail")){
                if(y>=132&&y<=493)row(y,game,"Open",()->{if(!net.present.contains(peer)){info("Player is offline");return;}
                    open(game);
                    if(games.current instanceof Games.Versus v&&v.remote()&&!peer.equals(v.peer)){
                        info("Leave your match with "+v.peer+" first");return;
                    }
                    games.friend=peer;});y+=60;
            }
            mid("Tap Invite on the board to send a request.",180,550,14,sub);
        }
    }
    void send(){
        String id="chat."+peer;String draft=get(id).strip();
        if(draft.isEmpty())return;
        if(!net.online){info("Connect to send your draft");return;}
        if(net.cloudMode&&!net.present.contains(peer)){info("Friend offline. Draft kept.");return;}
        drafts.send(this);
    }
    void waveform(byte[] samples,int x,int y,int color){
        int count=samples.length/2;
        g.setColor(new Color(color));
        g.fillPolygon(new int[]{x+14,x+14,x+25},new int[]{y+15,y+31,y+23},3);
        for(int i=0;i<28;i++){
            int peak=0,begin=i*count/28,stop=(i+1)*count/28;
            for(int n=begin;n<stop;n+=Math.max(1,(stop-begin)/28)){
                int pcm=(short)((samples[n*2]&255)|(samples[n*2+1]<<8));
                peak=Math.max(peak,Math.abs(pcm));
            }
            int a=2+(int)(Math.sqrt(peak/32768.0)*13);
            rect(x+32+3*i,y+23-a,2,2*a,1,color);
        }
        right(duration((long)count*1000/16000),x+164,y+23,-13,color);
    }
    private boolean newBelow;
    private String lastBubble;
    private List<String> wrapChat(String value,int pixels,int size){
        List<String> lines=new ArrayList<>();
        for(int from=0;from<value.length();){
            int end=from,space=-1;
            while(end<value.length()){
                int next=EmojiArt.next(value,end);
                if(next-from>40&&end>from)break;
                if(Character.isWhitespace(value.charAt(end)))space=next;
                end=next;
            }
            while(end>from&&width(value.substring(from,end),size)>pixels){
                int prev=EmojiArt.previous(value,end);
                if(prev<=from)break;
                end=prev;
            }
            if(end<value.length()&&space>from){
                int cut=value.lastIndexOf(' ',end-1);
                if(cut>from)end=cut+1;
            }
            lines.add(value.substring(from,end));
            from=end;
        }
        return lines;
    }
    private void composer(List<String> lines,int extra){
        String key="chat."+peer;
        if(extra==0){field(key,"Message",13,566,221);return;}
        boolean active=key.equals(input);
        rect(13,566-extra,221,42+extra,13,active?BLUE:line);
        rect(15,568-extra,217,38+extra,11,tile);
        int y=587-extra;
        for(int i=Math.max(0,lines.size()-3);i<lines.size();i++,y+=20){
            String part=lines.get(i);
            if(active&&select)tint(23,y-10,201,20,2,BLUE,65);
            text(part,27,y,16,ink);
            if(active&&i==lines.size()-1&&now%1050<620)rect(27+width(part,16),y-11,2,22,0,BLUE);
        }
        hit(13,566-extra,221,42+extra,()->{input=key;select=false;});
    }
    void chat(){
        String recipient=peer;
        var voiceButton=net.noteControl(recipient);
        title("");mid(fit(displayPeer(peer),147,-16),167,49,-16,ink);mid(drafts.waiting(peer)?"Sending…":net.present.contains(peer)?"Online":"Offline",167,70,12,sub);
        hit(83,30,149,52,()->open("Contact"));
        icon("Phone",269,54,32);icon("FaceTime",321,54,32);hit(246,32,46,44,()->dial(peer,false));hit(298,32,46,44,()->dial(peer,true));
        var composition=wrapChat(get("chat."+peer),185,16);
        int extra=Math.clamp(composition.size()-1,0,2)*20;
        boolean typing=scroll==0&&net.typingNow(peer)&&match.isEmpty()&&!arcade.pending(this);
        boolean visibleUnread=false;
        int y=501+scroll-extra-(typing?33:0);
        var ms=net.messages(peer);
        int anchor=scroll>0&&lastBubble!=null?ms.size()-1:-1;
        while(anchor>=0&&!lastBubble.equals(ms.get(anchor).id()))anchor--;
        if(anchor<0)anchor=ms.size()-1;
        if(scroll==0)newBelow=false;
        lastBubble=ms.isEmpty()?null:ms.get(ms.size()-1).id();
        Shape prev=g.getClip();g.clipRect(0,88,360,420-extra);
        for(int i=ms.size()-1;i>=0;i--){
            var m=ms.get(i);boolean mine=m.from().equals(net.me);int color=mine?WHITE:ink;
            if(i>anchor){
                if(m.photo()!=null)scroll+=165;
                else if(m.voice()!=null)scroll+=54;
                else{int z=EmojiArt.sizeIfShort(m.text());scroll+=wrapChat(m.text(),225,z).size()*(z+5)+23;}
                newBelow=true;continue;
            }
            if(i==anchor){
                String time=Instant.ofEpochMilli(m.time()).atZone(ZoneId.systemDefault()).format(timeStyle());
                String receipt=m.read()?"Read":net.cloudMode?"Delivered":"Sent";
                right((mine?receipt+"  ":"")+time,338,y-7,12,sub);y-=23;
            }
            if(!mine&&!m.read()&&y>88&&y<=506-extra)visibleUnread=true;
            if(m.photo()!=null||m.voice()!=null){
                boolean pic=m.photo()!=null;int x=mine?171:15,height=pic?158:47;y-=height;
                if(pic)cover(m.photo(),x,y,174,height,14);else{rect(x,y,174,height,16,mine?BLUE:tile);waveform(m.voice(),x,y,color);}
                if(y>=88&&y<506-extra)hit(x,y,174,Math.min(height,506-extra-y),()->{if(pic){photo=m.photo();photoOrigin=peer;open("Photo");}else net.play(m.voice());});
            }else{
                int size=EmojiArt.sizeIfShort(m.text()),pitch=size+5,wi=0;
                List<String> lines=wrapChat(m.text(),225,size);
                for(String a:lines)wi=Math.max(wi,width(a,size));
                int height=lines.size()*pitch+16;y-=height;int x=mine?319-wi:15;
                if(y<510&&y+height>=88){
                    rect(x,y,wi+26,height,17,mine?BLUE:tile);
                    int yy=y+8+pitch/2;for(String a:lines){text(a,x+13,yy,size,color);yy+=pitch;}
                    if(y>=88&&y<506-extra)hit(x,y,wi+26,Math.min(height,506-extra-y),()->{
                        String key="chat."+peer,draft=get(key),quote="“"+fit(m.text(),140,16)+"” ";
                        if(draft.startsWith(quote))return;
                        if(quote.length()+draft.length()>480){info("Shorten your draft to add a quote");return;}
                        inputs.put(key,quote+draft);input=key;select=false;
                    });
                }
            }
            y-=7;
        }
        g.setClip(prev);limit=Math.max(0,scroll-y+91);
        // Send a receipt only after a focused, uncovered thread actually laid out the latest message.
        if(focused&&scroll==0&&!alarm&&!net.incoming&&!links.visible()&&!shell.guarded(this)
                &&!sideChat.active()&&visibleUnread){
            synchronized(net){if(ms==net.messages(peer))net.read(peer);}
        }
        if(ms.isEmpty())mid("Start a conversation",180,264,16,sub);
        if(!match.isEmpty()&&challenger.equals(peer))button("Join  ·  "+selectedGame,15,457-extra,330,43,BLUE,()->open("Invitation"));
        else if(arcade.pending(this)&&arcade.inviter.equals(peer))button("View Arcade invite",15,457-extra,330,43,BLUE,()->open("Arcade"));
        else if(newBelow)button("New messages ↓",103,464-extra,154,34,BLUE,()->{scroll=0;newBelow=false;});
        else if(typing){rect(14,473-extra,61,28,14,tile);for(int k=0;k<3;k++)dot(30+k*14,487-extra-(int)(2*Math.sin(now*.011-k)),4,sub);}
        boolean hasNote=voiceButton.pending();
        int actions=517-extra;
        button("Photo",13,actions,71,36,0x667486,()->open("Attach"));
        button(hasNote?"Send voice":"Voice",90,actions,99,36,hasNote?RED:0x667486,()->{
            synchronized(net){
                if(!page.equals("Thread")||!peer.equals(recipient)||!net.currentNoteControl(recipient,voiceButton)||
                   shell.guarded(this)||alarm||net.incoming||links.visible())return;
                if(!hasNote&&net.cloudMode&&!net.mediaReady(recipient)){
                    info(net.present.contains(recipient)?"Use Pocket 1.11.1 or newer on both phones":"Check that your friend is online and verified");
                    return;
                }
                if(!hasNote&&(calling()||tools.recording()||recorder.withMic())){info("Microphone in use");return;}
                net.record(!hasNote,recipient);
            }
        });
        if(hasNote)button("Cancel",195,actions,75,36,0x667486,()->{
            synchronized(net){if(peer.equals(recipient)&&net.currentNoteControl(recipient,voiceButton))net.cancelNote();}
        });
        else button("Play",195,actions,60,36,0x667486,()->open("Play"));
        if(hasNote)mid(net.recording?"Rec":"Ready",308,actions+18,-13,sub);
        else if(net.cloudMode){
            boolean verified=net.present.contains(peer);
            mid(verified?"Secure":"Verify",301,actions+18,-14,verified?sub:accent);
            hit(260,actions-2,88,39,()->open("Safety code"));
        }else button("XYZ",274,actions,70,36,0x667486,()->{String p=location.get();if(!p.isEmpty())type(" "+p);});
        drafts.controls(this,extra);
        composer(composition,extra);
        button(drafts.waiting(peer)?"…":"Send",284,567,63,40,drafts.waiting(peer)?sub:BLUE,this::send);
    }
    void call(){CallUI.draw(this);}
    @Override public void close(){arcade.leave(this);imports.close();drop.cancel();circle.close();center.close();tools.close();assistant.onHide();photoAlbums.lock(this);youtube.close();tiktok.leave(this);music.close();snap.leave(this);maps.suspend();videoPlayer.close();google.close();recorder.close();networkUI.close();net.close();album.close();}
}

