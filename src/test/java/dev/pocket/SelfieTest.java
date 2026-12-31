package dev.pocket;

/** Numeric geometry tests: the camera closes in, and the extended arm mirrors safely. */
public final class SelfieTest {
    private static int checks;
    private static void check(boolean condition,String message){
        if(!condition)throw new AssertionError(message);
        checks++;
    }
    private static boolean close(float a,float b){return Math.abs(a-b)<0.0001f;}
    public static void main(String[] args){
        check(close(SelfieGeometry.distance(4,1),1.12f),"arm's-length camera");
        check(close(SelfieGeometry.distance(4,2),2.24f),"scaled avatar");
        check(close(SelfieGeometry.distance(.8f,1),.8f),"respect vanilla distance cap");
        check(close(SelfieGeometry.fov(30),76),"wide selfie lens");
        check(close(SelfieGeometry.fov(110),88),"avoid extreme distortion");
        var left=SelfieGeometry.arm(0,0,true);
        var right=SelfieGeometry.arm(0,0,false);
        check(left.pitch()<-1.45f&&left.pitch()>-1.62f,"nearly horizontal extended arm");
        check(close(left.pitch(),right.pitch()),"identical reach both hands");
        check(close(left.yaw(),-right.yaw())&&close(left.roll(),-right.roll()),"mirror spare arm");
        check(SelfieGeometry.arm(30,0,true).pitch()>left.pitch(),"follow pitch down");
        check(SelfieGeometry.arm(0,25,true).yaw()>left.yaw(),"follow head yaw");
        check(Float.isFinite(SelfieGeometry.arm(90,180,false).pitch()),"extreme view bounded");
        var recovered=SelfieGeometry.arm(Float.NaN,Float.POSITIVE_INFINITY,true);
        check(Float.isFinite(recovered.pitch())&&Float.isFinite(recovered.yaw()),"nonfinite camera interpolation");
        for(boolean mainRight:new boolean[]{false,true})for(boolean phoneRight:new boolean[]{false,true}){
            check(SelfieGeometry.holdingLeft(mainRight,true,phoneRight)==!phoneRight,"call pose matches chosen phone hand");
            check(SelfieGeometry.holdingLeft(mainRight,false,phoneRight)==mainRight,"Camera keeps the spare arm");
        }
        check(SelfieGeometry.canPoseHand(false,false),"Empty handset arm can extend");
        check(!SelfieGeometry.canPoseHand(true,false),"Do not repurpose a held real item");
        check(!SelfieGeometry.canPoseHand(false,true),"Do not override actual hand use");
        check(!SelfieGeometry.canPoseHand(true,true),"Preserve real item and use animation");
        check(close(SelfieGeometry.distance(4,1,true),1.28f),"FaceTime composition wider distance");
        check(close(SelfieGeometry.distance(4,2,true),2.56f),"Scaled FaceTime distance");
        check(close(SelfieGeometry.distance(.8f,1,true),.8f),"FaceTime respects distance limit");
        check(close(SelfieGeometry.distance(4,Float.NaN,true),4),"Invalid scale preserves vanilla");
        check(close(SelfieGeometry.fov(40,true),84)&&close(SelfieGeometry.fov(110,true),96),"Wider FaceTime FOV");
        for(boolean preferredRight:new boolean[]{false,true})
            for(boolean leftFree:new boolean[]{false,true})for(boolean rightFree:new boolean[]{false,true}){
                var expected=preferredRight?
                    (rightFree?SelfieGeometry.Hand.RIGHT:leftFree?SelfieGeometry.Hand.LEFT:SelfieGeometry.Hand.NONE):
                    (leftFree?SelfieGeometry.Hand.LEFT:rightFree?SelfieGeometry.Hand.RIGHT:SelfieGeometry.Hand.NONE);
                check(SelfieGeometry.resolveCallHand(preferredRight,leftFree,rightFree)==expected,
                    "Use preferred available side then alternate, or no hand");
                for(boolean mainRight:new boolean[]{false,true}){
                    check(SelfieGeometry.resolveCallHand(preferredRight,mainRight,
                            mainRight?rightFree:leftFree,mainRight?leftFree:rightFree)==expected,
                            "Resolve actual physical side independently of dominant hand");
                }
            }
        for(boolean mainRight:new boolean[]{false,true})
            for(var hand:SelfieGeometry.Hand.values()){
                check(SelfieGeometry.avatarHand(true,mainRight,hand)==hand,"Local F5 call follows resolved hand");
                check(SelfieGeometry.avatarHand(false,mainRight,hand)==
                        (mainRight?SelfieGeometry.Hand.LEFT:SelfieGeometry.Hand.RIGHT),
                        "Remote/ordinary presence keeps spare arm");
            }
        for(boolean mainMap:new boolean[]{false,true})for(boolean offEmpty:new boolean[]{false,true})
            check(SelfieGeometry.mapUsesBothHands(mainMap,offEmpty)==(mainMap&&offEmpty),
                    "Only main-hand maps with empty offhand reserve both physical hands");
        for(var anim:net.minecraft.world.item.ItemUseAnimation.values()){
            var coupled=anim==net.minecraft.world.item.ItemUseAnimation.BOW||
                    anim==net.minecraft.world.item.ItemUseAnimation.CROSSBOW;
            check(SelfieGeometry.activeCoupledUse(10,anim)==coupled,"Only actual coupled use poses reserve both hands");
            check(!SelfieGeometry.activeCoupledUse(0,anim),"Expired item use leaves normal hand handling");
        }
        for(boolean swinging:new boolean[]{false,true})for(boolean charged:new boolean[]{false,true})
            check(SelfieGeometry.idleChargedCrossbow(swinging,charged)==(!swinging&&charged),
                    "Match vanilla idle charged crossbow pose");
        for(var pose:net.minecraft.client.model.HumanoidModel.ArmPose.values()){
            var coupled=pose==net.minecraft.client.model.HumanoidModel.ArmPose.BOW_AND_ARROW||
                    pose==net.minecraft.client.model.HumanoidModel.ArmPose.CROSSBOW_CHARGE||
                    pose==net.minecraft.client.model.HumanoidModel.ArmPose.CROSSBOW_HOLD;
            check(SelfieGeometry.twoHandedPose(pose,net.minecraft.client.model.HumanoidModel.ArmPose.EMPTY)==coupled,
                    "Do not overwrite a vanilla two-handed left pose");
            check(SelfieGeometry.twoHandedPose(net.minecraft.client.model.HumanoidModel.ArmPose.EMPTY,pose)==coupled,
                    "Do not overwrite a vanilla two-handed right pose");
        }
        System.out.println("Selfie PASS  "+checks+" checks");
    }
}