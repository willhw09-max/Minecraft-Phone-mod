package dev.pocket.mixin;

import dev.pocket.PocketClient;
import net.minecraft.client.renderer.GameRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Capture the final world color after Iris/vanilla post-processing, before GuiRenderer draws the HUD.
 * Iris 1.11.7 for 26.3 finalizes its world color at renderLevel TAIL. The outer render method
 * reaches GuiRenderer.render only after that work and vanilla applyPostEffects have completed.
 */
@Mixin(value=GameRenderer.class,priority=900)
abstract class CameraMixin {
    @Inject(method="render",at=@At(value="INVOKE",
        target="Lnet/minecraft/client/gui/render/GuiRenderer;render()V",shift=At.Shift.BEFORE))
    private void pocket$Camera(CallbackInfo ci){
        var renderer=(GameRenderer)(Object)this;
        if(renderer.gameRenderState().shouldRenderLevel)PocketClient.worldFrame();
    }
}