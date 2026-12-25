package flint.mod;

import java.util.List;
import net.minecraft.util.math.BlockPos;

/** The last half step to a good place, where the game already counts the path as walked. */
final class FlintStep {
    private static final int TICKS=20, MOST=3;
    private final FlintEntity flint;
    private BlockPos spot;
    private int left,taken;
    FlintStep(FlintEntity flint){this.flint=flint;}

    void reset(){spot=null;left=0;taken=0;}
    /** Starts a step to the middle of the first of these places that is close enough. */
    boolean start(List<BlockPos> spots){
        if(taken>=MOST)return false;
        for(var p:spots){
            if(p.getY()!=flint.getBlockY()||Math.abs(flint.getX()-p.getX()-.5)>.8||Math.abs(flint.getZ()-p.getZ()-.5)>.8)continue;
            taken++;spot=p.toImmutable();left=TICKS;
            flint.getNavigation().stop();
            return tick();
        }
        return false;
    }
    /** True while the step goes on; the move control forgets its goal after every tick. */
    boolean tick(){
        if(spot==null||left--<=0||flint.squaredDistanceTo(spot.getX()+.5,spot.getY(),spot.getZ()+.5)<.01){spot=null;return false;}
        flint.getMoveControl().moveTo(spot.getX()+.5,spot.getY(),spot.getZ()+.5,.9);
        return true;
    }
}
