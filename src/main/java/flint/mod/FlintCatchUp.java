package flint.mod;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ChunkTicketType;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.TeleportTarget;

/**
 * Brings a following companion back when walking can no longer do it.
 * Runs from the server tick, because an entity left outside the simulation
 * distance stops ticking and could never catch up by itself.
 */
final class FlintCatchUp {
    private static final int PERIOD=10;
    /** Past this range the walking follow gives up, so do not wait for a path. */
    static final double FAR_SQ=400;
    /** Closer than this, only a companion that has made no progress is moved. */
    static final double STUCK_SQ=100;
    static final int STUCK_TICKS=80;

    private static final int RECALLS=5, RECALL_PERIOD=40;

    /** Last known place of a follower. Its chunk can unload before the first check after a long jump. */
    private static final class Trail {
        final ServerWorld world;
        final BlockPos pos;
        int recalls, nextRecall;
        Trail(ServerWorld world,BlockPos pos){this.world=world;this.pos=pos;}
    }
    private static final Map<UUID,Trail> TRAILS=new HashMap<>();

    private Vec3d anchor;
    private long anchoredAt;

    static void init(){
        ServerTickEvents.END_SERVER_TICK.register(FlintCatchUp::tick);
        ServerLifecycleEvents.SERVER_STOPPED.register(server->TRAILS.clear());
    }

    private static void tick(MinecraftServer server){
        if(server.isDedicated()||server.getPlayerManager().getCurrentPlayerCount()!=1
            ||server.getTicks()%PERIOD!=0)return;
        ServerPlayerEntity owner=server.getPlayerManager().getPlayerList().getFirst();
        if(!owner.isAlive()||owner.isSpectator())return;
        Set<UUID> seen=new HashSet<>();
        for(ServerWorld world:server.getWorlds()){
            // Copy first: moving to another dimension changes the list being read.
            // Compare ids: isOwner() only finds an owner who is in the companion's own dimension.
            List<FlintEntity> companions=new ArrayList<>(world.getEntitiesByType(FlintMod.FLINT,
                f->owner.getUuid().equals(f.getOwnerUuid())));
            for(FlintEntity flint:companions){
                seen.add(flint.getUuid());
                // A chunk that stopped ticking cannot end the fishing by itself.
                if(flint.getWorld()!=owner.getWorld()||flint.squaredDistanceTo(owner)>FAR_SQ)flint.fishing().stop(null,null);
                if(!flint.isAlive()||!flint.freeToFollow()){TRAILS.remove(flint.getUuid());continue;}
                TRAILS.put(flint.getUuid(),new Trail(world,flint.getBlockPos()));
                if(flint.catchUp().needed(flint,owner,world.getTime()))bring(flint,owner);
            }
        }
        recall(server,seen);
    }

    /** Briefly loads the place where a follower was left, so that the next check can find it. */
    private static void recall(MinecraftServer server,Set<UUID> seen){
        TRAILS.entrySet().removeIf(entry->{
            Trail trail=entry.getValue();
            if(seen.contains(entry.getKey())||server.getTicks()<trail.nextRecall)return false;
            if(trail.recalls++>=RECALLS)return true;
            trail.nextRecall=server.getTicks()+RECALL_PERIOD;
            trail.world.getChunkManager().addTicket(ChunkTicketType.PORTAL,new ChunkPos(trail.pos),3,trail.pos);
            return false;
        });
    }

    private boolean needed(FlintEntity flint,ServerPlayerEntity owner,long now){
        if(flint.getWorld()!=owner.getWorld())return true;
        double gap=flint.squaredDistanceTo(owner);
        if(gap>FAR_SQ)return true;
        if(gap<=STUCK_SQ||anchor==null||anchor.squaredDistanceTo(flint.getPos())>1){
            anchor=flint.getPos();anchoredAt=now;return false;
        }
        return now-anchoredAt>=STUCK_TICKS;
    }

    static void bring(FlintEntity flint,ServerPlayerEntity owner){
        ServerWorld to=owner.getServerWorld();
        Vec3d spot=landing(to,owner);
        if(spot==null)return; // Mid-air, over water or in a tight tunnel: try again shortly.
        flint.prepareCatchUp();
        TRAILS.put(flint.getUuid(),new Trail(to,BlockPos.ofFloored(spot)));
        flint.catchUp().anchor=null;
        if(flint.getWorld()==to){
            flint.teleport(to,spot.x,spot.y,spot.z,Set.of(),owner.getYaw(),0);
        }else flint.teleportTo(new TeleportTarget(to,spot,Vec3d.ZERO,owner.getYaw(),0,TeleportTarget.NO_OP));
    }

    /** Nearest safe floor, behind the owner when possible so the arrival is not in their face. */
    static Vec3d landing(ServerWorld w,ServerPlayerEntity owner){
        BlockPos base=owner.getBlockPos();
        Vec3d look=owner.getRotationVec(1).multiply(1,0,1);
        Vec3d best=null;
        double bestScore=Double.MAX_VALUE;
        for(int dx=-4;dx<=4;dx++)for(int dz=-4;dz<=4;dz++)for(int dy=-2;dy<=2;dy++){
            int flat=dx*dx+dz*dz;
            if(flat<3||flat>16)continue;
            BlockPos p=base.add(dx,dy,dz);
            if(!FlintCover.footing(w,p))continue;
            Vec3d at=Vec3d.ofBottomCenter(p);
            double score=flat+Math.abs(dy)*4+(look.x*dx+look.z*dz>0?20:0);
            if(score>=bestScore||!w.getOtherEntities(null,
                new Box(at.x-.3,at.y,at.z-.3,at.x+.3,at.y+1.8,at.z+.3)).isEmpty())continue;
            best=at;bestScore=score;
        }
        return best;
    }
}
