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
        check(close(SelfieGeometry.distance(4,1),1.35f),"arm's-length camera");
        check(close(SelfieGeometry.distance(4,2),2.70f),"scaled avatar");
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
        System.out.println("Selfie PASS  "+checks+" checks");
    }
}