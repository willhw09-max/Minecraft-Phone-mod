package dev.pocket;

import java.awt.*;
import java.awt.image.BufferedImage;
import java.util.*;
import java.util.List;
import static dev.pocket.Display.*;

/** Full-bleed video and in-call controls. Owning Phone controls all media consent. */
final class CallUI {
    private CallUI(){}
    static void glyph(Graphics2D source,String key,int x,int y,int rgb){
        Graphics2D g=(Graphics2D)source.create();
        g.translate(x,y);
        g.setColor(new Color(rgb));g.setStroke(new BasicStroke(2.2f,BasicStroke.CAP_ROUND,BasicStroke.JOIN_ROUND));
        switch(key){
            case "mic","muted"->{
                g.fillRoundRect(-4,-12,8,16,8,8);
                g.drawArc(-8,-8,16,16,180,180);g.drawLine(0,8,0,12);g.drawLine(-4,12,4,12);
                if(key.equals("muted"))g.drawLine(-11,-11,11,11);
            }
            case "speaker"->{
                g.fillPolygon(new int[]{-12,-6,0,0,-6,-12},new int[]{-4,-4,-10,10,4,4},6);
                g.drawArc(-4,-7,12,14,-55,110);g.drawArc(-8,-12,21,24,-48,96);
            }
            case "video","off"->{
                g.fillRoundRect(-12,-7,16,14,4,4);g.fillPolygon(new int[]{6,12,12,6},new int[]{-3,-7,7,3},4);
                if(key.equals("off"))g.drawLine(-12,-12,12,12);
            }
            case "flip"->{
                g.drawArc(-10,-9,20,18,40,120);g.drawArc(-10,-9,20,18,220,120);
                g.drawLine(8,-11,9,-5);g.drawLine(9,-5,3,-4);g.drawLine(-8,11,-9,5);g.drawLine(-9,5,-3,4);
            }
            case "message"->{
                g.fillOval(-12,-10,24,18);g.fillPolygon(new int[]{-6,-10,0},new int[]{4,11,6},3);
            }
            case "people"->{
                g.fillOval(-12,-7,8,8);g.fillOval(4,-7,8,8);
                g.fillRoundRect(-15,3,30,7,7,7);g.fillOval(-5,-11,10,10);
            }
            case "add"->{
                g.fillOval(-10,-10,10,10);g.fillRoundRect(-13,2,17,9,8,8);g.drawLine(5,-3,13,-3);g.drawLine(9,-7,9,1);
            }
            case "end","answer"->{
                if(key.equals("answer"))g.rotate(-2.35);
                g.setStroke(new BasicStroke(5,BasicStroke.CAP_ROUND,BasicStroke.JOIN_ROUND));
                g.drawArc(-14,-5,28,19,18,144);g.fillRoundRect(-16,-1,9,8,4,4);g.fillRoundRect(7,-1,9,8,4,4);
            }
        }
        g.dispose();
    }
    static void action(Phone p,int x,int y,String key,String caption,boolean selected,Runnable r){
        p.tint(x-24,y-24,48,48,24,selected?WHITE:0x252b33,selected?242:190);
        glyph(p.g,key,x,y,selected?BLACK:WHITE);
        p.mid(p.fit(caption,64,-12),x,y+36,-12,WHITE);
        p.hit(x-30,y-27,60,74,r);
    }
    private enum Sheet {NONE,PEOPLE,ADD}
    private static final class State {
        String id,pin="";
        boolean compact,swapPreview;
        Boolean handRight;
        Sheet sheet=Sheet.NONE;
        final Set<String> selected=new LinkedHashSet<>();
        State(String id){this.id=id;}
        void open(Phone p,Sheet name){sheet=name;p.scroll=p.limit=0;selected.clear();}
    }
    private static final Map<Phone,State> states=new WeakHashMap<>();
    /** Follow the actual free hand. A tap moves the inset only until the hand changes. */
    static boolean holdingRight(Phone p,boolean right){
        State s=states.computeIfAbsent(p,k->new State(p.net.callId));
        if(s.handRight!=null&&s.handRight==right)return false;
        s.handRight=right;
        s.swapPreview=false;
        return true;
    }
    static void leave(Phone p){states.remove(p);}
    static boolean back(Phone p){
        State s=states.get(p);if(s==null)return false;
        if(s.sheet!=Sheet.NONE){s.open(p,Sheet.NONE);return true;}
        if(s.compact){s.compact=false;return true;}
        if(!s.pin.isEmpty()){s.pin="";return true;}
        return false;
    }
    private static boolean eligible(Comms c,String name){
        return c.active&&c.contacts.contains(name)&&c.present.contains(name)&&!c.blocked.contains(name)
                &&!name.equals(c.me)&&!c.participants.contains(name)&&!c.invited.contains(name);
    }
    private static int free(Comms c){
        return Math.max(0,Comms.CALL_CAPACITY-c.participants.size()-c.invited.size());
    }
    private static void showList(Phone p,State s){
        Comms c=p.net;
        boolean add=s.sheet==Sheet.ADD;
        var names=new LinkedHashSet<>(c.participants);
        names.addAll(c.invited);
        if(add){names.remove(c.me);names.addAll(c.contacts);}
        s.selected.removeIf(n->!eligible(c,n));
        int slots=free(c);
        p.hits.clear();
        p.tint(0,0,360,640,0,BLACK,115);
        p.rect(0,38,360,632,26,0x111116);
        p.rect(156,45,48,4,2,0x59595d);
        p.text("Cancel",19,76,15,0x77baff);
        p.hit(5,51,78,48,()->s.open(p,Sheet.NONE));
        p.mid(add?"Add People":"People",180,75,-18,WHITE);
        if(!add&&!c.cloudMode){
            p.right("Add",337,76,-15,0x77baff);
            p.hit(272,51,83,48,()->s.open(p,Sheet.ADD));
        }
        String title=add?(slots==0?"Call full":s.selected.size()+" selected    ·    "+slots+" spaces available")
                :c.participants.size()+" connected    ·    "+c.invited.size()+" ringing";
        p.mid(title,180,111,14,0xafafb6);
        int top=134,bottom=add?520:592;
        p.limit=Math.max(0,names.size()*61-(bottom-top));p.scroll=Math.clamp(p.scroll,0,p.limit);
        var clip=p.g.getClip();p.g.clipRect(0,top,360,bottom-top);
        int y=top-p.scroll;
        for(String n:names){
            int cy=y+30,from=Math.max(top,y),to=Math.min(bottom,y+60);y+=61;
            if(from>=to)continue;
            boolean here=c.participants.contains(n),waiting=c.invited.contains(n),self=n.equals(c.me);
            boolean selected=s.selected.contains(n),enabled=eligible(c,n)&&(selected||s.selected.size()<slots);
            boolean pinned=n.equals(s.pin);
            String note=self?"You":here?"In this call":waiting?"Ringing":!c.present.contains(n)?"Offline":"Available";
            int x=add?66:38;
            p.person(n,x,cy,20);p.text(p.fit(p.displayPeer(n),191,-16),x+34,cy-9,-16,WHITE);
            p.text(note,x+34,cy+11,13,here?0x57da94:0xaaaab1);
            p.rect(x+33,cy+30,344-(x+33),1,0,0x29292f);
            if(add){
                p.dot(24,cy,11,selected?BLUE:enabled?0x9e9ea6:0x37373a);
                if(selected){
                    p.g.setColor(Color.WHITE);p.g.setStroke(new BasicStroke(2));
                    p.g.drawLine(19,cy,23,cy+4);p.g.drawLine(23,cy+4,30,cy-4);p.g.setStroke(new BasicStroke(1));
                }else p.dot(24,cy,10,0x111116);
                if(enabled)p.hit(5,from,350,to-from,()->{
                    if(!s.selected.remove(n)&&eligible(c,n)&&s.selected.size()<free(c))s.selected.add(n);
                });
            }else if(!self&&!waiting&&c.video){
                p.right(pinned?"Unpin":"Pin",334,cy,-14,0x77baff);
                p.hit(5,from,350,to-from,()->{s.pin=pinned?"":n;s.open(p,Sheet.NONE);});
            }
        }
        p.g.setClip(clip);
        if(add){
            p.mid("Mic and camera stop when people join or leave.",180,539,12,0xb8b8c1);
            if(s.selected.isEmpty()||s.selected.size()>slots){
                p.rect(18,560,324,46,23,0x303036);
                p.mid(s.selected.isEmpty()?"Add":"Fewer spaces available",180,583,-16,0x92929c);
            }else p.button("Add "+s.selected.size(),18,560,324,46,BLUE,()->{
                synchronized(c){
                    if(!c.active||!c.callId.equals(s.id)||s.selected.size()>free(c)){p.info("Call changed. Check your selection.");return;}
                    for(String n:s.selected)if(eligible(c,n))c.invite(n);
                }
                s.open(p,Sheet.NONE);
            });
        }
    }
    /** Each viewport preserves the transmitted sensor, even if its aspect ratio changes. */
    static void sensor(Display p,BufferedImage frame,int x,int y,int w,int h,int radius){
        sensor(p,frame,x,y,w,h,radius,false);
    }
    /** Mirror only the local front-facing preview, like a real handheld selfie.
     * The frame itself remains untouched: remote peers see the actual optical image.
     */
    static void sensor(Display p,BufferedImage frame,int x,int y,int w,int h,int radius,boolean mirror){
        if(frame==null||w<=0||h<=0)return;
        p.rect(x,y,w,h,radius,0x111820);
        Graphics2D view=(Graphics2D)p.g.create();
        try{
            view.clip(new java.awt.geom.RoundRectangle2D.Float(x,y,w,h,radius*2,radius*2));
            view.setRenderingHint(RenderingHints.KEY_INTERPOLATION,RenderingHints.VALUE_INTERPOLATION_BILINEAR);
            double scale=Math.min(w/(double)frame.getWidth(),h/(double)frame.getHeight());
            int iw=Math.max(1,Math.min(w,(int)Math.round(frame.getWidth()*scale)));
            int ih=Math.max(1,Math.min(h,(int)Math.round(frame.getHeight()*scale)));
            int left=x+(w-iw)/2,top=y+(h-ih)/2;
            if(mirror)view.drawImage(frame,left+iw,top,left,top+ih,0,0,frame.getWidth(),frame.getHeight(),null);
            else view.drawImage(frame,left,top,iw,ih,null);
        }finally{view.dispose();}
    }
    private static BufferedImage peerFrame(Comms c,String n){
        return c.active&&c.video&&!n.equals(c.me)&&c.participants.contains(n)?c.frames.get(n):null;
    }
    /** Current capture source only; never substitute a portrait, photo or incoming image. */
    static BufferedImage local(Phone p){
        if(!p.video())return null;
        return p.webcamCall.isEmpty()?p.frame:p.webcamValid()?p.webcamPreview:null;
    }
    /** Only the main portrait can crop. Keep at least 75% of each axis, centered on the
     * avatar. A wide rear view or a shared grid always retains the full sensor instead. */
    static void portrait(Display p,BufferedImage frame){
        int width=frame.getWidth(),height=frame.getHeight();
        if(width>=height){
            sensor(p,frame,0,0,360,640,0);
            return;
        }
        double cover=Math.max(360.0/width,640.0/height);
        double fit=Math.min(360.0/width,640.0/height);
        double scale=Math.min(cover,fit*4/3);
        int w=(int)Math.round(width*scale),h=(int)Math.round(height*scale);
        if(w<360||h<640)p.rect(0,0,360,640,0,0x111820);
        Graphics2D view=(Graphics2D)p.g.create();
        try{
            view.setRenderingHint(RenderingHints.KEY_INTERPOLATION,RenderingHints.VALUE_INTERPOLATION_BILINEAR);
            view.drawImage(frame,(360-w)/2,(640-h)/2,w,h,null);
        }finally{view.dispose();}
    }
    private static int previewTop(boolean compact,boolean lowering){return compact||lowering?40:90;}
    static int previewBottom(boolean compact,boolean lowering){return previewTop(compact,lowering)+104;}
    /** The inset follows the actual sensor. A 9:16 selfie has no side rails, and a
     * landscape rear view uses a short, wide inset without covering the other face. */
    static Rectangle inset(BufferedImage own,boolean right,boolean grid,boolean compact,boolean lowering){
        int w=grid?60:78,h=w*4/3;
        if(own!=null){
            double aspect=own.getWidth()/(double)own.getHeight();
            int maxWidth=grid?80:96;
            w=Math.clamp((int)Math.round(h*aspect),44,maxWidth);
            h=Math.clamp((int)Math.round(w/aspect),38,h);
        }
        return new Rectangle(right?348-w:12,previewTop(compact,lowering),w,h);
    }
    private static void preview(Phone p,State s,BufferedImage own,boolean grid){
        boolean right=s.handRight!=null?s.handRight:p.album.yes("right");
        Rectangle bounds=inset(own,right^s.swapPreview,grid,s.compact,p.lowering);
        int x=bounds.x,y=bounds.y,w=bounds.width,h=bounds.height;
        p.tint(x-1,y,w+2,h+2,13,BLACK,82);
        if(own!=null){
            sensor(p,own,x,y,w,h,12,localMirrored(p));
        }else{
            p.rect(x,y,w,h,12,0x18222b);
            glyph(p.g,"video",x+w/2,y+h/2-9,0xb9c3cd);
            p.mid(CallLens.obstructed(p)?"Move away":"Starting",x+w/2,y+h/2+13,10,WHITE);
        }
        if(!p.lowering)p.hit(x,y,w,h,()->s.swapPreview=!s.swapPreview);
    }
    private static void fade(Graphics2D g,int top,int bottom,int from,int to){
        g.setPaint(new GradientPaint(0,top,new Color(0,0,0,from),0,bottom,new Color(0,0,0,to)));
        g.fillRect(0,top,360,bottom-top);
    }
    /** One quiet strip replaces the whole button deck while the player's hands are busy. */
    private static void compactStatus(Phone p,BufferedImage own){
        Comms c=p.net;
        String status=c.active?cameraStatus(p,own):c.outgoing?"Calling…":"Call ended";
        String time=c.active?Phone.duration(Math.max(0,p.now-c.callSince)):"";
        String detail=status+(time.isEmpty()?"":"   "+time)+(p.lowering?"   ·   "+PocketClient.controlsHint():"");
        String label=p.fit(detail,265,-14);
        int width=p.width(label,-14)+54,x=(360-width)/2;
        p.tint(x,582,width,34,17,0x090d11,180);
        Graphics2D icon=(Graphics2D)p.g.create();
        icon.translate(x+19,599);icon.scale(.75,.75);
        glyph(icon,c.mic?"mic":"muted",0,0,c.mic?WHITE:0xffaa9f);
        icon.dispose();
        p.text(label,x+36,599,-14,WHITE);
    }
    static boolean localMirrored(Phone p){
        return p.callGameVideo()&&p.callSelfie;
    }
    static String cameraStatus(Phone p,BufferedImage current){
        if(!p.net.video)return "Voice call";
        if(!p.video())return "Camera off";
        if(current==null)return CallLens.obstructed(p)?"Selfie blocked":"Starting camera";
        return p.webcamCall.isEmpty()?p.callSelfie?"Selfie":"Game view":"Webcam";
    }
    private static void tile(Phone p,String n,int x,int y,int w,int h){
        BufferedImage image=peerFrame(p.net,n);
        boolean waiting=p.net.invited.contains(n);
        p.rect(x,y,w,h,16,0x213443);
        if(image!=null)sensor(p,image,x,y,w,h,16);
        else p.person(n,x+w/2,y+(h-22)/2,Math.min(49,h/4));
        int base=y+h-23;
        String label=p.fit(p.displayPeer(n),w-33,-13);
        p.tint(x+7,base-13,p.width(label,-13)+21,25,13,BLACK,158);
        p.dot(x+17,base,3,waiting?0xffba4d:0x41df88);
        p.text(label,x+23,base,-13,WHITE);
        if(waiting)p.mid("Ringing…",x+w/2,base-29,13,0xe5e5ec);
    }
    static BufferedImage remote(Phone p){
        State s=states.get(p);
        Comms c=p.net;
        if(!c.active||!c.video)return null;
        if(s!=null&&s.id.equals(c.callId)&&!s.pin.isEmpty()&&c.participants.contains(s.pin))
            return peerFrame(c,s.pin);
        for(String name:c.participants)if(!name.equals(c.me)){
            var image=peerFrame(c,name);if(image!=null)return image;
        }
        return null;
    }
    static void restoreControls(Phone p){
        State s=states.get(p);
        if(s!=null){s.compact=false;s.open(p,Sheet.NONE);}
    }
    static void draw(Phone p){
        p.syncCallCamera();
        Comms c=p.net;
        // Bind controls before painting names. A roster change during the paint invalidates them.
        var scope=c.captureScope();
        State s=states.computeIfAbsent(p,k->new State(c.callId));
        if(!s.id.equals(c.callId)||!c.active){
            s.id=c.callId;s.compact=false;s.swapPreview=false;s.pin="";s.open(p,Sheet.NONE);
        }
        if(!c.participants.contains(s.pin))s.pin="";
        if(s.sheet!=Sheet.NONE){showList(p,s);return;}
        var g=p.g;
        List<String> peers=new ArrayList<>(c.participants);peers.remove(c.me);
        for(String name:c.invited)if(!peers.contains(name)&&!name.equals(c.me))peers.add(name);
        if(peers.isEmpty())peers.add(c.caller.isEmpty()?p.peer:c.caller);
        int count=Math.min(4,peers.size());String first=s.pin.isEmpty()?peers.getFirst():s.pin;
        boolean grid=count>1&&s.pin.isEmpty(),quiet=s.compact||p.lowering;
        BufferedImage image=grid?null:peerFrame(c,first);
        if(image==null){
            g.setPaint(new GradientPaint(0,0,new Color(0x38516a),180,640,new Color(0x0a1019)));
            g.fillRect(0,0,360,640);
        }
        if(!grid){
            if(image!=null){
                portrait(p,image);
            }
            else{
                int radius=(int)(82+6*Math.sin(p.now/360.0));
                p.tint(180-radius,265-radius,2*radius,2*radius,radius,WHITE,29);
                // Match Contacts, Messages, Recents and incoming notifications: use the same
                // raw identity. Display.person provides the honest numeric fallback on Cloud.
                p.person(first,180,265,73);
                if(quiet)p.mid(p.fit(p.displayPeer(first),286,-20),180,374,-20,WHITE);
                if(c.active&&c.video)p.mid("Waiting for video",180,quiet?402:375,15,0xe0e7eb);
            }
            fade(g,0,quiet?52:116,quiet?130:185,0);
            if(!quiet)fade(g,424,640,0,213);
        }else{
            // Reserve a strip for the local video above the group instead of covering a caller.
            int top=(quiet?34:88)+(p.video()?88:0),h=((quiet?572:424)-top-6)/2;
            for(int i=0;i<count;i++){
                boolean wide=count==2||count==3&&i==0;
                int row=count==4?i/2:(i==0?0:1),col=wide?0:count==3?i-1:i%2;
                tile(p,peers.get(i),8+col*175,top+row*(h+6),wide?344:169,h);
            }
        }
        if(c.active&&c.video&&!p.lowering)p.hit(0,32,360,585,()->s.compact=!s.compact);
        BufferedImage own=local(p);
        if(p.video())preview(p,s,own,grid);
        if(quiet){
            compactStatus(p,own);
            return;
        }
        if(!p.lowering&&CallOverlay.available(p)){
            p.tint(12,34,81,34,17,BLACK,155);
            var stroke=g.getStroke();
            g.setStroke(new BasicStroke(2.5f,BasicStroke.CAP_ROUND,BasicStroke.JOIN_ROUND));
            g.setColor(Color.WHITE);g.drawLine(24,49,30,55);g.drawLine(30,55,36,49);g.setStroke(stroke);
            p.mid("Play",61,50,-15,WHITE);
            p.hit(6,31,90,43,p.minimizeCall);
        }
        String head=count==1||!s.pin.isEmpty()?first:c.participants.size()+" people";
        p.mid(p.fit(p.displayPeer(head),166,-17),180,47,-17,WHITE);
        p.mid(c.active?Phone.duration(p.now-c.callSince):c.outgoing?"Calling…":"Call ended",180,71,14,WHITE);
        if(!s.pin.isEmpty()){
            p.mid("Grid",48,80,-14,WHITE);p.hit(9,74,78,17,()->s.pin="");
        }
        if(c.active){
            boolean video=c.video;
            boolean wasMic=c.mic,wasCamera=c.camera,wasSelfie=p.callSelfie,wasSpeaker=c.speaker;
            long session=c.captureSession();
            if(video)p.tint(9,426,342,88,24,0x10141a,184);

            action(p,video?46:80,461,wasMic?"mic":"muted",wasMic?"Mute":"Unmute",!wasMic,()->{
                synchronized(c){
                    if(!c.currentCapture(scope)||c.mic!=wasMic||!p.page.equals("Call"))return;
                    if(!wasMic&&(p.shell.guarded(p)||p.recorder.withMic()||p.tools.recording()||c.notePending()))return;
                    c.mic(!wasMic);
                }
            });
            action(p,video?113:180,461,"speaker","Speaker",wasSpeaker,()->{
                synchronized(c){if(c.currentCapture(scope)&&c.speaker==wasSpeaker)c.speaker(!wasSpeaker);}
            });
            if(video){
                action(p,180,461,wasCamera?"video":"off",wasCamera?"Stop":"Camera",wasCamera,()->{
                    synchronized(c){
                        if(c.currentCapture(scope)&&c.camera==wasCamera&&session==c.captureSession())p.toggleCallCamera();
                    }
                });
                if(p.webcamCall.isEmpty()){
                    action(p,247,461,"flip","Flip",wasSelfie,()->{
                        synchronized(c){
                            if(c.currentCapture(scope)&&c.camera==wasCamera&&session==c.captureSession()&&
                                    p.callSelfie==wasSelfie&&p.webcamCall.isEmpty())p.flipCallCamera();
                        }
                    });
                    if(!c.cloudMode&&Webcam.available()){p.tint(266,34,83,32,16,BLACK,121);p.mid("Webcam",307,50,-13,WHITE);
                    p.hit(263,30,90,42,()->{synchronized(c){if(c.currentCapture(scope))p.openCallWebcam();}});}
                }else p.mid(own==null?"Starting":"Webcam",246,461,-13,own==null?WHITE:GREEN);
            }
            action(p,video?314:280,461,"message","Message",false,()->{if(count==1)p.thread(first);else p.open("Messages");});
            if(c.cloudMode){
                p.tint(266,34,82,34,17,BLACK,155);
                p.mid("People",307,50,-14,WHITE);
                p.hit(263,30,90,46,()->s.open(p,Sheet.PEOPLE));
            }else action(p,103,554,"people","People",false,()->s.open(p,Sheet.PEOPLE));
            if(!c.cloudMode)action(p,257,554,"add","Add",false,()->s.open(p,Sheet.ADD));
        }
        p.dot(180,554,32,RED);glyph(g,"end",180,554,WHITE);
        String endRoom=c.callId;
        boolean wasInCall=c.active||c.outgoing;
        p.hit(145,520,70,75,()->{
            synchronized(c){
                if(!endRoom.equals(c.callId)||(c.active||c.outgoing)!=wasInCall)return;
                leave(p);
                if(wasInCall)c.hangup();
            }
            p.back();
        });
        String label=!c.active?(c.outgoing?"Calling":"Call ended"):
                c.video?cameraStatus(p,own)+(!c.camera?(p.callSelfie?"  -  Next: Selfie":"  -  Next: Game view"):p.video()&&!p.webcamCall.isEmpty()?" · Leave screen to stop":
                        p.video()?" · Play to look around":""):
                c.mic?"Voice call · Mic on":"Voice call · Muted";
        p.mid(p.fit(label,340,13),180,607,13,WHITE);
    }
}
