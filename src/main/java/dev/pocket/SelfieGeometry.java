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
    private static float rad(float degrees){return (float)Math.toRadians(degrees);}
    /** Extend the spare arm toward the lens and track the head, mirrored for either dominant hand. */
    public static Arm arm(float headPitch,float headYaw,boolean left){
        float side=left?1f:-1f;
        return new Arm(rad(-88f+Math.clamp(headPitch,-35f,52f)),
                       rad(Math.clamp(headYaw,-42f,42f)-side*10f),
                       rad(side*5f));
    }
}