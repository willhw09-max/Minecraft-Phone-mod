package dev.pocket;

import java.awt.image.BufferedImage;
import java.awt.image.DataBufferInt;
import java.net.URI;
import java.nio.file.Files;
import java.util.Arrays;

/** No GPU context or running game needed: rendering policy, pixel diff, geometry, CPU raster. */
public final class RenderPerfTest {
    static int checks;
    static void check(boolean ok,String label){if(!ok)throw new AssertionError(label);checks++;}
    static final class FakeBrowser implements GoogleView.View {
        final BufferedImage image=new BufferedImage(360,450,BufferedImage.TYPE_INT_RGB);
        FakeBrowser(){for(int y=0;y<450;y++)for(int x=0;x<360;x++)image.setRGB(x,y,((x/40+y/20)%2==0)?0xffffff:0xdce7f1);}
        public void search(URI uri){}
        public void click(int x,int y){}
        public void scroll(double n){}
        public BufferedImage frame(){return image;}
        public String status(){return "";}
    }
    static BufferedImage render(Phone p){
        p.transition=p.wake=p.noticeStart=p.noteUntil=0;
        return p.render();
    }
    static void bench(Phone p,String page,int density){
        p.density(density);p.open(page);
        if(page.equals("Google")){p.google.view=new FakeBrowser();p.input="";}
        for(int i=0;i<12;i++)render(p);
        long start=System.nanoTime();for(int i=0;i<40;i++)render(p);
        System.out.printf(java.util.Locale.ROOT,"%s density %d: %.2f ms/raster (%d pixels)%n",page,density,
                (System.nanoTime()-start)/40e6,p.body.getWidth()*p.body.getHeight());
    }
    static void pipRefresh(Phone p){
        p.home();p.album.set("motion.wall",false);p.album.set("power.low",false);p.album.set("call.pip",true);
        p.net.active=true;p.net.video=true;p.net.participants.add("FixturePeer");
        try{
            BufferedImage frame=new BufferedImage(10,10,BufferedImage.TYPE_INT_RGB);
            p.net.frames.put("FixturePeer",frame);
            int stamp=p.shell.pipStamp(p);
            check(stamp==System.identityHashCode(frame)&&stamp!=0,"visible PiP fingerprints actual frame");
            check(!p.shell.animating(p),"frozen PiP does not force animation");
            Refresh cadence=new Refresh();int paints=0;long start=1_000_000_000L;
            for(int i=0;i<120;i++){
                check(p.shell.pipStamp(p)==stamp,"stable PiP identity");
                int base=Refresh.uiRate(p.page,true,p.shell.animating(p),false,false);
                if(cadence.due(start+i*1_000_000_000L/120,base))paints++;
            }
            check(paints==2,"frozen PiP preserves static two-paint cadence");
            BufferedImage next=new BufferedImage(10,10,BufferedImage.TYPE_INT_RGB);
            p.net.frames.put("FixturePeer",next);
            check(p.shell.pipStamp(p)==System.identityHashCode(next)&&p.shell.pipStamp(p)!=stamp,"new PiP frame changes fingerprint");
            p.net.frames.remove("FixturePeer");check(p.shell.pipStamp(p)==0,"cleared remote frame clears PiP fingerprint");
            p.net.frames.put("FixturePeer",next);
            p.net.incoming=true;check(p.shell.pipStamp(p)==0,"incoming call hides PiP fingerprint");p.net.incoming=false;
            p.alarm=true;check(p.shell.pipStamp(p)==0,"alarm hides PiP fingerprint");p.alarm=false;
            // A wide transmitted sensor must preserve both edges in the portrait PiP;
            // using cover() trims both stripes entirely.
            BufferedImage stripes=new BufferedImage(200,100,BufferedImage.TYPE_INT_RGB);
            for(int y=0;y<100;y++)for(int x=0;x<200;x++)stripes.setRGB(x,y,x<30?0xff0000:x>=170?0x0000ff:0x00ff00);
            p.album.set("pip.left",false);p.net.frames.put("FixturePeer",stripes);render(p);
            int d=p.density;
            check(p.shell.paintedVideo,"public Home paints PiP");
            check((p.portrait.getRGB(250*d,157*d)&0xffffff)==0xff0000,"PiP preserves unmirrored left sensor edge");
            check((p.portrait.getRGB(341*d,157*d)&0xffffff)==0x0000ff,"PiP preserves unmirrored right sensor edge");
            check((p.portrait.getRGB(295*d,157*d)&0xffffff)==0x00ff00,"PiP retains center sensor image");
            check((p.portrait.getRGB(295*d,107*d)&0xffffff)==0x111820,"PiP contains wide image with padding");
            for(String page:new String[]{"Hidden Gate","Hide Gate","Hidden","Hidden Photo","Delete Hidden Photo","Change Password"}){
                p.home();render(p);p.open(page);
                BufferedImage entry=p.renderAt(p.transition);
                check(!p.motion.running(200),"private entry does not retain public transition card "+page);
                check((entry.getRGB((250+18)*d,(157+20)*d)&0xffffff)!=0xff0000&&
                      (entry.getRGB((341+18)*d,(157+20)*d)&0xffffff)!=0x0000ff,"private entry hides previous peer pixels "+page);
                render(p);
                check(p.page.equals(page),"entered private route "+page);
                check(p.shell.pipStamp(p)==0,"private route clears PiP stamp "+page);
                check(!p.shell.paintedVideo,"private route never paints PiP "+page);
            }
            p.home();render(p);check(p.shell.paintedVideo&&p.shell.pipStamp(p)==System.identityHashCode(stripes),"leave private pages restores PiP");
            p.open("Settings");check(p.motion.running(200),"ordinary Home-to-app transition retained");p.home();render(p);
            p.album.set("call.pip",false);check(p.shell.pipStamp(p)==0,"disabled PiP fingerprint");
            p.album.set("call.pip",true);p.album.set("motion.wall",true);
            check(p.shell.animating(p),"actual animated wallpaper still animates");
            p.album.set("power.low",true);check(!p.shell.animating(p),"low power still avoids animated wallpaper");
        }finally{
            p.net.active=false;p.net.video=false;p.net.incoming=false;p.alarm=false;
            p.net.frames.clear();p.net.participants.clear();p.album.set("call.pip",false);
            p.album.set("motion.wall",false);p.album.set("power.low",false);
        }
    }
    public static void main(String[] args)throws Exception{
        int[] older=new int[100],current=older.clone();
        check(Panel.dirtyRows(current,older,10,false).count()==0,"identical frame no upload");
        check(Panel.dirtyRows(current,older,10,true).equals(new Panel.Rows(0,10)),"new texture full upload");
        current[35]=0xff113355;
        check(Panel.dirtyRows(current,older,10,false).equals(new Panel.Rows(3,4)),"single changed row");
        current[79]=1;
        check(Panel.dirtyRows(current,older,10,false).equals(new Panel.Rows(3,8)),"separated regions conservatively include middle rows");
        current[99]=1;
        check(Panel.dirtyRows(current,older,10,false).equals(new Panel.Rows(3,10)),"last row inclusive");
        check(Panel.abgr(0x80402010)==0x80102040&&Panel.abgr(0xff00aa11)==0xff11aa00,"RGBA native colors");
        check(Panel.segments(new Pose(2,2,12,3,13,13,3,12))==1,"affine quad requires only four vertices");
        Pose focus=Pose.screen(960,540,false,false,1,1);
        int segments=Panel.segments(focus);
        check(segments>=1&&segments<10,"typical phone requires fewer than old 100 patches");
        check(Panel.segments(new Pose(0,0,1000,0,1500,1000,0,1000))<=10,"mesh cap");
        int extent=Refresh.rasterExtent(focus,false,2,2);
        check(Quality.choose(0,extent,6,3)==2,"1080p actual phone extent selects 720p internal");
        check(Quality.choose(0,Refresh.rasterExtent(focus,false,4,4),6,3)==3,"4K automatic bounded at 1080p");
        check(Quality.choose(6,extent,6,3)==6&&Quality.choose(3,extent,6,1)==3,"manual quality unchanged");
        check(Quality.choose(6,extent,2,3)==2,"memory/texture hardware cap");
        check(Refresh.uiRate("Home",true,false,false,false)==2,"static home low refresh");
        check(Refresh.uiRate("Google",true,false,false,false)==2,"Google uses async frame arrivals plus poll");
        check(Refresh.uiRate("Camera",true,true,false,true)==60,"recording fast cadence");
        check(Refresh.uiRate("Rail Runners",true,true,false,false)==60,"active game cadence");
        check(Refresh.uiRate("Home",false,true,false,false)==1,"background cadence");
        check(Refresh.uiRate("Maps",true,false,false,false)==10,"live Maps cadence");
        check(Refresh.uiRate("Video",true,false,false,true)==30,"playback cadence");
        AssistantUI ai=new AssistantUI();int stamp=Refresh.assistantStamp(ai);
        ai.revision++;check(Refresh.assistantStamp(ai)!=stamp,"new Assistant reply immediately dirties UI");
        stamp=Refresh.assistantStamp(ai);ai.state="Finished";check(Refresh.assistantStamp(ai)!=stamp,"Assistant state immediately dirties UI");
        stamp=Refresh.assistantStamp(ai);ai.running=true;check(Refresh.assistantStamp(ai)!=stamp,"Assistant running state");
        stamp=Refresh.assistantStamp(ai);ai.configured="local";check(Refresh.assistantStamp(ai)!=stamp,"Assistant selected model");
        Refresh schedule=new Refresh();long now=1_000_000_000L;
        check(schedule.due(now,2,false),"initial paint");
        check(!schedule.due(now+20_000_000L,2,false),"static skips work");
        check(schedule.due(now+21_000_000L,2,true),"input or frame arrival paints immediately");
        check(!schedule.due(now+500_000_000L,2,false),"no redundant immediate follow-up paint");
        Refresh fps=new Refresh();int paints=0;
        for(int i=0;i<60;i++)if(fps.due(now+i*16_666_667L,60,false))paints++;
        check(paints==60,"full 60hz cadence retained");
        try(Phone p=new Phone(Files.createTempDirectory("pocket-render-perf"),"Steve")){
            p.density(2);p.home();BufferedImage first=render(p);
            int[] before=((DataBufferInt)first.getRaster().getDataBuffer()).getData().clone();
            int[] after=((DataBufferInt)render(p).getRaster().getDataBuffer()).getData();
            check(Arrays.equals(before,after),"retained static home pixels stable");
            pipRefresh(p);
            if(args.length>0&&args[0].equals("--bench")){
                bench(p,"Home",3);bench(p,"Home",2);bench(p,"Google",3);bench(p,"Google",2);
            }
        }
        System.out.println("Render performance: "+checks+" checks passed, focused patches "+segments+"x"+segments+", phone pixel extent "+extent);
    }
}

