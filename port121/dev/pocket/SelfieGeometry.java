package dev.pocket;

/** The virtual camera is close to the hand, not several blocks behind/in front of the avatar. */
public final class SelfieGeometry {
    private SelfieGeometry(){}
    public record Arm(float pitch,float yaw,float roll){}
    public static float distance(float vanilla,float scale){
        return Math.min(vanilla,Math.max(.42f,1.35f*scale));
    }
    public static float fov(float vanilla){
        return Math.clamp(vanilla,76f,88f);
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
        if(PocketClient.selfieActiveFor(entity.getId()))degrees=fov(degrees);
        return p.page.equals("Camera")&&p.zoom==0?ultrawide(degrees):degrees;
    }
    private static float rad(float degrees){return (float)Math.toRadians(degrees);}
    /** Extend the spare arm toward the lens and track the head, mirrored for either dominant hand. */
    public static Arm arm(float headPitch,float headYaw,boolean left){
        float side=left?1f:-1f;
        return new Arm(rad(-88f+Math.clamp(headPitch,-35f,52f)),
                       rad(Math.clamp(headYaw,-42f,42f)-side*10f),
                       rad(side*5f));
    }
}