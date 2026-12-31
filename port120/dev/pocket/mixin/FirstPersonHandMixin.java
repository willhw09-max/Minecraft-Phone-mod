package dev.pocket.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.pocket.PocketClient;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.ItemInHandRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Skip only the empty arm already drawn by the in-hand phone. */
@Mixin(ItemInHandRenderer.class)
abstract class FirstPersonHandMixin {
    @Inject(method="renderArmWithItem",at=@At("HEAD"),cancellable=true)
    private void pocket$heldBareArm(AbstractClientPlayer player,float partial,float pitch,InteractionHand hand,
            float swing,ItemStack item,float height,PoseStack stack,MultiBufferSource buffers,int light,CallbackInfo ci){
        Minecraft mc=Minecraft.getInstance();
        if(player==null||mc.player!=player||!item.isEmpty()||player.isScoping()||player.isInvisible()||player.isSpectator())return;
        if(PocketClient.suppressBareHand(mc,hand))ci.cancel();
    }
}
