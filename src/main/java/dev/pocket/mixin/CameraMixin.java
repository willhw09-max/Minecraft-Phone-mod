package dev.pocket.mixin;

import dev.pocket.CallLens;
import dev.pocket.PocketClient;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.DeltaTracker;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Extraction-scoped selfie selection and pre-GUI world color capture.
 * Active Iris shader packs are not supported by a borrowed world (their temporal
 * state and hand pass depend on the main camera); no settings are changed.
 */
@Mixin(value=GameRenderer.class,priority=900)
abstract class CameraMixin {
    @Inject(method="update",at=@At("HEAD"))
    private void pocket$clearAbandoned(DeltaTracker delta,CallbackInfo ci){CallLens.abandon();}
    @Inject(method="extract",at=@At("HEAD"))
    private void pocket$clearAbandonedExtract(DeltaTracker delta,boolean level,CallbackInfo ci){CallLens.abandon();}

    // Borrow only the level extraction, after gameplay picking and after extractWindow.
    @Inject(method="extract",at=@At(value="INVOKE",
        target="Lnet/minecraft/client/renderer/GameRenderer;extractOptions()V"))
    private void pocket$begin(DeltaTracker delta,boolean level,CallbackInfo ci){
        var renderer=(GameRenderer)(Object)this;
        var state=renderer.gameRenderState();
        var window=state.windowRenderState;
        var target=renderer.mainRenderTarget();
        // render() resizes mainRenderTarget AFTER extract. Never borrow if this frame will resize.
        if(state.shouldRenderLevel&&!window.isMinimized&&window.width>0&&window.height>0&&
                target.width==window.width&&target.height==window.height&&
                !renderer.mainCamera().isPanoramicMode()&&PocketClient.beginCallLens()){
            boolean ok=false;
            try{
                var cam=renderer.mainCamera();
                cam.update(delta);
                // A blocked lens is rejected before any level/options extraction,
                // so even this frame is ordinary gameplay and cannot transmit selfie.
                if(CallLens.abortObstructed())cam.update(delta);
                ok=true;
            }
            finally{if(!ok)CallLens.abandon();}
        }
    }
    @Inject(method="extract",at=@At(value="INVOKE",
        target="Lnet/minecraft/client/gui/Gui;extractRenderState(Lnet/minecraft/client/DeltaTracker;ZZ)V"))
    private void pocket$restore(DeltaTracker delta,boolean level,CallbackInfo ci){
        var renderer=(GameRenderer)(Object)this;
        var cam=renderer.mainCamera();
        if(PocketClient.releaseCallLens(cam.isDetached(),cam.entity()==Minecraft.getInstance().player)){
            pocket$freezeBlockPosition(renderer);
            boolean ok=false;
            try{cam.update(delta);ok=true;}
            finally{if(!ok)CallLens.abandon();}
        }
    }
    // Some mixins may return from extract earlier than the GUI hook. Never carry
    // the scoped camera getter into regular game/update code, nor publish that pass.
    @Inject(method="extract",at=@At("RETURN"))
    private void pocket$restoreFallback(DeltaTracker delta,boolean level,CallbackInfo ci){
        if(CallLens.closeUnreleasedExtraction()){
            pocket$freezeBlockPosition((GameRenderer)(Object)this);
            boolean ok=false;
            try{((GameRenderer)(Object)this).mainCamera().update(delta);ok=true;}
            finally{if(!ok)CallLens.abandon();}
        }
    }
    // 26.3 Camera.extractRenderState stores its MutableBlockPos by reference.
    // Keep the captured block position with the extracted selfie when the live
    // Camera.update below restores the gameplay view.
    @org.spongepowered.asm.mixin.Unique
    private static void pocket$freezeBlockPosition(GameRenderer renderer){
        var state=renderer.gameRenderState().levelRenderState.cameraRenderState;
        if(state.blockPos!=null)state.blockPos=state.blockPos.immutable();
    }

    @Inject(method="render",at=@At("HEAD"))
    private void pocket$checkLevel(CallbackInfo ci){
        if(!((GameRenderer)(Object)this).gameRenderState().shouldRenderLevel)CallLens.cancelLevel();
    }
    // The auto-world screenshot is generated before the world restore; do not
    // let a borrowed selfie become the Minecraft world's thumbnail.
    @Inject(method="tryTakeScreenshotIfNeeded",at=@At("HEAD"),cancellable=true)
    private void pocket$skipBorrowedScreenshot(CallbackInfo ci){if(CallLens.borrowedFrame())ci.cancel();}

    // Capture the final clean world color (after world post-effects, before GUI).
    @Inject(method="render",at=@At(value="INVOKE",
        target="Lnet/minecraft/client/gui/render/GuiRenderer;render()V",shift=At.Shift.BEFORE))
    private void pocket$Camera(CallbackInfo ci){
        var renderer=(GameRenderer)(Object)this;
        if(renderer.gameRenderState().shouldRenderLevel||CallLens.borrowedFrame())PocketClient.worldFrame();
    }
}
