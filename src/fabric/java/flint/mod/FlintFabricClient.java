package flint.mod;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.rendering.v1.EntityRendererRegistry;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;

public final class FlintFabricClient implements ClientModInitializer {
    @Override public void onInitializeClient(){
        FlintClient.registerRenderer(EntityRendererRegistry::register);
        UseBlockCallback.EVENT.register(FlintClient::useBlock);
        UseEntityCallback.EVENT.register((p,w,h,target,hit)->FlintClient.useEntity(p,w,h,target));
    }
}
