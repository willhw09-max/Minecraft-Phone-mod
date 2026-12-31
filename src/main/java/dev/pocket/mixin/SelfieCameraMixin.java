package dev.pocket.mixin;

import dev.pocket.CallLens;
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
    // 26.3 computes mirrored rotation after the normal and minecart paths. Turn
    // before getMaxZoom so both collision and the extracted world use this ray.
    @ModifyArg(method="alignWithEntity",at=@At(value="INVOKE",
            target="Lnet/minecraft/client/Camera;setRotation(FF)V",ordinal=2),index=0)
    private float pocket$selfieHandYaw(float vanilla){
        return SelfieGeometry.selfieHandYaw((Camera)(Object)this,vanilla);
    }
    // Keep vanilla wall collision; replace only the requested distance while the actual phone camera is front-facing.
    @ModifyArg(method="alignWithEntity", at=@At(value="INVOKE",
        target="Lnet/minecraft/client/Camera;getMaxZoom(F)F"), index=0)
    private float pocket$selfieDistance(float vanilla){
        var entity=((Camera)(Object)this).entity();
        if(entity instanceof LivingEntity living && PocketClient.selfieLensFor(entity.getId()))
            return SelfieGeometry.activeDistance(vanilla,living.getScale());
        return vanilla;
    }
    // Observe the actual collision-clipped result, not the requested offset. The
    // guard accepts this hook only on the temporary FaceTime extraction scope.
    @Inject(method="getMaxZoom",at=@At("RETURN"))
    private void pocket$actualSelfieDistance(float requested,CallbackInfoReturnable<Float> cir){
        var entity=((Camera)(Object)this).entity();
        if(entity instanceof LivingEntity living)CallLens.observeDistance(cir.getReturnValue(),living.getScale());
    }
    // A modest wide lens fits the face, reaching arm and nearby background even with a narrow gameplay FOV.
    @Inject(method="calculateFov", at=@At("RETURN"), cancellable=true)
    private void pocket$selfieFov(float partialTick, CallbackInfoReturnable<Float> cir){
        float vanilla=cir.getReturnValue();
        float lens=SelfieGeometry.lens((Camera)(Object)this,vanilla);
        if(lens!=vanilla)cir.setReturnValue(lens);
    }
}
