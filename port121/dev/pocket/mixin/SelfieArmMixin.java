package dev.pocket.mixin;

import dev.pocket.PocketClient;
import dev.pocket.SelfieGeometry;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.entity.state.HumanoidRenderState;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.HumanoidArm;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Override only the local avatar's selected handset arm, after vanilla animation (also applies to player armor). */
@Mixin(HumanoidModel.class)
abstract class SelfieArmMixin {
    @Shadow @Final public ModelPart leftArm;
    @Shadow @Final public ModelPart rightArm;

    @Inject(method="setupAnim(Lnet/minecraft/client/renderer/entity/state/HumanoidRenderState;)V", at=@At("TAIL"))
    private void pocket$selfieArm(HumanoidRenderState humanoid, CallbackInfo ci){
        if(!(humanoid instanceof AvatarRenderState s) || s.isSpectator ||
           !PocketClient.selfieActiveFor(s.id))return;
        // Bows and crossbows legitimately pose both arms; never replace the supporting arm.
        if(SelfieGeometry.twoHandedPose(s.leftArmPose,s.rightArmPose))return;
        boolean mainRight=s.mainArm==HumanoidArm.RIGHT;
        SelfieGeometry.Hand selected=SelfieGeometry.poseHand(mainRight);
        if(selected==SelfieGeometry.Hand.NONE)return;
        boolean left=selected==SelfieGeometry.Hand.LEFT;
        // Preserve real item models and vanilla use animation in whichever hand is chosen.
        InteractionHand holding=left==mainRight?InteractionHand.OFF_HAND:InteractionHand.MAIN_HAND;
        var item=left?s.leftHandItemStack:s.rightHandItemStack;
        if(!SelfieGeometry.canPoseHand(item!=null&&!item.isEmpty(),s.isUsingItem&&s.useItemHand==holding))return;
        ModelPart arm=left?leftArm:rightArm;
        SelfieGeometry.Arm pose=SelfieGeometry.arm(s.xRot,s.yRot,left);
        float sign=left?1f:-1f;
        switch(PocketClient.selfiePose()){
            case 1 -> arm.setRotation(-2.75f,pose.yaw(),sign*0.62f);
            case 2 -> arm.setRotation(-1.05f,pose.yaw(),sign*1.18f);
            default -> arm.setRotation(pose.pitch(),pose.yaw(),pose.roll());
        }
    }
}
