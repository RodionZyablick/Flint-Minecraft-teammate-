package flint.mod;

import flint.mod.learning.PlacementRhythm;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.block.FallingBlock;
import net.minecraft.block.enums.SlabType;
import net.minecraft.entity.EquipmentSlot;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.fluid.Fluids;
import net.minecraft.item.BlockItem;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundCategory;
import net.minecraft.state.property.Properties;
import net.minecraft.state.property.Property;
import net.minecraft.text.Text;
import net.minecraft.util.Hand;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.GameRules;

/** Watches the owner build, recognizes a repeating pattern and, after a nod, carries on with the same blocks. */
final class FlintRhythm {
    private static final int PAUSE=26, ASK_TICKS=200, FORGET=400;
    private static final double REACH_SQ=20.25, OWNER_RANGE_SQ=400;
    /** What makes two placements "the same": the block and how it was turned, not its connections. */
    private record Kind(Block block,String turned){}
    private record Cell(BlockPos pos,BlockState state){}
    private final FlintEntity flint;
    private final PlacementRhythm<Kind> memory=new PlacementRhythm<>();
    private final HashMap<Kind,BlockState> looks=new HashMap<>();
    private PlacementRhythm.Found<Kind> found;
    private ServerWorld where;
    private BlockPos lastPlaced;
    private long lastAt,askUntil,nextGhost;
    private int offset;
    private boolean again;
    private List<Cell> plan=List.of();
    // Work in progress
    private boolean working;
    private int done,detours;
    private long nextBlock,walkUntil,waitUntil,nextHint;

    FlintRhythm(FlintEntity flint){this.flint=flint;}
    boolean active(){return working;}
    boolean asking(){return !working&&!plan.isEmpty();}

    /** Called for every successful placement by a player; does nothing unless their Flint is around. */
    static void placed(ServerWorld w,PlayerEntity owner,BlockPos pos){
        if(!FlintConstruction.local(w)||owner.isSpectator())return;
        for(var f:w.getEntitiesByClass(FlintEntity.class,owner.getBoundingBox().expand(16),f->f.isAlive()&&f.isOwner(owner)))
            f.rhythm().watch(w,pos.toImmutable());
    }
    private void watch(ServerWorld w,BlockPos pos){
        if(working)return;
        long now=w.getTime();
        if(w!=where||now-lastAt>FORGET||pos.equals(lastPlaced))forget();
        where=w;lastAt=now;lastPlaced=pos;plan=List.of();offset=0;again=false;
        var state=w.getBlockState(pos);
        if(!copyable(w,pos,state)){forget();return;}
        var kind=new Kind(state.getBlock(),turned(state));
        looks.put(kind,state);
        found=memory.add(new PlacementRhythm.Step<>(pos.getX(),pos.getY(),pos.getZ(),kind));
    }
    private void forget(){
        memory.clear();looks.clear();found=null;plan=List.of();offset=0;again=false;lastPlaced=null;
    }
    private static String turned(BlockState state){
        var text=new StringBuilder();
        for(Property<?> p:List.<Property<?>>of(Properties.HORIZONTAL_FACING,Properties.FACING,Properties.AXIS,Properties.BLOCK_HALF,Properties.SLAB_TYPE))
            if(state.contains(p))text.append(p.getName()).append(state.get(p)).append(' ');
        return text.toString();
    }
    /** Ordinary single blocks only: no containers, doors, beds, falling blocks or double slabs. */
    private static boolean copyable(ServerWorld w,BlockPos pos,BlockState state){
        return !state.isAir()&&!state.hasBlockEntity()&&!(state.getBlock() instanceof FallingBlock)&&!state.isOf(Blocks.TNT)
            &&state.getBlock().asItem() instanceof BlockItem&&state.getHardness(w,pos)>=0
            &&!state.contains(Properties.DOUBLE_BLOCK_HALF)&&!state.contains(Properties.BED_PART)
            &&!(state.contains(Properties.SLAB_TYPE)&&state.get(Properties.SLAB_TYPE)==SlabType.DOUBLE);
    }
    private int limit(){
        int xp=flint.builderXp();
        return xp>=12?32:xp>=7?24:xp>=3?16:8;
    }
    private static boolean permitted(ServerWorld w,PlayerEntity p,BlockPos pos){
        return !w.isOutOfHeightLimit(pos)&&w.isChunkLoaded(pos)&&w.getWorldBorder().contains(pos)&&w.canPlayerModifyAt(p,pos)
            &&p.getAbilities().allowModifyWorld&&w.getGameRules().getBoolean(GameRules.DO_MOB_GRIEFING);
    }
    private static boolean free(ServerWorld w,BlockPos pos){
        var state=w.getBlockState(pos);
        var fluid=state.getFluidState();
        return Compat.replaceable(state)&&!state.isOf(Blocks.FIRE)&&!state.isOf(Blocks.SOUL_FIRE)
            &&(fluid.isEmpty()||fluid.getFluid()==Fluids.WATER||fluid.getFluid()==Fluids.FLOWING_WATER);
    }
    private static BlockState fitted(ServerWorld w,BlockPos pos,BlockState like){
        var state=like;
        if(state.contains(Properties.WATERLOGGED))state=state.with(Properties.WATERLOGGED,w.getFluidState(pos).getFluid()==Fluids.WATER);
        return Block.postProcessState(state,w,pos);
    }
    private int carried(PlayerEntity p,Item item){
        int total=flint.bag().count(item);
        for(int i=0;i<p.getInventory().size();i++){
            var s=p.getInventory().getStack(i);
            if(s.isOf(item)&&FlintBag.plain(s))total+=s.getCount();
        }
        return total;
    }
    private boolean spend(PlayerEntity p,Item item){
        if(p.isCreative()||flint.bag().spend(item))return true;
        for(int i=0;i<p.getInventory().size();i++){
            var s=p.getInventory().getStack(i);
            if(s.isOf(item)&&FlintBag.plain(s)){s.decrement(1);p.getInventory().markDirty();return true;}
        }
        return false;
    }
    /** The next cells up to the first obstacle, missing support or missing material. */
    private List<Cell> draw(ServerWorld w,PlayerEntity p,boolean[] poor){
        var cells=new ArrayList<Cell>();
        Set<BlockPos> planned=new HashSet<>();
        var used=new HashMap<Item,Integer>();
        for(int i=0;i<limit();i++){
            var step=found.next(offset+i);
            var pos=new BlockPos(step.x(),step.y(),step.z());
            var look=looks.get(step.kind());
            if(look==null||!permitted(w,p,pos)||!free(w,pos))break;
            boolean held=false;
            for(var d:Direction.values()){
                var side=pos.offset(d);
                if(planned.contains(side)||!Compat.replaceable(w.getBlockState(side))){held=true;break;}
            }
            // A torch may stand on a block planned right before it, which does not exist yet.
            if(!held||!planned.contains(pos.down())&&!look.canPlaceAt(w,pos))break;
            var item=look.getBlock().asItem();
            if(!p.isCreative()&&used.merge(item,1,Integer::sum)>carried(p,item)){poor[0]=true;break;}
            planned.add(pos);
            cells.add(new Cell(pos,look));
        }
        return cells;
    }

    /** Offers to continue once the owner pauses. The caller checks that Flint has nothing else to do. */
    void consider(ServerWorld w,PlayerEntity p,boolean available){
        if(found==null||working)return;
        long now=w.getTime();
        if(w!=where||now-lastAt>FORGET||flint.squaredDistanceTo(p)>OWNER_RANGE_SQ){forget();return;}
        if(!plan.isEmpty()){
            if(now>=askUntil||!available)forget();
            else if(now>=nextGhost){nextGhost=now+20;ghosts(w);}
            return;
        }
        if(!available||now-lastAt<PAUSE||flint.squaredDistanceTo(p)>144)return;
        var poor=new boolean[1];
        plan=draw(w,p,poor);
        if(plan.isEmpty()){
            if(poor[0])flint.homeLine(p,"flint.rhythm.no_blocks");
            forget();return;
        }
        askUntil=now+ASK_TICKS;nextGhost=now;
        flint.feel(FlintMind.Eye.THINK,60);
        flint.homeLine(p,Text.translatable(again?"flint.rhythm.more":"flint.rhythm.offer",plan.size()));
        flint.ask(FlintEntity.Question.RHYTHM,ASK_TICKS);
    }
    private void ghosts(ServerWorld w){
        for(var c:plan)w.spawnParticles(ParticleTypes.END_ROD,c.pos.getX()+.5,c.pos.getY()+.5,c.pos.getZ()+.5,1,.12,.12,.12,0);
    }
    void decline(PlayerEntity p){
        if(!asking())return;
        forget();flint.homeLine(p,"flint.rhythm.no");
    }
    void accept(ServerWorld w,PlayerEntity p){
        if(!asking())return;
        flint.prepareGather();
        working=true;done=0;detours=0;waitUntil=0;walkUntil=0;nextBlock=w.getTime()+8;
        flint.feel(FlintMind.Eye.STAR,40);
        flint.homeLine(p,"flint.rhythm.start");
    }
    void stop(PlayerEntity p,String line){
        boolean was=working;
        working=false;forget();
        if(was){
            flint.getNavigation().stop();
            flint.equipStack(EquipmentSlot.MAINHAND,ItemStack.EMPTY);
        }
        if(p!=null&&line!=null)flint.homeLine(p,line);
    }
    private boolean blocks(BlockPos feet){
        for(int i=done;i<plan.size();i++){
            var pos=plan.get(i).pos;
            if(pos.equals(feet)||pos.equals(feet.up()))return true;
        }
        return false;
    }
    private boolean walk(ServerWorld w,BlockPos target){
        var eye=flint.getStandingEyeHeight();
        var spots=new ArrayList<BlockPos>();
        for(int y=-3;y<=2;y++)for(int x=-3;x<=3;x++)for(int z=-3;z<=3;z++){
            var feet=target.add(x,y,z);
            if(x==0&&z==0&&(y==0||y==-1)||feet.equals(flint.getBlockPos())
                ||Vec3d.ofBottomCenter(feet).add(0,eye,0).squaredDistanceTo(Vec3d.ofCenter(target))>14
                ||blocks(feet)||!FlintCover.footing(w,feet))continue;
            spots.add(feet);
        }
        spots.sort(Comparator.comparingDouble(s->s.getSquaredDistance(flint.getPos())));
        for(int i=0;i<Math.min(5,spots.size());i++){
            var path=flint.getNavigation().findPathTo(spots.get(i),0);
            if(path!=null&&path.reachesTarget()&&path.getLength()<=32&&flint.getNavigation().startMovingAlong(path,1.15))return true;
        }
        return false;
    }
    void tick(ServerWorld w,PlayerEntity p){
        long now=w.getTime();
        if(p==null||!p.isAlive()||p.isSpectator()||p.getWorld()!=w||w!=where||!FlintConstruction.local(w)){stop(null,null);return;}
        if(flint.squaredDistanceTo(p)>OWNER_RANGE_SQ||flint.hurtTime>0){stop(p,"flint.rhythm.stopped");return;}
        if(done>=plan.size()){finish(w,p);return;}
        var cell=plan.get(done);
        var center=Vec3d.ofCenter(cell.pos);
        flint.getLookControl().lookAt(center.x,center.y,center.z,40,40);
        if(now<nextBlock)return;
        if(!permitted(w,p,cell.pos)||!free(w,cell.pos)){stop(p,"flint.rhythm.stopped");return;}
        boolean inWay=flint.getBoundingBox().intersects(new Box(cell.pos));
        if(inWay||flint.getEyePos().squaredDistanceTo(center)>REACH_SQ){
            if(now<walkUntil&&!flint.getNavigation().isIdle())return;
            if(++detours>4||!walk(w,cell.pos)){stop(p,"flint.rhythm.unreachable");return;}
            walkUntil=now+100;nextBlock=now+2;
            return;
        }
        if(!w.getOtherEntities(null,new Box(cell.pos),e->e instanceof LivingEntity&&e.isAlive()&&!e.isSpectator()).isEmpty()){
            if(waitUntil==0)waitUntil=now+160;
            if(now>=waitUntil)stop(p,"flint.rhythm.stopped");
            else if(now>=nextHint){nextHint=now+70;flint.homeLine(p,"flint.build.step_aside");}
            return;
        }
        waitUntil=0;
        var state=fitted(w,cell.pos,cell.state);
        if(state.isAir()||!state.canPlaceAt(w,cell.pos)){stop(p,"flint.rhythm.stopped");return;}
        var item=cell.state.getBlock().asItem();
        if(!p.isCreative()&&carried(p,item)<1){stop(p,"flint.rhythm.no_blocks");return;}
        if(!w.setBlockState(cell.pos,state,Block.NOTIFY_ALL)){stop(p,"flint.rhythm.stopped");return;}
        spend(p,item);
        var sound=state.getSoundGroup();
        w.playSound(null,cell.pos,sound.getPlaceSound(),SoundCategory.BLOCKS,(sound.getVolume()+1)/2,sound.getPitch()*.8f);
        if(!flint.getMainHandStack().isOf(item))flint.equipStack(EquipmentSlot.MAINHAND,new ItemStack(item));
        flint.swingHand(Hand.MAIN_HAND);
        done++;detours=0;
        nextBlock=now+(flint.builderXp()>=7?5:8);
    }
    private void finish(ServerWorld w,PlayerEntity p){
        int count=plan.size();
        var last=plan.get(count-1).pos;
        working=false;plan=List.of();offset+=count;again=true;lastAt=w.getTime();
        flint.getNavigation().stop();
        flint.equipStack(EquipmentSlot.MAINHAND,ItemStack.EMPTY);
        flint.heart().countBlocks(count);
        flint.feel(FlintMind.Eye.JOY,60);
        flint.homeLine(p,Text.translatable("flint.rhythm.done",count));
        if(count>=6)flint.professions().rhythm(flint,w,p,last);
    }
}
