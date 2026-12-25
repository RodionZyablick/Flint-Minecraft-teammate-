package flint.mod;

import java.util.UUID;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.hit.HitResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.GameMode;
import net.minecraft.world.PersistentState;
import net.minecraft.world.RaycastContext;

/** One managed ally in a newly created single-player Survival world. */
final class FlintArrival extends PersistentState {
    private static final int NEW_WORLD_WINDOW=400, RETURN_DELAY=120;
    private static FlintArrival load(ServerWorld world){
        var manager=world.getPersistentStateManager();
        //#if MC>=1.20.5
        return manager.getOrCreate(new Type<>(FlintArrival::new,(nbt,registries)->read(nbt),null),"flint_arrival");
        //#elseif MC>=1.20.2
        return manager.getOrCreate(new Type<>(FlintArrival::new,FlintArrival::read,null),"flint_arrival");
        //#else
        return manager.getOrCreate(FlintArrival::read,FlintArrival::new,"flint_arrival");
        //#endif
    }
    private enum Status { NEW, WAITING, DONE, SKIP, RETURN_PENDING }
    private Status status=Status.NEW;
    private UUID companion, player;
    private long returnAfter;
    private NbtCompound continuity=new NbtCompound();
    private static FlintArrival read(NbtCompound nbt){
        FlintArrival arrival=new FlintArrival();
        try {arrival.status=Status.valueOf(nbt.getString("Status"));}
        catch(IllegalArgumentException e){arrival.status=Status.SKIP;}
        if(nbt.containsUuid("Companion"))arrival.companion=nbt.getUuid("Companion");
        if(nbt.containsUuid("Player"))arrival.player=nbt.getUuid("Player");
        arrival.returnAfter=nbt.getLong("ReturnAfter");
        arrival.continuity=nbt.getCompound("Continuity");
        if(arrival.status==Status.RETURN_PENDING&&(arrival.companion==null||arrival.player==null))
            arrival.status=Status.SKIP;
        else if(arrival.companion!=null&&arrival.status!=Status.RETURN_PENDING)arrival.status=Status.DONE;
        return arrival;
    }
    //#if MC>=1.20.5
    @Override public NbtCompound writeNbt(NbtCompound nbt,net.minecraft.registry.RegistryWrapper.WrapperLookup registries){
    //#else
    @Override public NbtCompound writeNbt(NbtCompound nbt){
    //#endif
        nbt.putString("Status",status.name());
        if(companion!=null)nbt.putUuid("Companion",companion);
        if(player!=null)nbt.putUuid("Player",player);
        if(status==Status.RETURN_PENDING){nbt.putLong("ReturnAfter",returnAfter);nbt.put("Continuity",continuity);}
        return nbt;
    }
    static void tick(MinecraftServer server){FlintGuardrail.run("the arrival check",()->arrive(server));}
    private static void arrive(MinecraftServer server){
        if(server.isDedicated()||server.getPlayerManager().getCurrentPlayerCount()!=1)return;
        ServerWorld world=server.getOverworld();
        if(world.getTime()%20!=0)return;
        var owner=server.getPlayerManager().getPlayerList().get(0);
        if(owner.getWorld()!=world)return;
        var state=load(world);
        if(state.status==Status.NEW){
            state.status=world.getTime()<=NEW_WORLD_WINDOW&&server.getDefaultGameMode()==GameMode.SURVIVAL
                &&owner.interactionManager.getGameMode()==GameMode.SURVIVAL?Status.WAITING:Status.SKIP;
            state.markDirty();
        }
        if((state.status!=Status.WAITING&&state.status!=Status.RETURN_PENDING)||!owner.isAlive()||!owner.isOnGround()
            ||owner.interactionManager.getGameMode()!=GameMode.SURVIVAL)return;
        boolean returning=state.status==Status.RETURN_PENDING;
        if(returning){
            if(!owner.getUuid().equals(state.player)||world.getTime()<state.returnAfter)return;
            // Unloading cannot request a return. A still-present UUID must clear its death animation first.
            for(var dimension:server.getWorlds()){
                var present=dimension.getEntity(state.companion);
                if(present!=null){
                    if(present instanceof FlintEntity f&&f.isAlive()&&f.isOwner(owner))state.finish(f.getUuid(),owner.getUuid());
                    return;
                }
            }
        }
        var nearby=world.getEntitiesByClass(FlintEntity.class,owner.getBoundingBox().expand(24),
            actor->actor.isAlive()&&actor.isOwner(owner));
        if(!nearby.isEmpty()){
            // Adopt a sole existing local ally on first entry; never spawn another beside a living ally.
            if(!returning&&nearby.size()==1)state.finish(nearby.get(0).getUuid(),owner.getUuid());
            return;
        }
        var at=arrivalSpot(world,owner);
        // Tree tops, slopes and thickets have no tidy spot in view: settle for any safe one nearby.
        if(at==null)at=FlintCatchUp.landing(world,owner);
        if(at==null||!world.getEntitiesByClass(net.minecraft.entity.mob.HostileEntity.class,owner.getBoundingBox().expand(8),
            mob->mob.isAlive()&&owner.squaredDistanceTo(mob)<=64&&owner.canSee(mob)).isEmpty())return;
        var companion=FlintMod.flint().create(world);
        if(companion==null)return;
        if(returning){
            companion.setUuid(state.companion);
            companion.restoreContinuity(state.continuity);
        }
        var face=owner.getPos().subtract(at);
        float yaw=(float)Math.toDegrees(Math.atan2(-face.x,face.z));
        companion.refreshPositionAndAngles(at.x,at.y,at.z,yaw,0);
        companion.setBodyYaw(yaw);companion.setHeadYaw(yaw);
        // Pair without triggering vanilla tame-an-animal advancement at world creation.
        companion.setOwnerUuid(owner.getUuid());
        //#if MC>=1.20.5
        companion.setTamed(true,true);
        //#else
        companion.setTamed(true);
        //#endif
        companion.setPersistent();
        companion.setSitting(false);
        if(world.spawnEntity(companion)){
            state.finish(companion.getUuid(),owner.getUuid());
            companion.homeLine(owner,returning?"flint.arrival.return":"flint.arrival.hello");
        }
    }
    static void died(ServerWorld dimension,FlintEntity actor){
        var server=dimension.getServer();
        if(!FlintConstruction.local(dimension)||actor.getOwnerUuid()==null)return;
        ServerWorld world=server.getOverworld();
        var state=load(world);
        var owner=server.getPlayerManager().getPlayer(actor.getOwnerUuid());
        if(state.status!=Status.DONE||!actor.getUuid().equals(state.companion)||owner==null
            ||state.player!=null&&!state.player.equals(owner.getUuid()))return;
        state.status=Status.RETURN_PENDING;
        state.player=owner.getUuid();
        state.returnAfter=world.getTime()+RETURN_DELAY;
        state.continuity=actor.saveContinuity();
        state.markDirty();
        // TameableEntity already sends the localized vanilla cause to the owner.
    }
    private void finish(UUID uuid,UUID owner){
        status=Status.DONE;companion=uuid;player=owner;continuity=new NbtCompound();returnAfter=0;markDirty();
    }
    private static Vec3d arrivalSpot(ServerWorld w,PlayerEntity owner){
        Direction front=owner.getHorizontalFacing();
        var right=front.rotateYClockwise();
        BlockPos bases=owner.getBlockPos();
        for(int dy:new int[]{0,1,-1,2,-2})
            for(Direction d:new Direction[]{front,right,right.getOpposite(),front.getOpposite()})
                for(int i:new int[]{2,3,4}){
                    BlockPos p=bases.offset(d,i).up(dy);
                    if(!w.isChunkLoaded(p)||!w.getWorldBorder().contains(p)||!FlintCover.footing(w,p)||!w.isAir(p)||!w.isAir(p.up())
                        ||w.getBlockState(p.down()).isOf(net.minecraft.block.Blocks.CACTUS))continue;
                    Vec3d at=Vec3d.ofBottomCenter(p);
                    if(!w.getOtherEntities(null,new Box(at.x-.32,at.y,at.z-.32,at.x+.32,at.y+1.8,at.z+.32)).isEmpty())continue;
                    if(w.raycast(new RaycastContext(owner.getEyePos(),at.add(0,1.1,0),RaycastContext.ShapeType.COLLIDER,
                        RaycastContext.FluidHandling.ANY,owner)).getType()==HitResult.Type.MISS)return at;
                }
        return null;
    }
}
