package dev.pocket;

import java.awt.image.BufferedImage;
import net.minecraft.client.Minecraft;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import org.lwjgl.opengl.GL11;

/** 1.20.1 HttpTexture releases the decoded pixels. Read only its uploaded skin once. */
final class PortraitSkin {
    static Object id(Minecraft mc){return mc.player.getSkinTextureLocation();}
    static boolean slim(Minecraft mc){return "slim".equals(mc.player.getModelName());}
    static BufferedImage load(Minecraft mc){
        var texture=mc.getTextureManager().getTexture(mc.player.getSkinTextureLocation());
        int old=GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D);
        int alignment=GL11.glGetInteger(GL11.GL_PACK_ALIGNMENT);
        try{
            texture.bind();
            int w=GL11.glGetTexLevelParameteri(GL11.GL_TEXTURE_2D,0,GL11.GL_TEXTURE_WIDTH);
            int h=GL11.glGetTexLevelParameteri(GL11.GL_TEXTURE_2D,0,GL11.GL_TEXTURE_HEIGHT);
            if(w<64||w>1024||h!=w)return null;
            try(var image=new NativeImage(w,h,false)){
                image.downloadTexture(0,false);
                return CallPortrait.skin(w,h,(x,y)->Panel.abgr(image.getPixelRGBA(x,y)));
            }
        }finally{
            GL11.glPixelStorei(GL11.GL_PACK_ALIGNMENT,alignment);
            RenderSystem.bindTexture(old);
        }
    }
}
