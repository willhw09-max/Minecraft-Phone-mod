package dev.pocket;

/** Deadlines advance from the intended start time. Slow frames skip missed work. */
final class Refresh {
    static final int PHONE_FPS=60;
    private long next,period;
    boolean due(long now,int fps){
        long step=1_000_000_000L/Math.clamp(fps,1,144);
        if(step!=period||next==0||now-next>=step){period=step;next=now+step;return true;}
        if(now-next < -1_000_000L)return false;
        next+=step;
        return true;
    }
    /** User interaction/media arrivals can repaint immediately, without a second redundant timed paint. */
    boolean due(long now,int fps,boolean immediate){
        if(due(now,fps))return true;
        if(!immediate)return false;
        next=now+period;return true;
    }
    static int uiRate(String page,boolean windowActive,boolean fast,boolean directCamera,boolean animatedMedia){
        if(!windowActive)return 1;
        if(fast)return PHONE_FPS;
        return switch(page){
            case "Camera" -> directCamera?6:30;
            case "Call" -> animatedMedia?30:4;
            case "Webcam" -> 12;
            case "Video" -> animatedMedia?30:3;
            case "Maps","Keybinds" -> 10;
            case "Snap","Thread","Assistant" -> animatedMedia?10:4;
            case "Clock","Weather","Music","Network","Wi-Fi","Messages","Contacts","Phone","FaceTime" -> 4;
            case "YouTube","TikTok" -> 3;
            default -> 2;
        };
    }
    /** Client-thread Assistant UI fingerprint; no model, history or source text is reprocessed. */
    static int assistantStamp(AssistantUI a){
        int h=a.revision;
        h=31*h+a.state.hashCode();h=31*h+a.configured.hashCode();h=31*h+a.mode.hashCode();
        h=31*h+a.lastModel.hashCode();h=31*h+a.searchStatus.hashCode();h=31*h+a.port;
        h=31*h+System.identityHashCode(a.models);h=31*h+System.identityHashCode(a.sources);
        h=31*h+System.identityHashCode(a.imports);h=31*h+System.identityHashCode(a.snapshot);
        h=31*h+System.identityHashCode(a.confirmImport);h=31*h+System.identityHashCode(a.fallback);
        return 31*h+(a.running?1:0)+(a.withGame?2:0)+(a.withWeb?4:0);
    }
    /** Equivalent portrait height for the actual focused phone in physical framebuffer pixels. */
    static int rasterExtent(Pose p,boolean wide,double sx,double sy){
        double w=Math.max(Math.hypot((p.bx()-p.ax())*sx,(p.by()-p.ay())*sy),Math.hypot((p.cx()-p.dx())*sx,(p.cy()-p.dy())*sy));
        double h=Math.max(Math.hypot((p.dx()-p.ax())*sx,(p.dy()-p.ay())*sy),Math.hypot((p.cx()-p.bx())*sx,(p.cy()-p.by())*sy));
        return Math.max(1,(int)Math.ceil(640*Math.max(w/(wide?680:396),h/(wide?396:680))));
    }
    void reset(){next=period=0;}
    // The encoder publishes our preview a second time in net.frames. Only draw it once.
    static int callFrames(Phone p,int local){
        int stamp=local;
        for(String peer:p.net.participants)if(!peer.equals(p.net.me))
            stamp=31*stamp+System.identityHashCode(p.net.frames.get(peer));
        return stamp;
    }
    boolean callDue(long now,int fps,boolean immediate,boolean changed,long lastPaint){
        int capped=Math.min(30,fps);
        // An immediate fast animation/input paint must use the same cap as subsequent
        // media paints. Switching the period from 60 to 30 on the next frame would force
        // a second, redundant raster/upload even if only one millisecond elapsed.
        if(immediate)return due(now,capped,true);
        if(!changed&&now-lastPaint<250_000_000L)return false;
        return due(now,capped);
    }
    private long last;
    private double remainder;
    private String page;
    double advance(String current,long now,boolean running){
        if(!running||!current.equals(page)||last==0||now<=last){
            page=current;last=running?now:0;remainder=0;return 0;
        }
        double steps=remainder+Math.min(50_000_000L,now-last)*120e-9;
        int n=(int)(steps+1e-8);
        remainder=Math.max(0,steps-n);last=now;
        return n/120.0;
    }
}


