package flint.mod;

import net.minecraft.util.ActionResult;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.EntityAttributeCreationEvent;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;
import net.minecraftforge.fml.loading.FMLEnvironment;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegisterEvent;

@Mod("flint")
public final class FlintForge {
    public FlintForge(){
        var modBus=FMLJavaModLoadingContext.get().getModEventBus();
        modBus.addListener((RegisterEvent e)->{
            e.register(ForgeRegistries.Keys.ENTITY_TYPES,FlintMod.id("companion"),FlintMod::flint);
            e.register(ForgeRegistries.Keys.ITEMS,FlintMod.id("companion_spawn_egg"),FlintMod::egg);
        });
        modBus.addListener((EntityAttributeCreationEvent e)->e.put(FlintMod.flint(),FlintEntity.attributes().build()));
        //#if MC>=1.20
        modBus.addListener((net.minecraftforge.event.BuildCreativeModeTabContentsEvent e)->{
            if(e.getTabKey()==net.minecraft.item.ItemGroups.SPAWN_EGGS)e.accept(FlintMod::egg);
        });
        //#elseif MC>=1.19.3
        modBus.addListener((net.minecraftforge.event.CreativeModeTabEvent.BuildContents e)->{
            if(e.getTab()==net.minecraft.item.ItemGroups.SPAWN_EGGS)e.accept(FlintMod::egg);
        });
        //#endif
        MinecraftForge.EVENT_BUS.addListener((TickEvent.ServerTickEvent e)->{
            if(e.phase==TickEvent.Phase.END)FlintMod.serverTick(e.getServer());
        });
        MinecraftForge.EVENT_BUS.addListener((PlayerInteractEvent.RightClickBlock e)->
            answer(e,FlintMod.useBlock(e.getEntity(),e.getLevel(),e.getHand(),e.getHitVec())));
        MinecraftForge.EVENT_BUS.addListener((PlayerInteractEvent.RightClickItem e)->
            answer(e,FlintMod.useItem(e.getEntity(),e.getLevel(),e.getHand())));
        // Last, so that a death or a break cancelled by another mod is not noticed.
        MinecraftForge.EVENT_BUS.addListener(net.minecraftforge.eventbus.api.EventPriority.LOWEST,(net.minecraftforge.event.entity.living.LivingDeathEvent e)->FlintMod.died(e.getEntity(),e.getSource()));
        MinecraftForge.EVENT_BUS.addListener(net.minecraftforge.eventbus.api.EventPriority.LOWEST,(net.minecraftforge.event.level.BlockEvent.BreakEvent e)->
            FlintMod.broke(e.getPlayer().getWorld(),e.getPlayer(),e.getPos(),e.getState()));
        MinecraftForge.EVENT_BUS.addListener(net.minecraftforge.eventbus.api.EventPriority.LOWEST,(net.minecraftforge.event.ServerChatEvent e)->FlintMod.chat(e.getPlayer(),e.getRawText()));
        if(FMLEnvironment.dist==Dist.CLIENT)FlintForgeClient.init(modBus);
    }
    static void answer(PlayerInteractEvent e,ActionResult result){
        if(result==ActionResult.PASS)return;
        e.setCancellationResult(result);
        e.setCanceled(true);
    }
}
