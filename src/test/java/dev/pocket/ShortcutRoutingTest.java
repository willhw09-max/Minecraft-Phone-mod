package dev.pocket;

import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.stream.Stream;

public final class ShortcutRoutingTest {
    private static int checks;
    static void check(boolean good,String reason){if(!good)throw new AssertionError(reason);checks++;}
    static String pick(String page,boolean held,boolean cursor,boolean ring,boolean call,boolean locked,String... ids){
        return ShortcutRouting.choose(new ShortcutRouting.View(page,held,cursor,ring,call,locked),List.of(ids));
    }
    private static void bindings()throws Exception{
        String labels;
        try(var f=ShortcutRoutingTest.class.getResourceAsStream("/assets/pocket/lang/en_us.json")){
            labels=new String(f.readAllBytes(),StandardCharsets.UTF_8);
        }
        var names=new HashSet<String>();
        for(var a:Stream.concat(ShortcutRouting.DEVICE.stream(),PocketActions.ALL.stream()).toList()){
            check(names.add(a.id())&&a.id().matches("[a-z0-9_]+"),"unique ID "+a.id());
            check(labels.contains("\"key.pocket."+a.id()+"\"")&&labels.contains(a.title()),"translated "+a.id());
        }
        for(String app:Phone.APPS)check(names.contains("open_"+app.toLowerCase(Locale.ROOT).replace(' ','_')),"open "+app);
        check(pick("TikTok",true,false,false,false,false,"music_next","next","tiktok_next").equals("tiktok_next"),"app before generic");
        check(pick("Music",true,false,false,false,false,"music_next","tiktok_next").equals("music_next"),"one key, different apps");
        check(pick("YouTube",true,false,false,false,false,"music_next","next").equals("next"),"generic fallback");
        check(pick("Call",false,false,false,true,false,"call_end","call_mute").isEmpty(),"ambiguous call control");
        check(pick("Call",false,false,false,true,false,"call_mute").equals("call_mute"),"tucked call");
        check(pick("Call",false,false,false,false,false,"call_camera").isEmpty(),"no automatic capture");
        check(pick("Home",true,true,true,false,false,"answer","reject").isEmpty(),"shared answer and decline never pick up");
        check(pick("Camera",true,false,true,false,false,"answer","camera_record","home").equals("answer"),"incoming priority");
        check(pick("Camera",true,false,false,false,true,"camera_shutter","open_messages").isEmpty(),"lock gate");
        check(pick("Home",false,false,false,false,false,"open_keybinds").equals("open_keybinds"),"app shortcut from game");
        check(pick("TikTok",false,false,false,false,false,"next","tiktok_next").isEmpty(),"hidden media inactive");
        check(pick("Home",true,false,false,false,false,"select").isEmpty(),"no blind click");
        check(pick("Home",true,true,false,false,false,"select").equals("select"),"in-hand cursor");
        check(pick("Home",true,false,false,false,false,"answer","reject").isEmpty(),"no call");
        check(pick("Camera",true,false,false,false,false,"action2","camera_shutter").equals("camera_shutter"),"no duplicate shutter");
        check(UserGuide.TOPICS.stream().anyMatch(t->t.matches("keybinds")&&t.target().equals("Keybinds")),"guide links to bindings");
        check(UserGuide.TOPICS.stream().anyMatch(t->t.matches("1080p")),"adaptive quality in guide");
    }
    private static void quality(){
        var q=new CallCapture();
        long time=1;
        for(int i=0;i<300;i++)q.observe(time+=15_000_000);
        long high=4L<<30,space=1L<<30;
        check(q.edge(1920,high,space,4096,false)==1920,"fast device");
        check(q.edge(1920,high,space,4096,true)==640,"low power cap");
        check(q.edge(1920,high,20L<<20,4096,false)==640,"memory cap");
        check(q.edge(1920,high,space,1700,false)==1280,"texture limit");
        check(q.edge(432,high,space,4096,false)==432,"older caller");
        check(q.edge(960,high,space,4096,false)==960,"transport cap");
        for(int i=0;i<145;i++)q.observe(time+=40_000_000);
        check(q.edge(1920,high,space,4096,false)==480,"sustained slow device");
        for(int i=0;i<1000;i++)q.observe(time+=16_000_000);
        check(q.edge(1920,high,space,4096,false)==1920,"recovery");
        var reader=new FrameReader();
        for(boolean front:new boolean[]{false,true}){
            var target=new CallCapture.Target(1920,front);
            int wide=front?1080:1920,tall=front?1920:1080;
            check(target.size(wide,tall).equals(new CallCapture.Size(wide,tall)),"native 1080");
            var full=reader.samplingPlan(wide,tall,1,1,target);
            check(full.columns().length==wide&&full.rows().length==tall,"GPU full-size plan");
            var buf=java.nio.ByteBuffer.allocate(full.bytes());
            buf.putInt(full.rows()[0]*4,0x123456ff);
            var rgb=full.decode(buf,0,true);
            check(rgb.getType()==java.awt.image.BufferedImage.TYPE_INT_RGB&&rgb.getRGB(0,0)==0xff123456,"opaque call colors");
            check(full==reader.samplingPlan(wide,tall,1,1,target),"plan cache");
            for(int[] dims:new int[][]{{1,1},{180,321},{1000,640},{1080,1920},{1920,1080},{3840,2160},{5120,1440}}){
                for(int edge:new int[]{480,640,960,1280,1920}){
                    var plan=new CallCapture.Target(edge,front);
                    var size=plan.size(dims[0],dims[1]);
                    check(size.width()<=dims[0]&&size.height()<=dims[1],"never upscale");
                    check(Math.max(size.width(),size.height())<=edge&&Math.min(size.width(),size.height())<=1080,"bounded");
                    var r=reader.samplingPlan(dims[0],dims[1],1,1,plan);
                    check(r.columns()[0]>=0&&r.columns()[size.width()-1]<r.width()&&
                        r.rows()[0]+r.width()<=r.width()*r.height()&&r.rows()[size.height()-1]>=0,"texel bounds");
                }
            }
        }
        var normal=reader.samplingPlan(1920,1080,1,1);
        check(normal.columns().length==360&&normal.rows().length==480,"still camera unchanged");
    }
    public static void main(String[] args)throws Exception{
        bindings();quality();
        System.out.println("Shortcuts, guide and adaptive camera PASS "+checks+" checks");
    }
}
