package flint.mod;

import net.minecraft.server.MinecraftServer;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.world.World;

/**
 * Orders from the action wheel. Flint only works for the host of a single-player world, so an order goes straight
 * to the integrated server's thread instead of through a network channel; the server side validates everything again.
 */
final class FlintControl {
    // Append only: these names are used by the client screens.
    enum Action { FOLLOW, WAIT, BUILD, STOP, SCOUT, QUIET, TALK, BUILDER, FARMER, HOME, MARK_HOME, DEPOSIT, PICK_RESOURCE, TORCH, TAKE_CHEST, CRAFT_STICKS, CRAFT_PICK, CRAFT_TORCH, MINER, STORY, FISH, PET, PLAY }
    private FlintControl(){}

    static void submit(MinecraftServer server,java.util.UUID player,int entity,Action action){
        server.execute(()->{
            var p=server.getPlayerManager().getPlayer(player);
            if(p==null||p.currentScreenHandler!=p.playerScreenHandler)return;
            if(((World)p.getWorld()) instanceof ServerWorld w&&w.getEntityById(entity) instanceof FlintEntity f)FlintGuardrail.run("an order",()->f.act(w,p,action));
        });
    }
}
