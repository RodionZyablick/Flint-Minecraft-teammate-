package flint.mod;

import net.minecraft.util.ActionResult;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;

final class FlintNeoForgeClient {
    private FlintNeoForgeClient(){}
    static void init(IEventBus modBus){
        modBus.addListener((EntityRenderersEvent.RegisterRenderers e)->FlintClient.registerRenderer(e::registerEntityRenderer));
        NeoForge.EVENT_BUS.addListener((PlayerInteractEvent.RightClickBlock e)->{
            var result=FlintClient.useBlock(e.getEntity(),e.getLevel(),e.getHand(),e.getHitVec());
            if(result!=ActionResult.PASS){e.setCancellationResult(result);e.setCanceled(true);}
        });
        NeoForge.EVENT_BUS.addListener(net.neoforged.bus.api.EventPriority.HIGHEST,(PlayerInteractEvent.EntityInteractSpecific e)->{
            var result=FlintClient.useEntity(e.getEntity(),e.getLevel(),e.getHand(),e.getTarget());
            if(result!=ActionResult.PASS){e.setCancellationResult(result);e.setCanceled(true);}
        });
    }
}
