package dev.pocket;

/** Select an internal raster size independently of Minecraft GUI scale and video transmission. */
final class Quality {
    private static final long MB=1024L*1024;
    private static final int[] STEPS={0,1,2,3,6};
    private static final String[] LABELS={"Automatic","360p","720p","1080p","4K"};
    int limit=4096;
    private int ceiling=3,window,activeScale=2;
    private int slow,frames;
    private long checkAt;
    private int mode;
    void load(Phone p){
        int value=p.number("resolution",p.album.yes("standard")?1:0);
        for(int n:STEPS)if(value==n)mode=n;
    }
    static int available(long heap,long spare,int maxTexture){
        if(heap>=3072*MB&&spare>=640*MB&&maxTexture>=4080)return 6;
        if(heap>=1400*MB&&spare>=240*MB&&maxTexture>=2040)return 3;
        return maxTexture>=1360&&spare>=90*MB?2:1;
    }
    private int available(){
        Runtime vm=Runtime.getRuntime();
        return available(vm.maxMemory(),vm.maxMemory()-vm.totalMemory()+vm.freeMemory(),limit);
    }
    /** height is the equivalent long-axis pixel extent of the focused phone, not the game window. */
    static int choose(int mode,int height,int cap,int ceiling){
        int target=mode!=0?mode:Math.min(ceiling,Math.clamp((height+639)/640,1,3));
        return Math.min(cap,target);
    }
    boolean adapt(Phone p,int height,long t){
        if(t<checkAt)return false;
        checkAt=t+1_500_000_000L;
        if(Math.abs(height-window)>120){window=height;ceiling=3;frames=slow=0;}
        int cap=available();
        int n=choose(mode,height,cap,ceiling);activeScale=n;
        if(n==p.density)return false;
        if(cap<n||n<p.density&&n==cap)ceiling=Math.min(ceiling,n);
        p.density(n);frames=slow=0;return true;
    }
    void record(long nanos,boolean busy){
        if(mode!=0)return;
        if(nanos>(busy?14_000_000L:18_000_000L))slow++;
        if(++frames==12){
            if(slow>=6&&activeScale>1){
                ceiling=Math.min(ceiling,activeScale-1);
                checkAt=0;
            }
            slow=frames=0;
        }
    }
    static String name(int n){return n==6?"4K":(360*n)+"p";}
    void draw(Phone p){
        p.title("Display");
        p.text("Resolution",22,108,-25,p.ink);
        int max=available();
        for(int i=0;i<STEPS.length;i++){
            int s=STEPS[i],y=139+i*61;
            boolean selected=mode==s,enabled=s<=max;
            p.rect(15,y,330,56,14,p.tile);
            p.text(LABELS[i],32,y+27,-16,enabled?p.ink:p.sub);
            p.right(s==0?"Adjust to performance":enabled?(s*360)+" × "+(s*640):"Unavailable",293,y+27,14,p.sub);
            if(selected){
                p.g.setStroke(new java.awt.BasicStroke(2.5f));
                p.g.setColor(new java.awt.Color(p.accent));
                p.g.drawLine(308,y+28,313,y+33);p.g.drawLine(313,y+33,324,y+21);
                p.g.setStroke(new java.awt.BasicStroke(1));
            }
            p.hit(15,y,330,56,()->{
                if(s>available()){p.info("More free memory or a larger GPU limit is needed");return;}
                mode=s;ceiling=3;checkAt=0;frames=slow=0;p.album.set("resolution",s);
                if(s>0)p.density(s);
            });
        }
        p.mid("Current display   "+p.density*360+" × "+p.density*640,180,482,-17,p.ink);
        p.mid("Automatic lowers resolution when rendering",180,522,14,p.sub);
        p.mid("takes too long. It also checks free memory.",180,544,14,p.sub);
        p.mid("Call video uses a separate resolution.",180,580,14,p.sub);
    }
}

