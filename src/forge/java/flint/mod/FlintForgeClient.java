package flint.mod;

import net.minecraftforge.client.event.EntityRenderersEvent;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.eventbus.api.IEventBus;

final class FlintForgeClient {
    private FlintForgeClient(){}
    static void init(IEventBus modBus){
        modBus.addListener((EntityRenderersEvent.RegisterRenderers e)->FlintClient.registerRenderer(e::registerEntityRenderer));
        MinecraftForge.EVENT_BUS.addListener((PlayerInteractEvent.RightClickBlock e)->{
            if(!e.isCanceled())FlintForge.answer(e,FlintClient.useBlock(e.getEntity(),e.getLevel(),e.getHand(),e.getHitVec()));
        });
        MinecraftForge.EVENT_BUS.addListener(net.minecraftforge.eventbus.api.EventPriority.HIGHEST,(PlayerInteractEvent.EntityInteractSpecific e)->
            FlintForge.answer(e,FlintClient.useEntity(e.getEntity(),e.getLevel(),e.getHand(),e.getTarget())));
    }
}
