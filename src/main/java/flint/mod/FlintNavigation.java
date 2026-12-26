package flint.mod;

import net.minecraft.entity.ai.pathing.MobNavigation;
import net.minecraft.entity.ai.pathing.Path;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;

/** Ordinary walking that remembers for half a second which places could not be reached, instead of searching again. */
final class FlintNavigation extends MobNavigation {
    private static final int REMEMBER=10, SIZE=8;
    private record Miss(BlockPos from,BlockPos to,int distance,long until){}
    private final Miss[] misses=new Miss[SIZE];
    private int next;
    FlintNavigation(FlintEntity flint,World world){super(flint,world);}

    @Override public Path findPathTo(BlockPos target,int distance){
        long now=world.getTime();
        var from=entity.getBlockPos();
        for(var miss:misses)
            if(miss!=null&&now<miss.until&&miss.distance==distance&&miss.from.equals(from)&&miss.to.equals(target))return null;
        //#if SMOKE
        FlintStress.path();
        //#endif
        var path=super.findPathTo(target,distance);
        if(path==null||!path.reachesTarget()){
            misses[next]=new Miss(from.toImmutable(),target.toImmutable(),distance,now+REMEMBER);
            next=(next+1)%SIZE;
        }
        return path;
    }
    /** Vanilla keeps an old finished path over the same blocks and then refuses to move. */
    @Override public boolean startMovingAlong(Path path,double speed){
        if(isIdle())stop();
        return super.startMovingAlong(path,speed);
    }
}
