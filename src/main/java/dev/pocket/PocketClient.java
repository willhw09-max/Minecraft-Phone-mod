package dev.pocket;

import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.blaze3d.platform.NativeImage;
import java.awt.Point;
import java.awt.image.*;
import java.nio.ByteOrder;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.*;
import net.minecraft.client.*;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.*;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundEvents;


public final class PocketClient implements ClientModInitializer {
    private static final Panel vertical=new Panel("handset"),horizontal=new Panel("wide"),notice=new Panel("alert");
    private static final CallOverlay callOverlay=new CallOverlay();
    private static final Panel mini=new Panel("call");
    private static boolean minimized,collapsed;
    private static int lastMiniFrame;
    private static long lastMiniStamp;
    static Phone phone;
    private static final Webcam webcam=new Webcam();
    static KeyMapping focus,hold,answer,reject;
    static final PocketBindings bindings=new PocketBindings();
    private static boolean inHandCursor;
    static final int[] controls={263,262,265,264};
    static long tucked,turnStart;
    static boolean wideLast;
    static Pose turnSource;
    static PhoneScreen screen;
    private static final CameraRig rig=new CameraRig();
    static boolean visible,wasFocused;
    static long moved,raised,leftWorld;
    private static Object lastCaptureLevel,lastCapturePlayer;
    static int epoch;
    static float start;
    static Pose pose;
    private static final Refresh updates=new Refresh(),simulation=new Refresh(),samples=new Refresh();
    private static final LiveView live=new LiveView();
    private static final FrameReader reader=new FrameReader();
    private static final CallCapture callCapture=new CallCapture();
    private static boolean capturing,frontLast,fastLast;
    private static SelfieGeometry.Hand lastCallHand;
    private static long requested,delivered;
    private static String lastPage="";
    private static int lastFrames,lastPipStamp,lastExtent,extentWidth,extentHeight;
    private static float extentGuiW,extentGuiH;
    private static boolean extentWide,lastWindowActive,lastFocus;
    private static long lastUiStamp,lastHudStamp;
    private static int phoneExtent(Minecraft mc,float w,float h,boolean wide){
        int pw=mc.getWindow().getWidth(),ph=mc.getWindow().getHeight();
        if(lastExtent==0||pw!=extentWidth||ph!=extentHeight||w!=extentGuiW||h!=extentGuiH||wide!=extentWide){
            extentWidth=pw;extentHeight=ph;extentGuiW=w;extentGuiH=h;extentWide=wide;
            lastExtent=Refresh.rasterExtent(Pose.screen(w,h,wide,false,1,1),wide,pw/(double)w,ph/(double)h);
        }
        return lastExtent;
    }
    private static long uiStamp(Phone p,long ms,boolean caret){
        int flags=(p.net.incoming?1:0)|(p.net.active?2:0)|(p.net.outgoing?4:0)|(p.alarm?8:0)|
                (p.net.online?16:0)|(p.net.video?32:0)|(p.net.mic?64:0)|(p.net.recording?128:0)|
                (p.net.camera?256:0)|(p.banner()?512:0)|(caret&&!p.input.isEmpty()&&ms%1050<620?1024:0);
        return (p.noticeStart*31+p.noteUntil)*2048+flags;
    }
    private static void stopView(){
        CallLens.clear();live.close();reader.close();samples.reset();capturing=false;lastCallHand=null;epoch++;
        if(phone!=null){phone.frame=null;phone.clearCaptureDetails();phone.directPreview=phone.requestPhoto=false;}
    }

    @Override public void onInitializeClient(){
        var cat=KeyMapping.Category.register(Identifier.fromNamespaceAndPath("pocket","phone"));
        bindings.register(cat);
        focus=bindings.get("open");hold=bindings.get("hold");
        answer=bindings.get("answer");reject=bindings.get("reject");
        ClientTickEvents.END_CLIENT_TICK.register(PocketClient::tick);
        ClientLifecycleEvents.CLIENT_STOPPING.register(mc->{if(phone!=null){stopView();restoreCamera(mc);webcam.close();phone.close();phone=null;}});
    }
    static void init(Minecraft mc){
        var dir=mc.gameDirectory.toPath().resolve("pocket");
        phone=new Phone(dir,mc.getUser().getName());
        phone.keybinds.attach(bindings);
        phone.album.io.execute(()->EmojiArt.load(dir.resolve("emoji")));
        phone.photoShare.nearby=()->PhotoNearby.list(mc);
        phone.assistant.source=()->AssistantWorld.capture(mc);
        phone.quality.limit=com.mojang.blaze3d.systems.RenderSystem.getDevice().getDeviceInfo().limits().maxTextureSize();
        phone.clipboard=()->mc.keyboardHandler.getClipboard();
        phone.copy=value->mc.keyboardHandler.setClipboard(value);
        phone.openWifi=()->{
            try{
                if(!System.getProperty("os.name","").startsWith("Windows"))throw new UnsupportedOperationException();
                java.awt.Desktop.getDesktop().browse(java.net.URI.create("ms-settings:network-wifi"));
            }catch(Exception ex){phone.info("Use your computer’s Wi-Fi settings");}
        };
        phone.openVideos=()->{
            try{java.awt.Desktop.getDesktop().open(phone.album.dir.resolve("videos").toFile());}
            catch(Exception e){phone.info("Videos are in the pocket/videos folder");}
        };
        phone.playVideo=file->{
            // A deliberate click opens only a local recording from this camera's own folder.
            try{
                if(file.getParent().equals(phone.album.dir.resolve("videos"))&&!java.nio.file.Files.isSymbolicLink(file))
                    java.awt.Desktop.getDesktop().open(file.toFile());
            }catch(Exception e){phone.info("Open the recording from pocket/videos");}
        };
        phone.openFolder=()->{
            try{java.awt.Desktop.getDesktop().open(dir.toFile());}
            catch(Exception e){phone.info("Folder inside your game directory · pocket");}
        };
        phone.weatherUI.source=()->{
            if(mc.level==null||mc.player==null)return WeatherUI.Reading.unavailable();
            var level=mc.level;var pos=mc.player.blockPosition();
            String biome=level.getBiome(pos).unwrapKey().map(k->k.identifier().toString()).orElse("Unknown biome");
            var precipitation=switch(level.getPrecipitationAt(pos)){case RAIN->WeatherUI.Precip.RAIN;case SNOW->WeatherUI.Precip.SNOW;default->WeatherUI.Precip.NONE;};
            boolean cycle=level.dimension().equals(net.minecraft.world.level.Level.OVERWORLD)&&!level.dimensionType().hasFixedTime()&&level.dimensionType().defaultClock().isPresent();
            return new WeatherUI.Reading(true,biome,level.dimension().identifier().toString(),cycle?level.getDefaultClockTime():0,cycle,level.canHaveWeather(),level.isRaining(),level.isThundering(),precipitation,!level.canSeeSky(pos));
        };
        phone.location=()->{
            if(mc.player==null)return "";
            var pos=mc.player.blockPosition();return "XYZ "+pos.getX()+", "+pos.getY()+", "+pos.getZ();
        };
        phone.sound=n->{
            var sound=switch(n){
                case 2,4->SoundEvents.NOTE_BLOCK_CHIME.value();
                case 3->SoundEvents.ITEM_FRAME_ADD_ITEM;
                case 5->SoundEvents.NOTE_BLOCK_BELL.value();
                case 6->SoundEvents.NOTE_BLOCK_PLING.value();
                default->SoundEvents.UI_BUTTON_CLICK.value();
            };
            mc.getSoundManager().play(SimpleSoundInstance.forUI(sound,n==1?1.35f:1.02f,.15f*phone.volume));
        };
        phone.minimizeCall=()->{
            if(focusing()&&CallOverlay.available(phone))show(mc,false);
        };
        screen=new PhoneScreen();
    }
    public static boolean focusing(){return screen!=null&&Minecraft.getInstance().gui.screen()==screen;}
    static String controlsHint(){return focus==null||focus.isUnbound()?"Call controls":bindings.hint("open","Controls");}
    public static int heldCase(String name){
        if(phone==null)return -1;
        if(name.equals(phone.net.me))return visible&&(!minimized||!collapsed)?phone.caseRgb:-1;
        return phone.net.holding.contains(name)?phone.net.cases.getOrDefault(name,Phone.CASES[0]):-1;
    }
    static void show(Minecraft mc,boolean interactive){
        inHandCursor=collapsed=false;
        if(interactive)callOverlay.cancelAnswer();
        if(!interactive&&phone.page.equals("Keybinds")&&phone.keybinds.listening())phone.keybinds.leave(phone);
        minimized=!interactive&&CallOverlay.available(phone);
        if(minimized){
            phone.dragging=false;CallUI.restoreControls(phone);
            if(!phone.webcamCall.isEmpty())phone.endWebcam();
        }
        tucked=0;pose=turnSource=null;if(!visible){visible=true;raised=System.nanoTime();phone.wake();start=interactive?1:0;wasFocused=interactive;moved=raised;}
        mc.gui.setScreen(interactive?screen:null);
        invalidate();
    }
    static void hide(Minecraft mc){
        callOverlay.cancelAnswer();
        minimized=collapsed=inHandCursor=false;
        if(phone.page.equals("Keybinds"))phone.keybinds.leave(phone);
        boolean wasPrivate=PhotoAlbums.privatePage(phone.paintedPage)||PhotoAlbums.privatePage(phone.page);
        phone.photoShare.reset();phone.photoAlbums.lockIfPrivate(phone);phone.shell.hide(phone);phone.tools.suspend(phone);
        if(AssistantUI.family(phone.page))phone.assistant.onHide();
        if(phone.page.equals("Snap"))phone.snap.leave(phone);
        if(phone.page.equals("YouTube"))phone.youtube.close();
        if(phone.page.equals("TikTok"))phone.tiktok.leave(phone);
        if(phone.page.equals("Music"))phone.music.close();
        if(phone.page.equals("Google"))phone.google.close();
        tucked=wasPrivate||phone.shell.guarded(phone)||phone.page.equals("Webcam")||phone.page.equals("Camera")||phone.page.equals("Call")?0:System.nanoTime();
        if(phone.page.equals("Camera"))CameraUI.leave(phone);
        phone.lowering=false;
        visible=false;phone.dragging=false;stopView();simulation.advance("",0,false);phone.endWebcam();webcam.close();
        phone.stopCallGameCamera();
        if(focusing()&&mc.level!=null&&mc.player!=null)mc.gui.setScreen(null);restoreCamera(mc);
    }
    static void invalidate(){vertical.changed=horizontal.changed=notice.changed=mini.changed=0;}
    static void restoreCamera(Minecraft mc){
        CameraType current=mc.options.getCameraType();
        var change=rig.update(current,null);
        if(change.type()!=current)mc.options.setCameraType(change.type());
    }
    /** True only for our active local front camera; never changes other players or ordinary F5 views. */
    public static int selfiePose(){return phone==null?0:CameraUI.pose(phone);}
    public static boolean selfieLensFor(int entityId){
        return selfieActiveFor(entityId)&&(!CallLens.requested(phone)||CallLens.lens());
    }
    public static boolean selfieActiveFor(int entityId){
        Minecraft mc=Minecraft.getInstance();
        return captureAllowed(mc)&&phone.captureFront()&&
            (CallLens.requested(phone)?CallLens.posing():rig.ready(mc.options.getCameraType(),CameraType.THIRD_PERSON_FRONT))&&
            mc.player.getId()==entityId&&mc.getCameraEntity()==mc.player&&!mc.player.isSpectator();
    }
    static boolean captureAllowed(Minecraft mc){
        return phone!=null&&visible&&mc.level!=null&&mc.player!=null&&lastCaptureLevel==mc.level&&lastCapturePlayer==mc.player&&
            mc.isWindowActive()&&mc.gui.overlay()==null&&
            (focusing()||mc.gui.screen()==null&&!mc.gui.hud.isHidden())&&phone.wantsCamera()&&
            (!phone.callGameVideo()&&!phone.captureFront()||mc.getCameraEntity()==mc.player&&!mc.player.isSpectator());
    }
    /** Render-thread-only, non-reserving capture backpressure for the call lens. */
    static boolean captureCapacity(){return reader.canRead();}
    /** Do not send a frame between a flip click and the next applied camera pose. */
    static boolean captureReady(Minecraft mc){
        if(!captureAllowed(mc))return false;
        CameraType wanted=CameraRig.desired(phone);
        if(!rig.ready(mc.options.getCameraType(),wanted))return false;
        if(wanted==null)return true;
        var camera=mc.gameRenderer.mainCamera();
        return camera.isInitialized()&&camera.entity()==mc.player&&camera.isDetached()==!wanted.isFirstPerson();
    }
    private static void resetCameraSource(){
        boolean shot=phone.page.equals("Camera")&&phone.requestPhoto;
        stopView();phone.requestPhoto=shot;
    }
    static void calls(boolean accept){
        var incoming=Alerts.incoming(phone);
        if(incoming==null||!Alerts.answer(phone,incoming,accept))return;
        String room=incoming.room();
        if(accept){
            if(!focusing()&&phone.page.equals("Call"))callOverlay.answering(room);
        }else callOverlay.cancelAnswer();
        invalidate();
    }
    private static void interact(Minecraft mc){
        if(focusing()&&inHandCursor){show(mc,false);return;}
        if(!focusing())show(mc,false);
        inHandCursor=true;
        minimized=collapsed=false;
        callOverlay.cancelAnswer();
        if(!focusing())mc.gui.setScreen(screen);
        invalidate();
    }
    private static boolean tapPointer(Minecraft mc){
        if(!focusing()||pose==null||wideLast!=phone.wide())return false;
        var mouse=mc.mouseHandler;
        var window=mc.getWindow();
        Point hit=pose.local(mouse.getScaledXPos(window),mouse.getScaledYPos(window),phone.wide());
        if(hit.x<0||hit.x>=phone.w||hit.y<0||hit.y>=phone.h)return false;
        phone.click(hit.x,hit.y,0);phone.release(hit.x,hit.y);return true;
    }
    static boolean shortcut(java.util.List<String> ids){
        if(ids.isEmpty()||phone==null)return false;
        Minecraft mc=Minecraft.getInstance();
        if(!mc.isWindowActive()||mc.gui.overlay()!=null||mc.level==null||mc.player==null)return false;
        boolean cursor=focusing();
        if(!cursor&&mc.gui.screen()!=null)return false;
        boolean blocked=phone.shell.guarded(phone)||phone.alarm||phone.page.equals("Passcode")||
            phone.links.visible()||phone.sideChat.active();
        var view=new ShortcutRouting.View(phone.page,visible&&!collapsed&&!mc.gui.hud.isHidden(),cursor,
                phone.net.incoming,phone.net.active||phone.net.outgoing,blocked);
        String id=ShortcutRouting.choose(view,ids);
        switch(id){
            case "" -> {return false;}
            case "open" -> show(mc,!cursor||inHandCursor);
            case "hold" -> {
                if(cursor)show(mc,false);
                else if(minimized&&CallOverlay.available(phone)){collapsed=!collapsed;mini.changed=0;}
                else if(visible)hide(mc);
                else show(mc,false);
            }
            case "interact" -> interact(mc);
            case "swap_hand" -> phone.album.set("right",!phone.album.yes("right"));
            case "answer","reject" -> calls(id.equals("answer"));
            case "scroll_up","scroll_down" -> phone.scroll(id.equals("scroll_up")?1:-1);
            case "select" -> {if(!tapPointer(mc))return false;}
            case "action0","action1","action2","action3" -> phone.keyInHand(controls[id.charAt(6)-'0']);
            default -> {
                if(!PocketActions.run(phone,id))return false;
                if(PocketActions.requiresFocus(id))show(mc,true);
                else if(PocketActions.opensPhone(id)&&!cursor&&(!visible||minimized))show(mc,false);
            }
        }
        invalidate();
        return true;
    }
    static void tick(Minecraft mc){
        if(mc.player!=null&&phone==null)init(mc);
        if(phone==null)return;
        boolean gameplay=mc.level!=null&&mc.player!=null&&mc.gui.screen()==null&&mc.gui.overlay()==null&&mc.isWindowActive();
        phone.lowering=gameplay&&visible&&!collapsed&&!mc.gui.hud.isHidden();
        bindings.poll(gameplay);
        if(phone.net.incoming)phone.hudHint=bindings.incomingHint();
        if(mc.player==null||mc.level==null){
            lastCaptureLevel=lastCapturePlayer=null;
            phone.maps.suspend();
            if(leftWorld==0)leftWorld=System.nanoTime();
            if(visible)hide(mc);
            phone.away(System.nanoTime()-leftWorld);webcam.close();
            return;
        }
        leftWorld=0;
        // Direct dimension changes/respawns need not include a null-world tick. Stop a
        // live call's video and discard pending captures before showing the new view.
        if(lastCaptureLevel!=null&&(lastCaptureLevel!=mc.level||lastCapturePlayer!=mc.player)){
            boolean sharing=phone.callGameVideo();
            if(phone.recorder.active())phone.recorder.stop();
            stopView();
            if(sharing){phone.stopCallGameCamera();phone.info("World changed. Tap Camera to share again.");}
            if(phone.page.equals("Camera"))phone.selfie=false;
            restoreCamera(mc);invalidate();
        }
        lastCaptureLevel=mc.level;lastCapturePlayer=mc.player;
        if(!mc.isWindowActive()){
            if(phone.net.mic)phone.net.mic(false);
            if(phone.net.recording)phone.net.cancelNote();
        }
        if(gameplay&&mc.gui.screen()==null&&callOverlay.readyAfterAnswer(phone)){
            // Establish the existing call HUD only once the same room is connected.
            // No interactive screen, raised animation or local handset appears on answer.
            show(mc,false);collapsed=true;mini.changed=0;
        }
        phone.lowering=visible&&!collapsed&&mc.gui.screen()==null&&gameplay&&!mc.gui.hud.isHidden();
        phone.net.presence(visible&&(!minimized||!collapsed),phone.caseRgb);
        if(visible&&phone.page.equals("Maps")&&mc.isWindowActive()&&mc.gui.overlay()==null&&(focusing()||mc.gui.screen()==null))MapsWorld.update(mc,phone.maps);else phone.maps.suspend();
        SkinCache.update(mc);
        phone.tools.world(phone,mc);
        phone.callInMenu=visible&&(focusing()||gameplay)&&phone.page.equals("Call")&&phone.net.active&&mc.isWindowActive()&&mc.gui.overlay()==null;
        phone.tick(0,focusing()&&mc.isWindowActive()&&mc.gui.overlay()==null);
        if(minimized&&!CallOverlay.available(phone))hide(mc);
        webcam.tick(phone,visible&&(focusing()||phone.callInMenu)&&mc.isWindowActive()&&mc.gui.overlay()==null);
        if(!captureAllowed(mc)){
            if(phone.recorder.active())phone.recorder.stop();
            if(capturing||phone.frame!=null)stopView();
            if(phone.video()&&phone.webcamCall.isEmpty()){
                phone.stopCallGameCamera();
                phone.info("Video stopped. Tap Camera to share again.");
            }
            restoreCamera(mc);
        }else{
            CameraType current=mc.options.getCameraType(),wanted=CameraRig.desired(phone);
            var change=rig.update(current,wanted);
            if(change.overridden()){
                if(phone.callGameVideo()){
                    phone.stopCallGameCamera();
                    phone.info("View changed. Tap Camera to share again.");
                }
                else if(phone.page.equals("Camera"))phone.selfie=false;
                resetCameraSource();
            }else if(change.type()!=current){
                mc.options.setCameraType(change.type());
                resetCameraSource();
            }
        }
    }
    static float blend(long time){
        float d=Math.clamp((time-moved)/217_000_000f,0,1);
        return wasFocused?start+(1-start)*d*d:start*(1-d)*(1-d);
    }
    /** All apps share the same grip and empty-arm guard, including temporary in-hand input. */
    private static boolean heldVideo(Minecraft mc){
        return phone!=null&&visible&&!collapsed&&mc.level!=null&&mc.player!=null&&
                (mc.gui.screen()==null||inHandCursor&&focusing())&&mc.gui.overlay()==null&&
                !mc.gui.hud.isHidden()&&mc.isWindowActive()&&
                (!minimized||CallOverlay.handheld(phone,collapsed,true,true));
    }
    public static boolean suppressBareHand(Minecraft mc,net.minecraft.world.InteractionHand hand){
        if(!heldVideo(mc)||CallLens.borrowedFrame()||!mc.options.getCameraType().isFirstPerson()||
                mc.getCameraEntity()!=mc.player||!mc.player.getItemInHand(hand).isEmpty()||
                mc.player.isUsingItem()&&mc.player.getUsedItemHand()==hand)return false;
        var chosen=SelfieGeometry.callHand(mc);
        boolean mainRight=mc.player.getMainArm()==net.minecraft.world.entity.HumanoidArm.RIGHT;
        boolean right=(hand==net.minecraft.world.InteractionHand.MAIN_HAND)==mainRight;
        if(chosen!=(right?SelfieGeometry.Hand.RIGHT:SelfieGeometry.Hand.LEFT))return false;
        if(!(phone.wide()?horizontal:vertical).live())return false;
        try{return GripSkin.current(mc)!=null;}catch(RuntimeException unavailable){return false;}
    }
    public static void draw(){
        if(phone==null)return;
        Minecraft mc=Minecraft.getInstance();
        syncCallHand(mc);
        if(PhotoAlbums.privatePage(phone.page)&&(!mc.isWindowActive()||!focusing()||mc.gui.overlay()!=null||phone.net.incoming||phone.alarm)){
            phone.photoAlbums.lockIfPrivate(phone);
            invalidate();
        }
        if(mc.level==null||mc.player==null||mc.gui.overlay()!=null||(!focusing()&&mc.gui.hud.isHidden())){
            simulation.advance("",0,false);return;
        }
        float w=mc.getWindow().getGuiScaledWidth(),h=mc.getWindow().getGuiScaledHeight();
        if(w<1||h<1)return;
        long t=System.nanoTime();
        boolean active=focusing();
        boolean showing=visible&&(active||mc.gui.screen()==null);
        webcam.draw(phone,visible&&(active||phone.callInMenu)&&mc.isWindowActive()&&mc.gui.overlay()==null);
        boolean heldCall=heldVideo(mc);
        var heldSide=heldCall||phone.page.equals("Call")&&visible?SelfieGeometry.callHand(mc):SelfieGeometry.Hand.NONE;
        boolean phoneRight=heldSide==SelfieGeometry.Hand.NONE?phone.album.yes("right"):heldSide==SelfieGeometry.Hand.RIGHT;
        if(phone.page.equals("Call")&&CallUI.holdingRight(phone,phoneRight))invalidate();
        if(minimized&&!active&&(!heldCall||heldSide==SelfieGeometry.Hand.NONE)){
            if(mc.isWindowActive()&&CallOverlay.available(phone)){
                BufferedImage remote=!showing||collapsed||!phone.net.video?null:CallUI.remote(phone);
                boolean expanded=remote!=null;
                int frame=System.identityHashCode(remote);
                long stamp=uiStamp(phone,System.currentTimeMillis(),false)*2+(showing?1:0);
                if(!mini.live()||mini.changed==0||stamp!=lastMiniStamp||!expanded&&lastMiniFrame!=0||
                    frame!=lastMiniFrame&&t-mini.changed>=32_000_000L||t-mini.changed>=500_000_000L){
                    String key=showing&&!focus.isUnbound()?focus.getTranslatedKeyMessage().getString():"";
                    mini.upload(mc,callOverlay.render(phone,remote,key,expanded));
                    lastMiniStamp=stamp;lastMiniFrame=frame;
                }
                mini.show(mc,CallOverlay.place(w,h,phone.album.yes("right"),expanded,showing&&phone.banner()));
                if(showing&&phone.banner())showNotice(mc,w,h,t);
            }
            return;
        }
        double step=simulation.advance(phone.page,t,showing&&mc.isWindowActive()&&phone.plays(active)
                &&(phone.page.equals("Arcade")||!phone.games.paused&&!phone.games.ask));
        if(step>0)phone.advanceGame(step,active);
        if(!visible&&tucked!=0&&t-tucked<145_000_000L&&mc.gui.screen()==null&&!phone.banner()){
            float f=(t-tucked)/145_000_000f;
            var lowering=Pose.screen(w,h,phone.wide(),phone.album.yes("right"),blend(t),1-f*f);
            (phone.wide()?horizontal:vertical).show(mc,lowering);
        }else if(visible&&mc.level!=null&&(active||mc.gui.screen()==null)){
            boolean raisedScreen=active&&!inHandCursor;
            if(raisedScreen!=wasFocused){start=blend(t);moved=t;wasFocused=raisedScreen;}
            boolean wide=phone.wide();
            var panel=wide?horizontal:vertical;
            if(pose!=null&&wide!=wideLast){turnStart=t;turnSource=pose;}
            wideLast=wide;
            pose=Pose.screen(w,h,wide,phoneRight,blend(t),Math.clamp((t-raised)/68_000_000f,0,1));
            if(turnSource!=null){
                if(t-turnStart>=282_000_000L)turnSource=null;
                else pose=pose.turnFrom(turnSource,wide,(t-turnStart)/282_000_000.0);
            }
            boolean grip=heldCall&&heldSide!=SelfieGeometry.Hand.NONE;
            if(heldCall){pose=HeldArm.fitHeldVideo(pose,w,h,phoneRight);if(grip&&!inHandCursor&&turnSource==null)pose=HeldArm.bob(mc,pose);}
            long ms=System.currentTimeMillis();
            boolean camera=phone.page.equals("Camera"),call=phone.page.equals("Call"),web=phone.page.equals("Webcam");
            boolean moving=phone.motion.running(ms-phone.transition);
            boolean wasDirect=phone.directPreview;
            if(camera&&captureAllowed(mc)&&CameraUI.nativeColor(phone)){
                if(frontLast!=phone.selfie){live.close();frontLast=phone.selfie;}
                phone.directPreview=live.prepare(mc,Math.max(1,phone.zoom))&&!moving;
            }else{live.close();phone.directPreview=false;}
            boolean windowActive=mc.isWindowActive();
            boolean fast=windowActive&&(moving||PhotoEditor.moving(phone,ms)||phone.shell.animating(phone)||phone.page.equals("Arcade")&&phone.plays(active)||phone.alerts.moving(phone,ms)||ms-phone.wake<325||ms-phone.noticeStart<240||
                phone.noteUntil>ms&&phone.noteUntil-ms<220||
                phone.game()&&phone.plays(active)&&!phone.games.paused&&!phone.games.ask||
                camera&&(CameraUI.moving(phone,ms)||phone.recorder.active()&&!phone.directPreview)||
                phone.page.equals("Clock")&&phone.stopStart>0||phone.page.equals("Thread")&&phone.net.typingNow(phone.peer));
            int frames=0;
            boolean media=call&&(phone.video()||CallUI.remote(phone)!=null)||AssistantUI.family(phone.page)&&phone.assistant.running||phone.page.equals("Snap");
            if(windowActive){
                if(call||web||camera&&!phone.directPreview){
                    frames=System.identityHashCode(phone.frame)*31+System.identityHashCode(phone.webcamPreview);
                    if(call)frames=Refresh.callFrames(phone,frames);
                }else if(phone.page.equals("Google")||phone.page.equals("YouTube")||phone.page.equals("TikTok")){
                    var browser=phone.page.equals("Google")?phone.google.view:phone.page.equals("TikTok")?phone.tiktok.view:phone.youtube.view;
                    media=browser!=null;
                    if(browser!=null)frames=System.identityHashCode(browser.frame())*31+java.util.Objects.hashCode(browser.status());
                }else if(AssistantUI.family(phone.page)){
                    frames=Refresh.assistantStamp(phone.assistant);
                }else if(phone.page.equals("Video")){
                    var video=phone.videoPlayer.snapshot();
                    frames=System.identityHashCode(video.image())*31+(video.playing()?1:0)+java.util.Objects.hashCode(video.error());
                    media=video.playing();
                }
            }
            int pip=windowActive&&!call?phone.shell.pipStamp(phone):0;
            boolean pipChanged=pip!=lastPipStamp,pipBoundary=(pip==0)!=(lastPipStamp==0);
            long stamp=uiStamp(phone,ms,windowActive);
            boolean immediate=panel.changed==0||!panel.live()||!lastPage.equals(phone.page)||wasDirect!=phone.directPreview||
                fast!=fastLast||windowActive!=lastWindowActive||active!=lastFocus||!call&&frames!=lastFrames||lastUiStamp!=stamp||windowActive&&(pipBoundary||pipChanged&&t-panel.changed>=32_000_000L);
            if(windowActive&&!phone.recorder.active()&&phone.quality.adapt(phone,phoneExtent(mc,w,h,wide),t))immediate=true;
            int rate=phone.shell.rate(phone,Refresh.uiRate(phone.page,windowActive,fast,phone.directPreview,media),fast);
            if(call?updates.callDue(t,rate,immediate,fast||frames!=lastFrames,panel.changed):updates.due(t,rate,immediate)){
                long begin=System.nanoTime();
                panel.upload(mc,phone.render());phone.shell.painted(phone,System.nanoTime()-begin);
                if(windowActive)phone.quality.record(System.nanoTime()-begin,fast||camera||call||web||media);
                (wide?vertical:horizontal).changed=0;
                fastLast=fast;lastPage=phone.page;lastFrames=frames;lastPipStamp=pip;lastWindowActive=windowActive;lastFocus=active;lastUiStamp=stamp;
            }
            if(phone.directPreview)live.show(mc,pose,CameraUI.width(phone),CameraUI.height(phone));
            var hand=grip?HeldArm.show(mc,pose,phoneRight):null;
            panel.show(mc,pose);
            HeldArm.showGrip(mc,hand);
        }else if(phone.banner()||phone.net.active||phone.net.outgoing)showNotice(mc,w,h,t);
    }
    private static void showNotice(Minecraft mc,float w,float h,long t){
            long stamp=uiStamp(phone,System.currentTimeMillis(),false);
            if(notice.changed==0||!notice.live()||stamp!=lastHudStamp||t-notice.changed>=1_000_000_000L){
                notice.upload(mc,phone.hud());lastHudStamp=stamp;
            }
            float width=Math.min(0.93f*w,h*.38f),left=(w-width)/2,right=left+width,bottom=4+width*70/360;
            notice.show(mc,new Pose(left,4,right,4,right,bottom,left,bottom));
    }
    /** Read the completed game view before GUI compositing. Never capture desktop pixels. */
    /** An observed handset-side change retires the old selfie/video generation without ending the call. */
    private static SelfieGeometry.Hand syncCallHand(Minecraft mc){
        if(!CallLens.requested(phone)){lastCallHand=null;return null;}
        var current=SelfieGeometry.callHand(mc);
        if(lastCallHand!=null&&lastCallHand!=current){
            phone.frame=null;phone.clearCaptureDetails();phone.net.resetCameraFrames();invalidate();
        }
        lastCallHand=current;return current;
    }
    public static boolean beginCallLens(){
        Minecraft mc=Minecraft.getInstance();syncCallHand(mc);return CallLens.begin(mc,phone);
    }
    public static boolean releaseCallLens(boolean detached,boolean local){
        return CallLens.release(Minecraft.getInstance(),detached,local);
    }
    public static void worldFrame(){
        Minecraft mc=Minecraft.getInstance();
        if(phone!=null&&phone.callGameVideo()&&!CallLens.borrowedFrame())callCapture.observe(System.nanoTime());
        if(!CallLens.finish(mc,phone))captureWorld(mc,false);
    }
    static void captureWorld(Minecraft mc,boolean selfiePass){
        if(!captureReady(mc)||selfiePass!=CallLens.requested(phone))return;
        var sourceHand=selfiePass?lastCallHand:null;
        if(selfiePass&&(sourceHand==null||sourceHand!=syncCallHand(mc)))return;
        capturing=true;
        boolean camera=phone.page.equals("Camera");
        if(camera)live.copy(mc);
        boolean shot=phone.requestPhoto&&camera;
        long recording=camera?phone.recorder.session():-1;
        long session=!camera&&phone.callGameVideo()?phone.net.captureSession():-1;
        if(!camera&&session<0)return;
        long frameTime=System.nanoTime();
        int rate=recording>=0?phone.recorder.captureRate():!camera?phone.net.cameraRate():!phone.directPreview?30:CameraUI.previewRate(phone);
        if(!shot&&!selfiePass&&!samples.due(frameTime,rate))return;
        // Calls use the clean lens, regardless of the Camera app's previous filter or zoom.
        int serial=epoch,z=camera?phone.zoom:1,filter=camera?phone.filter:0;
        boolean front=phone.captureFront();
        var sourceLevel=mc.level;var sourcePlayer=mc.player;
        long cameraRevision=camera?CameraUI.captureRevision(phone):-1;
        PhotoDetails details=camera?PhotoDetails.local(phone):null;
        long id=++requested,transition=phone.transition;
        int scale=camera?Math.min(2,phone.density):1;
        if(shot)phone.requestPhoto=false;
        int peer=camera?0:phone.net.cameraMaxEdge();
        // Classic peers retain their original 3:4 lens. The Camera app stays unchanged.
        var call=camera||!phone.net.wideVideo()?null:callCapture.target(phone,peer,front);
        boolean accepted=reader.read(mc,Math.max(1,z),filter,scale,call,(out,retry)->{
            if(selfiePass&&sourceHand!=syncCallHand(mc))return;
            if(epoch!=serial||mc.level!=sourceLevel||mc.player!=sourcePlayer||!captureReady(mc)||camera!=phone.page.equals("Camera")||phone.captureFront()!=front||
                phone.transition!=transition||camera&&(CameraUI.captureRevision(phone)!=cameraRevision||phone.zoom!=z||phone.filter!=filter)||
                !camera&&phone.net.captureSession()!=session)return;
            if(retry){if(shot)phone.requestPhoto=true;return;}
            if(out==null){
                if(!camera){phone.stopCallGameCamera();phone.info("Video unavailable. Try Camera again.");}
                else if(shot)phone.info("Camera unavailable");
                return;
            }
            if(id>delivered){
                delivered=id;phone.frame=out;
                if(camera){phone.bindCaptureDetails(out,details);CameraUI.observe(phone,frameTime);}
                if(recording>=0&&phone.recorder.session()==recording){
                    // Preview and recording share this exact clean camera frame and camera effects.
                    phone.recorder.submit(recording,frameTime,CameraUI.videoFrame(phone));
                }
                // Only an explicitly enabled in-call Minecraft lens may transmit this image.
                if(!camera&&session>=0)phone.net.frame(out,session);
            }
            if(shot&&phone.page.equals("Camera")){
                var newest=phone.frame;var newestDetails=phone.captureDetails(newest);
                phone.frame=out;phone.bindCaptureDetails(out,details);phone.saveShot();
                phone.frame=newest;phone.bindCaptureDetails(newest,newestDetails);
                invalidate();
            }
        });
        if(!accepted&&shot)phone.requestPhoto=true;
    }
    static BufferedImage crop(NativeImage src,int zoom,int filter,int scale){
        return crop(src,zoom,filter,scale,null);
    }
    static BufferedImage crop(NativeImage src,int zoom,int filter,int scale,CallCapture.Target call){
        var size=call==null?new CallCapture.Size(360*scale,480*scale):call.size(src.getWidth(),src.getHeight());
        int width=size.width(),height=size.height();
        BufferedImage out=call==null?Display.canvas(width,height):new BufferedImage(width,height,BufferedImage.TYPE_INT_RGB);
        int[] pix=((DataBufferInt)out.getRaster().getDataBuffer()).getData();
        int w=src.getWidth(),h=src.getHeight();
        var bytes=src.getPixelBytes().order(ByteOrder.LITTLE_ENDIAN).asIntBuffer();
        double step=Math.min((double)w/width,(double)h/height)/zoom;
        for(int y=0;y<height;y++){
            int row=(int)(h*.5+(y+.5-height*.5)*step)*w;
            for(int x=0;x<width;x++){
                int abgr=bytes.get(row+(int)(w*.5+(x+.5-width*.5)*step));
                int r=abgr&255,g=(abgr>>8)&255,b=(abgr>>16)&255;
                if(filter==1)r=g=b=(r*3+g*6+b)/10;
                if(filter==2){r=Math.min(255,r+22);b=b*4/5;}
                pix[y*width+x]=0xff000000|(r<<16)|(g<<8)|b;
            }
        }
        return out;
    }

    static final class PhoneScreen extends Screen {
        PhoneScreen(){super(Component.literal("Pocket"));}
        @Override protected void init(){ignoreTyped=false;Minecraft.getInstance().textInputManager().startTextInput(this);}
        @Override public void removed(){inHandCursor=false;Minecraft.getInstance().textInputManager().stopTextInput(this);if(phone!=null){phone.dragging=false;phone.photoAlbums.lockIfPrivate(phone);if(!phone.video()){phone.endWebcam();webcam.close();}}}
        @Override public boolean isPauseScreen(){return false;}
        @Override public void extractBackground(GuiGraphicsExtractor g,int x,int y,float delta){}
        @Override public void extractRenderState(GuiGraphicsExtractor g,int x,int y,float delta){}
        @Override public void onClose(){
            Minecraft mc=Minecraft.getInstance();
            // Keep the active app in the player's hand when returning the mouse to gameplay.
            // Private screens still lock when focus leaves the phone.
            if(phone==null)return;
            if(phone.shell.guarded(phone)||phone.page.equals("Passcode")||PhotoAlbums.privatePage(phone.page))
                hide(mc);
            else show(mc,false);
        }
        @Override public void onFilesDrop(java.util.List<java.nio.file.Path> paths){
            if(phone==null||phone.shell.guarded(phone)||phone.net.incoming||phone.alarm)return;
            if(phone.page.equals("App Store")||phone.page.equals("My Apps")){
                if(phone.page.equals("App Store"))phone.open("My Apps");
                phone.community.drop(phone,paths);
            }else if(phone.page.equals("Files"))phone.imports.add(phone,paths);
        }
        Point local(MouseButtonEvent e){return pose==null?new Point(-1,-1):pose.local(e.x(),e.y(),phone.wide());}
        @Override public boolean mouseClicked(MouseButtonEvent e,boolean twice){
            if(pose==null||phone.wide()!=wideLast)return true;
            if(e.button()!=InputConstants.MOUSE_BUTTON_LEFT&&e.button()!=InputConstants.MOUSE_BUTTON_RIGHT){
                if(phone.net.incoming||phone.input.isEmpty()&&!phone.page.equals("Keybinds"))
                    shortcut(bindings.matching(m->m.matchesMouse(e)));
                return true;
            }
            Point p=local(e);
            if(p.x>=0&&p.x<phone.w&&p.y>=0&&p.y<phone.h)
                phone.click(p.x,p.y,e.button()==InputConstants.MOUSE_BUTTON_RIGHT?1:0);
            else show(Minecraft.getInstance(),false);
            invalidate();return true;
        }
        @Override public boolean mouseReleased(MouseButtonEvent e){Point p=local(e);phone.release(p.x,p.y);invalidate();return true;}
        @Override public boolean mouseDragged(MouseButtonEvent e,double dx,double dy){Point p=local(e);phone.drag(p.x,p.y);invalidate();return true;}
        @Override public boolean mouseScrolled(double x,double y,double dx,double dy){phone.scroll(dy);invalidate();return true;}
        private boolean ignoreTyped;
        @Override public boolean charTyped(CharacterEvent e){
            if(ignoreTyped){ignoreTyped=false;return true;}
            phone.type(e.codepointAsString());invalidate();return true;
        }
        @Override public boolean keyPressed(KeyEvent e){
            Minecraft mc=Minecraft.getInstance();
            ignoreTyped=false;
            int k=e.key();
            if(phone.page.equals("Keybinds")&&!phone.net.incoming&&!phone.alarm&&phone.input.isEmpty()&&
                    phone.keybinds.capture(phone,bindings.physical(e))){invalidate();return true;}
            if(k==InputConstants.KEY_ESCAPE){if(phone.sideChat.active()){phone.sideChat.close(phone);invalidate();}else onClose();return true;}
            if(phone.net.incoming){
                // Apply the same tie rule as gameplay, including inside a text field.
                shortcut(bindings.matching(m->m.matches(e)));return true;
            }
            if(phone.input.isEmpty()&&!phone.sideChat.active()&&!phone.links.visible()){
                boolean playing=phone.game()||phone.page.equals("Arcade");
                if(shortcut(bindings.matching(m->(!playing||m==focus||m==hold||m==bindings.get("interact"))&&m.matches(e)))){
                    // The text event following an app shortcut belongs to the binding, not the new field.
                    if(!phone.input.isEmpty())ignoreTyped=true;
                    return true;
                }
            }
            int code=switch(k){
                case InputConstants.KEY_RETURN,InputConstants.KEY_NUMPADENTER -> 257;
                case InputConstants.KEY_BACKSPACE -> 259;
                case InputConstants.KEY_UP -> 265;
                case InputConstants.KEY_DOWN -> 264;
                case InputConstants.KEY_LEFT -> 263;
                case InputConstants.KEY_RIGHT -> 262;
                case InputConstants.KEY_SPACE -> 32;
                case InputConstants.KEY_TAB -> 258;
                case InputConstants.KEY_0,InputConstants.KEY_NUMPAD0 -> 48;
                default -> k>=InputConstants.KEY_1&&k<=InputConstants.KEY_9?49+k-InputConstants.KEY_1:
                        k>=InputConstants.KEY_NUMPAD1&&k<=InputConstants.KEY_NUMPAD9?49+k-InputConstants.KEY_NUMPAD1:
                        k>=InputConstants.KEY_A&&k<=InputConstants.KEY_Z?65+k-InputConstants.KEY_A:-1;
            };
            boolean ctrl=e.hasControlDown();
            phone.key(code,ctrl,ctrl&&code==86&&!phone.input.isEmpty()?mc.keyboardHandler.getClipboard():"");
            invalidate();return true;
        }
    }
}




