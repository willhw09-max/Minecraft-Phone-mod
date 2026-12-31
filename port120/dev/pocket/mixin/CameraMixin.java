package dev.pocket.mixin;

import dev.pocket.PocketClient;
import net.minecraft.client.renderer.GameRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import dev.pocket.SelfieGeometry;
import net.minecraft.client.Camera;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value=GameRenderer.class,priority=900)
abstract class CameraMixin {
    @Inject(method="render",at=@At(value="INVOKE",
        target="Lnet/minecraft/client/gui/Gui;render(Lnet/minecraft/client/gui/GuiGraphics;F)V",shift=At.Shift.BEFORE))
    private void pocket$Camera(float delta,long time,boolean level,CallbackInfo ci){
        if(level)PocketClient.worldFrame();
    }
    @Inject(method="getFov",at=@At("RETURN"),cancellable=true)
    private void pocket$fov(Camera camera,float delta,boolean useSetting,CallbackInfoReturnable<Double> cir){
        if(useSetting)cir.setReturnValue((double)SelfieGeometry.lens(camera,cir.getReturnValue().floatValue()));
    }
}
