package dev.pocket;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.render.TextureSetup;
import net.minecraft.world.entity.player.PlayerModelType;

/** Borrow the skin's current GPU view. Minecraft owns its lifetime and reloads. */
record GripSkin(TextureSetup texture,boolean slim) {
    static GripSkin current(Minecraft mc){
        var skin=mc.player.getSkin();
        var texture=mc.getTextureManager().getTexture(skin.body().texturePath());
        var view=texture.getTextureView();
        if(view==null||view.isClosed())return null;
        return new GripSkin(TextureSetup.singleTexture(view,texture.getSampler()),skin.model()==PlayerModelType.SLIM);
    }
}
