package dev.pocket;
import com.mojang.blaze3d.platform.TextureUtil;
import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.Minecraft;
import org.lwjgl.opengl.*;

/** The phone preview uses a dedicated copy of the world color attachment before HUD and menus. */
final class LiveView implements AutoCloseable {
    private int setup,sourceWidth,sourceHeight,zoom,cropWidth,cropHeight;
    private boolean ready,failed;
    private Pose outer,aperture;
    private int apertureWidth,apertureHeight;
    boolean prepare(Minecraft mc,int zoom){
        if(mc==null||zoom<1){close();return false;}
        var src=mc.getMainRenderTarget();
        int w=src.width,h=src.height;
        if(w==sourceWidth&&h==sourceHeight&&zoom==this.zoom&&setup!=0)return ready;
        close();
        int unit=Math.min(w/3,h/4)/zoom;
        if(unit<1)return false;
        cropWidth=unit*3;cropHeight=unit*4;
        sourceWidth=w;sourceHeight=h;this.zoom=zoom;
        int old=GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D);
        try{
            setup=TextureUtil.generateTextureId();TextureUtil.prepareImage(setup,cropWidth,cropHeight);
            GL11.glTexParameteri(GL11.GL_TEXTURE_2D,GL11.GL_TEXTURE_MIN_FILTER,GL11.GL_LINEAR);
            GL11.glTexParameteri(GL11.GL_TEXTURE_2D,GL11.GL_TEXTURE_MAG_FILTER,GL11.GL_LINEAR);
        }finally{RenderSystem.bindTexture(old);}
        return false;
    }
    void copy(Minecraft mc){
        if(setup==0||failed)return;
        var src=mc.getMainRenderTarget();
        if(src.width!=sourceWidth||src.height!=sourceHeight){ready=false;return;}
        int old=GL11.glGetInteger(GL30.GL_READ_FRAMEBUFFER_BINDING);
        int oldTexture=GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D);
        try{
            GL30.glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER,src.frameBufferId);
            RenderSystem.bindTexture(setup);
            GL11.glCopyTexSubImage2D(GL11.GL_TEXTURE_2D,0,0,0,(sourceWidth-cropWidth)/2,(sourceHeight-cropHeight)/2,cropWidth,cropHeight);
            ready=true;
        }catch(RuntimeException ex){failed=true;ready=false;}
        finally{
            RenderSystem.bindTexture(oldTexture);
            GL30.glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER,old);
        }
    }
    void show(Minecraft mc,Pose pose,int width,int height){
        if(!ready||failed||pose==null||mc==null||width<1||height<1||width>360||height>480)return;
        try{
            if(width!=apertureWidth||height!=apertureHeight||!pose.equals(outer)){
                // The portrait display has an 18px horizontal and a 20px vertical bezel.
                float l=(198f-width*.5f)/396f,r=(198f+width*.5f)/396f;
                float t=(312f-height*.5f)/680f,b=(312f+height*.5f)/680f;
                aperture=new Pose(pose.x(l,t),pose.y(l,t),pose.x(r,t),pose.y(r,t),
                        pose.x(r,b),pose.y(r,b),pose.x(l,b),pose.y(l,b));
                outer=pose;apertureWidth=width;apertureHeight=height;
            }
            // Match the centered square / portrait crop used for saving photos. Framebuffer rows
            // start at the bottom, opposite the uploaded UI texture.
            float u=.5f*Math.min(1f,4f*width/(3f*height));
            float v=.5f*Math.min(1f,3f*height/(4f*width));
            Panel.showTexture(mc,aperture,setup,.5f-u,.5f+v,.5f+u,.5f-v);
        }catch(RuntimeException|LinkageError|OutOfMemoryError error){
            ready=false;failed=true;
        }
    }

    public void close(){
        if(setup!=0)TextureUtil.releaseTextureId(setup);
        setup=0;ready=failed=false;outer=aperture=null;
    }
}
