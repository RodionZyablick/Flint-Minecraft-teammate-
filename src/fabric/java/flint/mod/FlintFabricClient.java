package flint.mod;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.rendering.v1.EntityRendererRegistry;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;

public final class FlintFabricClient implements ClientModInitializer {
    @Override public void onInitializeClient(){
        FlintClient.registerRenderer(EntityRendererRegistry::register);
        UseBlockCallback.EVENT.register(FlintClient::useBlock);
        // Before mods that also use Shift + right click on creatures, such as those that carry them.
        var first=FlintMod.id("first");
        UseEntityCallback.EVENT.addPhaseOrdering(first,net.fabricmc.fabric.api.event.Event.DEFAULT_PHASE);
        UseEntityCallback.EVENT.register(first,(p,w,h,target,hit)->FlintClient.useEntity(p,w,h,target));
    }
}
