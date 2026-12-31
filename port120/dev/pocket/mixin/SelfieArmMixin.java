package dev.pocket.mixin;

import dev.pocket.PocketClient;
import dev.pocket.SelfieGeometry;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.HumanoidArm;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Override only the local avatar's spare arm, after vanilla animation (also applies to player armor). */
@Mixin(HumanoidModel.class)
abstract class SelfieArmMixin {
    @Shadow @Final public ModelPart leftArm;
    @Shadow @Final public ModelPart rightArm;

    @Inject(method="setupAnim(Lnet/minecraft/world/entity/LivingEntity;FFFFF)V", at=@At("TAIL"))
    private void pocket$selfieArm(LivingEntity humanoid,float swing,float amount,float time,float yaw,float pitch,CallbackInfo ci){
        if(!(humanoid instanceof Player s) || s.isSpectator() ||
           !PocketClient.selfieActiveFor(s.getId()))return;
        boolean mainRight=s.getMainArm()==HumanoidArm.RIGHT;
        var resolved=SelfieGeometry.poseHand(mainRight);
        if(resolved==SelfieGeometry.Hand.NONE)return;
        boolean left=resolved==SelfieGeometry.Hand.LEFT;
        var slot=left==mainRight?InteractionHand.OFF_HAND:InteractionHand.MAIN_HAND;
        if(!s.getItemInHand(slot).isEmpty()||s.isUsingItem()&&s.getUsedItemHand()==slot)return;
        ModelPart arm=left?leftArm:rightArm;
        SelfieGeometry.Arm pose=SelfieGeometry.arm(pitch,yaw,left);
        float sign=left?1f:-1f;
        switch(PocketClient.selfiePose()){
            case 1 -> arm.setRotation(-2.75f,pose.yaw(),sign*0.62f);
            case 2 -> arm.setRotation(-1.05f,pose.yaw(),sign*1.18f);
            default -> arm.setRotation(pose.pitch(),pose.yaw(),pose.roll());
        }
    }
}