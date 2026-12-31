package dev.pocket.mixin;

import dev.pocket.CallLens;
import dev.pocket.PocketClient;
import dev.pocket.SelfieGeometry;
import net.minecraft.client.Camera;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GameRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** In 1.21.11 the world is rendered before the GUI is collected. Only borrow
 * a pass owned by GameRenderer.render, after picking, and restore the player's
 * camera before the HUD or any saved world thumbnail can see the borrowed pass.
 */
@Mixin(value=GameRenderer.class,priority=900)
abstract class CameraMixin {
    @Unique private boolean pocket$worldPass,pocket$ready;

    @Inject(method="render",at=@At("HEAD"))
    private void pocket$clearAbandoned(CallbackInfo ci){
        pocket$worldPass=pocket$ready=false;
        CallLens.abandon();
    }

    @Inject(method="render",at=@At(value="INVOKE",
        target="Lnet/minecraft/client/renderer/GameRenderer;renderLevel(Lnet/minecraft/client/DeltaTracker;)V"))
    private void pocket$levelEntry(CallbackInfo ci){
        pocket$worldPass=!((GameRenderer)(Object)this).isPanoramicMode();
    }

    @Inject(method="renderLevel",at=@At(value="INVOKE",
        target="Lnet/minecraft/client/renderer/GameRenderer;extractCamera(F)V"))
    private void pocket$begin(DeltaTracker delta,CallbackInfo ci){
        if(!pocket$worldPass)return;
        var renderer=(GameRenderer)(Object)this;
        var mc=Minecraft.getInstance();
        var window=mc.getWindow();
        var target=mc.getMainRenderTarget();
        if(target==null||target.width<=0||target.height<=0||
           target.width!=window.getWidth()||target.height!=window.getHeight())return;
        pocket$ready=true;
        if(PocketClient.beginCallLens()){
            boolean ok=false;
            try{
                renderer.updateCamera(delta);
                if(CallLens.abortObstructed())renderer.updateCamera(delta);
                ok=true;
            }finally{if(!ok)CallLens.abandon();}
        }
    }

    @Inject(method="renderLevel",at=@At("RETURN"))
    private void pocket$restore(DeltaTracker delta,CallbackInfo ci){
        if(!pocket$worldPass)return;
        var renderer=(GameRenderer)(Object)this;
        var cam=renderer.getMainCamera();
        if(PocketClient.releaseCallLens(cam.isDetached(),cam.entity()==Minecraft.getInstance().player)){
            boolean ok=false;
            try{renderer.updateCamera(delta);ok=true;}
            finally{if(!ok)CallLens.abandon();}
        }
    }

    // A mod can cancel renderLevel before the normal return injection.
    // Restore the view immediately and reject that incomplete frame.
    @Inject(method="render",at=@At(value="INVOKE",
        target="Lnet/minecraft/client/renderer/GameRenderer;renderLevel(Lnet/minecraft/client/DeltaTracker;)V",shift=At.Shift.AFTER))
    private void pocket$restoreFallback(DeltaTracker delta,boolean level,CallbackInfo ci){
        pocket$worldPass=false;
        if(CallLens.closeUnreleasedExtraction()){
            boolean ok=false;
            try{((GameRenderer)(Object)this).updateCamera(delta);ok=true;}
            finally{if(!ok)CallLens.abandon();}
        }
    }

    @Inject(method="tryTakeScreenshotIfNeeded",at=@At("HEAD"),cancellable=true)
    private void pocket$skipBorrowedScreenshot(CallbackInfo ci){if(CallLens.borrowedFrame())ci.cancel();}

    // After entity outlines and post-processing, before any screen or HUD work.
    @Inject(method="render",at=@At(value="INVOKE",
        target="Lnet/minecraft/client/renderer/fog/FogRenderer;endFrame()V"))
    private void pocket$Camera(CallbackInfo ci){
        if(pocket$ready||CallLens.borrowedFrame())PocketClient.worldFrame();
        pocket$ready=false;
    }

    @Inject(method="getFov",at=@At("RETURN"),cancellable=true)
    private void pocket$fov(Camera camera,float delta,boolean useSetting,CallbackInfoReturnable<Float> cir){
        if(useSetting)cir.setReturnValue(SelfieGeometry.lens(camera,cir.getReturnValue()));
    }
}
