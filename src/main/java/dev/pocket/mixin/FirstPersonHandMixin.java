package dev.pocket.mixin;

import dev.pocket.PocketClient;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.FirstPersonHandsAndItemsRenderer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.state.level.FirstPersonHandsAndItemsRenderState;
import net.minecraft.client.renderer.state.level.PlayerRenderState;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Do not draw a second vanilla empty arm on the same side as the lowered
 * handset. The actual item, opposite hand, game inventory and use animations
 * remain entirely vanilla. PocketClient owns the visible-call state guard.
 */
@Mixin(FirstPersonHandsAndItemsRenderer.class)
abstract class FirstPersonHandMixin {
    // In the 26.3 renderer the empty-main-hand branch submits a bare arm, while
    // the empty offhand branch is already a no-op. Cancel at HEAD, before the
    // vanilla pushPose, only for the selected empty hand.
    @Inject(method="submitArmWithItem(Lnet/minecraft/client/renderer/state/level/PlayerRenderState;"+
            "Lnet/minecraft/client/renderer/state/level/FirstPersonHandsAndItemsRenderState;"+
            "FFLnet/minecraft/world/InteractionHand;FLnet/minecraft/world/item/ItemStack;F"+
            "Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;I)V",
            at=@At("HEAD"),cancellable=true)
    private void pocket$heldBareArm(PlayerRenderState player,FirstPersonHandsAndItemsRenderState hands,
            float partialTick,float pitch,InteractionHand hand,float swing,ItemStack item,float height,
            PoseStack poses,SubmitNodeCollector collector,int light,CallbackInfo ci){
        if(item==null||!item.isEmpty()||player==null||player.avatarRenderState==null||hands==null||hands.isScoping)return;
        Minecraft mc=Minecraft.getInstance();
        var avatar=player.avatarRenderState;
        if(mc.player==null||avatar.id!=mc.player.getId()||avatar.isSpectator||avatar.isInvisible||
                (avatar.isUsingItem&&avatar.useItemHand==hand))return;
        if(PocketClient.suppressBareHand(mc,hand))ci.cancel();
    }
}
