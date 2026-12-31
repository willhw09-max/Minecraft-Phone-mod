package dev.pocket;

import net.minecraft.client.Minecraft;

/** Reuse the bound skin texture without downloading its pixels. */
record GripSkin(int texture,boolean slim) {
    static GripSkin current(Minecraft mc){
        int id=mc.getTextureManager().getTexture(mc.player.getSkinTextureLocation()).getId();
        return id<=0?null:new GripSkin(id,"slim".equals(mc.player.getModelName()));
    }
}
