package dev.pocket.mixin;

import dev.pocket.PocketClient;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(net.minecraft.client.gui.Hud.class)
abstract class HudMixin {
    @Inject(method="extractRenderState",at=@At("HEAD"),cancellable=true)
    private void pocket$Hud(CallbackInfo ci){if(PocketClient.focusing()){
            net.minecraft.client.Minecraft.getInstance().gameRenderer.gameRenderState().guiRenderState.isHudHidden=true;
            ci.cancel();
        }}
}
