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
    // Keep vanilla wall collision; replace only the requested distance while the actual phone camera is front-facing.
    @ModifyArg(method="setup", at=@At(value="INVOKE",
        target="Lnet/minecraft/client/Camera;getMaxZoom(D)D"), index=0)
    private double pocket$selfieDistance(double vanilla){
        var entity=((Camera)(Object)this).getEntity();
        if(entity instanceof LivingEntity living && PocketClient.selfieActiveFor(entity.getId()))
            return SelfieGeometry.distance((float)vanilla,1f);
        return vanilla;
    }
}
