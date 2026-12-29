package dev.pocket;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.textures.FilterMode;
import com.mojang.blaze3d.textures.GpuTexture;
import com.mojang.blaze3d.textures.GpuTextureView;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.render.TextureSetup;

/** Render-thread camera feed. Extraction queues a view before the world fills it. */
final class LiveView implements AutoCloseable {
    private GpuTexture texture;
    private GpuTexture lastSource;
    private GpuTextureView view;
    private TextureSetup setup;
    private int sourceWidth,sourceHeight,zoom,cropWidth,cropHeight;
    private boolean ready,failed;
    private Pose outer,aperture;
    private int apertureWidth,apertureHeight;

    // Resize here, never while a GUI draw for this frame already owns the view.
    boolean prepare(Minecraft mc,int zoom){

        if(mc==null||zoom<1){close();return false;}
        try{
            var src=mc.getMainRenderTarget().getColorTexture();
            if(src!=lastSource){lastSource=src;failed=false;}
            if(failed){dispose();return false;}
            if(src==null||src.isClosed()||(src.usage()&GpuTexture.USAGE_COPY_SRC)==0){
                close();return false;
            }
            int w=src.getWidth(0),h=src.getHeight(0);
            int unit=Math.min(w/3,h/4)/zoom;
            if(unit<1){close();return false;}
            if(texture!=null&&w==sourceWidth&&h==sourceHeight&&zoom==this.zoom&&
                    !texture.isClosed()&&!view.isClosed()&&texture.getFormat()==src.getFormat()){
                return ready;
            }
            dispose();
            sourceWidth=w;sourceHeight=h;this.zoom=zoom;
            cropWidth=unit*3;cropHeight=unit*4;
            var device=RenderSystem.getDevice();
            texture=device.createTexture("Pocket camera preview",
                    GpuTexture.USAGE_COPY_DST|GpuTexture.USAGE_TEXTURE_BINDING,
                    src.getFormat(),cropWidth,cropHeight,1,1);
            view=device.createTextureView(texture);
            setup=TextureSetup.singleTexture(view,RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR));
        }catch(RuntimeException|LinkageError|OutOfMemoryError error){
            failed=true;dispose();
        }
        return false;
    }

    // Outer GameRenderer.render pre-GUI hook reads the resolved post-shader world target.
    void copy(Minecraft mc){
        if(mc==null||failed||texture==null)return;
        try{
            var src=mc.getMainRenderTarget().getColorTexture();
            if(src==null||src.isClosed()||texture.isClosed()||src.getWidth(0)!=sourceWidth||
                    src.getHeight(0)!=sourceHeight||src.getFormat()!=texture.getFormat()){
                ready=false;return;
            }
            int x=(sourceWidth-cropWidth)/2,y=(sourceHeight-cropHeight)/2;
            RenderSystem.getDevice().createCommandEncoder().copyTextureToTexture(
                    src,texture,0,0,0,x,y,cropWidth,cropHeight);
            ready=true;
        }catch(RuntimeException|LinkageError|OutOfMemoryError error){
            // Leave a potentially queued view alive through this draw. Retry on the next camera session.
            ready=false;failed=true;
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

    private void dispose(){
        ready=false;setup=null;outer=aperture=null;
        try{if(view!=null)view.close();}catch(RuntimeException|LinkageError|OutOfMemoryError ignored){}
        view=null;
        try{if(texture!=null)texture.close();}catch(RuntimeException|LinkageError|OutOfMemoryError ignored){}
        texture=null;
    }
    @Override public void close(){dispose();failed=false;lastSource=null;}
}
