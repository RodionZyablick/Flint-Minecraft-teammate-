package flint.mod;

import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.block.CropBlock;
import net.minecraft.entity.ai.pathing.Path;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.entity.ItemEntity;
import net.minecraft.util.math.Box;
import java.util.HashSet;
import java.util.UUID;
import net.minecraft.item.Items;
import net.minecraft.item.ItemStack;
import net.minecraft.registry.tag.BlockTags;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.text.Text;
import net.minecraft.util.ActionResult;
import net.minecraft.util.Hand;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.hit.HitResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.GameRules;
import net.minecraft.world.RaycastContext;
import net.minecraft.world.World;

import java.util.Comparator;

final class FlintGather {
    private int detours;
    private static final double REACH_SQ=6.25, TRUNK_REACH_SQ=12.25;
    private final FlintEntity flint;
    private BlockPos target;
    private BlockState expected;
    private long expires,nextPath,pickUntil;
    private int work;
    private BlockPos wheatBed;
    private net.minecraft.util.Identifier wheatWorld;
    private boolean autoWheat;
    private long nextWheatCheck,nextCoalLook,nextCoalRemark;
    private BlockPos lastCoalOffered;
    private net.minecraft.util.Identifier lastCoalWorld;
    private boolean wasSitting,farming,coal;
    private int toolSlot=-1;
    private ItemStack coalTool=ItemStack.EMPTY;
    /** One request covers the connected vein, but never more than this many blocks; a trained miner takes far more. */
    static final int MAX_VEIN=12, UNTRAINED_VEIN=4;
    private int veinLimit(){return flint.minerXp()>=FlintEntity.VEIN_XP?MAX_VEIN:UNTRAINED_VEIN;}
    private int veinMined;
    private BlockPos lastMined;
    /** Remaining logs of the tree being felled, lowest first. */
    private final java.util.ArrayList<BlockPos> tree=new java.util.ArrayList<>();
    private static final double TREE_REACH_SQ=100;
    private BlockPos treeRoot;
    private Block treeBlock;
    private int treeCut;
    private int nudges;

    FlintGather(FlintEntity flint){this.flint=flint;}
    boolean active(){return target!=null;}
    void writeWheatBed(net.minecraft.nbt.NbtCompound nbt){
        if(wheatBed==null||wheatWorld==null)return;
        nbt.putLong("FlintWheatBed",wheatBed.asLong());
        nbt.putString("FlintWheatWorld",wheatWorld.toString());
    }
    void readWheatBed(net.minecraft.nbt.NbtCompound nbt){
        wheatWorld=net.minecraft.util.Identifier.tryParse(nbt.getString("FlintWheatWorld"));
        wheatBed=wheatWorld!=null&&nbt.contains("FlintWheatBed",4)?BlockPos.fromLong(nbt.getLong("FlintWheatBed")):null;
    }
    private boolean autoWheatSafe(ServerWorld w,PlayerEntity owner,BlockPos pos){
        return flint.farmerActive()&&flint.automaticWorkEnabled()&&allowed(w,owner,pos)&&!owner.isCreative()
            &&!owner.isSleeping()&&!owner.isSneaking()&&!owner.isUsingItem()
            &&owner.currentScreenHandler==owner.playerScreenHandler&&flint.squaredDistanceTo(owner)<=16
            &&Compat.reaches(owner,pos)&&w.isSkyVisible(pos.up())
            &&flint.bag().count(Items.WHEAT_SEEDS)>0&&flint.bag().canStoreWhole(new ItemStack(Items.WHEAT))
            &&reachableCrop(w,pos)&&w.getEntitiesByClass(net.minecraft.entity.mob.HostileEntity.class,
                flint.getBoundingBox().expand(7),h->h.isAlive()&&(flint.canSee(h)||owner.canSee(h))).isEmpty();
    }
    boolean considerWheat(ServerWorld w,PlayerEntity owner){
        long now=w.getTime();
        if(wheatBed==null||pickUntil>now||!w.getRegistryKey().getValue().equals(wheatWorld)||now<nextWheatCheck)return false;
        nextWheatCheck=now+40;
        if(wheatBed.getSquaredDistance(flint.getPos())>16||!w.isChunkLoaded(wheatBed)||!autoWheatSafe(w,owner,wheatBed))return false;
        var state=w.getBlockState(wheatBed);
        if(!state.isOf(Blocks.WHEAT)||!((CropBlock)state.getBlock()).isMature(state))return false;
        startCrop(w,owner,wheatBed,true);
        if(active())nextWheatCheck=now+180;
        return active();
    }

    boolean clearResourcePick(){boolean had=pickUntil>flint.getWorld().getTime();pickUntil=0;return had;}
    void armResource(ServerWorld w,PlayerEntity p){
        if(active()||flint.hasJobOtherThanDeposit()||flint.fetching()){flint.homeLine(p,"flint.gather.busy");return;}
        for(var f:w.getEntitiesByClass(FlintEntity.class,p.getBoundingBox().expand(10),f->f.isOwner(p)))
            f.gather().clearResourcePick();
        pickUntil=w.getTime()+300;
        flint.homeLine(p,"flint.gather.pick");
    }

    private static boolean crop(BlockState state){
        return state.isOf(Blocks.WHEAT)||state.isOf(Blocks.CARROTS)||state.isOf(Blocks.POTATOES);
    }
    /** Usual drop of a supported ore, or null for any other block. */
    static net.minecraft.item.Item product(BlockState s){
        if(s.isOf(Blocks.COAL_ORE)||s.isOf(Blocks.DEEPSLATE_COAL_ORE))return Items.COAL;
        if(s.isOf(Blocks.IRON_ORE)||s.isOf(Blocks.DEEPSLATE_IRON_ORE))return Items.RAW_IRON;
        if(s.isOf(Blocks.COPPER_ORE)||s.isOf(Blocks.DEEPSLATE_COPPER_ORE))return Items.RAW_COPPER;
        if(s.isOf(Blocks.GOLD_ORE)||s.isOf(Blocks.DEEPSLATE_GOLD_ORE))return Items.RAW_GOLD;
        if(s.isOf(Blocks.REDSTONE_ORE)||s.isOf(Blocks.DEEPSLATE_REDSTONE_ORE))return Items.REDSTONE;
        if(s.isOf(Blocks.LAPIS_ORE)||s.isOf(Blocks.DEEPSLATE_LAPIS_ORE))return Items.LAPIS_LAZULI;
        if(s.isOf(Blocks.DIAMOND_ORE)||s.isOf(Blocks.DEEPSLATE_DIAMOND_ORE))return Items.DIAMOND;
        if(s.isOf(Blocks.EMERALD_ORE)||s.isOf(Blocks.DEEPSLATE_EMERALD_ORE))return Items.EMERALD;
        if(s.isOf(Blocks.NETHER_QUARTZ_ORE))return Items.QUARTZ;
        if(s.isOf(Blocks.NETHER_GOLD_ORE))return Items.GOLD_NUGGET;
        return null;
    }
    private static final net.minecraft.registry.tag.TagKey<Block> ORES=Compat.blockTag("c","ores"),FORGE_ORES=Compat.blockTag("forge","ores");
    /** Vanilla ores, plus whatever other mods put in the shared tag of their loader. */
    static boolean ore(BlockState s){return product(s)!=null||s.isIn(ORES)||s.isIn(FORGE_ORES);}
    private static boolean sameOre(BlockState a,BlockState b){
        return a.isOf(b.getBlock())||product(a)!=null&&product(a)==product(b);
    }
    private boolean room(BlockState ore){
        var item=product(ore);
        // The drop of a modded ore is unknown in advance, so ask for a free slot.
        return item==null?flint.bag().hasFreeSlot():flint.bag().canStoreWhole(new ItemStack(item));
    }
    static boolean resource(BlockState state){
        return crop(state)||ore(state)||state.isIn(BlockTags.LOGS);
    }
    static ActionResult markResource(PlayerEntity p,World w,Hand hand,BlockHitResult hit){
        if(hand!=Hand.MAIN_HAND||!p.isAlive()||p.isSpectator()||p.isCreative())return ActionResult.PASS;
        var pos=hit.getBlockPos();
        var state=w.getBlockState(pos);
        if(!resource(state))return ActionResult.PASS;
        if(w instanceof ServerWorld s&&FlintConstruction.local(s)&&Compat.reaches(p,pos)){
            var armed=w.getEntitiesByClass(FlintEntity.class,p.getBoundingBox().expand(5),
                f->f.isAlive()&&f.isOwner(p)&&f.squaredDistanceTo(p)<=25&&f.gather().pickUntil>w.getTime())
                .stream().min(Comparator.comparingDouble(p::squaredDistanceTo));
            if(armed.isPresent()){
                var gather=armed.get().gather();gather.clearResourcePick();
                if(crop(state))gather.startCrop(s,p,pos);else if(ore(state))gather.startCoal(s,p,pos);else gather.start(s,p,pos);
                return ActionResult.CONSUME;
            }
        }
        return ActionResult.PASS;
    }

    // One deliberate request, with the crop itself as the scope. No row sweep.
    static ActionResult markWheat(PlayerEntity p,World w,Hand hand,BlockHitResult hit){
        if(hand!=Hand.MAIN_HAND||!p.isAlive()||p.isSpectator()||p.isCreative()
            ||!w.getBlockState(hit.getBlockPos()).isOf(Blocks.WHEAT))return ActionResult.PASS;
        var pos=hit.getBlockPos();
        if(!p.getMainHandStack().isOf(Items.WOODEN_HOE))return ActionResult.PASS;
        var actor=w.getEntitiesByClass(FlintEntity.class,p.getBoundingBox().expand(5),
            f->f.isAlive()&&f.isOwner(p)&&f.squaredDistanceTo(p)<=25).stream()
            .min(Comparator.comparingDouble(p::squaredDistanceTo));
        if(actor.isEmpty())return ActionResult.PASS;
        if(w.isClient)return ActionResult.SUCCESS; // Send the click even if hoe has no vanilla use on the crop.
        if(!(w instanceof ServerWorld s)||!FlintConstruction.local(s)||!Compat.reaches(p,pos))return ActionResult.PASS;
        actor.get().gather().startCrop(s,p,pos);
        return ActionResult.CONSUME;
    }
    private void startCrop(ServerWorld w,PlayerEntity p,BlockPos pos){startCrop(w,p,pos,false);}
    private void startCrop(ServerWorld w,PlayerEntity p,BlockPos pos,boolean automatic){
        if(active()||flint.scouting()||flint.construction().active()||flint.midHop()||flint.isGuidingHome()||flint.fetching()){
            flint.homeLine(p,"flint.gather.busy");return;
        }
        var state=w.getBlockState(pos);
        if(!crop(state)||!((CropBlock)state.getBlock()).isMature(state)){flint.homeLine(p,"flint.farm.immature");return;}
        if(!allowed(w,p,pos)||!w.getGameRules().getBoolean(GameRules.DO_TILE_DROPS)
            ||!w.getBlockState(pos.down()).isOf(Blocks.FARMLAND)||w.hasRain(pos.up())){
            flint.homeLine(p,"flint.farm.unreachable");return;
        }
        if(state.isOf(Blocks.WHEAT)&&flint.bag().count(Items.WHEAT_SEEDS)<1){flint.homeLine(p,"flint.farm.need_seed");return;}
        wasSitting=flint.isSitting();flint.prepareGather();
        target=pos.toImmutable();expected=state;expires=w.getTime()+180;nextPath=0;work=0;farming=true;autoWheat=automatic;
        if(!automatic)flint.homeLine(p,"flint.farm.start");
    }
    private boolean reachableCrop(ServerWorld w,BlockPos pos){
        return flint.isOnGround()&&flint.getEyePos().squaredDistanceTo(Vec3d.ofCenter(pos))<=12.25
            &&!flint.getBoundingBox().intersects(new Box(pos))&&seesCrop(w,flint.getEyePos(),pos);
    }
    private boolean seesCrop(ServerWorld w,Vec3d eye,BlockPos pos){
        var hit=w.raycast(new RaycastContext(eye,Vec3d.ofCenter(pos),
            RaycastContext.ShapeType.OUTLINE,RaycastContext.FluidHandling.NONE,flint));
        return hit.getType()==HitResult.Type.BLOCK&&hit.getBlockPos().equals(pos);
    }
    private boolean safeCropFoot(ServerWorld w,BlockPos pos){
        if(!w.isChunkLoaded(pos)||!w.getWorldBorder().contains(pos))return false;
        var floor=w.getBlockState(pos.down());
        return w.getBlockState(pos).isAir()&&w.getBlockState(pos.up()).isAir()
            &&floor.getFluidState().isEmpty()&&!floor.isOf(Blocks.FARMLAND)&&!floor.isOf(Blocks.MAGMA_BLOCK)
            &&floor.isSideSolidFullSquare(w,pos.down(),Direction.UP);
    }
    private boolean routeToCrop(ServerWorld w){
        Path best=null;
        int y=flint.getBlockY();
        // Short walk around the plot on level solid ground. Never route through plants or over furrows.
        for(int dx=-2;dx<=2;dx++)for(int dz=-2;dz<=2;dz++){
            if(Math.abs(dx)+Math.abs(dz)>2||(dx==0&&dz==0))continue;
            BlockPos foot=new BlockPos(target.getX()+dx,y,target.getZ()+dz);
            var eye=Vec3d.ofBottomCenter(foot).add(0,flint.getStandingEyeHeight(),0);
            if(!safeCropFoot(w,foot)||eye.squaredDistanceTo(Vec3d.ofCenter(target))>12.25||!seesCrop(w,eye,target))continue;
            var path=flint.getNavigation().findPathTo(foot,0);
            if(path==null||!path.reachesTarget()||path.getLength()>12||best!=null&&path.getLength()>=best.getLength())continue;
            if(safeCropPath(w,path,y,0))best=path;
        }
        return best!=null&&flint.getNavigation().startMovingAlong(best,.75);
    }
    private boolean safeCropPath(ServerWorld w,Path path,int y,int start){
        for(int i=start;i<path.getLength();i++){
            var node=path.getNode(i).getBlockPos();
            if(node.getY()!=y||!safeCropFoot(w,node))return false;
            if(i>0){
                var prev=path.getNode(i-1).getBlockPos();
                if(prev.getX()!=node.getX()&&prev.getZ()!=node.getZ()
                    &&(!safeCropFoot(w,new BlockPos(prev.getX(),y,node.getZ()))
                    ||!safeCropFoot(w,new BlockPos(node.getX(),y,prev.getZ()))))return false;
            }
        }
        return true;
    }
    private void cropTick(ServerWorld w,PlayerEntity p,long now){
        if(autoWheat&&!autoWheatSafe(w,p,target)){stop(w,p,null);return;}
        if(!allowed(w,p,target)||!Compat.reaches(p,target)||p.isCreative()||flint.squaredDistanceTo(p)>25
            ||now>=expires||!w.getGameRules().getBoolean(GameRules.DO_TILE_DROPS)||w.hasRain(target.up())
            ||!w.getBlockState(target).equals(expected)||!w.getBlockState(target.down()).isOf(Blocks.FARMLAND)){
            stop(w,p,"flint.gather.stopped");return;
        }
        if(expected.isOf(Blocks.WHEAT)&&flint.bag().count(Items.WHEAT_SEEDS)<1){stop(w,p,"flint.farm.need_seed");return;}
        if(!reachableCrop(w,target)){
            work=0;
            var path=flint.getNavigation().getCurrentPath();
            if(path!=null&&!path.isFinished()
                &&!safeCropPath(w,path,flint.getBlockY(),path.getCurrentNodeIndex())){
                stop(w,p,"flint.farm.unreachable");return;
            }
            if(now>=nextPath&&flint.getNavigation().isIdle()){
                flint.setSitting(false);
                nextPath=now+16;
                if(!routeToCrop(w))stop(w,p,"flint.farm.unreachable");
            }
            return;
        }
        flint.getNavigation().stop();flint.setSitting(true);
        flint.getLookControl().lookAt(target.getX()+.5,target.getY()+.4,target.getZ()+.5,45,45);
        if(work++==0)flint.swingHand(Hand.MAIN_HAND);
        if(work<13)return;

        // Ask vanilla for the actual harvested crop loot once. Directly replace the mature
        // block with age zero to avoid duplicate drops or leaving an empty tile on refusal.
        BlockPos at=target;
        var drops=Block.getDroppedStacks(expected,w,at,null,flint,ItemStack.EMPTY);
        boolean wheat=expected.isOf(Blocks.WHEAT);
        var yield=wheat?Items.WHEAT:expected.isOf(Blocks.CARROTS)?Items.CARROT:Items.POTATO;
        // Reserve a real, healthy carrot/potato from this harvest; poisoned potatoes cannot replant.
        var reserved=drops.stream().filter(s->s.isOf(yield)&&!s.isEmpty()).findFirst();
        var seedling=expected.getBlock().getDefaultState();
        var autoBag=autoWheat?flint.bag().planWheatHarvest(drops):null;
        if(autoWheat&&autoBag==null){stop(w,p,null);return;}
        if(reserved.isEmpty()||!seedling.canPlaceAt(w,at)||!w.setBlockState(at,seedling,Block.NOTIFY_ALL)){
            stop(w,p,"flint.gather.stopped");return;
        }
        if(autoWheat){
            flint.bag().finishWheatHarvest(autoBag);
            stop(w,p,null);flint.cropCompleted(w,p,at);return;
        }
        if(wheat&&flint.farmerActive()){
            wheatBed=at.toImmutable();wheatWorld=w.getRegistryKey().getValue();
        }
        if(wheat)flint.bag().spend(Items.WHEAT_SEEDS);
        for(var drop:drops){
            var stack=drop==reserved.get()&&!wheat?Compat.copyWithCount(drop,drop.getCount()-1):drop;
            if(stack.isEmpty())continue;
            int stored=flint.bag().store(stack);
            if(stored<stack.getCount())Block.dropStack(w,at,Compat.copyWithCount(stack,stack.getCount()-stored));
        }
        stop(w,p,null);flint.cropCompleted(w,p,at);
    }

    static ActionResult mark(PlayerEntity p,World w,Hand hand,BlockHitResult hit){
        if(hand!=Hand.MAIN_HAND||!p.isSneaking()||!p.getStackInHand(hand).isOf(Items.STICK)
           ||!(w instanceof ServerWorld s)||!p.isAlive()||p.isSpectator()||!w.getBlockState(hit.getBlockPos()).isIn(BlockTags.LOGS)
           ||s.getServer().isDedicated()||s.getServer().getPlayerManager().getCurrentPlayerCount()!=1
           ||!Compat.reaches(p,hit.getBlockPos()))return ActionResult.PASS;
        var pos=hit.getBlockPos();
        var companions=w.getEntitiesByClass(FlintEntity.class,p.getBoundingBox().expand(8),
            f->f.isAlive()&&f.isOwner(p)&&f.squaredDistanceTo(p)<=64&&f.getBlockPos().getSquaredDistance(pos)<=100);
        if(companions.isEmpty())return ActionResult.PASS;
        companions.stream().min(Comparator.comparingDouble(p::squaredDistanceTo)).orElseThrow().gather().start(s,p,pos);
        return ActionResult.CONSUME;
    }

    private static boolean allowed(ServerWorld w,PlayerEntity p,BlockPos pos){
        return p!=null&&p.isAlive()&&!p.isSpectator()&&!w.getServer().isDedicated()
            &&w.getServer().getPlayerManager().getCurrentPlayerCount()==1
            &&p.getWorld()==w&&w.getGameRules().getBoolean(GameRules.DO_MOB_GRIEFING)
            &&w.isChunkLoaded(pos)&&w.getWorldBorder().contains(pos)&&w.canPlayerModifyAt(p,pos)
            &&p.getAbilities().allowModifyWorld;
    }
    void start(ServerWorld w,PlayerEntity p,BlockPos pos){
        if(active()||flint.scouting()||flint.construction().active()||flint.midHop()||flint.isGuidingHome()||flint.fetching()){flint.homeLine(p,"flint.gather.busy");return;}
        var state=w.getBlockState(pos);
        float hardness=state.getHardness(w,pos);
        if(!allowed(w,p,pos)||state.hasBlockEntity()||state.isToolRequired()||hardness<=0||hardness>10){
            flint.homeLine(p,"flint.gather.denied");return;
        }
        wasSitting=flint.isSitting();
        flint.prepareGather();
        target=pos.toImmutable();expected=state;expires=w.getTime()+320;nextPath=0;work=0;
        treeBlock=state.getBlock();treeCut=0;
        tree.clear();tree.addAll(FlintTree.of(w,target));tree.remove(target);
        treeRoot=tree.isEmpty()?null:tree.get(0).getY()<target.getY()?tree.get(0):target;
        flint.homeLine(p,"flint.gather.start");
    }

    private static boolean usablePick(ItemStack stack,BlockState ore){
        if(stack.isEmpty()||stack.getMaxDamage()-stack.getDamage()<=1)return false;
        return Compat.pickaxe(stack)&&stack.isSuitableFor(ore);
    }
    private boolean coalSafe(ServerWorld w,PlayerEntity p,BlockPos at){
        if(!allowed(w,p,at)||p.isCreative()||!Compat.reaches(p,at)
            ||!w.getGameRules().getBoolean(GameRules.DO_TILE_DROPS)
            ||w.getBlockState(at.up()).getBlock() instanceof net.minecraft.block.FallingBlock)return false;
        int rise=at.getY()-flint.getBlockY();
        if(rise<-3||rise>5)return false; // How it is reached is decided by the route.
        for(Direction d:Direction.values()){
            var side=at.offset(d);
            if(!w.isChunkLoaded(side)||!w.getFluidState(side).isEmpty())return false;
        }
        return w.getEntitiesByClass(net.minecraft.entity.mob.HostileEntity.class,flint.getBoundingBox().expand(7),
            h->h.isAlive()&&flint.squaredDistanceTo(h)<=49&&(flint.canSee(h)||p.canSee(h))).isEmpty();
    }
    boolean considerCoalOffer(ServerWorld w,PlayerEntity owner){
        long now=w.getTime();
        if(now<nextCoalLook||now<nextCoalRemark||active()||pickUntil>now)return false;
        nextCoalLook=now+20;
        if(!owner.isOnGround()||owner.isSneaking()||owner.isUsingItem()||owner.isCreative()
            ||owner.currentScreenHandler!=owner.playerScreenHandler||!owner.getMainHandStack().isEmpty()
            ||!flint.isOnGround()||flint.squaredDistanceTo(owner)>16||!flint.commandAccess(owner)
            )return false;
        var world=w.getRegistryKey().getValue();
        var base=flint.getBlockPos();
        var forward=owner.getRotationVec(1);
        var eye=flint.getEyePos();
        BlockPos best=null;
        double distance=REACH_SQ;
        for(int i=-3;i<=3;i++)for(int j=-3;j<=3;j++)for(int k=0;k<=2;k++){
            var p=base.add(i,k,j);
            if(!w.isChunkLoaded(p))continue;
            var ore=w.getBlockState(p);
            if(!ore(ore)||!room(ore)||pickSlot(ore)<0)continue;
            if(world.equals(lastCoalWorld)&&p.equals(lastCoalOffered))continue;
            var delta=Vec3d.ofCenter(p).subtract(eye);
            double d=delta.lengthSquared();
            if(d>distance||Vec3d.ofCenter(p).subtract(owner.getEyePos()).dotProduct(forward)<.25||!coalSafe(w,owner,p))continue;
            var hit=w.raycast(new RaycastContext(eye,Vec3d.ofCenter(p),RaycastContext.ShapeType.COLLIDER,RaycastContext.FluidHandling.NONE,flint));
            if(hit.getType()!=HitResult.Type.BLOCK||!hit.getBlockPos().equals(p)||w.getLightLevel(p.offset(hit.getSide()))<4)continue;
            var view=w.raycast(new RaycastContext(owner.getEyePos(),Vec3d.ofCenter(p),RaycastContext.ShapeType.COLLIDER,RaycastContext.FluidHandling.NONE,owner));
            if(view.getType()!=HitResult.Type.BLOCK||!view.getBlockPos().equals(p))continue;
            best=p;distance=d;
        }
        if(best==null)return false;
        lastCoalOffered=best;lastCoalWorld=world;nextCoalRemark=now+480;
        flint.coalOffer(owner,best);
        flint.ask(FlintEntity.Question.COAL,180);
        return true;
    }
    void acceptCoal(ServerWorld w,PlayerEntity p){
        if(lastCoalOffered!=null&&w.getRegistryKey().getValue().equals(lastCoalWorld)&&w.isChunkLoaded(lastCoalOffered))startCoal(w,p,lastCoalOffered);
    }
    private int pickSlot(BlockState ore){
        for(int i=0;i<flint.bag().size();i++)if(usablePick(flint.bag().getStack(i),ore))return i;
        return -1;
    }
    boolean canMine(ServerWorld w,PlayerEntity p,BlockPos pos){
        var state=w.getBlockState(pos);
        return ore(state)&&coalSafe(w,p,pos)&&flint.squaredDistanceTo(p)<=49&&!spots(w,pos,1).isEmpty();
    }
    void startCoal(ServerWorld w,PlayerEntity p,BlockPos pos){
        if(active()||flint.hasJobOtherThanDeposit()||flint.fetching()){flint.homeLine(p,"flint.gather.busy");return;}
        var state=w.getBlockState(pos);
        if(!ore(state)||!coalSafe(w,p,pos)){flint.homeLine(p,"flint.mine.unsafe");return;}
        int slot=pickSlot(state);
        if(slot<0){flint.homeLine(p,"flint.mine.tool");return;}
        if(!room(state)){
            flint.homeLine(p,"flint.mine.full");return;
        }
        wasSitting=flint.isSitting();flint.prepareGather();
        target=pos.toImmutable();expected=state;expires=w.getTime()+200;nextPath=0;work=0;coal=true;
        toolSlot=slot;coalTool=flint.bag().getStack(slot);
        veinMined=0;
        flint.homeLine(p,Text.translatable("flint.mine.go",state.getBlock().getName()));
    }
    /** Works at floor to raised-arm height only, so it never digs away the floor it stands on. */
    private boolean atWorkingHeight(){
        int rise=target.getY()-flint.getBlockY();
        return rise<=2&&!flint.getBoundingBox().intersects(new Box(target))
            &&(rise>=0||rise==-1&&!flint.getBlockPos().down().equals(target)&&flint.getWorld() instanceof ServerWorld w&&diggable(w,target,flint.getOwner()));
    }
    private boolean coalPath(ServerWorld w,Path path,int from){
        if(path==null||!path.reachesTarget()||path.getLength()>16)return false;
        for(int i=Math.max(1,from);i<path.getLength();i++){ // Where it already stands needs no approval.
            var node=path.getNode(i).getBlockPos();
            if(Math.abs(node.getY()-target.getY())>5||node.getSquaredDistance(target)>64||!FlintCover.footing(w,node))return false;
            if(i>from&&i>0){
                var prev=path.getNode(i-1).getBlockPos();
                int y=node.getY();
                if(prev.getY()==y&&prev.getX()!=node.getX()&&prev.getZ()!=node.getZ()
                    &&(pit(w,new BlockPos(prev.getX(),y,node.getZ()))||pit(w,new BlockPos(node.getX(),y,prev.getZ()))))return false;
            }
        }
        return true;
    }
    /** Open space beside a diagonal step with nothing safe right under it. */
    private static boolean pit(ServerWorld w,BlockPos p){
        return w.getBlockState(p).getCollisionShape(w,p).isEmpty()&&!FlintCover.footing(w,p)&&!FlintCover.footing(w,p.down())
            &&!w.getBlockState(p.up()).isSideSolidFullSquare(w,p.up(),Direction.DOWN);
    }
    private void coalTick(ServerWorld w,PlayerEntity p,long now){
        if(!coalSafe(w,p,target)||flint.squaredDistanceTo(p)>49||now>=expires||!w.getBlockState(target).isOf(expected.getBlock())){
            endOre(w,p,"flint.mine.unsafe");return;
        }
        if(flint.bag().getStack(toolSlot)!=coalTool||!usablePick(coalTool,expected)){
            endOre(w,p,"flint.mine.tool");return;
        }
        if(!room(expected)){endOre(w,p,"flint.mine.full");return;}
        var center=Vec3d.ofCenter(target);
        var nav=flint.getNavigation();
        if(!flint.isOnGround()||flint.getEyePos().squaredDistanceTo(center)>REACH_SQ||!atWorkingHeight()||!sees(w)){
            if(work>0){w.setBlockBreakingInfo(flint.getId(),target,-1);work=0;}
            var inProgress=nav.getCurrentPath();
            if(inProgress!=null&&!inProgress.isFinished()&&!coalPath(w,inProgress,inProgress.getCurrentNodeIndex())){
                endOre(w,p,"flint.mine.unsafe");return;
            }
            if(now<nextPath||!nav.isIdle())return;
            nextPath=now+15;
            Path best=null;
            var spots=spots(w,target,1);
            if(nudge(spots))return;
            for(var spot:spots){
                var candidate=nav.findPathTo(spot,0);
                if(coalPath(w,candidate,0)){best=candidate;break;}
            }
            if(best!=null&&nav.startMovingAlong(best,.92))detours=0;
            else if(++detours>4)endOre(w,p,"flint.mine.unsafe");
            return;
        }
        nav.stop();
        flint.getLookControl().lookAt(center.x,center.y,center.z,45,35);
        if(work%8==0)flint.swingHand(Hand.MAIN_HAND);
        int duration=Math.max(18,(int)Math.ceil(expected.getHardness(w,target)*30/coalTool.getMiningSpeedMultiplier(expected)));
        if(++work<duration){w.setBlockBreakingInfo(flint.getId(),target,Math.min(9,work*10/duration));return;}
        // Vanilla loot for this exact pick, so Fortune and Silk Touch behave as they do for a player.
        var drops=Block.getDroppedStacks(expected,w,target,null,flint,coalTool);
        BlockPos mined=target;
        var ore=expected;
        if(!w.breakBlock(mined,false,flint)){endOre(w,p,"flint.mine.unsafe");return;}
        ore.onStacksDropped(w,mined,coalTool,true); // Experience orbs, as for the owner.
        Compat.wear(coalTool,w);
        lastMined=mined;
        for(var drop:drops){
            int stored=flint.bag().store(drop);
            if(stored<drop.getCount())Block.dropStack(w,mined,Compat.copyWithCount(drop,drop.getCount()-stored));
        }
        flint.bag().markDirty();
        veinMined++;
        BlockPos next=veinMined<veinLimit()&&usablePick(coalTool,ore)&&room(ore)?nextInVein(w,p,mined,ore):null;
        if(next==null){endOre(w,p,null);return;}
        target=next;expected=w.getBlockState(next);work=0;nextPath=0;expires=now+200;nudges=0;
    }
    private static Text oreName(BlockState ore){return ore.getBlock().getName();}
    /** After at least one block, stopping early is still a success worth reporting. */
    private void endOre(ServerWorld w,PlayerEntity p,String problem){
        int mined=veinMined;
        var name=oreName(expected);
        stop(w,p,mined>0?null:problem);
        if(mined>0)flint.oreCollected(w,p,lastMined,name,mined);
    }
    /** Closest touching block of the same ore that is safe to take from the current floor. */
    private BlockPos nextInVein(ServerWorld w,PlayerEntity p,BlockPos from,BlockState ore){
        BlockPos best=null;
        double nearest=Double.MAX_VALUE;
        for(var pos:BlockPos.iterate(from.add(-1,-1,-1),from.add(1,1,1))){
            var state=w.getBlockState(pos);
            if(!ore(state)||!sameOre(state,ore)||!usablePick(coalTool,state)||!coalSafe(w,p,pos))continue;
            double d=flint.getEyePos().squaredDistanceTo(Vec3d.ofCenter(pos));
            if(d<nearest){best=pos.toImmutable();nearest=d;}
        }
        return best;
    }

    void stop(ServerWorld w,PlayerEntity p,String line){
        if(!active())return;
        if(work>0)w.setBlockBreakingInfo(flint.getId(),target,-1);
        target=null;expected=null;work=0;farming=false;autoWheat=false;coal=false;toolSlot=-1;coalTool=ItemStack.EMPTY;veinMined=0;tree.clear();treeRoot=null;treeCut=0;nudges=0;detours=0;
        flint.getNavigation().stop();flint.setSitting(wasSitting);
        if(line!=null)flint.homeLine(p,line);
    }

    private boolean sees(ServerWorld w){return sees(w,flint.getEyePos(),target);}
    /** Grass, flowers and torches do not hide a block that can be worked on past them. */
    private static boolean sees(ServerWorld w,Vec3d eye,BlockPos at){
        // A trunk can be reached between its own branches; ore needs a clear view.
        boolean trunk=w.getBlockState(at).isIn(BlockTags.LOGS);
        BlockPos first=net.minecraft.world.BlockView.raycast(eye,Vec3d.ofCenter(at),w,(world,pos)->{
            var state=world.getBlockState(pos);
            if(trunk&&state.isIn(BlockTags.LEAVES))return null;
            var hit=state.getCollisionShape(world,pos).raycast(eye,Vec3d.ofCenter(at),pos);
            return hit==null?null:pos.toImmutable();
        },world->null);
        return at.equals(first);
    }
    /** Free places to work on the block from, nearest first; at most eight for ore, where each gets its own path. */
    private java.util.List<BlockPos> spots(ServerWorld w,BlockPos at,int above){
        var spots=new java.util.ArrayList<BlockPos>();
        var owner=flint.getOwner();
        boolean trunk=w.getBlockState(at).isIn(BlockTags.LOGS);
        int far=trunk?3:2;
        for(var p:BlockPos.iterate(at.add(-far,-far,-far),at.add(far,above,far))){
            if(p.getX()==at.getX()&&p.getZ()==at.getZ()||owner!=null&&owner.getBoundingBox().intersects(new Box(p)))continue;
            if(p.getY()>at.getY()&&!trunk&&!diggable(w,at,owner))continue;
            var eye=Vec3d.ofBottomCenter(p).add(0,flint.getStandingEyeHeight(),0);
            if(FlintCover.footing(w,p)&&eye.squaredDistanceTo(Vec3d.ofCenter(at))<(trunk?TRUNK_REACH_SQ:REACH_SQ)-.4&&sees(w,eye,at))spots.add(p.toImmutable());
        }
        spots.sort(Comparator.comparingDouble(p->p.getSquaredDistance(flint.getPos())));
        return trunk?spots:spots.subList(0,Math.min(8,spots.size()));
    }
    /** Ore set in the floor: only over solid ground and never from under somebody. */
    private static boolean diggable(ServerWorld w,BlockPos at,net.minecraft.entity.LivingEntity owner){
        return w.getBlockState(at.down()).isSideSolidFullSquare(w,at.down(),Direction.UP)
            &&(owner==null||!owner.getBoundingBox().intersects(new Box(at.up())));
    }
    /** Half a step short of a good block, where the game already counts the path as walked: go to its middle. */
    private boolean nudge(java.util.List<BlockPos> spots){
        if(nudges>=3)return false;
        for(var spot:spots){
            if(spot.getY()!=flint.getBlockY()||Math.abs(flint.getX()-spot.getX()-.5)>.8||Math.abs(flint.getZ()-spot.getZ()-.5)>.8)continue;
            nudges++;
            flint.getNavigation().stop();
            flint.getMoveControl().moveTo(spot.getX()+.5,spot.getY(),spot.getZ()+.5,.9);
            return true;
        }
        return false;
    }
    private boolean route(ServerWorld w){
        var spots=spots(w,target,1);
        if(nudge(spots))return true;
        // One search for all of them at once.
        var path=spots.isEmpty()?null:flint.getNavigation().findPathTo(new HashSet<>(spots),0);
        return path!=null&&path.reachesTarget()&&flint.getNavigation().startMovingAlong(path,.94);
    }

    private ItemStack axe(){
        ItemStack axe=flint.loadout().getStack(4);
        boolean fits=Compat.axe(axe)&&axe.getMaxDamage()-axe.getDamage()>1;
        return fits?axe:ItemStack.EMPTY;
    }
    private void finishTree(ServerWorld w,PlayerEntity p,net.minecraft.item.Item log){
        int cut=treeCut;
        BlockPos root=treeRoot;
        Block sapling=FlintTree.sapling(treeBlock);
        stop(w,p,null);
        boolean planted=sapling!=null&&flint.bag().count(sapling.asItem())>0&&w.getBlockState(root).isAir()
            &&sapling.getDefaultState().canPlaceAt(w,root)&&flint.bag().spend(sapling.asItem())
            &&w.setBlockState(root,sapling.getDefaultState(),Block.NOTIFY_ALL);
        flint.homeLine(p,Text.translatable(planted?"flint.tree.replanted":"flint.tree.done",cut));
        if(log!=null)flint.construction().useNewLog(w,p,log);
    }

    void tick(ServerWorld w,PlayerEntity p){
        if(!active())return;
        long now=w.getTime();
        if(farming){cropTick(w,p,now);return;}
        if(coal){coalTick(w,p,now);return;}
        if(!allowed(w,p,target)||flint.squaredDistanceTo(p)>100||now>=expires||!w.getBlockState(target).equals(expected)){
            stop(w,p,"flint.gather.stopped");return;
        }
        // The first log needs a real path; the rest of the same trunk is taken from there.
        double away=flint.getEyePos().squaredDistanceTo(Vec3d.ofCenter(target));
        if(treeCut>0?away>TREE_REACH_SQ:away>TRUNK_REACH_SQ||!sees(w)){
            if(treeCut>0){finishTree(w,p,null);return;}
            if(work>0){w.setBlockBreakingInfo(flint.getId(),target,-1);work=0;}
            if(now>=nextPath&&flint.getNavigation().isIdle()){
                nextPath=now+16;
                // Paths are not found in mid-jump or while somebody is in the way, so one refusal is not the end.
                if(route(w))detours=0;
                else if(++detours>4)stop(w,p,"flint.gather.blocked");
            }
            return;
        }
        flint.getNavigation().stop();
        flint.getLookControl().lookAt(target.getX()+.5,target.getY()+.5,target.getZ()+.5,45,45);
        ItemStack axe=axe();
        int needed=Math.max(8,(int)Math.ceil(expected.getHardness(w,target)*30/(axe.isEmpty()?1:axe.getMiningSpeedMultiplier(expected))));
        if(work%7==0)flint.swingHand(Hand.MAIN_HAND);
        ++work;
        if(work<needed){w.setBlockBreakingInfo(flint.getId(),target,Math.min(9,work*10/needed));return;}
        // Real hand-break and vanilla loot: no injected items and the gamerule/loot table decide the drop.
        var area=new Box(target).expand(1);
        var item=expected.getBlock().asItem();
        var existing=new HashSet<UUID>();
        for(var e:w.getEntitiesByClass(ItemEntity.class,area,e->true))existing.add(e.getUuid());
        boolean changed=w.breakBlock(target,true,flint);
        int collected=0;
        if(changed){
            for(var drop:w.getEntitiesByClass(ItemEntity.class,area,e->e.isAlive()&&!existing.contains(e.getUuid()))){
                var stack=drop.getStack();
                if(!stack.isOf(item)||!FlintBag.plain(stack))continue;
                int n=flint.bag().store(stack);
                if(n==0)continue;
                collected+=n;
                if(n==stack.getCount())drop.discard();
                else drop.setStack(Compat.copyWithCount(stack,stack.getCount()-n));
            }
        }
        if(changed&&!axe.isEmpty()){Compat.wear(axe,w);flint.loadout().markDirty();}
        if(changed&&treeRoot!=null){
            treeCut++;
            while(!tree.isEmpty()){
                BlockPos next=tree.remove(0);
                if(!w.getBlockState(next).isOf(treeBlock)||!allowed(w,p,next))continue;
                target=next;expected=w.getBlockState(next);work=0;expires=now+320;
                return;
            }
            finishTree(w,p,item);return;
        }
        stop(w,p,!changed?"flint.gather.stopped":collected>0?"flint.bag.collected":"flint.gather.done");
        if(collected>0)flint.construction().useNewLog(w,p,item);
    }
}
