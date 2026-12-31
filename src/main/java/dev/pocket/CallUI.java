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
        PixelText.center(p,caption,x,y+36,10,63);
        p.hit(x-30,y-27,60,74,r);
    }
    private enum Sheet {NONE,PEOPLE,ADD}
    private static final class State {
        String id,pin="";
        boolean compact,previewLeft;
        Sheet sheet=Sheet.NONE;
        final Set<String> selected=new LinkedHashSet<>();
        State(String id){this.id=id;}
        void open(Phone p,Sheet name){sheet=name;p.scroll=p.limit=0;selected.clear();}
    }
    private static final Map<Phone,State> states=new WeakHashMap<>();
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
            p.mid("Anyone who joins receives live call audio and video.",180,539,12,0xb8b8c1);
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
    private static void tile(Phone p,String n,int x,int y,int w,int h){
        BufferedImage image=p.net.frames.get(n);
        boolean waiting=p.net.invited.contains(n);
        p.rect(x,y,w,h,16,0x213443);
        if(image!=null)p.cover(image,x,y,w,h,16);
        else p.person(n,x+w/2,y+(h-22)/2,Math.min(49,h/4));
        int base=y+h-23;
        String label=p.fit(p.displayPeer(n),w-33,-13);
        p.tint(x+7,base-13,p.width(label,-13)+21,25,13,BLACK,158);
        p.dot(x+17,base,3,waiting?0xffba4d:0x41df88);
        p.text(label,x+23,base,-13,WHITE);
        if(waiting)p.mid("Ringing…",x+w/2,base-29,13,0xe5e5ec);
    }
    static void draw(Phone p){
        p.syncCallCamera();
        Comms c=p.net;
        State s=states.computeIfAbsent(p,k->new State(c.callId));
        if(!s.id.equals(c.callId)||!c.active){
            s.id=c.callId;s.compact=false;s.pin="";s.open(p,Sheet.NONE);
        }
        if(!c.participants.contains(s.pin))s.pin="";
        if(s.sheet!=Sheet.NONE){showList(p,s);return;}
        var g=p.g;
        g.setPaint(new GradientPaint(0,0,new Color(0x456178),230,640,new Color(0x09111e)));g.fillRect(0,0,360,640);
        List<String> peers=new ArrayList<>(c.participants);peers.remove(c.me);
        for(String name:c.invited)if(!peers.contains(name)&&!name.equals(c.me))peers.add(name);
        if(peers.isEmpty())peers.add(c.caller.isEmpty()?p.peer:c.caller);
        int count=Math.min(4,peers.size());String first=s.pin.isEmpty()?peers.getFirst():s.pin;
        if(count==1||!s.pin.isEmpty()){
            BufferedImage image=c.frames.get(first);
            if(image!=null&&c.cloudMode){
                // Show the complete Minecraft camera sensor, including both edges of the selfie preview.
                p.cover(image,0,0,360,640,0);p.tint(0,0,360,640,0,BLACK,195);
                p.cover(image,0,80,360,480,12);
            }else if(image!=null)p.cover(image,0,0,360,640,0);
            else{
                int radius=(int)(82+6*Math.sin(p.now/360.0));
                p.tint(180-radius,265-radius,2*radius,2*radius,radius,WHITE,29);p.person(first,180,265,73);
            }
            g.setPaint(new GradientPaint(0,0,new Color(0,0,0,135),0,152,new Color(0,0,0,0)));g.fillRect(0,0,360,152);
            if(!s.compact){
                g.setPaint(new GradientPaint(0,393,new Color(0,0,0,0),0,640,new Color(0,0,0,205)));g.fillRect(0,393,360,247);
            }
        }else{
            int top=s.compact?34:88,h=s.compact?289:166;
            for(int i=0;i<count;i++){
                boolean wide=count==2||count==3&&i==0;
                int row=count==4?i/2:(i==0?0:1),col=wide?0:count==3?i-1:i%2;
                tile(p,peers.get(i),8+col*175,top+row*(h+6),wide?344:169,h);
            }
        }
        if(c.active&&c.video)p.hit(0,32,360,585,()->s.compact=!s.compact);
        if(p.video()){
            BufferedImage local=p.webcamCall.isEmpty()?p.frame:p.webcamPreview;
            if(local!=null){
                int w=c.cloudMode?87:count>1?59:82,h=c.cloudMode?116:count>1?83:117,x=s.previewLeft?13:347-w,y=s.compact?45:91;
                p.tint(x-1,y-1,w+2,h+2,11,WHITE,150);p.cover(local,x,y,w,h,10);p.dot(x+w-9,y+10,4,GREEN);
                p.hit(x,y,w,h,()->s.previewLeft=!s.previewLeft);
            }
        }
        if(s.compact)return;
        String head=count==1||!s.pin.isEmpty()?first:c.participants.size()+" people";
        p.mid(p.fit(p.displayPeer(head),166,-17),180,47,-17,WHITE);
        p.mid(c.active?Phone.duration(p.now-c.callSince):c.outgoing?"Calling…":"Call ended",180,71,14,WHITE);
        if(!s.pin.isEmpty()){
            p.mid("Grid",41,50,-14,WHITE);p.hit(8,31,70,45,()->s.pin="");
        }
        if(c.active){
            boolean video=c.video;
            if(c.cloudMode&&video&&!c.camera){
                p.tint(27,365,306,51,16,BLACK,175);
                p.mid("Camera shares your Minecraft view",180,381,-14,WHITE);
                p.mid("Encrypted video. Webcam stays off.",180,400,13,WHITE);
            }
            action(p,video?46:80,461,c.mic?"mic":"muted",c.mic?"Mute":"Unmute",!c.mic,()->c.mic(!c.mic));
            action(p,video?113:180,461,"speaker","Speaker",c.speaker,()->c.speaker(!c.speaker));
            if(video){
                action(p,180,461,c.camera?"video":"off",c.camera?"Stop":"Camera",c.camera,p::toggleCallCamera);
                if(p.webcamCall.isEmpty()){
                    action(p,247,461,"flip",p.callSelfie?"Front":"Rear",p.callSelfie,p::flipCallCamera);
                    if(!c.cloudMode&&Webcam.available()){p.tint(266,34,83,32,16,BLACK,121);p.mid("Webcam",307,50,-13,WHITE);
                    p.hit(263,30,90,42,p::openCallWebcam);}
                }else p.mid("Live",246,461,-13,GREEN);
            }
            action(p,video?314:280,461,"message","Message",false,()->{if(count==1)p.thread(first);else p.open("Messages");});
            action(p,103,554,"people","People",false,()->s.open(p,Sheet.PEOPLE));
            if(!c.cloudMode)action(p,257,554,"add","Add",false,()->s.open(p,Sheet.ADD));
        }
        p.dot(180,554,32,RED);glyph(g,"end",180,554,WHITE);
        p.hit(145,520,70,75,()->{leave(p);c.hangup();p.back();});
        String label=!p.webcamCall.isEmpty()?"Webcam live · Leave screen to stop":c.active&&c.video?
            (c.camera?"Sharing Minecraft ":"Minecraft ")+(p.callSelfie?"front selfie":"rear camera")+(c.camera?"":" selected"):"End";
        p.mid(p.fit(label,340,13),180,607,13,WHITE);
    }
}
