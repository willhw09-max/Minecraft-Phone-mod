package dev.pocket;

import com.mojang.blaze3d.pipeline.RenderTarget;
import net.minecraft.client.Minecraft;
import static org.lwjgl.opengl.GL30.*;

/** Render-thread snapshot of the vanilla RGBA8 world color, before the HUD. */
final class WorldBuffer implements AutoCloseable {
    private RenderTarget target;
    private int width,height,main,color,backup,storage;

    private boolean matches(RenderTarget current){
        return current!=null&&current==target&&backup!=0&&current.frameBufferId==main&&
                current.getColorTextureId()==color&&current.width==width&&current.height==height;
    }

    // A renderbuffer avoids changing the active texture unit or Minecraft's texture cache.
    private boolean allocate(){
        int previous=glGetInteger(GL_RENDERBUFFER_BINDING);
        try{
            storage=glGenRenderbuffers();
            backup=glGenFramebuffers();
            if(storage==0||backup==0)return false;
            glBindRenderbuffer(GL_RENDERBUFFER,storage);
            glRenderbufferStorage(GL_RENDERBUFFER,GL_RGBA8,width,height);
            glBindFramebuffer(GL_DRAW_FRAMEBUFFER,backup);
            glFramebufferRenderbuffer(GL_DRAW_FRAMEBUFFER,GL_COLOR_ATTACHMENT0,GL_RENDERBUFFER,storage);
            return glCheckFramebufferStatus(GL_DRAW_FRAMEBUFFER)==GL_FRAMEBUFFER_COMPLETE;
        }finally{glBindRenderbuffer(GL_RENDERBUFFER,previous);}
    }

    private boolean blit(boolean restore){
        int read=glGetInteger(GL_READ_FRAMEBUFFER_BINDING),draw=glGetInteger(GL_DRAW_FRAMEBUFFER_BINDING);
        boolean scissor=glIsEnabled(GL_SCISSOR_TEST),srgb=glIsEnabled(GL_FRAMEBUFFER_SRGB);
        try{
            if(backup==0&&(restore||!allocate()))return false;
            glBindFramebuffer(GL_READ_FRAMEBUFFER,restore?backup:main);
            glBindFramebuffer(GL_DRAW_FRAMEBUFFER,restore?main:backup);
            int source=restore?GL_DRAW_FRAMEBUFFER:GL_READ_FRAMEBUFFER;
            if(glCheckFramebufferStatus(source)!=GL_FRAMEBUFFER_COMPLETE||
                    glGetFramebufferAttachmentParameteri(source,GL_COLOR_ATTACHMENT0,GL_FRAMEBUFFER_ATTACHMENT_OBJECT_NAME)!=color||
                    glGetInteger(GL_READ_BUFFER)!=GL_COLOR_ATTACHMENT0||glGetInteger(GL_DRAW_BUFFER)!=GL_COLOR_ATTACHMENT0)
                return false;
            if(scissor)glDisable(GL_SCISSOR_TEST);
            if(srgb)glDisable(GL_FRAMEBUFFER_SRGB);
            glBlitFramebuffer(0,0,width,height,0,0,width,height,GL_COLOR_BUFFER_BIT,GL_NEAREST);
            return true;
        }finally{
            if(srgb)glEnable(GL_FRAMEBUFFER_SRGB);
            if(scissor)glEnable(GL_SCISSOR_TEST);
            glBindFramebuffer(GL_READ_FRAMEBUFFER,read);
            glBindFramebuffer(GL_DRAW_FRAMEBUFFER,draw);
        }
    }

    boolean save(Minecraft mc){
        try{
            var current=mc==null?null:mc.getMainRenderTarget();
            if(!matches(current)){
                close();
                if(current==null||current.width<1||current.height<1||current.frameBufferId<=0||current.getColorTextureId()<=0)
                    return false;
                target=current;width=current.width;height=current.height;
                main=current.frameBufferId;color=current.getColorTextureId();
            }
            if(blit(false))return true;
        }catch(RuntimeException|LinkageError|OutOfMemoryError ignored){}
        close();return false;
    }

    boolean ready(Minecraft mc){
        try{
            if(mc!=null&&matches(mc.getMainRenderTarget()))return true;
        }catch(RuntimeException|LinkageError|OutOfMemoryError ignored){}
        close();return false;
    }

    boolean restore(Minecraft mc){
        if(!ready(mc))return false;
        try{
            if(blit(true))return true;
        }catch(RuntimeException|LinkageError|OutOfMemoryError ignored){}
        close();return false;
    }

    void mask(Minecraft mc){
        // If the world buffer was replaced during a borrowed pass, clear it before the HUD.
        if(mc==null||mc.getMainRenderTarget()==null)return;
        int previous=glGetInteger(GL_DRAW_FRAMEBUFFER_BINDING);
        boolean clip=glIsEnabled(GL_SCISSOR_TEST);
        try{
            if(clip)glDisable(GL_SCISSOR_TEST);
            glBindFramebuffer(GL_DRAW_FRAMEBUFFER,mc.getMainRenderTarget().frameBufferId);
            glClearBufferfv(GL_COLOR,0,new float[]{0,0,0,1});
        }finally{
            if(clip)glEnable(GL_SCISSOR_TEST);
            glBindFramebuffer(GL_DRAW_FRAMEBUFFER,previous);
        }
    }

    @Override public void close(){
        target=null;
        try{if(backup!=0)glDeleteFramebuffers(backup);}catch(RuntimeException|LinkageError|OutOfMemoryError ignored){}
        try{if(storage!=0)glDeleteRenderbuffers(storage);}catch(RuntimeException|LinkageError|OutOfMemoryError ignored){}
        backup=storage=main=color=width=height=0;
    }
}
