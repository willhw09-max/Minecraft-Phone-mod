package dev.pocket;

import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Options;

/**
 * Borrow occasional world passes for a live game selfie. The player sees the preceding
 * clean gameplay color with the current HUD on a borrowed pass. This is not a second
 * independent world renderer. Never change the player's stored camera option, recurse into
 * the renderer, read the desktop or send a normal gameplay frame as a selfie.
 */
public final class CallLens {
    static final class Cadence {
        private final Refresh due=new Refresh();
        private int ordinary;
        private long lastOrdinary,estimate;
        boolean save(long time,int rate){return save(time,rate,true);}
        boolean save(long time,int rate,boolean available){
            if(lastOrdinary!=0&&time>lastOrdinary){
                long interval=Math.clamp(time-lastOrdinary,1L,100_000_000L);
                estimate=estimate==0?interval:(estimate*3+interval)/4;
            }
            lastOrdinary=time;
            ordinary=Math.min(1000,ordinary+1);
            // Preserve gameplay first on slower or irregular render loops. The actual
            // frame rate can be higher than the selfie rate; never borrow consecutively.
            int required=estimate>40_000_000L?5:estimate>25_000_000L?4:estimate>18_000_000L?3:2;
            return available&&ordinary>=required&&due.due(time,Math.min(rate,24));
        }
        void used(){ordinary=0;lastOrdinary=0;} // a gap for an intentionally borrowed pass is not a slow normal frame
        void clear(){used();estimate=0;due.reset();}
    }
    private static final WorldBuffer world=new WorldBuffer();
    private static final Cadence cadence=new Cadence();
    private static CameraType original;
    private static long session=-1;
    private static boolean saved,front,confirmed,released,blocked,waitingClear,distanceKnown,distanceSafe;
    private static Object level;
    private static long savedAt;
    // An extraction-scoped getter override, never a write to Options.cameraType.
    // The owner is checked because loaders/renderers may query Options on other threads.
    private static volatile Thread extractionThread;
    private static Options extractionOptions;
    private CallLens(){}

    static boolean requested(Phone p){return p!=null&&p.callSelfie&&p.callGameVideo();}
    static boolean posing(){return front;}
    static boolean lens(){return front&&!released&&extractionThread==Thread.currentThread();}
    static boolean valid(long expected,long current,boolean detached,boolean player){
        return expected>=0&&expected==current&&detached&&player;
    }
    public static CameraType cameraType(Options options,CameraType actual){
        return extractionThread==Thread.currentThread()&&extractionOptions==options
                ?CameraType.THIRD_PERSON_FRONT:actual;
    }
    public static boolean borrowedFrame(){return front;}
    private static void openScope(Options options){extractionOptions=options;extractionThread=Thread.currentThread();}
    private static void closeScope(){extractionThread=null;extractionOptions=null;}
    static void clear(){
        closeScope();
        if(original==null&&session<0&&!front)return;
        world.close();cadence.clear();session=-1;level=null;original=null;
        saved=front=confirmed=released=blocked=waitingClear=distanceKnown=distanceSafe=false;savedAt=0;
    }
    private static void unavailable(Phone p,String reason){
        clear();
        if(requested(p)){
            p.stopCallGameCamera();
            p.info(reason);
        }
    }
    private static final String RETRY="Selfie unavailable. Tap Camera to retry.";
    private static final String SHADERS="Selfie needs shaders off on this build (shader state may be unavailable). Voice and rear camera remain available.";
    /** If an earlier extraction/render was skipped, never leak its scoped perspective or queued image. */
    public static void abandon(){
        if(front||extractionThread!=null)unavailable(PocketClient.phone,RETRY);
    }
    /** At render entry where the level has been cancelled, no selfie frame is safe to capture. */
    public static void cancelLevel(){if(front)unavailable(PocketClient.phone,RETRY);}
    /** A mod may cancel extraction before the normal release injection. Restore the camera
     * before leaving extract, but keep the saved buffer for the impending color restore.
     */
    public static boolean closeUnreleasedExtraction(){
        if(extractionThread==null)return false;
        closeScope();released=true;confirmed=false;
        return front;
    }
    /** Called only after gameplay input/picking and window extraction. */
    static boolean begin(Minecraft mc,Phone p){
        if(!requested(p)||!PocketClient.captureReady(mc)){clear();return false;}
        if(!ShaderGuard.selfieAvailable()){
            unavailable(p,SHADERS);return false;
        }
        long current=p.net.captureSession();
        if(current<0){clear();return false;}
        if(session!=current||level!=mc.level){
            clear();session=current;level=mc.level;original=mc.options.getCameraType();
        }
        if(original!=mc.options.getCameraType()){
            unavailable(p,"View changed. Tap Camera to share again.");return false;
        }
        if(!saved)return false;
        saved=false;
        // Check before borrowing so a saturated GPU reader or a changed render target
        // cannot needlessly replace an ordinary gameplay frame.
        if(!PocketClient.captureCapacity()||!world.ready(mc)||System.nanoTime()-savedAt>150_000_000L)return false;
        if(waitingClear&&p.frame!=null)waitingClear=false;
        cadence.used();front=true;confirmed=released=distanceKnown=false;distanceSafe=true;
        openScope(mc.options);
        return true;
    }
    /** Reject a collision-shortened eye-to-lens distance before rendering any borrowed pixels. */
    static boolean distanceClear(float distance,float scale){
        return Float.isFinite(distance)&&Float.isFinite(scale)&&scale>0&&
                distance>=Math.max(.28f,.72f*scale);
    }
    /** Actual collision-limited return from vanilla Camera.getMaxZoom; never alter the result. */
    public static void observeDistance(float distance,float scale){
        if(!lens())return;
        distanceKnown=true;distanceSafe&=distanceClear(distance,scale);
    }
    static boolean obstructed(Phone p){
        return waitingClear&&requested(p)&&session==p.net.captureSession()&&p.frame==null;
    }
    public static boolean obstructed(){return obstructed(PocketClient.phone);}
    /** The temporary camera was updated, but no level extraction has begun. Return to
     * the real gameplay camera immediately if vanilla could not place the front lens. */
    public static boolean abortObstructed(){
        if(!front)return false;
        if(distanceKnown&&distanceSafe){blocked=false;return false;}
        closeScope();front=confirmed=released=false;saved=false;savedAt=0;
        Phone p=PocketClient.phone;
        if(requested(p)&&p.net.captureSession()==session&&!blocked){
            p.frame=null;p.clearCaptureDetails();p.net.resetCameraFrames();
            session=p.net.captureSession();blocked=waitingClear=true;PocketClient.invalidate();
            p.info("Selfie blocked. Move away from nearby blocks.");
        }
        return true;
    }
    /** End the getter override before HUD extraction and normal camera recalculation. */
    static boolean release(Minecraft mc,boolean detached,boolean local){
        if(!front||released)return false;
        boolean scoped=extractionThread==Thread.currentThread()&&extractionOptions==mc.options;
        closeScope();released=true;
        confirmed=scoped&&detached&&local&&mc.options.getCameraType()==original;
        return true;
    }
    /** The copy to the readback buffer must precede the GPU restore in command order. */
    static boolean finish(Minecraft mc,Phone p){
        if(front){
            boolean ok=false;
            boolean supported=ShaderGuard.selfieAvailable();
            try{
                if(supported&&released&&requested(p)&&level==mc.level&&world.ready(mc)&&
                        PocketClient.captureReady(mc)&&PocketClient.captureCapacity()&&
                        valid(session,p.net.captureSession(),confirmed,mc.getCameraEntity()==mc.player)){
                    PocketClient.captureWorld(mc,true);
                }
            }finally{
                closeScope();
                boolean uncertain=!confirmed||!released;
                front=confirmed=released=false;
                ok=world.restore(mc);
                if(!ok)world.mask(mc); // no borrowed world should reach presentation if restore failed
                if(!ok||uncertain||!supported)unavailable(p,!supported?SHADERS:RETRY);
            }
            return true;
        }
        if(!requested(p)){clear();return false;}
        if(session>=0&&level==mc.level&&session==p.net.captureSession()&&PocketClient.captureReady(mc)){
            long now=System.nanoTime();
            if(cadence.save(now,p.net.cameraRate(),PocketClient.captureCapacity())){
                saved=world.save(mc);savedAt=now;
                if(!saved)unavailable(p,RETRY);
            }
        }
        return true;
    }
}
