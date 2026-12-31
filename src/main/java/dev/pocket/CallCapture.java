package dev.pocket;

/** Keep the outgoing game camera independent of display density and the Photos viewfinder. */
final class CallCapture {
    private static final int[] EDGES={480,640,960,1280,1920};
    private long started,last;
    private int frames,slow,healthy,tier=3;

    record Size(int width,int height) {}
    record Target(int edge,boolean selfie) {
        Target {
            if(edge<=0||edge>1920)throw new IllegalArgumentException("Invalid call resolution");
        }
        Size size(int w,int h){
            if(w<1||h<1)throw new IllegalArgumentException("Empty source");
            if(selfie){
                // Portrait framing is centered on the player. Never manufacture detail by scaling up.
                double high=Math.min(edge,Math.min(h,w*16.0/9.0));
                return new Size(Math.max(1,(int)(high*9/16)),Math.max(1,(int)high));
            }
            // Keep the full rear view, even on ultrawide screens.
            int longAxis=Math.max(w,h),shortAxis=Math.min(w,h);
            double ratio=Math.min(1,Math.min((double)edge/longAxis,1080.0/shortAxis));
            return new Size(Math.max(1,(int)Math.round(w*ratio)),Math.max(1,(int)Math.round(h*ratio)));
        }
    }

    /** Count world frames, not repaints of the handset or copies of a cached video frame. */
    void observe(long now){
        if(last==0||now<=last||now-last>1_000_000_000L){
            last=started=now;frames=slow=healthy=0;tier=3;return;
        }
        if(now-last>24_000_000L)slow++;
        last=now;frames++;
        long interval=now-started;
        if(interval<1_000_000_000L)return;
        double rate=frames*1_000_000_000.0/interval;
        if(rate<44||slow*5>frames){
            tier=Math.max(0,tier-1);healthy=0;
        }else if(rate>=56&&slow*20<=frames){
            if(++healthy>=3){tier=Math.min(EDGES.length-1,tier+1);healthy=0;}
        }else healthy=0;
        started=now;frames=slow=0;
    }
    int edge(int peer,long heap,long spare,int texture,boolean lowPower){
        int safe=Quality.available(heap,spare,texture);
        int device=lowPower||safe==1?640:safe==2?1280:1920;
        return Math.min(Math.min(device,EDGES[tier]),peer);
    }
    Target target(Phone p,int peer,boolean selfie){
        var vm=Runtime.getRuntime();
        long spare=vm.maxMemory()-vm.totalMemory()+vm.freeMemory();
        int edge=edge(peer,vm.maxMemory(),spare,p.quality.limit,p.album.yes("power.low"));
        return new Target(Math.clamp(edge,1,1920),selfie);
    }
}
