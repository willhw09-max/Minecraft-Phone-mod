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
    static void draw(Phone p){
        p.syncCallCamera();
        Comms c=p.net;
        Graphics2D g=p.g;
        g.setPaint(new GradientPaint(0,0,new Color(0x456178),230,640,new Color(0x09111e)));g.fillRect(0,0,360,640);
        List<String> peers=new ArrayList<>(c.participants);peers.remove(c.me);
        for(String name:c.invited)if(!peers.contains(name)&&!name.equals(c.me))peers.add(name);
        if(peers.isEmpty())peers.add(c.caller.isEmpty()?p.peer:c.caller);
        int count=Math.min(3,peers.size());String first=peers.getFirst();
        for(int i=0;i<count;i++){
            String name=peers.get(i);
            BufferedImage b=c.frames.get(name);
            if(count==1){
                if(b!=null)p.cover(b,0,0,360,640,0);
                else{
                    int radius=(int)(82+6*Math.sin(p.now/360.0));
                    p.tint(180-radius,265-radius,2*radius,2*radius,radius,WHITE,29);p.person(name,180,265,73);
                }
            }else{
                int x=count==2||i==0?9:9+(i-1)*173,y=i==0?92:263;
                int w=count==2||i==0?342:169;
                p.rect(x,y,w,166,12,0x243846);
                if(b!=null)p.cover(b,x,y,w,166,12);else p.person(name,x+w/2,y+75,43);
                p.tint(x+5,y+134,w-10,26,9,BLACK,112);
                p.mid(p.fit(c.invited.contains(name)?name+" · Ringing":name,w-15,-13),x+w/2,y+147,-13,WHITE);
            }
        }
        g.setPaint(new GradientPaint(0,0,new Color(0,0,0,135),0,152,new Color(0,0,0,0)));g.fillRect(0,0,360,152);
        g.setPaint(new GradientPaint(0,393,new Color(0,0,0,0),0,640,new Color(0,0,0,205)));g.fillRect(0,393,360,247);
        PixelText.center(p,count==1?first:(count+1)+" people",180,49,18,158);
        PixelText.center(p,c.active?Phone.duration(p.now-c.callSince):"Calling...",180,75,13,148);
        if(p.video()){
            BufferedImage local=p.webcamCall.isEmpty()?p.frame:p.webcamPreview;
            if(local!=null){p.cover(local,266,80,82,117,8);p.dot(336,92,4,GREEN);}
        }
        if(c.active){
            boolean video=c.video;
            action(p,video?46:80,461,c.mic?"mic":"muted",c.mic?"Mute":"Unmute",!c.mic,()->c.mic(!c.mic));
            action(p,video?113:180,461,"speaker","Speaker",c.speaker,()->c.speaker(!c.speaker));
            if(video){
                action(p,180,461,c.camera?"video":"off",c.camera?"Stop":"Camera",c.camera,p::toggleCallCamera);
                if(p.webcamCall.isEmpty()){
                    action(p,247,461,"flip",p.callSelfie?"Front":"Rear",p.callSelfie,p::flipCallCamera);
                    p.tint(266,34,83,32,16,BLACK,121);p.mid("Webcam",307,50,-13,WHITE);
                    p.hit(263,30,90,42,p::openCallWebcam);
                }else p.mid("Live",246,461,-13,GREEN);
            }
            action(p,video?314:280,461,"message","Message",false,()->{if(count==1)p.thread(first);else p.open("Messages");});
            action(p,247,554,"add","Add",false,()->p.open("Invite"));
        }
        p.dot(180,554,32,RED);glyph(g,"end",180,554,WHITE);
        p.hit(145,520,70,75,()->{c.hangup();p.back();});
        String label=!p.webcamCall.isEmpty()?"Webcam live - leave screen to stop":c.active&&c.video?
            (c.camera?"Sharing Minecraft ":"Minecraft ")+(p.callSelfie?"front selfie":"rear camera")+(c.camera?"":" selected"):"End";
        p.mid(p.fit(label,340,13),180,606,13,WHITE);
    }
}


