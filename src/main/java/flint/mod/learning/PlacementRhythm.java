package flint.mod.learning;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;

/**
 * Finds the rhythm in a player's last placements: a group of 1-8 blocks that repeats with a constant step.
 * Pure arithmetic over at most {@link #MEMORY} remembered steps; it never looks at the world.
 */
public final class PlacementRhythm<K> {
    public static final int MAX_PERIOD=8, MEMORY=2*MAX_PERIOD+2, MAX_STRIDE=8;
    public record Step<K>(int x,int y,int z,K kind){}
    /** The last complete group and the offset to the next one. */
    public record Found<K>(List<Step<K>> group,int dx,int dy,int dz){
        /** The i-th block after the player's last one, starting at zero. */
        public Step<K> next(int i){
            var from=group.get(i%group.size());
            int turns=i/group.size()+1;
            return new Step<>(from.x+dx*turns,from.y+dy*turns,from.z+dz*turns,from.kind);
        }
    }
    private final ArrayDeque<Step<K>> steps=new ArrayDeque<>();

    public void clear(){steps.clear();}

    /** Remembers one placement and returns the shortest rhythm the latest ones follow, or null. */
    public Found<K> add(Step<K> step){
        steps.addLast(step);
        if(steps.size()>MEMORY)steps.removeFirst();
        var all=new ArrayList<>(steps);
        for(int period=1;period<=MAX_PERIOD;period++){
            var found=repeat(all,period);
            if(found!=null)return found;
        }
        return null;
    }
    /** Short groups need more repetitions before they count as intent. */
    static int required(int period){return period==1?4:period==2?6:2*period+2;}

    private static <K> Found<K> repeat(List<Step<K>> all,int period){
        int size=all.size(),need=required(period);
        if(size<need)return null;
        var last=all.get(size-1);
        var before=all.get(size-1-period);
        int dx=last.x-before.x,dy=last.y-before.y,dz=last.z-before.z;
        // A plain pillar is not continued: its height is a decision, not a rhythm.
        if(dx==0&&dz==0||Math.max(Math.abs(dx),Math.max(Math.abs(dy),Math.abs(dz)))>MAX_STRIDE)return null;
        for(int i=size-need+period;i<size;i++){
            var a=all.get(i-period);
            var b=all.get(i);
            if(b.x-a.x!=dx||b.y-a.y!=dy||b.z-a.z!=dz||!a.kind.equals(b.kind))return null;
        }
        return new Found<>(List.copyOf(all.subList(size-period,size)),dx,dy,dz);
    }
}
