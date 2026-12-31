package dev.pocket.mixin;

import dev.pocket.PocketClient;
import dev.pocket.SelfieGeometry;
import net.minecraft.client.Camera;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(Camera.class)
abstract class SelfieCameraMixin {
    // The second setRotation in setup is the mirrored view, before the collision trace.
    @ModifyArg(method="setup",at=@At(value="INVOKE",
        target="Lnet/minecraft/client/Camera;setRotation(FF)V",ordinal=1),index=0)
    private float pocket$selfieHandYaw(float vanilla){
        return SelfieGeometry.selfieHandYaw((Camera)(Object)this,vanilla);
    }
    @Inject(method="getMaxZoom",at=@At("RETURN"))
    private void pocket$actualSelfieDistance(double requested,CallbackInfoReturnable<Double> ci){
        dev.pocket.CallLens.observeDistance(ci.getReturnValue().floatValue(),1f);
    }
    // Keep vanilla wall collision; replace only the requested distance while the actual phone camera is front-facing.
    @ModifyArg(method="setup", at=@At(value="INVOKE",
        target="Lnet/minecraft/client/Camera;getMaxZoom(D)D"), index=0)
    private double pocket$selfieDistance(double vanilla){
        var entity=((Camera)(Object)this).getEntity();
        if(entity instanceof LivingEntity living && PocketClient.selfieLensFor(entity.getId()))
            return SelfieGeometry.activeDistance((float)vanilla,1f);
        return vanilla;
    }
}
