package dev.pocket;

import net.minecraft.client.model.HumanoidModel;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.item.CrossbowItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemUseAnimation;
import net.minecraft.world.item.Items;

/** The virtual camera is close to the hand, not several blocks behind/in front of the avatar. */
public final class SelfieGeometry {
    private SelfieGeometry(){}
    public record Arm(float pitch,float yaw,float roll){}
    public static float distance(float vanilla,float scale){
        return distance(vanilla,scale,false);
    }
    public static float distance(float vanilla,float scale,boolean faceTime){
        if(!Float.isFinite(scale)||scale<=0)return vanilla;
        // A little more room for the portrait crop to show shoulders and the reaching hand.
        // Camera#getMaxZoom still clips this requested distance against actual block collision.
        return Math.min(vanilla,Math.max(.42f,(faceTime?1.28f:1.12f)*scale));
    }
    public static float activeDistance(float vanilla,float scale){
        return distance(vanilla,scale,CallLens.requested(PocketClient.phone));
    }
    public static float fov(float vanilla){return fov(vanilla,false);}
    public static float fov(float vanilla,boolean faceTime){
        return faceTime?Math.clamp(vanilla,84f,96f):Math.clamp(vanilla,76f,88f);
    }
    /** A half focal length doubles the tangent of the half-angle. Do not double the angle itself. */
    static float ultrawide(float degrees){
        if(!Float.isFinite(degrees)||degrees<=0||degrees>=140)return degrees;
        return (float)Math.min(140,Math.toDegrees(2*Math.atan(2*Math.tan(Math.toRadians(degrees)*.5))));
    }
    /** Modifies only the current main camera projection. Never writes the player's FOV option. */
    public static float lens(net.minecraft.client.Camera camera,float degrees){
        Phone p=PocketClient.phone;
        if(p==null||!PocketClient.visible)return degrees;
        var entity=camera.entity();
        if(entity==null)return degrees;
        var mc=net.minecraft.client.Minecraft.getInstance();
        if(mc.gameRenderer==null||camera!=mc.gameRenderer.getMainCamera()||entity!=mc.player||
            mc.getCameraEntity()!=entity||mc.player.isSpectator()||!PocketClient.captureAllowed(mc))return degrees;
        if(PocketClient.selfieLensFor(entity.getId()))degrees=fov(degrees,CallLens.requested(p));
        return p.page.equals("Camera")&&p.zoom==0?ultrawide(degrees):degrees;
    }
    /**
     * FaceTime's hand choice matches the lowered handset preference. The independent
     * Camera app keeps its existing spare-arm pose and is not changed by this preference.
     */
    public static boolean holdingLeft(boolean mainRight,boolean inCall,boolean phoneRight){
        return inCall?!phoneRight:mainRight;
    }
    public enum Hand {LEFT,RIGHT,NONE}
    /** Sweep the lens on a short arc about the eyes. At 1.28 blocks the offset is
     * 0.22 blocks, close to the arm's center. Vanilla traces this same angled ray. */
    static float handYaw(float mirroredViewYaw,Hand hand){
        return switch(hand){
            case LEFT->mirroredViewYaw-10f;
            case RIGHT->mirroredViewYaw+10f;
            case NONE->mirroredViewYaw;
        };
    }
    public static float selfieHandYaw(net.minecraft.client.Camera camera,float vanilla){
        if(!CallLens.lens()||!CallLens.requested(PocketClient.phone))return vanilla;
        var mc=net.minecraft.client.Minecraft.getInstance();
        if(mc.gameRenderer==null||mc.gameRenderer.getMainCamera()!=camera||mc.player==null||
                camera.entity()!=mc.player||mc.getCameraEntity()!=mc.player||!PocketClient.selfieLensFor(mc.player.getId()))
            return vanilla;
        return handYaw(vanilla,callHand(mc));
    }
    /** One physical hand policy for lowered handset geometry and its real avatar selfie. */
    public static Hand resolveCallHand(boolean preferredRight,boolean leftFree,boolean rightFree){
        if(preferredRight)return rightFree?Hand.RIGHT:leftFree?Hand.LEFT:Hand.NONE;
        return leftFree?Hand.LEFT:rightFree?Hand.RIGHT:Hand.NONE;
    }
    /** Map actual free main/offhand slots onto physical sides without changing inventory/preferences. */
    public static Hand resolveCallHand(boolean preferredRight,boolean mainRight,boolean mainFree,boolean offFree){
        return resolveCallHand(preferredRight,mainRight?offFree:mainFree,mainRight?mainFree:offFree);
    }
    /** Vanilla displays a filled map in both hands when it is held in main and the offhand is empty. */
    static boolean mapUsesBothHands(boolean mainHasMapId,boolean offhandEmpty){
        return mainHasMapId&&offhandEmpty;
    }
    /** Match the coupled item-use poses in the 1.21.11 AvatarRenderer. */
    static boolean activeCoupledUse(int remainingTicks,ItemUseAnimation animation){
        return remainingTicks>0&&(animation==ItemUseAnimation.BOW||animation==ItemUseAnimation.CROSSBOW);
    }
    static boolean idleChargedCrossbow(boolean swinging,boolean charged){
        return !swinging&&charged;
    }
    private static boolean chargedCrossbow(ItemStack stack){
        return stack.is(Items.CROSSBOW)&&CrossbowItem.isCharged(stack);
    }
    /** Extracted vanilla arm poses can move both arms even when the other inventory slot is empty. */
    public static boolean twoHandedPose(HumanoidModel.ArmPose left,HumanoidModel.ArmPose right){
        return (left!=null&&left.isTwoHanded())||(right!=null&&right.isTwoHanded());
    }
    public static Hand callHand(net.minecraft.client.Minecraft mc){
        Phone p=PocketClient.phone;
        if(p==null||mc==null||mc.player==null||mc.player.isInvisible()||mc.player.isSpectator())return Hand.NONE;
        var player=mc.player;
        var used=player.isUsingItem()?player.getUsedItemHand():null;
        var main=player.getMainHandItem();
        var off=player.getOffhandItem();
        if(mapUsesBothHands(main.has(DataComponents.MAP_ID),off.isEmpty())||
                (used!=null&&activeCoupledUse(player.getUseItemRemainingTicks(),player.getItemInHand(used).getUseAnimation()))||
                idleChargedCrossbow(player.swinging,chargedCrossbow(main)||chargedCrossbow(off)))
            return Hand.NONE;
        boolean mainFree=canPoseHand(!main.isEmpty(),used==net.minecraft.world.InteractionHand.MAIN_HAND);
        boolean offFree=canPoseHand(!off.isEmpty(),used==net.minecraft.world.InteractionHand.OFF_HAND);
        return resolveCallHand(p.album.yes("right"),
                player.getMainArm()==net.minecraft.world.entity.HumanoidArm.RIGHT,mainFree,offFree);
    }
    /**
     * The local avatar shares the handset's actual free side across apps.
     * Ordinary Camera keeps its own selfie pose. Remote presence advertises a
     * case color, so use the spare hand unless a held item requires the other.
     */
    public static Hand avatarHand(boolean localHandset,boolean mainRight,Hand resolved){
        return localHandset?resolved:mainRight?Hand.LEFT:Hand.RIGHT;
    }
    public static Hand avatarHand(net.minecraft.client.Minecraft mc,boolean localAvatar,boolean mainRight){
        Phone p=PocketClient.phone;
        boolean localHandset=localAvatar&&p!=null&&!(p.page.equals("Camera")&&p.captureFront());
        return avatarHand(localHandset,mainRight,localHandset?callHand(mc):Hand.NONE);
    }
    /** Photo Camera keeps its traditional spare arm; only FaceTime resolves alternate free hand. */
    public static Hand poseHand(boolean mainRight){
        Phone p=PocketClient.phone;
        return p!=null&&p.callGameVideo()?callHand(net.minecraft.client.Minecraft.getInstance())
                :mainRight?Hand.LEFT:Hand.RIGHT;
    }
    /** A genuine item is never erased or posed as if it were the virtual phone. */
    public static boolean canPoseHand(boolean occupied,boolean usingChosenHand){
        return !occupied&&!usingChosenHand;
    }
    private static float rad(float degrees){return (float)Math.toRadians(degrees);}
    /** Extend the selected arm toward the lens and track the head, mirrored for either physical hand. */
    public static Arm arm(float headPitch,float headYaw,boolean left){
        float side=left?1f:-1f;
        // Invalid interpolation (e.g., unavailable camera state) must not poison the model.
        if(!Float.isFinite(headPitch))headPitch=0;
        if(!Float.isFinite(headYaw))headYaw=0;
        return new Arm(rad(-88f+Math.clamp(headPitch,-35f,52f)),
                       rad(Math.clamp(headYaw,-68f,68f)+side*5f),
                       rad(side*5f));
    }
}
