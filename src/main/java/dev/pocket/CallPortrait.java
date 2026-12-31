package dev.pocket;

import java.awt.image.BufferedImage;
import java.util.function.IntBinaryOperator;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.player.PlayerModelPart;
import net.minecraft.world.level.material.MapColor;

/** Local FaceTime front lens. No global camera changes and no read into the game color buffer. */
final class CallPortrait {
    private static Object player,skinId;
    private static BufferedImage skin,scene;
    private static long nextScene,retry;
    private static final int[] colors=new int[25*25*25];
    static void reset(){player=skinId=null;skin=scene=null;nextScene=retry=0;}
    static BufferedImage skin(int w,int h,IntBinaryOperator pixels){
        if(w!=h||w<64||w%64!=0||w>1024)return null;
        var result=Display.canvas(w,w);
        for(int y=0;y<w;y++)for(int x=0;x<w;x++)result.setRGB(x,y,pixels.applyAsInt(x,y));
        return result;
    }
    static void capture(Minecraft mc,Phone p,long session,long now){
        if(!p.callGameVideo()||!p.callSelfie||session<0||p.net.captureSession()!=session)return;
        var who=mc.player;
        if(who!=player){reset();player=who;}
        try{
            Object id=PortraitSkin.id(mc);
            if(!id.equals(skinId)||(skin==null&&now>=retry)){
                skin=null;skinId=id;retry=now+500_000_000L;
                skin=PortraitSkin.load(mc);
            }
        }catch(Exception|LinkageError unavailable){skin=null;}
        if(now>=nextScene||scene==null){
            nextScene=now+125_000_000L;
            try{scene=backdrop(mc);}
            catch(RuntimeException|LinkageError unavailable){scene=null;}
        }
        int layers=(who.isModelPartShown(PlayerModelPart.HAT)?1:0)|(who.isModelPartShown(PlayerModelPart.JACKET)?2:0)
                |(who.isModelPartShown(PlayerModelPart.RIGHT_SLEEVE)?4:0)|(who.isModelPartShown(PlayerModelPart.LEFT_SLEEVE)?8:0);
        double turn=Math.IEEEremainder(who.getYRot()-who.yBodyRot,360);
        var velocity=who.getDeltaMovement();
        double speed=Math.min(1,Math.hypot(velocity.x,velocity.z)*6);
        var frame=PortraitRenderer.draw(skin,scene,PortraitSkin.slim(mc),layers,Math.toRadians(turn),
                Math.toRadians(who.getXRot())*.46,speed,who.isCrouching(),now*1e-9);
        if(p.callGameVideo()&&p.callSelfie&&p.net.captureSession()==session){
            p.frame=frame;p.net.frame(frame,session);
        }
    }
    // A small block-color view behind the local player. Never loads chunks or displays another player's UI.
    private static BufferedImage backdrop(Minecraft mc){
        var level=mc.level;var who=mc.player;
        double angle=Math.toRadians(who.getYRot()),sin=Math.sin(angle),cos=Math.cos(angle);
        double pitch=Math.toRadians(Math.clamp(who.getXRot(),-75f,75f)),up=Math.sin(pitch),flat=Math.cos(pitch);
        double x=who.getX(),y=who.getEyeY(),z=who.getZ();
        int ix=(int)Math.floor(x),iy=(int)Math.floor(y),iz=(int)Math.floor(z);
        var scene=new BufferedImage(45,60,BufferedImage.TYPE_INT_RGB);
        int sky=level.getSkyDarken()>6?0x202e51:level.isRaining()?0x8495ab:0x91c6f9;
        var pos=new BlockPos.MutableBlockPos();
        java.util.Arrays.fill(colors,0);
        for(int j=0;j<60;j++)for(int i=0;i<45;i++){
            double a=(i-22)/42.,b=(25-j)/42.,forward=flat-b*up;
            double dx=sin*forward+cos*a,dy=up+b*flat,dz=-cos*forward+sin*a;
            int color=sky;
            for(double dist=.35;dist<=10;dist+=.48){
                int px=(int)Math.floor(x+dx*dist),py=(int)Math.floor(y+dy*dist),pz=(int)Math.floor(z+dz*dist);
                if(Math.abs(px-ix)>12||Math.abs(py-iy)>12||Math.abs(pz-iz)>12)break;
                int key=(px-ix+12)*625+(py-iy+12)*25+pz-iz+12;
                int packed=colors[key];
                if(packed==0){
                    pos.set(px,py,pz);
                    if(!level.hasChunkAt(pos))break;
                    var state=level.getBlockState(pos);
                    var map=state.isAir()?MapColor.NONE:state.getMapColor(level,pos);
                    if(map==MapColor.NONE)packed=-1;
                    else{
                        int rgb=map.col,light=level.getSkyDarken()>6?158:224+((px*17+py*31+pz*7)&31);
                        packed=0x1000000|((((rgb&0xff00ff)*light)>>>8)&0xff00ff)|((((rgb&0xff00)*light)>>>8)&0xff00);
                    }
                    colors[key]=packed;
                }
                if(packed!=-1){color=packed;break;}
            }
            scene.setRGB(i,j,color);
        }
        return scene;
    }
}
