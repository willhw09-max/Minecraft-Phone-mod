package dev.pocket.mixin;

import dev.pocket.PocketClient;
import dev.pocket.SkinCache;
import com.mojang.blaze3d.vertex.*;
import com.mojang.math.Axis;
import net.minecraft.client.model.ArmedModel;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.*;
import net.minecraft.client.renderer.entity.layers.ItemInHandLayer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.resources.ResourceLocation;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Draw the case only on a free hand. Leave inventory rendering and actual items untouched. */
@Mixin(ItemInHandLayer.class)
abstract class AvatarMixin {
    @Unique private static final ResourceLocation[] pocket$skins=new ResourceLocation[6];

    @Inject(method="render(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;ILnet/minecraft/world/entity/LivingEntity;FFFFFF)V",at=@At("HEAD"))
    private void pocket$showHandset(PoseStack pose,MultiBufferSource buffers,int light,LivingEntity living,
                                     float swing,float speed,float tick,float time,float yaw,float pitch,CallbackInfo ci){
        if(!(living instanceof AbstractClientPlayer player)||player.isSpectator()||player.isInvisible())return;
        String name=player.getGameProfile().getName();
        SkinCache.observe(name,player.getSkinTextureLocation());
        int rgb=PocketClient.heldCase(name);
        if(rgb==-1||PocketClient.selfieActiveFor(player.getId()))return;
        var mc=net.minecraft.client.Minecraft.getInstance();
        boolean mainRight=player.getMainArm()==HumanoidArm.RIGHT;
        var hand=dev.pocket.SelfieGeometry.avatarHand(mc,player==mc.player,mainRight);
        if(hand==dev.pocket.SelfieGeometry.Hand.NONE)return;
        HumanoidArm side=hand==dev.pocket.SelfieGeometry.Hand.LEFT?HumanoidArm.LEFT:HumanoidArm.RIGHT;
        var slot=side==player.getMainArm()?net.minecraft.world.InteractionHand.MAIN_HAND:net.minecraft.world.InteractionHand.OFF_HAND;
        if(!player.getItemInHand(slot).isEmpty()||player.isUsingItem()&&player.getUsedItemHand()==slot)return;
        if(player.getMainHandItem().is(net.minecraft.world.item.Items.FILLED_MAP)&&player.getOffhandItem().isEmpty())return;
        ArmedModel model=(ArmedModel)((ItemInHandLayer<?,?>)(Object)this).getParentModel();
        int idx=switch(rgb&0xffffff){case 0x23c9de->1;case 0x363740->2;case 0xffc22e->3;case 0xad85ef->4;case 0x58c994->5;default->0;};
        if(pocket$skins[idx]==null)pocket$skins[idx]=new ResourceLocation("pocket","textures/item/handset_"+idx+".png");
        VertexConsumer out=buffers.getBuffer(RenderType.entityCutout(pocket$skins[idx]));
        pose.pushPose();
        try{
            model.translateToHand(side,pose);
            pose.mulPose(Axis.XP.rotationDegrees(-90));
            pose.mulPose(Axis.YP.rotationDegrees(180));
            pose.translate((side==HumanoidArm.LEFT?-1:1)/16f,.428f,-.659f);
            pose.mulPose(Axis.YP.rotationDegrees(side==HumanoidArm.LEFT?-24:24));
            pose.mulPose(Axis.XP.rotationDegrees(18));
            pose.scale(.6f/16,.6f/16,.6f/16);
            pocket$face(out,pose,light,3.75f,6.5f,.5f,7.5f,15f);
            pose.mulPose(Axis.YP.rotationDegrees(90));
            pocket$face(out,pose,light,.5f,6.5f,3.75f,15f,16f);
            pose.mulPose(Axis.YP.rotationDegrees(90));
            pocket$face(out,pose,light,3.75f,6.5f,.5f,0f,7.5f);
            pose.mulPose(Axis.YP.rotationDegrees(90));
            pocket$face(out,pose,light,.5f,6.5f,3.75f,15f,16f);
            pose.mulPose(Axis.YP.rotationDegrees(90));
            pose.mulPose(Axis.XP.rotationDegrees(90));
            pocket$face(out,pose,light,3.75f,.5f,6.5f,15f,16f);
            pose.mulPose(Axis.XP.rotationDegrees(180));
            pocket$face(out,pose,light,3.75f,.5f,6.5f,15f,16f);
        }finally{pose.popPose();}
    }
    @Unique private static void pocket$face(VertexConsumer out,PoseStack pose,int light,float x,float y,float z,float l,float r){
        for(int i=0;i<4;i++){
            boolean right=i==1||i==2,top=i>=2;
            out.vertex(pose.last().pose(),right?x:-x,top?y:-y,z).color(255,255,255,255)
               .uv((right?r:l)/16,top?0:13f/16).overlayCoords(OverlayTexture.NO_OVERLAY).uv2(light)
               .normal(pose.last().normal(),0,0,1).endVertex();
        }
    }
}
