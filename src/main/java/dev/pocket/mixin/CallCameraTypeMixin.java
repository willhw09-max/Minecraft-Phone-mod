package dev.pocket.mixin;

import dev.pocket.CallLens;
import net.minecraft.client.CameraType;
import net.minecraft.client.Options;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Borrow the camera getter only on the current extraction thread.
 * Never write or persist the player's chosen Options.cameraType.
 */
@Mixin(Options.class)
abstract class CallCameraTypeMixin {
    @Inject(method="getCameraType",at=@At("RETURN"),cancellable=true)
    private void pocket$borrowCamera(CallbackInfoReturnable<CameraType> ci){
        CameraType actual=ci.getReturnValue();
        CameraType borrowed=CallLens.cameraType((Options)(Object)this,actual);
        if(borrowed!=actual)ci.setReturnValue(borrowed);
    }
}
