package dev.pocket.mixin;

import dev.pocket.PocketClient;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(net.minecraft.client.gui.Gui.class)
abstract class GuiMixin {
    @Inject(method="render",at=@At("HEAD"),cancellable=true)
    private void pocket$focused(CallbackInfo ci){if(PocketClient.focusing()){PocketClient.draw();ci.cancel();}}
    @Inject(method="render",at=@At("TAIL"))
    private void pocket$Gui(CallbackInfo ci){PocketClient.draw();}
}
