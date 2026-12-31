package dev.pocket;

import net.minecraft.client.CameraType;

/** Own an explicit phone camera while preserving the gameplay camera and manual F5 overrides. */
final class CameraRig {
    private CameraType original,owned;
    record Change(CameraType type,boolean overridden) {}
    Change update(CameraType current,CameraType desired){
        if(desired==null){
            CameraType result=owned!=null&&current==owned?original:current;
            original=owned=null;
            return new Change(result,false);
        }
        if(owned==null){
            original=current;owned=desired;
            return new Change(desired,false);
        }
        if(current!=owned){
            // The player manually selected another F5 view. Relinquish control rather than fight it.
            original=owned=null;
            return new Change(current,true);
        }
        owned=desired;
        return new Change(desired,false);
    }
    boolean ready(CameraType current,CameraType desired){return desired==null||owned==desired&&current==desired;}
    static CameraType desired(Phone p){
        // FaceTime's front portrait is independent. Rear captures the player's current view.
        if(p.callGameVideo())return null;
        if(p.page.equals("Camera")&&p.selfie)return CameraType.THIRD_PERSON_FRONT;
        return null;
    }
}
