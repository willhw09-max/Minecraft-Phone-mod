package dev.pocket;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.textures.GpuTexture;
import net.minecraft.client.Minecraft;
import org.joml.Vector4f;

/** Render-thread snapshot of the last complete world color, before the HUD. */
final class WorldBuffer implements AutoCloseable {
    private static final int COPY=GpuTexture.USAGE_COPY_SRC|GpuTexture.USAGE_COPY_DST;
    private RenderTarget target;
    private GpuTexture color,backup;

    private boolean matches(RenderTarget current){
        return current!=null&&current==target&&color!=null&&current.getColorTexture()==color&&
                !color.isClosed()&&backup!=null&&!backup.isClosed()&&color.getFormat()==backup.getFormat()&&
                color.getWidth(0)==backup.getWidth(0)&&color.getHeight(0)==backup.getHeight(0);
    }

    private void copy(GpuTexture from,GpuTexture to){
        RenderSystem.getDevice().createCommandEncoder().copyTextureToTexture(
                from,to,0,0,0,0,0,from.getWidth(0),from.getHeight(0));
    }

    boolean save(Minecraft mc){
        try{
            var current=mc==null?null:mc.gameRenderer.mainRenderTarget();
            if(!matches(current)){
                close();
                var src=current==null?null:current.getColorTexture();
                if(src==null||src.isClosed()||(src.usage()&COPY)!=COPY||src.getWidth(0)<1||src.getHeight(0)<1)return false;
                target=current;color=src;
                backup=RenderSystem.getDevice().createTexture("Pocket world snapshot",COPY,
                        src.getFormat(),src.getWidth(0),src.getHeight(0),1,1);
            }
            copy(color,backup);
            return true;
        }catch(RuntimeException|LinkageError|OutOfMemoryError failure){
            close();return false;
        }
    }

    boolean ready(Minecraft mc){
        try{
            if(mc!=null&&matches(mc.gameRenderer.mainRenderTarget()))return true;
        }catch(RuntimeException|LinkageError|OutOfMemoryError ignored){}
        close();return false;
    }

    boolean restore(Minecraft mc){
        if(!ready(mc))return false;
        try{
            copy(backup,color);
            return true;
        }catch(RuntimeException|LinkageError|OutOfMemoryError failure){
            close();return false;
        }
    }

    /** Last-resort presentation guard on a known borrowed frame. If copying the
     * previous gameplay color is impossible, show a single blank world frame,
     * not the substituted selfie. CallLens revokes the camera for the next frame.
     */
    void mask(Minecraft mc){
        try{
            var current=mc==null?null:mc.gameRenderer.mainRenderTarget();
            var src=current==null?null:current.getColorTexture();
            if(src!=null&&!src.isClosed()&&(src.usage()&GpuTexture.USAGE_RENDER_ATTACHMENT)!=0)
                RenderSystem.getDevice().createCommandEncoder().clearColorTexture(src,new Vector4f(0,0,0,1));
        }catch(RuntimeException|LinkageError|OutOfMemoryError ignored){}
    }

    @Override public void close(){
        target=null;color=null;
        try{if(backup!=null)backup.close();}catch(RuntimeException|LinkageError|OutOfMemoryError ignored){}
        backup=null;
    }
}
