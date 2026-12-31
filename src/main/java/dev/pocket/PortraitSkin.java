package dev.pocket;

import java.awt.image.BufferedImage;
import java.io.IOException;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.world.entity.player.PlayerModelType;

/** Read only the local avatar's existing skin. Bundled default skins are resources. */
final class PortraitSkin {
    static Object id(Minecraft mc){return mc.player.getSkin().body().texturePath();}
    static boolean slim(Minecraft mc){return mc.player.getSkin().model()==PlayerModelType.SLIM;}
    static BufferedImage load(Minecraft mc)throws IOException{
        var id=mc.player.getSkin().body().texturePath();
        var texture=mc.getTextureManager().getTexture(id);
        if(texture instanceof DynamicTexture dynamic){
            var pixels=dynamic.getPixels();
            if(pixels!=null)return CallPortrait.skin(pixels.getWidth(),pixels.getHeight(),pixels::getPixel);
        }
        var resource=mc.getResourceManager().getResource(id);
        if(resource.isPresent())try(var stream=resource.get().open()){
            var image=javax.imageio.ImageIO.read(stream);
            if(image!=null)return CallPortrait.skin(image.getWidth(),image.getHeight(),image::getRGB);
        }
        return null;
    }
}
