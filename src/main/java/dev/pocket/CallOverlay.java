package dev.pocket;

import java.awt.*;
import java.awt.image.BufferedImage;

/** Lightweight HUD. Never changes the phone's screen, touch targets or input focus. */
final class CallOverlay extends Display {
    private String answered="";
    void answering(String room){answered=room;}
    void cancelAnswer(){answered="";}
    boolean readyAfterAnswer(Phone p){
        if(answered.isEmpty())return false;
        if(!answered.equals(p.net.callId)||!p.page.equals("Call")||p.shell.guarded(p)){
            cancelAnswer();return false;
        }
        if(!p.net.active)return false;
        cancelAnswer();return true;
    }
    private final BufferedImage tile=canvas(288,448),bar=canvas(288,100);
    static boolean available(Phone p){
        return p.page.equals("Call")&&(p.net.active||p.net.outgoing)&&!p.shell.guarded(p);
    }
    static boolean handheld(Phone p,boolean collapsed,boolean showing,boolean activeWindow){
        return !collapsed&&showing&&activeWindow&&available(p);
    }
    static Pose place(float w,float h,boolean right,boolean expanded){
        return place(w,h,right,expanded,false);
    }
    static Pose place(float w,float h,boolean right,boolean expanded,boolean banner){
        if(!expanded){
            float width=Math.min(w*.42f,Math.clamp(h*.27f,96f,142f));
            float height=width*50/144,left=(w-width)*.5f;
            float below=8+Math.min(.93f*w,h*.38f)*70/360;
            float top=banner?below:5;
            // At tiny GUI scales the middle of the screen is reserved for the crosshair.
            if(top+height+8>h*.5f){left=5;top=5;}
            return new Pose(left,top,left+width,top,left+width,top+height,left,top+height);
        }
        float width=Math.min(w*.235f,Math.max(71,h*.232f)),height=width*(expanded?224:50)/144;
        float left=right?w-6-width:6;
        float top=right?Math.min(38,Math.max(6,h-height-44)):6; // preserve the normal top-right Minecraft toast band
        return new Pose(left,top,left+width,top,left+width,top+height,left,top+height);
    }
    BufferedImage render(Phone p,BufferedImage remote,String key,boolean expanded){
        var buf=expanded?tile:bar;
        start(buf,true,2);
        g.setComposite(AlphaComposite.Clear);g.fillRect(0,0,w,h);g.setComposite(AlphaComposite.SrcOver);
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION,RenderingHints.VALUE_INTERPOLATION_BILINEAR);
        tint(0,0,w,h,16,0x0b1118,221);
        if(expanded&&p.net.active&&p.net.video)CallUI.sensor(this,remote,3,3,138,184,14);
        int y=expanded?168:14;
        if(expanded)tint(9,y-13,126,26,13,BLACK,184);
        CallUI.glyph(g,p.net.mic?"mic":"muted",26,y,p.net.mic?WHITE:0xff9893);
        BufferedImage own=CallUI.local(p);
        String state=p.net.active?CallUI.cameraStatus(p,own):p.net.outgoing?"Calling":"Call ended";
        if(own!=null)dot(44,y,3,0x46ed87);
        mid(fit(state,91,-13),92,y,-13,WHITE);
        String time=p.net.active?Phone.duration(Math.max(0,System.currentTimeMillis()-p.net.callSince)):p.net.outgoing?"Calling":"Ended";
        int ty=expanded?205:36;
        if(key.isEmpty())mid(time,72,ty,-15,0xd5e8ff);
        else{
            int timer=width(time,-15);
            String hint=fit(key,Math.max(18,114-timer),-13);
            int start=(144-timer-12-width(hint,-13))/2;
            text(time,start,ty,-15,p.net.active?0x73edb0:WHITE);
            text(hint,start+timer+12,ty,-13,0xc0c9d4);
        }
        g.dispose();
        return buf;
    }
}
