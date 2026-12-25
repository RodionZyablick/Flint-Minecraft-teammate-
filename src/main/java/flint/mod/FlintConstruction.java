package flint.mod;
import flint.mod.build.PrefabPlans;
import flint.mod.build.PrefabPlans.Plan;
import flint.mod.build.PrefabPlans.Cell;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.item.BlockItem;
import net.minecraft.entity.EquipmentSlot;
import net.minecraft.entity.ai.pathing.Path;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.registry.Registries;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.state.property.Properties;
import net.minecraft.text.MutableText;
import net.minecraft.text.Text;
import net.minecraft.util.ActionResult;
import net.minecraft.util.Hand;
import net.minecraft.util.Identifier;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.World;
import net.minecraft.world.GameRules;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.ToIntFunction;

final class FlintConstruction {
    private static final double OWNER_RANGE_SQ=144;
    private static final double WORK_RANGE_SQ=196;
    private static final int MAX_CELLS=375;
    private static final int PREVIEW_TICKS=1600;
    private record Voxel(BlockPos offset,BlockState state,Item item){}
    private record Template(Plan plan,List<Voxel> cells,Map<Item,Integer> materials){}
    private record Gap(Direction axis,Block material){}
    private record Draft(Template template,BlockPos origin,long expires,boolean personal,boolean needsWood,Gap gap){
        Draft(Template template,BlockPos origin,long expires,boolean personal,boolean needsWood){
            this(template,origin,expires,personal,needsWood,null);
        }
    }
    private static final java.util.Set<Block> FENCES=java.util.Set.of(Blocks.OAK_FENCE,
        Blocks.SPRUCE_FENCE,Blocks.BIRCH_FENCE,Blocks.JUNGLE_FENCE,Blocks.ACACIA_FENCE,
        Blocks.DARK_OAK_FENCE,Blocks.MANGROVE_FENCE
        //#if MC>=1.19.3
        ,Blocks.BAMBOO_FENCE
        //#endif
        //#if MC>=1.19.4
        ,Blocks.CHERRY_FENCE
        //#endif
        );
    private final FlintEntity flint;
    private Draft draft;
    private Draft offer;
    private boolean assisted;
    private long nextOffer;
    private long nextInspect;
    private final java.util.LinkedHashSet<BlockPos> mentioned=new java.util.LinkedHashSet<>();
    private int nextVoxel;
    private long nextPlacement;
    private boolean building;
    private long pauseUntil;
    private long nextHint;
    private BlockPos workSpot;
    private long workDeadline;
    private record Stand(BlockPos feet, Path route){}
    private static List<Template> catalog;
    FlintConstruction(FlintEntity flint){this.flint=flint;}
    /** Continuing the owner's pattern counts as building: nothing else may start meanwhile. */
    boolean active(){return building||flint.rhythm().active();}
    void abort(){reset();}
    private static synchronized List<Template> templates(){
        if(catalog!=null)return catalog;
        List<Template> output=new ArrayList<>();
        for(Plan plan:PrefabPlans.all()){
            if(plan.cells().isEmpty()||plan.cells().size()>MAX_CELLS)throw new IllegalArgumentException(plan.id());
            List<Voxel> voxels=new ArrayList<>();Map<Item,Integer> costs=new LinkedHashMap<>();
            for(Cell c:plan.cells()){
                var id=Compat.id("minecraft",c.block());
                if(!Registries.BLOCK.containsId(id))throw new IllegalArgumentException("Missing block "+id);
                var block=Registries.BLOCK.get(id);
                var state=block.getDefaultState();
                if(c.facing()!=null){
                    if(!state.contains(Properties.HORIZONTAL_FACING))throw new IllegalArgumentException(id+" has no facing");
                    state=state.with(Properties.HORIZONTAL_FACING,Direction.byName(c.facing()));
                }
                Item item=block.asItem();
                if(item==Items.AIR||state.hasBlockEntity())throw new IllegalArgumentException("Unsupported "+id);
                costs.merge(item,1,Integer::sum);
                voxels.add(new Voxel(new BlockPos(c.x(),c.y(),c.z()),state,item));
            }
            output.add(new Template(plan,List.copyOf(voxels),java.util.Collections.unmodifiableMap(new LinkedHashMap<>(costs))));
        }
        return catalog=List.copyOf(output);
    }
    static boolean local(ServerWorld w){
        return !w.getServer().isDedicated()&&w.getServer().getPlayerManager().getCurrentPlayerCount()==1;
    }
    // Item-in-air and item-on-block are different packets. Keep the same
    // owner-only stop gesture on both so a placed block can't hide the stop.
    static ActionResult bookInAir(PlayerEntity p,World w,Hand hand){
        return stopNearest(p,w,hand)?ActionResult.CONSUME:ActionResult.PASS;
    }
    private static boolean stopNearest(PlayerEntity owner,World w,Hand hand){
        if(hand!=Hand.MAIN_HAND||!owner.isAlive()||owner.isSpectator()||!owner.isSneaking()
            ||!(w instanceof ServerWorld server)||!local(server))return false;
        var stack=owner.getStackInHand(hand);
        boolean personal=stack.isOf(Items.PAPER);
        if(!personal&&!stack.isOf(Items.BOOK))return false;
        var matches=w.getEntitiesByClass(FlintEntity.class,owner.getBoundingBox().expand(12),
            f->f.isAlive()&&f.isOwner(owner)&&f.squaredDistanceTo(owner)<=OWNER_RANGE_SQ
                &&f.construction().draft!=null&&f.construction().draft.gap==null&&f.construction().draft.personal==personal
                &&(f.construction().building||f.construction().draft.needsWood));
        var actor=matches.stream().min(java.util.Comparator.comparingDouble(owner::squaredDistanceTo));
        if(actor.isEmpty())return false;
        actor.get().construction().stopAndReport(owner);
        return true;
    }
    private void stopAndReport(PlayerEntity owner){
        if(building){
            int placed=nextVoxel;
            reset();
            flint.homeLine(owner,Text.translatable("flint.build.cancelled_progress",placed));
        }else if(draft!=null){
            reset();info(owner,"flint.build.cancelled_preview");
        }
    }
    // A brick is a non-placeable marker. Confirm separately on Flint with the same item.
    static ActionResult markFence(PlayerEntity p,World w,Hand hand,BlockHitResult hit){
        if(hand!=Hand.MAIN_HAND||!p.isAlive()||p.isSpectator()||p.isSneaking()
            ||!p.getMainHandStack().isOf(Items.BRICK)||!p.getAbilities().allowModifyWorld
            ||hit.getSide()!=Direction.UP||!Compat.reaches(p,hit.getBlockPos())
            ||!(w instanceof ServerWorld server)||!local(server))return ActionResult.PASS;
        var actor=w.getEntitiesByClass(FlintEntity.class,p.getBoundingBox().expand(10),
            f->f.isAlive()&&f.isOwner(p)&&f.squaredDistanceTo(p)<=100).stream()
            .min(java.util.Comparator.comparingDouble(p::squaredDistanceTo));
        if(actor.isEmpty())return ActionResult.PASS;
        actor.get().construction().previewFence(p,server,hit.getBlockPos().up());
        return ActionResult.CONSUME;
    }
    private static boolean inspectable(ServerWorld w,BlockPos pos){
        return !w.isOutOfHeightLimit(pos)&&w.isChunkLoaded(pos)&&w.getWorldBorder().contains(pos);
    }
    private static Gap gapAt(ServerWorld w,BlockPos pos){
        if(!inspectable(w,pos)||!inspectable(w,pos.down())||!w.getBlockState(pos).isAir()
           ||!w.getBlockState(pos.down()).isSideSolidFullSquare(w,pos.down(),Direction.UP))return null;
        for(Direction d:Direction.Type.HORIZONTAL)if(!inspectable(w,pos.offset(d)))return null;
        for(Direction d:List.of(Direction.NORTH,Direction.EAST)){
            var a=w.getBlockState(pos.offset(d));var b=w.getBlockState(pos.offset(d.getOpposite()));
            Direction side=d.rotateYClockwise();
            if(FENCES.contains(a.getBlock())&&b.isOf(a.getBlock())
                &&a.getFluidState().isEmpty()&&b.getFluidState().isEmpty()
                &&w.getBlockState(pos.offset(side)).isAir()&&w.getBlockState(pos.offset(side.getOpposite())).isAir())
                return new Gap(d,a.getBlock());
        }
        return null;
    }
    private boolean fenceValid(ServerWorld w,PlayerEntity p,Draft d){
        return d.gap.equals(gapAt(w,d.origin))
            &&w.getGameRules().getBoolean(GameRules.DO_MOB_GRIEFING)&&w.canPlayerModifyAt(p,d.origin)
            &&w.canPlayerModifyAt(p,d.origin.offset(d.gap.axis))&&w.canPlayerModifyAt(p,d.origin.offset(d.gap.axis.getOpposite()))
            &&!w.hasRain(d.origin.up())&&!w.hasRain(flint.getBlockPos().up());
    }
    private void previewFence(PlayerEntity p,ServerWorld w,BlockPos site){
        if(active()||flint.midHop()||flint.fetching()||flint.scouting()||flint.gather().active()||flint.isGuidingHome()){
            info(p,"flint.build.busy");return;
        }
        draft=null;
        Gap gap=gapAt(w,site);
        if(gap==null){info(p,"flint.fence.invalid");return;}
        var candidate=fenceDraft(site,gap,w.getTime()+600);
        if(!fits(candidate,p,w)){info(p,"flint.fence.invalid");return;}
        draft=candidate;outline(w,draft);
        flint.homeLine(p,Text.translatable("flint.fence.preview",Text.translatable(gap.material.asItem().getTranslationKey())));
    }
    private static Draft fenceDraft(BlockPos site,Gap gap,long expires){
        Item fence=gap.material.asItem();
        var state=gap.material.getDefaultState();
        if(gap.axis==Direction.NORTH)state=state.with(Properties.NORTH,true).with(Properties.SOUTH,true);
        else state=state.with(Properties.EAST,true).with(Properties.WEST,true);
        var template=new Template(new Plan("fence_gap",1,1,1,List.of()),
            List.of(new Voxel(BlockPos.ORIGIN,state,fence)),Map.of(fence,1));
        return new Draft(template,site.toImmutable(),expires,true,false,gap);
    }
    private static boolean clearSight(ServerWorld w,LivingEntity actor,Vec3d site){
        return w.raycast(new net.minecraft.world.RaycastContext(actor.getEyePos(),site,
            net.minecraft.world.RaycastContext.ShapeType.COLLIDER,net.minecraft.world.RaycastContext.FluidHandling.NONE,actor))
            .getType()==net.minecraft.util.hit.HitResult.Type.MISS;
    }
    private boolean canOffer(ServerWorld w,PlayerEntity p){
        return p!=null&&p.isAlive()&&!p.isSpectator()&&!p.isCreative()&&p.getWorld()==w
            &&p.getAbilities().allowModifyWorld&&local(w)&&w.getGameRules().getBoolean(GameRules.DO_MOB_GRIEFING)
            &&p.squaredDistanceTo(flint)<=9
            &&flint.availableForFenceOffer()&&!w.hasRain(flint.getBlockPos().up());
    }
    void considerFence(ServerWorld w,PlayerEntity p){
        long now=w.getTime();
        if(offer!=null){
            if(now>=offer.expires||draft!=null||!canOffer(w,p)||!fenceValid(w,p,offer)
                ||!Compat.reaches(p,offer.origin)||!clearSight(w,p,Vec3d.ofCenter(offer.origin))
                ||flint.bag().count(offer.gap.material.asItem())==0){offer=null;return;}
            return;
        }
        if(draft!=null||now<nextOffer||now<nextInspect)return;
        nextInspect=now+20;
        if(p==null||p.isSneaking()||!canOffer(w,p)||!p.canSee(flint)||!flint.canSee(p))return;
        var center=p.getBlockPos();
        Draft best=null;double bestAngle=.79;
        for(int dy=-1;dy<=1;dy++)for(int dx=-4;dx<=4;dx++)for(int dz=-4;dz<=4;dz++){
            BlockPos pos=center.add(dx,dy,dz);
            if(mentioned.contains(pos)||!inspectable(w,pos)||!Compat.reaches(p,pos))continue;
            Vec3d target=Vec3d.ofCenter(pos);var delta=target.subtract(p.getEyePos());
            double angle=p.getRotationVec(1).dotProduct(delta.normalize());
            if(angle<=bestAngle||flint.getEyePos().squaredDistanceTo(target)>25)continue;
            Gap gap=gapAt(w,pos);
            if(gap==null||flint.bag().count(gap.material.asItem())==0)continue;
            var candidate=fenceDraft(pos,gap,now+240);
            if(!fenceValid(w,p,candidate)||!clearSight(w,p,target)||!clearSight(w,flint,target)
                ||!w.getOtherEntities(null,new Box(pos).expand(0,.5,0),e->e instanceof LivingEntity&&e.isAlive()
                    ||Compat.vehicle(e)).isEmpty())continue;
            best=candidate;bestAngle=angle;
        }
        if(best==null)return;
        offer=best;mentioned.add(best.origin);
        if(mentioned.size()>32)mentioned.remove(mentioned.iterator().next());
        nextOffer=now+600;
        flint.fenceIdea(p,Vec3d.ofCenter(best.origin));
        flint.ask(FlintEntity.Question.FENCE,235);
    }
    boolean cancelFromWheel(PlayerEntity p){
        if(flint.rhythm().active()){flint.rhythm().stop(p,"flint.rhythm.stopped");return true;}
        if(flint.rhythm().asking()){flint.rhythm().decline(p);return true;}
        if(building||draft!=null){stopAndReport(p);return true;}
        if(offer==null)return false;
        offer=null;info(p,"flint.fence.skip");return true;
    }
    void confirmFromWheel(PlayerEntity p,ServerWorld w){
        if(active()){info(p,"flint.build.busy");return;}
        if(flint.rhythm().asking()){flint.rhythm().accept(w,p);return;}
        if(offer!=null){replyToFence(p,w);return;}
        if(draft==null){info(p,"flint.menu.no_plan");return;}
        confirm(p,w,draft.personal,draft.gap!=null,false,false);
    }
    void answerFence(PlayerEntity p,ServerWorld w,boolean yes){
        if(offer==null)return;
        if(yes)replyToFence(p,w);else{offer=null;info(p,"flint.fence.skip");}
    }
    private boolean replyToFence(PlayerEntity p,ServerWorld w){
        if(assisted&&building){
            if(p.isSneaking()){stopAndReport(p);return true;}
            return false;
        }
        if(offer==null)return false;
        Draft chosen=offer;offer=null;
        if(!canOffer(w,p)||w.getTime()>=chosen.expires||draft!=null||!p.canSee(flint)
            ||!clearSight(w,p,Vec3d.ofCenter(chosen.origin))||!fenceValid(w,p,chosen)){
            info(p,"flint.fence.offer_gone");return true;
        }
        draft=chosen;
        confirm(p,w,true,true,true,false);
        if(building)assisted=true;
        else if(draft==chosen)draft=null;
        return true;
    }
    static ActionResult bookOnBlock(PlayerEntity owner,World w,Hand hand,BlockHitResult hit){
        if(stopNearest(owner,w,hand))return ActionResult.CONSUME;
        boolean personal=owner.getStackInHand(hand).isOf(Items.PAPER);
        if(hand!=Hand.MAIN_HAND||owner.isSpectator()||(!personal&&!owner.getStackInHand(hand).isOf(Items.BOOK))
           ||!owner.getAbilities().allowModifyWorld||!Compat.reaches(owner,hit.getBlockPos())||hit.getSide()!=Direction.UP)return ActionResult.PASS;
        if(!(w instanceof ServerWorld server)||!local(server))return ActionResult.PASS;
        var near=w.getEntitiesByClass(FlintEntity.class,owner.getBoundingBox().expand(11),
            f->f.isAlive()&&f.isOwner(owner)&&!f.scouting()&&!f.fetching()&&!f.midHop()&&!f.isGuidingHome()&&f.squaredDistanceTo(owner)<=121);
        if(near.isEmpty())return ActionResult.PASS;
        FlintEntity actor=near.stream().min(java.util.Comparator.comparingDouble(owner::squaredDistanceTo)).orElseThrow();
        actor.cancelHouseReaction();
        if(personal){
            if(owner.isSneaking())actor.construction().previewBridge(owner,server,hit.getBlockPos().up(),owner.getHorizontalFacing());
            else actor.construction().previewStep(owner,server,hit.getBlockPos().up());
        }
        else actor.construction().preview(owner,server,hit.getBlockPos().up(),owner.isSneaking());
        return ActionResult.CONSUME;
    }
    private static boolean bridge(Draft d){return d.template.plan.id().equals("footbridge");}
    private boolean canReach(Draft d, Box body, Vec3d eye, double reachSq){
        return d.template.cells.stream().map(v->d.origin.add(v.offset))
              .noneMatch(pos->body.intersects(new Box(pos))||eye.squaredDistanceTo(Vec3d.ofCenter(pos))>reachSq);
    }
    private boolean safeStand(ServerWorld w, BlockPos feet){
        BlockPos floor=feet.down(), head=feet.up();
        if(w.isOutOfHeightLimit(floor)||w.isOutOfHeightLimit(head)
            ||!w.isChunkLoaded(feet)||!w.getWorldBorder().contains(feet))return false;
        var base=w.getBlockState(floor);
        return w.getBlockState(feet).isAir()&&w.getBlockState(head).isAir()&&base.getFluidState().isEmpty()
            &&!base.isOf(Blocks.MAGMA_BLOCK)&&base.isSideSolidFullSquare(w,floor,Direction.UP);
    }
    private Stand findStand(ServerWorld w, PlayerEntity p, Draft d){
        BlockPos current=flint.getBlockPos();
        Box body=flint.getBoundingBox();
        Vec3d eye=flint.getEyePos(), start=flint.getPos();
        // Prefer a spot already reached, but never place inside the companion.
        if(flint.isOnGround()&&safeStand(w,current)&&canReach(d,body,eye,16))return new Stand(current,null);
        List<BlockPos> candidates=new ArrayList<>();
        var plan=d.template.plan;
        for(int y=-1;y<=1;y++)for(int x=-2;x<=plan.width()+1;x++)for(int z=-2;z<=plan.depth()+1;z++){
            BlockPos pos=d.origin.add(x,y,z);
            Vec3d center=Vec3d.ofBottomCenter(pos), shift=center.subtract(start);
            if(pos.equals(current)||center.squaredDistanceTo(p.getPos())>100||!safeStand(w,pos)
                ||!canReach(d,body.offset(shift),eye.add(shift),13.69))continue;
            candidates.add(pos);
        }
        candidates.sort(java.util.Comparator.comparingDouble(pos->start.squaredDistanceTo(Vec3d.ofBottomCenter(pos))));
        // Bounded path search; never accept a partial route or move a player.
        for(BlockPos pos:candidates.stream().limit(16).toList()){
            Path path=flint.getNavigation().findPathTo(pos,0);
            if(path!=null&&path.reachesTarget())return new Stand(pos,path);
        }
        return null;
    }
    private static boolean supportsBridge(ServerWorld w,PlayerEntity p,Draft d){
        for(int i=0;i<d.template.cells.size();i++){
            BlockPos deck=d.origin.add(d.template.cells.get(i).offset);
            BlockPos bed=deck.down();
            if(w.isOutOfHeightLimit(deck)||!w.isChunkLoaded(deck)||!w.getWorldBorder().contains(deck)
               ||!w.canPlayerModifyAt(p,deck)||w.isOutOfHeightLimit(bed))return false;
            var below=w.getBlockState(bed);
            if(i==0||i==3){
                if(!below.isSideSolidFullSquare(w,bed,Direction.UP))return false;
            }else{
                BlockPos bottom=bed.down();
                if(!below.isOf(Blocks.WATER)||!below.getFluidState().isStill()||w.isOutOfHeightLimit(bottom)
                    ||!w.getBlockState(bottom).isSideSolidFullSquare(w,bottom,Direction.UP))return false;
            }
        }
        return true;
    }
    private boolean fits(Draft d,PlayerEntity p,ServerWorld w){
        if(!p.getAbilities().allowModifyWorld||d.personal&&!w.getGameRules().getBoolean(GameRules.DO_MOB_GRIEFING))return false;
        if(d.gap!=null)return fenceValid(w,p,d);
        if(bridge(d)){
            if(!supportsBridge(w,p,d))return false;
            return d.template.cells.stream().allMatch(v->w.getBlockState(d.origin.add(v.offset)).isAir());
        }
        BlockPos origin=d.origin;
        Plan q=d.template.plan;
        for(int x=0;x<q.width();x++)for(int z=0;z<q.depth();z++){
            BlockPos floor=origin.add(x,-1,z);
            if(!w.isChunkLoaded(floor)||!w.getWorldBorder().contains(floor)||
                    !w.getBlockState(floor).isSideSolidFullSquare(w,floor,Direction.UP))return false;
            for(int y=0;y<q.height();y++){
                BlockPos tile=origin.add(x,y,z);
                if(w.isOutOfHeightLimit(tile)||!w.canPlayerModifyAt(p,tile)||!w.getBlockState(tile).isAir())return false;
            }
        }
        return true;
    }
    private static int count(PlayerEntity p,Item item){
        int total=0;for(int i=0;i<p.getInventory().size();i++){
            ItemStack stack=p.getInventory().getStack(i);if(stack.isOf(item))total+=stack.getCount();
        }return total;
    }
    private static boolean affordable(Template t,PlayerEntity p){
        return p.isCreative()||t.materials.entrySet().stream().allMatch(e->count(p,e.getKey())>=e.getValue());
    }
    static <T> Map<T,Integer> shortage(Map<T,Integer> needed,ToIntFunction<T> available){
        Map<T,Integer> result=new LinkedHashMap<>();
        needed.forEach((item,total)->{
            int missing=total-available.applyAsInt(item);
            if(missing>0)result.put(item,missing);
        });
        return result;
    }
    private Map<Item,Integer> missingMaterials(Draft d,PlayerEntity p,int startAt){
        // Creative uses no player materials; personal builds always use the companion's bag.
        if(p.isCreative()&&!d.personal)return Map.of();
        Map<Item,Integer> needed=d.template.materials;
        if(startAt>0){
            needed=new LinkedHashMap<>();
            for(int i=startAt;i<d.template.cells.size();i++)
                needed.merge(d.template.cells.get(i).item,1,Integer::sum);
        }
        return shortage(needed,item->d.personal?flint.bag().count(item):count(p,item));
    }
    private static Text materialList(Map<Item,Integer> materials){
        MutableText amounts=Text.empty();
        boolean first=true;
        for(var e:materials.entrySet()){
            if(!first)amounts.append(", ");
            amounts.append(Text.translatable(e.getKey().getTranslationKey())).append(" ×"+e.getValue());
            first=false;
        }
        return amounts;
    }
    private void reportShortage(PlayerEntity p,Map<Item,Integer> missing){
        var first=missing.entrySet().iterator().next();
        flint.homeLine(p,Text.translatable("flint.build.shortage",materialList(Map.of(first.getKey(),first.getValue()))));
        // Display the whole list in chat when it may not fit on the action bar.
        if(missing.size()>1)p.sendMessage(Text.translatable("flint.build.shortage",materialList(missing)),false);
    }
    private static int slot(PlayerEntity p,Item item){
        for(int i=0;i<p.getInventory().size();i++)if(p.getInventory().getStack(i).isOf(item))return i;return -1;
    }
    private void info(PlayerEntity p,String key){flint.homeLine(p,key);}
    void preview(PlayerEntity p,ServerWorld w,BlockPos site,boolean reroll){
        if(active()||flint.midHop()||flint.fetching()||flint.gather().active()){info(p,"flint.build.busy");return;}
        if(reroll&&draft!=null&&draft.origin.getSquaredDistance(site)>144){info(p,"flint.build.move");return;}
        List<Draft> possible=new ArrayList<>();
        for(Template t:templates()){
            BlockPos origin=site.add(-t.plan.width()/2,0,0);
            Draft d=new Draft(t,origin,w.getTime()+PREVIEW_TICKS,false,false);
            if(fits(d,p,w))possible.add(d);
        }
        if(possible.isEmpty()){draft=null;info(p,"flint.build.no_site");return;}
        var stocked=possible.stream().filter(d->affordable(d.template,p)).toList();
        if(!stocked.isEmpty())possible=new ArrayList<>(stocked);
        if(reroll&&draft!=null){
            String last=draft.template.plan.id();
            var different=possible.stream().filter(d->!d.template.plan.id().equals(last)).toList();
            if(!different.isEmpty())possible=new ArrayList<>(different);
        }
        // The first starter plan is deliberate in Creative; survival palettes fit stock and randomize.
        draft=(!reroll&&p.isCreative())?possible.get(0):possible.get(w.random.nextInt(possible.size()));
        Plan selected=draft.template.plan;
        flint.homeLine(p,Text.translatable("flint.build.preview",Text.translatable("flint.build.plan."+selected.id()),selected.width(),selected.depth()));
        p.sendMessage(Text.translatable("flint.build.materials",materialList(draft.template.materials)),false);
        var missing=missingMaterials(draft,p,0);
        if(!missing.isEmpty())p.sendMessage(Text.translatable("flint.build.shortage",materialList(missing)),false);
        p.sendMessage(Text.translatable("flint.build.how"),false);
        outline(w,draft);
    }
    private Draft step(ServerWorld w,BlockPos site,Item stock,long expires){
        boolean needsWood=stock==null;
        Item plank=needsWood?Items.OAK_PLANKS:stock;
        if(!(plank instanceof BlockItem wood))return null;
        var state=wood.getBlock().getDefaultState();
        if(state.hasBlockEntity()||!state.getFluidState().isEmpty())return null;
        var pattern=new Plan("step",2,1,1,List.of());
        var template=new Template(pattern,List.of(new Voxel(BlockPos.ORIGIN,state,plank),
            new Voxel(new BlockPos(1,0,0),state,plank)), Map.of(plank,2));
        return new Draft(template,site,expires,true,needsWood);
    }
    private void previewStep(PlayerEntity p,ServerWorld w,BlockPos site){
        if(active()||flint.midHop()||flint.fetching()||flint.gather().active()){info(p,"flint.build.busy");return;}
        var candidate=step(w,site,flint.bag().plank(w,2),w.getTime()+PREVIEW_TICKS);
        if(candidate==null||!fits(candidate,p,w)){draft=null;info(p,"flint.build.no_site");return;}
        draft=candidate;outline(w,draft);
        info(p,draft.needsWood?"flint.build.pick_log":"flint.bag.step_preview");
    }
    void useNewLog(ServerWorld w,PlayerEntity p,Item item){
        if(draft==null||!draft.needsWood||building)return;
        if(w.getTime()>=draft.expires||p.squaredDistanceTo(flint)>OWNER_RANGE_SQ){reset();return;}
        if(!fits(draft,p,w)||flint.squaredDistanceTo(Vec3d.ofBottomCenter(draft.origin))>WORK_RANGE_SQ){
            reset();info(p,"flint.build.no_site");return;
        }
        Item plank=flint.bag().plank(w,2);
        if(plank==null){
            // Only an explicitly marked and collected log; never consume older types or drops.
            var made=flint.bag().craftPlanks(w,item);
            if(made.isEmpty()){info(p,"flint.build.craft_kept");return;}
            plank=flint.bag().plank(w,2);
            if(plank==null){
                flint.homeLine(p,Text.translatable("flint.build.pick_more",made.getCount()));
                return;
            }
            p.sendMessage(Text.translatable("flint.bag.crafted",made.getName(),made.getCount()),false);
        }
        var ready=step(w,draft.origin,plank,w.getTime()+PREVIEW_TICKS);
        if(ready==null){reset();info(p,"flint.build.no_site");return;}
        draft=ready;outline(w,draft);info(p,"flint.bag.step_preview");
    }
    private void previewBridge(PlayerEntity p,ServerWorld w,BlockPos start,Direction facing){
        if(active()||flint.midHop()||flint.fetching()||flint.gather().active()){info(p,"flint.build.busy");return;}
        Item plank=flint.bag().plank(w,4);
        if(!(plank instanceof BlockItem wood)){
            draft=null;info(p,"flint.bag.bridge_missing");return;
        }
        BlockState state=wood.getBlock().getDefaultState();
        if(state.hasBlockEntity()||!state.getFluidState().isEmpty()){draft=null;info(p,"flint.bag.bridge_missing");return;}
        BlockPos end=start.offset(facing,3);
        BlockPos origin=new BlockPos(Math.min(start.getX(),end.getX()),start.getY(),Math.min(start.getZ(),end.getZ()));
        var plan=new Plan("footbridge", Math.abs(end.getX()-start.getX())+1,
                Math.abs(end.getZ()-start.getZ())+1,1,List.of());
        List<Voxel> cells=new ArrayList<>(4);
        for(int i=0;i<4;i++)cells.add(new Voxel(start.offset(facing,i).subtract(origin),state,plank));
        var possible=new Draft(new Template(plan,List.copyOf(cells),Map.of(plank,4)),origin,w.getTime()+PREVIEW_TICKS,true,false);
        if(!fits(possible,p,w)){draft=null;info(p,"flint.bag.bridge_site");return;}
        draft=possible;outline(w,draft);info(p,"flint.bag.bridge_preview");
    }
    void bookOnFlint(PlayerEntity p,ServerWorld w,boolean personal){confirm(p,w,personal,false,false,p.isSneaking());}
    void brickOnFlint(PlayerEntity p,ServerWorld w){confirm(p,w,true,true,false,p.isSneaking());}
    private void confirm(PlayerEntity p,ServerWorld w,boolean personal,boolean fence,boolean fromOffer,boolean sneaking){
        if(!local(w)){info(p,"flint.build.solo");return;}
        if(sneaking){if(draft!=null&&draft.personal==personal&&(draft.gap!=null)==fence)stopAndReport(p);return;}
        if(building){info(p,"flint.build.busy");return;}
        if(draft==null||w.getTime()>=draft.expires){draft=null;info(p,fence?"flint.fence.select":personal?"flint.bag.step_select":"flint.build.select");return;}
        if((draft.gap!=null)!=fence){info(p,fence?"flint.fence.select":"flint.fence.confirm");return;}
        if(fence&&(!p.getAbilities().allowModifyWorld||!Compat.reaches(p,draft.origin))){
            reset();info(p,"flint.fence.invalid");return;
        }
        if(draft.personal!=personal){info(p,draft.personal?(bridge(draft)?"flint.bag.bridge_preview":"flint.bag.step_preview"):"flint.build.select");return;}
        if(!fits(draft,p,w)){boolean crossing=bridge(draft);draft=null;info(p,crossing?"flint.bag.bridge_site":"flint.build.no_site");return;}
        if(draft.needsWood){
            var plank=flint.bag().plank(w,2);
            if(plank==null){info(p,"flint.build.pick_log");return;}
            draft=step(w,draft.origin,plank,draft.expires);
            if(draft==null){info(p,"flint.build.no_site");return;}
        }
        var missing=missingMaterials(draft,p,0);
        if(!missing.isEmpty()){reportShortage(p,missing);return;}
        if(flint.squaredDistanceTo(Vec3d.ofBottomCenter(draft.origin))>WORK_RANGE_SQ){info(p,"flint.build.move");return;}
        Stand stand=personal?findStand(w,p,draft):null;
        if(personal&&stand==null){info(p,"flint.build.no_stand");return;}
        flint.prepareConstruction();
        if(stand!=null&&stand.route!=null){
            flint.setSitting(false);
            if(!flint.getNavigation().startMovingAlong(stand.route,.93)){
                flint.setSitting(true);info(p,"flint.build.no_stand");return;
            }
            workSpot=stand.feet;workDeadline=w.getTime()+130;
            flint.equipStack(EquipmentSlot.MAINHAND,new ItemStack(draft.template.cells.get(0).item));
        }
        building=true;nextVoxel=0;nextPlacement=w.getTime()+18;pauseUntil=0;nextHint=0;
        info(p,workSpot!=null?"flint.build.walk_to_stand":"flint.build.start");
        p.sendMessage(Text.translatable(fromOffer?"flint.fence.offer_stop":fence?"flint.fence.stop_tip":"flint.build.stop_tip"),false);
    }
    private static void outline(ServerWorld w,Draft d){
        var q=d.template.plan;var o=d.origin;
        for(int i=0;i<=q.width();i++){
            at(w,o.getX()+i,o.getY()+.15,o.getZ());
            at(w,o.getX()+i,o.getY()+.15,o.getZ()+q.depth());
        }
        for(int i=1;i<q.depth();i++){
            at(w,o.getX(),o.getY()+.15,o.getZ()+i);
            at(w,o.getX()+q.width(),o.getY()+.15,o.getZ()+i);
        }
        for(int y=1;y<=q.height();y++)at(w,o.getX(),o.getY()+y,o.getZ());
        // Hint at the actual roof/height: mark the highest authored voxel per x column.
        for(int x=0;x<q.width();x++){
            BlockPos roof=null;
            for(Voxel v:d.template.cells)
                if(v.offset.getX()==x&&(roof==null||v.offset.getY()>roof.getY()))roof=v.offset;
            if(roof!=null)at(w,o.getX()+roof.getX()+.5,o.getY()+roof.getY()+1.13,o.getZ()+roof.getZ()+.5);
        }
    }
    private static void at(ServerWorld w,double x,double y,double z){
        w.spawnParticles(ParticleTypes.END_ROD,x,y,z,1,0,.07,0,0);
    }
    void abandon(){if(building){reset();flint.setSitting(false);}}
    private void reset(){
        boolean active=building;
        boolean returnToFollow=assisted;assisted=false;offer=null;
        draft=null;building=false;nextVoxel=0;
        if(workSpot!=null){
            workSpot=null;flint.getNavigation().stop();flint.setSitting(true);
        }
        if(active)flint.equipStack(EquipmentSlot.MAINHAND,ItemStack.EMPTY);
        if(returnToFollow&&flint.isAlive())flint.setSitting(false);
    }
    void tick(ServerWorld w,PlayerEntity p){
        if(draft==null)return;
        if(p==null||!p.isAlive()||p.isSpectator()||!local(w)||p.getWorld()!=w||p.squaredDistanceTo(flint)>OWNER_RANGE_SQ){
            reset();return;
        }
        long now=w.getTime();
        if(!building){
            if(now>=draft.expires){draft=null;return;}
            if((now+flint.getId())%9==0)outline(w,draft);
            return;
        }
        if(workSpot!=null){
            if(!safeStand(w,workSpot)||!fits(draft,p,w)){
                reset();info(p,"flint.build.interrupted");return;
            }
            if(flint.isOnGround()&&flint.getBlockPos().equals(workSpot)
                &&canReach(draft,flint.getBoundingBox(),flint.getEyePos(),16)){
                workSpot=null;flint.getNavigation().stop();flint.setSitting(true);
                nextPlacement=now+14;
                info(p,"flint.build.start");
            }else if(now>=workDeadline||flint.getNavigation().isIdle()){
                reset();info(p,"flint.build.no_stand");
            }
            return;
        }
        if(now<nextPlacement)return;
        var voxel=draft.template.cells.get(nextVoxel);
        BlockPos pos=draft.origin.add(voxel.offset);
        boolean crossing=bridge(draft), fence=draft.gap!=null;
        if(fence&&(!fenceValid(w,p,draft)||!Compat.reaches(p,pos)
            ||w.raycast(new net.minecraft.world.RaycastContext(flint.getEyePos(),Vec3d.ofCenter(pos),
                net.minecraft.world.RaycastContext.ShapeType.COLLIDER,net.minecraft.world.RaycastContext.FluidHandling.NONE,flint))
                .getType()!=net.minecraft.util.hit.HitResult.Type.MISS
            ||!w.getOtherEntities(null,new Box(pos).expand(0,.5,0),
                e->e instanceof LivingEntity&&e.isAlive()||Compat.vehicle(e)).isEmpty())){
            reset();info(p,"flint.build.interrupted");return;
        }
        if(!w.isChunkLoaded(pos)||!w.canPlayerModifyAt(p,pos)||!w.getWorldBorder().contains(pos)
            ||!p.getAbilities().allowModifyWorld||draft.personal&&(!w.getGameRules().getBoolean(GameRules.DO_MOB_GRIEFING)
            ||flint.getEyePos().squaredDistanceTo(Vec3d.ofCenter(pos))>16
            ||(crossing?!supportsBridge(w,p,draft):!w.getBlockState(pos.down()).isSideSolidFullSquare(w,pos.down(),Direction.UP)))
            ||!w.getBlockState(pos).isAir()||flint.getPos().squaredDistanceTo(Vec3d.ofCenter(pos))>WORK_RANGE_SQ){
            reset();info(p,"flint.build.interrupted");return;
        }
        if(!w.getOtherEntities(null,new Box(pos),e->e instanceof LivingEntity&&e.isAlive()).isEmpty()){
            if(pauseUntil==0)pauseUntil=now+180;
            if(now>=pauseUntil){reset();info(p,"flint.build.interrupted");}
            else if(now>=nextHint){info(p,"flint.build.step_aside");nextHint=now+70;}
            return;
        }
        pauseUntil=0;
        boolean own=draft.personal;
        int slot=own||p.isCreative()?-1:slot(p,voxel.item);
        if(own?flint.bag().count(voxel.item)<=0:!p.isCreative()&&slot<0){
            var missing=missingMaterials(draft,p,nextVoxel);
            reset();
            if(missing.isEmpty())info(p,"flint.build.interrupted");else reportShortage(p,missing);
            return;
        }
        if(!w.setBlockState(pos,voxel.state,Block.NOTIFY_ALL)){
            reset();info(p,"flint.build.interrupted");return;
        }
        if(own)flint.bag().spend(voxel.item);
        if(slot>=0){p.getInventory().getStack(slot).decrement(1);p.getInventory().markDirty();}
        if(own||nextVoxel%5==0){
            if(!flint.getMainHandStack().isOf(voxel.item))flint.equipStack(EquipmentSlot.MAINHAND,new ItemStack(voxel.item));
            flint.getLookControl().lookAt(pos.getX()+.5,pos.getY()+.5,pos.getZ()+.5,45,45);
            flint.swingHand(Hand.MAIN_HAND);
            w.spawnParticles(ParticleTypes.END_ROD,pos.getX()+.5,pos.getY()+.8,pos.getZ()+.5,2,.14,.12,.14,.02);
        }
        if(++nextVoxel>=draft.template.cells.size()){
            Draft finished=draft;
            reset();
            if(fence){
                flint.fenceCompleted(w,p,pos);
                return;
            }
            info(p,crossing?"flint.bag.bridge_done":own?"flint.bag.step_done":"flint.build.done");
            if(!own){ // Only reached after the final block was placed and paid for.
                var plan=finished.template.plan;
                flint.houseCompleted(w,p,finished.origin,plan.width(),plan.depth(),plan.height(),
                    finished.template.cells.stream().map(v->finished.origin.add(v.offset)).toList());
            }
            return;
        }
        nextPlacement=now+(own?30:2);
    }
}
