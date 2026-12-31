package dev.pocket;

import java.awt.*;
import java.awt.geom.*;
import java.awt.image.BufferedImage;
import java.awt.image.DataBufferInt;
import java.util.ArrayDeque;
import java.util.WeakHashMap;

import static dev.pocket.Display.*;

/** Client-thread camera controls. Only the game frame and local effects enter saved images. */
final class CameraUI {
    private CameraUI(){}
    private static final int GOLD=0xffce42,TOP=52,HEIGHT=480;
    private static final String[] MODES={"PANORAMA","MOMENTS","PHOTO","SELFIE","PORTRAIT","PHOTO STRIP"};
    private static final String[] ASPECT={"3:4","1:1","9:16"};
    private static final int[] POS={-144,-65,0,58,123,207};
    private static final String[] FILTER={"Original","Mono","Warm"};
    private static final WeakHashMap<Phone,State> states=new WeakHashMap<>();
    private static final class State {
        int pose,depth=1;
        boolean options,live,consent;
        long sampled,captureRevision;
        BufferedImage old;
        double magnify;
        VideoRecorder.Speed speed=VideoRecorder.Speed.NORMAL;
        final ArrayDeque<BufferedImage> motion=new ArrayDeque<>();
        int mode=2,ratio,score,hunt,fxKey;
        boolean grid=true,fill,night,grain,help;
        long move,flip,feedback,hintEnd,sample,press,lens;
        double oldPosition;
        String hint="",report="";
        BufferedImage input,result;
        final ArrayDeque<BufferedImage> sequence=new ArrayDeque<>();
        void clear(){
            input=result=old=null;sequence.clear();motion.clear();sampled=0;options=consent=false;sample=feedback=0;help=false;
        }
        double position(long now){
            double t=Math.clamp((now-move)/220.0,0,1);
            return POS[mode]+(oldPosition-POS[mode])*Math.pow(1-t,3);
        }
        void hint(Phone p,String text){hint=text;hintEnd=p.now+1450;help=false;feedback=0;}
    }
    private static State state(Phone p){return states.computeIfAbsent(p,k->new State());}
    /** Monotonic within this camera session, including A→B→A setting changes. */
    static long captureRevision(Phone p){return state(p).captureRevision;}
    private static void sourceChanged(Phone p,State s){
        presentationChanged(p,s);
        p.shutter=0;p.clearCaptureDetails();
    }
    /** Effects and framing are applied to the exact retained optical frame; its time and
     * position remain valid. Retire queued reads and previous motion, not those facts. */
    private static void presentationChanged(Phone p,State s){
        s.captureRevision++;p.requestPhoto=false;
        s.motion.clear();s.sampled=0;
    }
    static void leave(Phone p){
        State s=states.get(p);
        if(s!=null){sourceChanged(p,s);s.clear();s.live=false;s.hintEnd=s.flip=s.press=s.lens=0;}
        p.recorder.stop();
        if(p.zoom==0)p.zoom=1;
        p.shutter=0;p.directPreview=p.requestPhoto=false;
    }
    private static void mode(Phone p,State s,int id){
        boolean front=id==3;
        if(front!=p.selfie)sourceChanged(p,s);else presentationChanged(p,s);
        s.oldPosition=s.position(p.now);s.move=p.now;
        BufferedImage old=front!=p.selfie?image(p,s):null;
        if(front!=p.selfie){p.selfie=front;p.frame=null;s.flip=p.now;}
        s.clear();s.old=old;s.magnify=1;s.mode=id;p.shutter=s.hintEnd=0;
        if(id==0)s.hint(p,"Take 3 frames, moving right");
        if(id==1)s.hint(p,"Three moments in one photo");
        if(id==4)s.hint(p,"Soft edges · keep subject centered");
        if(id==5)s.hint(p,"Take 3 photos for a strip");
    }
    private static void flip(Phone p,State s){mode(p,s,p.selfie?2:3);}
    /** Same camera transitions as tapping the viewfinder. Voice requires the options sheet. */
    static boolean shortcut(Phone p,String action){
        State s=state(p);
        if(!p.page.equals("Camera")||s.options||s.consent)return false;
        switch(action){
            case "camera_shutter" -> p.take();
            case "camera_flip" -> flip(p,s);
            case "camera_record" -> toggleRecording(p);
            case "camera_zoom_out" -> scale(p,s,Math.max(0,p.zoom-1));
            case "camera_zoom_in" -> scale(p,s,Math.min(3,p.zoom+1));
            default -> {return false;}
        }
        return true;
    }
    private static void scale(Phone p,State s,int zoom){
        if(p.zoom==zoom)return;
        sourceChanged(p,s);
        s.old=image(p,s);s.magnify=(zoom==0?.5:zoom)/(p.zoom==0?.5:p.zoom);
        p.zoom=zoom;p.frame=null;s.lens=p.now;
        s.input=s.result=null;
        if(s.mode==1||s.mode==0)s.sequence.clear();
        s.hint(p,zoom==0?"0.5× ultrawide":zoom+"× zoom");
    }
    static boolean nativeColor(Phone p){
        var s=state(p);
        return !s.options&&p.filter==0&&!s.fill&&!s.night&&!s.grain&&s.mode!=4;
    }
    static int width(Phone p){return state(p).ratio==2?270:360;}
    static int height(Phone p){return state(p).ratio==1?360:HEIGHT;}
    static boolean moving(Phone p,long ms){
        var s=state(p);
        return ms-p.flash<50||s.old!=null&&ms-Math.max(s.lens,s.flip)<280||ms-s.flip<320||ms-s.press<260||ms-s.move<260||ms-s.lens<230||
            s.feedback>ms&&s.feedback-ms>1480;
    }
    static void draw(Phone p){
        State s=state(p);
        if((s.mode==3)!=p.selfie)mode(p,s,p.selfie?3:2);
        p.rect(0,0,360,640,0,0x000000);
        Graphics2D g=p.g;
        BufferedImage frame=image(p,s);
        int w=width(p),h=height(p);
        int x=(360-w)/2,y=TOP+(HEIGHT-h)/2;
        if(p.directPreview){
            g.setComposite(AlphaComposite.Clear);g.fillRect(x,y,w,h);g.setComposite(AlphaComposite.SrcOver);
        }
        if(frame!=null){
            if(!p.directPreview)p.cover(frame,x,y,w,h,0);
            if(s.mode==1&&p.now-s.sample>=350&&s.sequence.peekLast()!=frame){
                s.sample=p.now;
                s.sequence.addLast(frame);if(s.sequence.size()>3)s.sequence.removeFirst();
            }
            if(s.mode==0&&!s.sequence.isEmpty()){
                var prev=s.sequence.getLast();
                var old=g.getComposite();g.setComposite(AlphaComposite.SrcOver.derive(.5f));
                g.drawImage(prev,x,y,x+w/5,y+h,prev.getWidth()*4/5,0,prev.getWidth(),prev.getHeight(),null);
                g.setComposite(old);p.tint(x+w/5,y,1,h,0,GOLD,210);
            }
        }else if(!p.directPreview)p.mid("Waiting for game view…",180,319,14,0xcccccc);
        if(s.old!=null){
            double t=Math.clamp((p.now-Math.max(s.lens,s.flip))/265.,0,1);
            if(t>=1)s.old=null;
            else{
                double ease=t*t*(3-2*t);
                double factor=1+(Math.min(3,s.magnify)-1)*ease;
                int dw=(int)(w*factor),dh=(int)(h*factor);
                Shape clip=g.getClip();Composite alpha=g.getComposite();
                g.clipRect(x,y,w,h);g.setComposite(AlphaComposite.SrcOver.derive((float)(1-ease)));
                g.drawImage(s.old,x+(w-dw)/2,y+(h-dh)/2,dw,dh,null);
                g.setClip(clip);g.setComposite(alpha);
            }
        }
        if(s.grid){
            for(int i=1;i<=2;i++){
                p.tint(x+w*i/3,y,1,h,0,WHITE,67);
                p.tint(x,y+h*i/3,w,1,0,WHITE,67);
            }
            p.tint(134,291,33,2,0,GOLD,216);p.tint(171,291,18,2,0,GOLD,216);p.tint(193,291,33,2,0,GOLD,216);
        }
        p.hit(x,y,w,h,()->{var current=image(p,s);if(current!=null){meter(s,current);s.help=false;s.feedback=p.now+2200;s.hintEnd=0;}});
        if(p.now<p.flash)p.tint(x,y,w,h,0,WHITE,(int)Math.min(245,(p.flash-p.now)*1.85));
        if(p.now-s.flip<260)p.tint(x,y,w,h,0,BLACK,(int)(185*(1-(p.now-s.flip)/260.0)));
        hunt(p,s);
        recordingControl(p);
        if(p.shutter>0){
            p.tint(135,173,90,95,22,BLACK,128);
            p.mid(""+Math.max(1,(p.shutter-p.now+999)/1000),180,216,-64,WHITE);
        }
        if(s.mode==0||s.mode==5){
            String tip=s.mode==0?(s.sequence.isEmpty()?"Start on the left":"Align the left edge"):"Photo strip";
            pill(p,457,tip+"   "+s.sequence.size()+"/3");
        }
        p.tint(102,480,156,40,20,0x08090a,155);
        for(int z=0;z<=3;z++){
            int zoom=z,cx=122+z*38;
            boolean on=p.zoom==z;
            double pulse=Math.sin(Math.PI*Math.clamp((p.now-s.lens)/210.,0,1));
            int r=on?16+(int)Math.round(2*pulse):13;
            p.tint(cx-r,500-r,2*r,2*r,r,0x0d0d0e,on?225:133);
            p.mid((z==0?"0.5":""+z)+(on?"×":""),cx,499,z==0?-11:-12,on?GOLD:WHITE);
            p.hit(cx-19,479,38,43,()->scale(p,s,zoom));
        }
        toolbar(p,s);
        double center=s.position(p.now);
        for(int id=0;id<MODES.length;id++){
            int cx=180+(int)Math.round(POS[id]-center),i=id;
            String label=MODES[id];int width=p.width(label,-11)+9;
            if(cx-width/2<0||cx+width/2>360)continue;
            p.mid(label,cx,543,-11,id==s.mode?GOLD:0xc4c4c8);
            p.hit(cx-width/2,531,width,22,()->mode(p,s,i));
        }
        p.rect(26,557,42,42,7,WHITE);
        BufferedImage newest=p.album.pics.stream().findFirst().orElse(null);
        if(newest!=null)p.cover(newest,27,558,40,40,6);
        else {p.rect(27,558,40,40,6,0x252529);p.icon("Library",47,578,29);}
        p.hit(13,552,69,64,()->p.open("Library"));
        int r=(int)(21-5*Math.max(0,1-(p.now-s.press)/230.0));
        p.dot(180,578,27,WHITE);p.dot(180,578,24,0x000000);p.dot(180,578,r,p.shutter>0?RED:WHITE);
        p.hit(144,552,72,61,p::take);
        p.dot(259,578,15,0x363638);spark(p,257,579,7,p.filter==0?WHITE:GOLD);spark(p,264,573,3,WHITE);
        p.hit(236,552,45,59,()->{
            sourceChanged(p,s);p.filter=(p.filter+1)%3;p.frame=null;s.input=s.result=null;
            if(s.mode==1)s.sequence.clear();
            s.hint(p,FILTER[p.filter]);
        });
        p.dot(312,578,20,0x363638);
        AffineTransform initial=g.getTransform();
        g.rotate(Math.PI*Math.max(0,1-(p.now-s.flip)/300.0),312,578);
        p.rect(302,572,20,14,3,WHITE);p.rect(307,570,10,4,2,WHITE);p.dot(312,579,6,0x363638);
        g.setColor(Color.WHITE);g.setStroke(new BasicStroke(1.25f));
        g.drawArc(308,575,8,8,25,235);g.fillPolygon(new int[]{313,316,317},new int[]{577,574,578},3);
        g.setTransform(initial);g.setStroke(new BasicStroke(1));
        p.hit(282,552,65,61,()->flip(p,s));
        if(!p.recorder.active()){
            p.tint(8,59,92,22,11,0,190);p.mid(s.live?"LIVE  •  More":"Options",54,70,-11,s.live?GOLD:WHITE);
            p.hit(2,52,105,37,()->s.options=true);
        }
        if(s.options)options(p,s);
    }
    static int pose(Phone p){return p==null||!"Camera".equals(p.page)?0:state(p).pose;}
    static int previewRate(Phone p){return state(p).live?24:6;}
    static void observe(Phone p,long time){
        State s=state(p);
        if(!s.live||s.mode<2||s.mode>4||p.recorder.active()||p.frame==null||time-s.sampled<76_000_000L)return;
        if(time-s.sampled>350_000_000L)s.motion.clear();
        s.sampled=time;s.motion.addLast(resized(image(p,s),width(p)/2,height(p)/2));
        while(s.motion.size()>18)s.motion.removeFirst();
    }
    private static void options(Phone p,State s){
        p.hits.clear();p.tint(0,0,360,640,0,0,92);p.rect(13,92,334,425,24,0x18181b);
        p.mid(s.consent?"Record microphone?":"Camera options",180,124,-19,WHITE);
        if(s.consent){
            p.mid("Records nearby voices into this video.",180,198,15,WHITE);
            p.mid("Ask everyone nearby first.",180,230,15,GOLD);
            p.mid("Stops when you leave Camera or lose focus.",180,262,13,WHITE);
            p.button("Record once with mic",37,331,286,44,RED,()->{
                s.consent=s.options=false;
                if(p.calling()||p.net.recording||p.net.mic||p.recorder.busy()){p.info("Camera or mic busy");return;}
                start(p,s,true);
            });
            p.button("Cancel",37,391,286,44,0x39393c,()->s.consent=false);
            return;
        }
        p.mid("Video speed",180,161,14,0xbabac0);
        for(var speed:VideoRecorder.Speed.values()){
            String label=switch(speed){case NORMAL->"Normal";case SLOW->"Slow ½×";case LAPSE->"Lapse 6×";};
            p.button(label,24+speed.ordinal()*105,179,101,37,s.speed==speed?BLUE:0x38383b,()->s.speed=speed);
        }
        p.button("Record with mic…",26,229,308,38,0x38383b,()->{s.speed=VideoRecorder.Speed.NORMAL;s.consent=true;});
        p.button("Live Photo   "+(s.live?"On":"Off"),26,278,308,37,s.live?BLUE:0x38383b,()->{
            s.live=!s.live;s.motion.clear();
        });
        p.mid("Last 4 this session · Keep clip in Photos",180,332,13,0xccccce);
        p.button("Selfie pose   "+new String[]{"Classic","Wave","Reach"}[s.pose],26,352,308,38,0x38383b,()->{sourceChanged(p,s);s.pose=(s.pose+1)%3;p.frame=null;s.input=s.result=null;});
        p.button("Portrait blur   "+new String[]{"Light","Soft","Deep"}[s.depth],26,400,308,38,0x38383b,()->{presentationChanged(p,s);s.depth=(s.depth+1)%3;s.input=null;});
        p.button("Done",26,460,308,39,BLUE,()->s.options=false);
    }
    private static void recordingControl(Phone p){
        boolean running=p.recorder.active();
        p.tint(260,59,93,22,11,0x08090a,210);
        if(running)p.rect(266,66,8,8,2,RED);
        else p.dot(270,70,4,p.recorder.busy()?0x83858b:0xff525c);
        if(running&&p.recorder.withMic())p.mid("MIC",283,70,-9,GOLD);
        p.mid(running?String.format(java.util.Locale.ROOT,"%02d:%02d",p.recorder.elapsed(System.nanoTime())/60,p.recorder.elapsed(System.nanoTime())%60):
            p.recorder.busy()?"Saving":"Record "+state(p).speed.label,311,70,-10,running?RED:WHITE);
        p.hit(254,53,106,33,()->toggleRecording(p));
    }
    static void toggleRecording(Phone p){
        if(p.recorder.active()){p.recorder.stop();p.info("Saving video...");return;}
        if(p.recorder.busy()){p.info("Please wait while video saves");return;}
        start(p,state(p),false);
    }
    private static void start(Phone p,State s,boolean audio){
        s.motion.clear();
        int scale=Math.min(2,p.density);
        p.shutter=0;
        if(p.recorder.start(width(p)*scale,height(p)*scale,System.nanoTime(),s.speed,audio))
            p.info("Recording video");
    }
    static BufferedImage videoFrame(Phone p){return image(p,state(p));}
    private static void toolbar(Phone p,State s){
        Graphics2D g=p.g;
        g.setStroke(new BasicStroke(1.6f,BasicStroke.CAP_ROUND,BasicStroke.JOIN_ROUND));
        g.setColor(new Color(s.fill?GOLD:WHITE));
        g.fillPolygon(new int[]{36,26,32,29,39,33},new int[]{17,29,29,36,24,24},6);
        if(!s.fill)g.drawLine(25,19,40,35);
        p.hit(5,3,50,46,()->{presentationChanged(p,s);s.fill=!s.fill;s.hint(p,s.fill?"Fill light on":"Fill light off");});
        p.dot(80,26,7,s.night?GOLD:WHITE);p.dot(83,23,6,0);spark(p,87,28,2,WHITE);
        p.hit(56,3,48,46,()->{presentationChanged(p,s);s.night=!s.night;s.hint(p,s.night?"Shadow lift on":"Shadow lift off");});
        for(int j=-2;j<=2;j++)for(int i=-2;i<=2;i++)
            if(i*i+j*j<=5)p.dot(130+i*3,26+j*3,1,s.grain?GOLD:WHITE);
        if(!s.grain){g.setColor(Color.BLACK);g.setStroke(new BasicStroke(4));g.drawLine(122,18,138,34);
            g.setColor(Color.WHITE);g.setStroke(new BasicStroke(1.4f));g.drawLine(122,18,138,34);}
        p.hit(105,3,50,46,()->{presentationChanged(p,s);s.grain=!s.grain;s.hint(p,s.grain?"Film grain on":"Film grain off");});
        g.setColor(new Color(p.delay>0?GOLD:WHITE));
        g.drawArc(223,20,13,13,114,313);g.drawLine(230,18,230,21);g.drawLine(230,27,233,24);
        if(p.delay!=0)p.text(""+p.delay,239,30,-11,GOLD);
        p.hit(202,3,52,46,()->{p.delay=p.delay==0?3:p.delay==3?10:0;p.shutter=0;
            s.hint(p,p.delay!=0?"Timer · "+p.delay+" s":"Timer off");});
        g.setColor(Color.WHITE);g.drawRoundRect(273,19,10,14,2,2);g.drawLine(273,23,283,23);g.drawLine(273,29,283,29);
        p.text(ASPECT[s.ratio],282,34,-9,WHITE);
        p.hit(255,3,52,46,()->{if(p.recorder.active()){s.hint(p,"Stop video to change aspect");return;}presentationChanged(p,s);p.shutter=0;s.ratio=(s.ratio+1)%3;s.clear();s.hint(p,"Frame · "+ASPECT[s.ratio]);});
        g.setColor(new Color(s.grid?GOLD:WHITE));g.drawRoundRect(321,19,14,14,2,2);
        for(int i=5;i<12;i+=4){g.drawLine(321+i,19,321+i,33);g.drawLine(321,19+i,335,19+i);}
        g.setStroke(new BasicStroke(1));p.hit(308,3,51,46,()->s.grid=!s.grid);
    }
    private static void spark(Phone p,int x,int y,int r,int color){
        int b=Math.max(1,r/3);
        p.g.setColor(new Color(color));
        p.g.fillPolygon(new int[]{x,x+b,x+r,x+b,x,x-b,x-r,x-b},new int[]{y-r,y-b,y,y+b,y+r,y+b,y,y-b},8);
    }
    private static void pill(Phone p,int y,String label){
        int w=p.width(label,-12)+24;
        p.tint(180-w/2,y-13,w,26,13,0,171);p.mid(label,180,y-1,-12,WHITE);
    }
    private static void hunt(Phone p,State s){
        String title="Photo Hunt  "+Integer.bitCount(s.hunt)+"/3";
        int width=p.width(title,-11)+33,left=180-width/2;
        p.tint(left,59,width,20,10,0,167);
        p.g.setColor(new Color(GOLD));p.g.drawOval(left+8,64,9,9);p.g.drawOval(left+10,66,5,5);p.dot(left+13,69,1,GOLD);
        p.text(title,left+23,68,-11,WHITE);
        p.hit(118,53,125,31,()->{s.help=!s.help;s.feedback=s.hintEnd=0;});
        if(s.help){
            p.tint(73,85,214,113,15,0,200);
            String[] tasks={"1× rear photo","Selfie","Zoomed photo"};
            for(int i=0;i<3;i++){
                boolean done=(s.hunt&(1<<i))!=0;
                p.dot(96,103+23*i,5,done?GOLD:0x656568);
                p.text(tasks[i],111,102+23*i,-13,WHITE);
            }
            p.mid(s.hunt==7?"Reset hunt":"Tap view for light feedback",180,178,-12,GOLD);
            p.hit(73,85,214,113,()->{if(s.hunt==7)s.hunt=0;s.help=false;});
        }else if(p.now<s.hintEnd)pill(p,104,s.hint);
        else if(p.now<s.feedback){
            p.tint(75,83,210,67,13,0,173);
            for(int i=0;i<3;i++){
                int r=15+(int)(3*Math.sin(Math.clamp((1950+p.now-s.feedback-i*70)/250.0,0,1)*Math.PI));
                spark(p,134+i*46,106,r,i<s.score?GOLD:0x797a7b);
            }
            p.mid(s.report,180,134,-12,WHITE);
        }
    }
    private static void meter(State s,BufferedImage frame){
        int n=0,sum=0,sq=0;
        for(int y=0;y<frame.getHeight();y+=Math.max(1,frame.getHeight()/36)){
            for(int x=0;x<frame.getWidth();x+=Math.max(1,frame.getWidth()/30)){
                int rgb=frame.getRGB(x,y),l=((rgb>>16&255)*3+(rgb>>8&255)*6+(rgb&255))/10;
                sum+=l;sq+=l*l;n++;
            }
        }
        double light=(double)sum/n,contrast=Math.sqrt(Math.max(0,(double)sq/n-light*light));
        boolean good=light>62&&light<211;
        s.score=(good?2:1)+(contrast>32?1:0);
        s.report=(good?"Good light":light<=62?"Low light":"Bright light")+(contrast>32?" · Clear contrast":" · Soft contrast");
    }
    private static BufferedImage image(Phone p,State s){
        BufferedImage raw=p.frame;
        if(raw==null)return null;
        int key=s.mode*100+s.ratio*10+(s.fill?1:0)+(s.night?2:0)+(s.grain?4:0);
        if(s.input==raw&&key==s.fxKey)return s.result;
        s.input=raw;s.fxKey=key;
        int rw=raw.getWidth(),rh=raw.getHeight();
        double aspect=s.ratio==1?1:s.ratio==2?9./16:3./4;
        int w=Math.max(1,Math.min(rw,(int)Math.round(rh*aspect))),h=Math.max(1,Math.min(rh,(int)Math.round(rw/aspect)));
        BufferedImage b=rw==w&&rh==h?raw:raw.getSubimage((rw-w)/2,(rh-h)/2,w,h);
        if(!s.fill&&!s.night&&!s.grain&&s.mode!=4)return s.result=b;
        BufferedImage out=canvas(w,h);
        int[] pixels=((DataBufferInt)out.getRaster().getDataBuffer()).getData();
        b.getRGB(0,0,w,h,pixels,0,w);
        int[] lut=new int[256];
        for(int i=0;i<256;i++){
            double n=i/255.;
            if(s.night)n=Math.sqrt(n);
            if(s.fill)n+=.16*(1-n);
            lut[i]=(int)Math.round(255*n);
        }
        int seed=201;
        for(int i=0;i<pixels.length;i++){
            int c=pixels[i],d=0;
            if(s.grain){seed=seed*1664525+1013904223;d=(seed>>28);}
            pixels[i]=0xff000000|(Math.clamp(lut[c>>16&255]+d,0,255)<<16)|
                (Math.clamp(lut[c>>8&255]+d,0,255)<<8)|Math.clamp(lut[c&255]+d,0,255);
        }
        if(s.mode==4){
            int blur=new int[]{9,17,30}[s.depth];var blurred=resized(out,Math.max(1,w/blur),Math.max(1,h/blur));
            Graphics2D g=out.createGraphics();
            g.setRenderingHint(RenderingHints.KEY_INTERPOLATION,RenderingHints.VALUE_INTERPOLATION_BILINEAR);
            g.scale(w/2.,h/2.);g.translate(1,1);
            g.setPaint(new RadialGradientPaint(0,0,1,new float[]{0,.39f,.97f},new Color[]{Color.BLACK,Color.BLACK,new Color(0,true)}));
            g.setComposite(AlphaComposite.DstIn);g.fillRect(-1,-1,2,2);
            g.setComposite(AlphaComposite.DstOver);g.drawImage(blurred,-1,-1,2,2,null);g.dispose();
        }
        return s.result=out;
    }
    static BufferedImage shot(Phone p){
        State s=state(p);
        BufferedImage b=image(p,s);
        if(b==null){p.info("Camera not ready");return null;}
        s.press=p.now;s.help=false;
        if(s.mode==0||s.mode==5){
            s.sequence.addLast(b);
            if(s.sequence.size()<3){
                p.flash=p.now+115;p.ping(3);
                s.hint(p,s.mode==0?"Move right and align the guide":"Ready for the next photo");
                return null;
            }
        }else if(s.mode==1){
            if(s.sequence.size()<2){s.hint(p,"Hold for a moment, then tap");return null;}
            if(s.sequence.getLast()!=b)s.sequence.addLast(b);
            if(s.sequence.size()<3){s.hint(p,"Hold for a moment, then tap");return null;}
            while(s.sequence.size()>3)s.sequence.removeFirst();
        }
        if(!s.sequence.isEmpty()){
            boolean strip=s.mode==5,pano=s.mode==0;
            int w=b.getWidth(),h=b.getHeight(),gap=pano?0:Math.max(4,w/45),step=pano?w-w/5:w+gap;
            BufferedImage composite=canvas(strip?w+gap*2:w+2*step+gap*2,strip?h*3+gap*4:h+gap*2);
            Graphics2D g=composite.createGraphics();
            g.setColor(Color.WHITE);g.fillRect(0,0,composite.getWidth(),composite.getHeight());
            int i=0;
            for(BufferedImage f:s.sequence){
                g.drawImage(f,gap+(strip?0:i*step),gap+(strip?i*(h+gap):0),w,h,null);i++;
            }
            g.dispose();s.sequence.clear();b=composite;
        }
        if(s.live&&s.mode>=2&&s.mode<=4&&!p.recorder.active()&&s.motion.size()>=2&&System.nanoTime()-s.sampled<400_000_000L){
            b=resized(b,b.getWidth(),b.getHeight());
            PhotoEditor.attach(p,b,java.util.List.copyOf(s.motion));
        }
        s.hunt|=p.selfie?2:p.zoom>1?4:p.zoom==1?1:0;
        meter(s,b);s.feedback=p.now+1900;s.hintEnd=0;
        return b;
    }
}

