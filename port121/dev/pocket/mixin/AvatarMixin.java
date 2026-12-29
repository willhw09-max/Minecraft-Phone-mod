package dev.pocket.mixin;

import dev.pocket.PocketClient;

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

/** Render a virtual handset in the spare hand without touching either inventory. */
@Mixin(AvatarRenderer.class)
abstract class AvatarMixin {
    @Unique private static final ItemStack[] pocket$handsets = new ItemStack[6];

    @Inject(method = "extractRenderState(Lnet/minecraft/world/entity/Avatar;Lnet/minecraft/client/renderer/entity/state/AvatarRenderState;F)V",
            at = @At("TAIL"))
    private void pocket$showHandset(Avatar avatar, AvatarRenderState state, float partialTick, CallbackInfo ci) {
        if (!(avatar instanceof Player player) || state.isSpectator) return;
        dev.pocket.SkinCache.observe(player.getGameProfile().name(),state.skin);
        if (state.isUsingItem && state.useItemHand == InteractionHand.OFF_HAND) return;
        // The virtual handset is the selfie lens; omit it from its own image, not the actual inventory.
        if (PocketClient.selfieActiveFor(avatar.getId())) {
            if (state.mainArm == HumanoidArm.RIGHT) {
                state.leftHandItemStack = ItemStack.EMPTY;
                state.leftHandItemState.clear();
                state.leftArmPose = HumanoidModel.ArmPose.EMPTY;
            } else {
                state.rightHandItemStack = ItemStack.EMPTY;
                state.rightHandItemState.clear();
                state.rightArmPose = HumanoidModel.ArmPose.EMPTY;
            }
            return;
        }
        int rgb = PocketClient.heldCase(player.getGameProfile().name());
        if (rgb == -1) return;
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
        var resolver = Minecraft.getInstance().getItemModelResolver();
        if (state.mainArm == HumanoidArm.RIGHT) {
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
