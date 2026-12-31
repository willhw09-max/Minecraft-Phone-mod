package dev.pocket.mixin;

import dev.pocket.PocketClient;
import dev.pocket.SelfieGeometry;

import net.minecraft.client.Minecraft;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.renderer.entity.player.AvatarRenderer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.core.component.DataComponents;
import net.minecraft.resources.Identifier;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Avatar;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Render a virtual handset in the resolved empty hand without touching either inventory. */
@Mixin(AvatarRenderer.class)
abstract class AvatarMixin {
    @Unique private static final ItemStack[] pocket$handsets = new ItemStack[6];

    @Inject(method = "extractRenderState(Lnet/minecraft/world/entity/Avatar;Lnet/minecraft/client/renderer/entity/state/AvatarRenderState;F)V",
            at = @At("TAIL"))
    private void pocket$showHandset(Avatar avatar, AvatarRenderState state, float partialTick, CallbackInfo ci) {
        if (!(avatar instanceof Player player) || state.isSpectator) return;
        dev.pocket.SkinCache.observe(player.getGameProfile().name(),state.skin);
        // A local selfie sees the vanilla entity render state from the real world. The
        // virtual handset has not been added yet, so do not clear either extracted real
        // item stack or its animation. Just skip the synthetic PAPER handset insertion.
        if (PocketClient.selfieActiveFor(avatar.getId())) return;
        // Vanilla couples both arms for these item actions, even with an empty offhand.
        if (SelfieGeometry.twoHandedPose(state.leftArmPose,state.rightArmPose)) return;
        int rgb = PocketClient.heldCase(player.getGameProfile().name());
        if (rgb == -1) return;
        // Local phones follow the chosen hand in F5. Peer presence carries only
        // case color and visibility, so prefer their offhand if it is free.
        Minecraft mc=Minecraft.getInstance();
        boolean mainRight=state.mainArm==HumanoidArm.RIGHT;
        SelfieGeometry.Hand selected=avatar==mc.player?SelfieGeometry.avatarHand(mc,true,mainRight):
                SelfieGeometry.resolveCallHand(!mainRight,
                        state.leftHandItemStack==null||state.leftHandItemStack.isEmpty(),
                        state.rightHandItemStack==null||state.rightHandItemStack.isEmpty());
        if(selected==SelfieGeometry.Hand.NONE)return;
        boolean left=selected==SelfieGeometry.Hand.LEFT;
        InteractionHand holding=left==mainRight?InteractionHand.OFF_HAND:InteractionHand.MAIN_HAND;
        var occupied=left?state.leftHandItemStack:state.rightHandItemStack;
        if(!SelfieGeometry.canPoseHand(occupied!=null&&!occupied.isEmpty(),
                state.isUsingItem&&state.useItemHand==holding))return; // Preserve real extracted items and animations.
        int index = switch (rgb & 0xffffff) {
            case 0x23c9de -> 1;
            case 0x363740 -> 2;
            case 0xffc22e -> 3;
            case 0xad85ef -> 4;
            case 0x58c994 -> 5;
            default -> 0;
        };
        ItemStack phone = pocket$handsets[index];
        if (phone == null) {
            phone = new ItemStack(Items.PAPER);
            phone.set(DataComponents.ITEM_MODEL, Identifier.fromNamespaceAndPath("pocket", "handset_" + index));
            pocket$handsets[index] = phone;
        }
        // Resolve afresh each frame so a resource reload immediately replaces baked geometry.
        var resolver = mc.getItemModelResolver();
        if (left) {
            state.leftHandItemStack = phone;
            state.leftArmPose = HumanoidModel.ArmPose.BLOCK;
            resolver.updateForLiving(state.leftHandItemState, phone, ItemDisplayContext.THIRD_PERSON_LEFT_HAND, avatar);
        } else {
            state.rightHandItemStack = phone;
            state.rightArmPose = HumanoidModel.ArmPose.BLOCK;
            resolver.updateForLiving(state.rightHandItemState, phone, ItemDisplayContext.THIRD_PERSON_RIGHT_HAND, avatar);
        }
    }
}
