package flint.mod;

import net.minecraft.util.ActionResult;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.loading.FMLEnvironment;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.BuildCreativeModeTabContentsEvent;
import net.neoforged.neoforge.event.entity.EntityAttributeCreationEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.registries.RegisterEvent;
import net.minecraft.registry.RegistryKeys;

@Mod("flint")
public final class FlintNeoForge {
    public FlintNeoForge(IEventBus modBus){
        modBus.addListener((RegisterEvent e)->{
            e.register(RegistryKeys.ENTITY_TYPE,FlintMod.id("companion"),FlintMod::flint);
            e.register(RegistryKeys.ITEM,FlintMod.id("companion_spawn_egg"),FlintMod::egg);
        });
        modBus.addListener((EntityAttributeCreationEvent e)->e.put(FlintMod.flint(),FlintEntity.attributes().build()));
        modBus.addListener((BuildCreativeModeTabContentsEvent e)->{
            if(e.getTabKey()==net.minecraft.item.ItemGroups.SPAWN_EGGS)e.add(new net.minecraft.item.ItemStack(FlintMod.egg()));
        });
        //#if MC>=1.20.5
        NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.event.tick.ServerTickEvent.Post e)->FlintMod.serverTick(e.getServer()));
        //#else
        NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.event.TickEvent.ServerTickEvent e)->{
            if(e.phase==net.neoforged.neoforge.event.TickEvent.Phase.END)FlintMod.serverTick(e.getServer());
        });
        //#endif
        NeoForge.EVENT_BUS.addListener((PlayerInteractEvent.RightClickBlock e)->{
            var result=FlintMod.useBlock(e.getEntity(),e.getLevel(),e.getHand(),e.getHitVec());
            if(result!=ActionResult.PASS){e.setCancellationResult(result);e.setCanceled(true);}
        });
        NeoForge.EVENT_BUS.addListener((PlayerInteractEvent.RightClickItem e)->{
            var result=FlintMod.useItem(e.getEntity(),e.getLevel(),e.getHand());
            if(result!=ActionResult.PASS){e.setCancellationResult(result);e.setCanceled(true);}
        });
        // Last, so that a death or a break cancelled by another mod is not noticed.
        NeoForge.EVENT_BUS.addListener(net.neoforged.bus.api.EventPriority.LOWEST,(net.neoforged.neoforge.event.entity.living.LivingDeathEvent e)->FlintMod.died(e.getEntity(),e.getSource()));
        NeoForge.EVENT_BUS.addListener(net.neoforged.bus.api.EventPriority.LOWEST,(net.neoforged.neoforge.event.level.BlockEvent.BreakEvent e)->
            FlintMod.broke(e.getPlayer().getWorld(),e.getPlayer(),e.getPos(),e.getState()));
        NeoForge.EVENT_BUS.addListener(net.neoforged.bus.api.EventPriority.LOWEST,(net.neoforged.neoforge.event.ServerChatEvent e)->FlintMod.chat(e.getPlayer(),e.getRawText()));
        if(FMLEnvironment.dist==Dist.CLIENT)FlintNeoForgeClient.init(modBus);
    }
}
