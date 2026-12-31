package dev.pocket.mixin;

import dev.pocket.PocketClient;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.ItemInHandRenderer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.player.AbstractClientPlayer;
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
@Mixin(ItemInHandRenderer.class)
abstract class FirstPersonHandMixin {
    // In the 1.21.11 renderer the empty-main-hand branch submits a bare arm, while
    // the empty offhand branch is already a no-op. Cancel at HEAD, before the
    // vanilla pushPose, only for the selected empty hand.
    @Inject(method="renderArmWithItem",at=@At("HEAD"),cancellable=true)
    private void pocket$heldBareArm(AbstractClientPlayer player,
            float partialTick,float pitch,InteractionHand hand,float swing,ItemStack item,float height,
            PoseStack poses,SubmitNodeCollector collector,int light,CallbackInfo ci){
        if(item==null||!item.isEmpty()||player==null||player.isScoping())return;
        Minecraft mc=Minecraft.getInstance();
        if(player!=mc.player||player.isSpectator()||player.isInvisible()||
                (player.isUsingItem()&&player.getUsedItemHand()==hand))return;
        if(PocketClient.suppressBareHand(mc,hand))ci.cancel();
    }
}
