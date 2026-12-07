package flint.mod;

import java.util.UUID;
import net.minecraft.util.math.Vec3d;

/** Ambient attention is a settled gaze, not the nod animation or a fresh gesture each tick. */
final class FlintAttention {
    private static final double DEAD_ZONE_SQ=.0144;
    private UUID subject;
    private Vec3d aim;

    Vec3d update(UUID current,Vec3d next){
        if(!current.equals(subject)){
            subject=current;aim=next;
        }else if(aim.squaredDistanceTo(next)>DEAD_ZONE_SQ){
            aim=aim.lerp(next,.24);
        }
        return aim;
    }
    void clear(){subject=null;aim=null;}
}
