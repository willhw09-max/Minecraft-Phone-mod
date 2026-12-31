package dev.pocket;

import java.awt.image.BufferedImage;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.player.PlayerModelPart;

/** A tapered three-face wrist projection from the player skin, drawn behind the phone case. */
final class HeldArm {
    private static final Panel frontShadow=new Panel("wrist_front"),sideShadow=new Panel("wrist_side");
    record Face(Pose pose,int u0,int u1,int wrist,int sleeveOffsetX,int sleeveOffsetY){}
    /** The wrist's end uses its actual 3/4 by 4 texel skin face, not a stretched arm side. */
    record End(Pose pose,int u0,int v0,int u1,int v1,int sleeveOffsetX,int sleeveOffsetY){}
    record Arm(Face front,Face side,End end){}
    /** The exact same per-frame arm, skin and handedness is used behind and over the case. */
    record Grip(Arm arm,GripSkin skin,boolean sleeve,boolean right){}
    record Slice(float u0,float v0,float u1,float v1){
        Pose of(Pose p){
            return new Pose(p.x(u0,v0),p.y(u0,v0),p.x(u1,v0),p.y(u1,v0),
                    p.x(u1,v1),p.y(u1,v1),p.x(u0,v1),p.y(u0,v1));
        }
    }
    record Wrap(Slice front,Slice end){}
    static Wrap wrap(boolean right){
        // A narrow portion of the real block wrist wraps around the lower lateral bezel, NOT a
        // full hand over the screen. At most 22% of the wrist face, and no extra finger.
        float a=right?.78f:0,b=right?1:.22f;
        return new Wrap(new Slice(a,0,b,.16f),new Slice(a,0,b,1));
    }

    static Grip show(Minecraft mc,Pose phone,boolean right){
        if(mc==null||mc.player==null||phone==null||mc.player.isInvisible()||mc.player.isSpectator())return null;
        GripSkin skin;
        try{skin=GripSkin.current(mc);}catch(IllegalStateException unavailable){return null;}
        if(skin==null)return null;
        Arm arm=project(phone,right,skin.slim());
        if(arm==null)return null; // offscreen transition can briefly produce unusable geometry
        boolean sleeve=mc.player.isModelPartShown(right?PlayerModelPart.RIGHT_SLEEVE:PlayerModelPart.LEFT_SLEEVE);
        draw(mc,skin,arm.side(),sleeve,sideShadow,105,66);
        draw(mc,skin,arm.front(),sleeve,frontShadow,48,5);
        drawEnd(mc,skin,arm.end(),sleeve);
        return new Grip(arm,skin,sleeve,right);
    }
    /** Draw AFTER the phone panel: the very same block wrist visibly wraps its outer edge. */
    static void showGrip(Minecraft mc,Grip grip){
        if(grip==null)return;
        Wrap wrap=wrap(grip.right());
        Face f=grip.arm().front();
        End e=grip.arm().end();
        drawSlice(mc,grip.skin(),f.pose(),wrap.front(),f.u0(),f.wrist(),f.u1(),f.wrist()-12,
                f.sleeveOffsetX(),f.sleeveOffsetY(),grip.sleeve());
        // Crop the skin region rather than stretching a finger texture over the phone.
        frontShadow.show(mc,wrap.front().of(f.pose()));
        drawSlice(mc,grip.skin(),e.pose(),wrap.end(),e.u0(),e.v0(),e.u1(),e.v1(),
                e.sleeveOffsetX(),e.sleeveOffsetY(),grip.sleeve());
    }
    private static float mix(float a,float b,float t){return a+(b-a)*t;}
    private static void drawSlice(Minecraft mc,GripSkin skin,Pose p,Slice s,int u0,int v0,int u1,int v1,
                                  int sleeveX,int sleeveY,boolean sleeve){
        Pose part=s.of(p);
        for(int layer=0;layer<=(sleeve?1:0);layer++){
            int x=layer*sleeveX,y=layer*sleeveY;
            Panel.showTexture(mc,part,skin.texture(),(x+mix(u0,u1,s.u0()))/64f,
                    (y+mix(v0,v1,s.v0()))/64f,(x+mix(u0,u1,s.u1()))/64f,
                    (y+mix(v0,v1,s.v1()))/64f);
        }
    }
    private static void draw(Minecraft mc,GripSkin skin,Face f,boolean sleeve,Panel shade,int dark,int light){
        for(int layer=0;layer<=(sleeve?1:0);layer++){
            int x=layer*f.sleeveOffsetX(),y=f.wrist()+layer*f.sleeveOffsetY();
            Panel.showTexture(mc,f.pose(),skin.texture(),(x+f.u0())/64f,y/64f,(x+f.u1())/64f,(y-12)/64f);
        }
        // Linear interpolation across two tiny reusable texels puts the wrist in the case's shadow.
        if(!shade.live()){
            var pixels=new BufferedImage(2,2,BufferedImage.TYPE_INT_ARGB);
            for(int x=0;x<2;x++){pixels.setRGB(x,0,dark<<24);pixels.setRGB(x,1,light<<24);}
            shade.upload(mc,pixels);
        }
        shade.show(mc,f.pose());
    }
    private static void drawEnd(Minecraft mc,GripSkin skin,End e,boolean sleeve){
        for(int layer=0;layer<=(sleeve?1:0);layer++){
            int x=layer*e.sleeveOffsetX(),y=layer*e.sleeveOffsetY();
            Panel.showTexture(mc,e.pose(),skin.texture(),
                    (x+e.u0())/64f,(y+e.v0())/64f,(x+e.u1())/64f,(y+e.v1())/64f);
        }
    }
    private static float crossing(float x,float y,float x2,float y2,float at){
        if(at<Math.min(y,y2)||at>Math.max(y,y2)||y==y2)return Float.POSITIVE_INFINITY;
        return x+(x2-x)*(at-y)/(y2-y);
    }
    static Arm project(Pose p,boolean right,boolean slim){
        // Intersect the actual case outline so the grip stays on the outside during quarter turns.
        float w=(float)Math.hypot(p.x(1,.5f)-p.x(0,.5f),p.y(1,.5f)-p.y(0,.5f));
        float h=(float)Math.hypot(p.x(.5f,1)-p.x(.5f,0),p.y(.5f,1)-p.y(.5f,0));
        float size=Math.min(w,h),sign=right?-1:1,y=p.y(.5f,.76f); // lower edge, below local preview and immediate controls
        if(!Float.isFinite(size)||size<.001f||!Float.isFinite(y))return null;
        float edge=Math.min(Math.min(crossing(sign*p.ax(),p.ay(),sign*p.bx(),p.by(),y),
                                     crossing(sign*p.bx(),p.by(),sign*p.cx(),p.cy(),y)),
                            Math.min(crossing(sign*p.cx(),p.cy(),sign*p.dx(),p.dy(),y),
                                     crossing(sign*p.dx(),p.dy(),sign*p.ax(),p.ay(),y)));
        if(!Float.isFinite(edge))return null;
        float s=sign*size,x=sign*edge+.045f*s;
        float ex=x-.79f*s,ey=y+1.24f*size;
        int width=slim?3:4;
        float dx=.0875f*width*s,dy=.0375f*width*size;
        Pose front=new Pose(x,y,x+dx,y+dy,ex+1.6f*dx,ey+1.6f*dy,ex,ey);
        Pose side=new Pose(x-.16f*s,y+.07f*size,x,y,ex,ey,ex-.256f*s,ey+.112f*size);
        // Complete the blocky wrist with the end face. Its four vertices meet the two side
        // quads exactly, so the physical hand stays attached to the case while it rotates.
        Pose end=new Pose(x,y,x+dx,y+dy,x+dx-.16f*s,y+dy+.07f*size,
                x-.16f*s,y+.07f*size);
        // Both side textures run from hand to shoulder. Mirror winding, not the skin.
        // Vanilla cuboid bottom ends start one arm-width after the front face.
        if(right)return new Arm(new Face(reverse(front),44+width,44,32,0,16),
                                new Face(reverse(side),44,40,32,0,16),
                                new End(reverse(end),44+2*width,16,44+width,20,0,16));
        return new Arm(new Face(front,36+width,36,64,16,0),
                       new Face(side,40+width,36+width,64,16,0),
                       new End(end,36+2*width,48,36+width,52,16,0));
    }
    /**
     * Keep the lowered video handset outside the vital, centered vanilla HUD.
     * Scale gently around its outer bottom corner, then fit the near side.
     * On narrow viewports lift the readable handset over the hotbar instead of
     * making the remote picture and controls microscopic. Animation offset is
     * preserved because the lift is fixed, not a clamp on the handset's y-position.
     */
    static Pose fitHeldVideo(Pose p,float w,float h,boolean right){
        if(p==null||!Float.isFinite(w)||!Float.isFinite(h)||w<=0||h<=0)return p;
        float width=maxX(p)-minX(p),height=maxY(p)-minY(p);
        if(!Float.isFinite(width)||!Float.isFinite(height)||width<.001f||height<.001f)return p;
        final float edge=2f, hudGap=4f, hotbarHalf=91f;
        // Vanilla hotbar and hearts occupy up to 182 GUI px across. Leave an
        // extra margin for the small shared walking bob.
        float safeInner=w*.5f-hotbarHalf-hudGap;
        float sideSpace=Math.max(0,safeInner-edge);
        float scale=Math.max(.80f,Math.min(.92f,sideSpace/width));
        float crosshairSide=w*.5f-18f-edge;
        if(crosshairSide>0)scale=Math.min(scale,crosshairSide/width);
        if(scale<=0||!Float.isFinite(scale))return p;
        float ox=right?p.cx():p.dx(),oy=right?p.cy():p.dy();
        Pose q=new Pose(ox+(p.ax()-ox)*scale,oy+(p.ay()-oy)*scale,
                ox+(p.bx()-ox)*scale,oy+(p.by()-oy)*scale,
                ox+(p.cx()-ox)*scale,oy+(p.cy()-oy)*scale,
                ox+(p.dx()-ox)*scale,oy+(p.dy()-oy)*scale);
        float inner=right?minX(q):maxX(q);
        float tx=right?Math.max(0,w-safeInner-inner):Math.min(0,safeInner-inner);
        // Keep the outer case edge in frame; if the HUD side corridor is not
        // wide enough, preserve the retained size and move up instead.
        tx=right?Math.min(tx,w-edge-maxX(q)):Math.max(tx,edge-minX(q));
        boolean needsLift=right?inner+tx<w-safeInner-.01f:inner+tx>safeInner+.01f;
        float ty=needsLift?-Math.min(52f,h*.65f):0;
        // Extremely tiny GUI sizes cannot satisfy both HUD and text readability.
        // Keep the top of a resting handset visible rather than clip it offscreen.
        if(h<110f&&minY(q)+ty<edge)ty=Math.min(0,edge-minY(q));
        return new Pose(q.ax()+tx,q.ay()+ty,q.bx()+tx,q.by()+ty,
                q.cx()+tx,q.cy()+ty,q.dx()+tx,q.dy()+ty);
    }
    static float minX(Pose p){return Math.min(Math.min(p.ax(),p.bx()),Math.min(p.cx(),p.dx()));}
    static float maxX(Pose p){return Math.max(Math.max(p.ax(),p.bx()),Math.max(p.cx(),p.dx()));}
    static float minY(Pose p){return Math.min(Math.min(p.ay(),p.by()),Math.min(p.cy(),p.dy()));}
    static float maxY(Pose p){return Math.max(Math.max(p.ay(),p.by()),Math.max(p.cy(),p.dy()));}
    /** A subtle rigid transform from the local vanilla walk state, applied once to the whole handset Pose. */
    static Pose bob(Minecraft mc,Pose phone){
        if(mc==null||phone==null||mc.player==null||!mc.player.onGround()||!mc.options.bobView().get())return phone;
        float partial=mc.getDeltaTracker().getGameTimeDeltaPartialTick(false);
        var walk=mc.player.walkAnimation;
        return bob(phone,walk.position(partial),walk.speed(partial));
    }
    static Pose bob(Pose p,float phase,float speed){
        if(p==null||!Float.isFinite(phase)||!Float.isFinite(speed)||speed<=0)return p;
        speed=Math.clamp(speed,0f,1f);
        float cx=p.x(.5f,.5f),cy=p.y(.5f,.5f);
        double size=Math.min(Math.hypot(p.x(1,.5f)-p.x(0,.5f),p.y(1,.5f)-p.y(0,.5f)),
                Math.hypot(p.x(.5f,1)-p.x(.5f,0),p.y(.5f,1)-p.y(.5f,0)));
        if(!Double.isFinite(size)||size<.001||!Float.isFinite(cx)||!Float.isFinite(cy))return p;
        double sway=Math.sin(phase)*speed,rise=(Math.abs(Math.cos(phase))-.5)*speed;
        double tilt=Math.toRadians(.55*sway),c=Math.cos(tilt),s=Math.sin(tilt);
        double tx=.009*size*sway,ty=.012*size*rise;
        return new Pose(bobX(p.ax(),p.ay(),cx,cy,c,s,tx),bobY(p.ax(),p.ay(),cx,cy,c,s,ty),
                bobX(p.bx(),p.by(),cx,cy,c,s,tx),bobY(p.bx(),p.by(),cx,cy,c,s,ty),
                bobX(p.cx(),p.cy(),cx,cy,c,s,tx),bobY(p.cx(),p.cy(),cx,cy,c,s,ty),
                bobX(p.dx(),p.dy(),cx,cy,c,s,tx),bobY(p.dx(),p.dy(),cx,cy,c,s,ty));
    }
    private static float bobX(float x,float y,float cx,float cy,double c,double s,double t){
        return (float)(cx+(x-cx)*c-(y-cy)*s+t);
    }
    private static float bobY(float x,float y,float cx,float cy,double c,double s,double t){
        return (float)(cy+(x-cx)*s+(y-cy)*c+t);
    }
    private static Pose reverse(Pose p){
        return new Pose(p.bx(),p.by(),p.ax(),p.ay(),p.dx(),p.dy(),p.cx(),p.cy());
    }
}
