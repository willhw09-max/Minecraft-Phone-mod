package dev.pocket.mixin;

import dev.pocket.PocketClient;
import dev.pocket.CallLens;
import net.minecraft.client.Minecraft;
import com.mojang.blaze3d.vertex.PoseStack;
import org.spongepowered.asm.mixin.Unique;
import net.minecraft.client.renderer.GameRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import dev.pocket.SelfieGeometry;
import net.minecraft.client.Camera;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value=GameRenderer.class,priority=900)
abstract class CameraMixin {
    @Unique private boolean pocket$ordinary;
    @Inject(method="render",at=@At("HEAD"))
    private void pocket$clearAbandoned(CallbackInfo ci){
        pocket$ordinary=false;
        CallLens.abandon();
    }
    // Exclude panorama captures and renderLevel calls made outside the main display loop.
    @Inject(method="render",at=@At(value="INVOKE",
        target="Lnet/minecraft/client/renderer/GameRenderer;renderLevel(FJLcom/mojang/blaze3d/vertex/PoseStack;)V"))
    private void pocket$arm(CallbackInfo ci){pocket$ordinary=true;}
    @Unique private void pocket$setup(float partial){
        Minecraft mc=Minecraft.getInstance();
        if(mc.level==null||mc.getCameraEntity()==null)return;
        var type=mc.options.getCameraType();
        mc.gameRenderer.getMainCamera().setup(mc.level,mc.getCameraEntity(),!type.isFirstPerson(),type.isMirrored(),partial);
    }
    @Inject(method="renderLevel",at=@At(value="INVOKE",
        target="Lnet/minecraft/client/renderer/GameRenderer;pick(F)V",shift=At.Shift.AFTER))
    private void pocket$begin(float delta,long time,PoseStack poses,CallbackInfo ci){
        if(!pocket$ordinary||((GameRenderer)(Object)this).isPanoramicMode())return;
        if(PocketClient.beginCallLens()){
            // Trace before the FOV calculation so a blocked lens keeps the normal projection.
            pocket$setup(delta);
            if(CallLens.abortObstructed())pocket$setup(delta);
        }
    }
    @Inject(method="renderLevel",at=@At("RETURN"))
    private void pocket$restore(float delta,long time,PoseStack poses,CallbackInfo ci){
        if(!CallLens.borrowedFrame())return;
        Minecraft mc=Minecraft.getInstance();
        var camera=mc.gameRenderer.getMainCamera();
        if(PocketClient.releaseCallLens(camera.isDetached(),camera.getEntity()==mc.player))pocket$setup(delta);
    }
    @Inject(method="tryTakeScreenshotIfNeeded",at=@At("HEAD"),cancellable=true)
    private void pocket$skipBorrowedScreenshot(CallbackInfo ci){if(CallLens.borrowedFrame())ci.cancel();}
    // After world post-processing and before overlays, even when F1 skips Gui.render.
    @Inject(method="render",at=@At(value="INVOKE",
        target="Lcom/mojang/blaze3d/pipeline/RenderTarget;bindWrite(Z)V",shift=At.Shift.AFTER))
    private void pocket$Camera(float delta,long time,boolean level,CallbackInfo ci){
        if(pocket$ordinary&&level){
            if(CallLens.closeUnreleasedExtraction())pocket$setup(delta);
            PocketClient.worldFrame();
        }
        pocket$ordinary=false;
    }
    @Inject(method="getFov",at=@At("RETURN"),cancellable=true)
    private void pocket$fov(Camera camera,float delta,boolean useSetting,CallbackInfoReturnable<Double> cir){
        if(useSetting)cir.setReturnValue((double)SelfieGeometry.lens(camera,cir.getReturnValue().floatValue()));
    }
}
