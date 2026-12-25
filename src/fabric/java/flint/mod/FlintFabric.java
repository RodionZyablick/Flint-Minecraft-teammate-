package flint.mod;

import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.fabricmc.fabric.api.event.player.UseItemCallback;
import net.fabricmc.fabric.api.object.builder.v1.entity.FabricDefaultAttributeRegistry;
import net.minecraft.util.TypedActionResult;
//#if MC>=1.19.3
import net.minecraft.registry.Registries;
import net.minecraft.registry.Registry;
//#else
import net.minecraft.util.registry.Registry;
//#endif

public final class FlintFabric implements ModInitializer {
    @Override public void onInitialize(){
        //#if MC>=1.19.3
        Registry.register(Registries.ENTITY_TYPE,FlintMod.id("companion"),FlintMod.flint());
        Registry.register(Registries.ITEM,FlintMod.id("companion_spawn_egg"),FlintMod.egg());
        //#else
        Registry.register(Registry.ENTITY_TYPE,FlintMod.id("companion"),FlintMod.flint());
        Registry.register(Registry.ITEM,FlintMod.id("companion_spawn_egg"),FlintMod.egg());
        //#endif
        FabricDefaultAttributeRegistry.register(FlintMod.flint(),FlintEntity.attributes());
        ServerTickEvents.END_SERVER_TICK.register(FlintMod::serverTick);
        net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents.AFTER_DEATH.register(FlintMod::died);
        net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents.AFTER.register((w,p,pos,state,block)->FlintMod.broke(w,p,pos,state));
        net.fabricmc.fabric.api.message.v1.ServerMessageEvents.CHAT_MESSAGE.register((message,sender,type)->FlintMod.chat(sender,message.getSignedContent()
            //#if MC<1.19.3
            .plain()
            //#endif
            ));
        UseBlockCallback.EVENT.register(FlintMod::useBlock);
        UseItemCallback.EVENT.register((p,w,h)->new TypedActionResult<>(FlintMod.useItem(p,w,h),p.getStackInHand(h)));
        //#if MC>=1.19.3
        net.fabricmc.fabric.api.itemgroup.v1.ItemGroupEvents.modifyEntriesEvent(net.minecraft.item.ItemGroups.SPAWN_EGGS)
            .register(entries->entries.add(FlintMod.egg()));
        //#endif
    }
}
