package flint.mod;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.fabricmc.fabric.api.event.player.UseItemCallback;
import net.fabricmc.fabric.api.itemgroup.v1.ItemGroupEvents;
import net.fabricmc.fabric.api.object.builder.v1.entity.FabricDefaultAttributeRegistry;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.SpawnGroup;
import net.minecraft.item.Item;
import net.minecraft.item.SpawnEggItem;
import net.minecraft.registry.Registries;
import net.minecraft.registry.Registry;
import net.minecraft.registry.RegistryKey;
import net.minecraft.registry.RegistryKeys;
import net.minecraft.util.Identifier;

public final class FlintMod implements ModInitializer {
    public static final EntityType<FlintEntity> FLINT = Registry.register(
        Registries.ENTITY_TYPE, id("companion"),
        EntityType.Builder.create(FlintEntity::new, SpawnGroup.CREATURE)
            .dimensions(0.6f, 1.8f).maxTrackingRange(8).build("flint:companion")
    );
    public static Identifier id(String path) { return Identifier.of("flint",path); }
    @Override public void onInitialize() {
        FlintControl.init();
        FlintArrival.init();
        FlintCatchUp.init();
        FlintSpeech.init();
        FlintLife.init();
        UseBlockCallback.EVENT.register(FlintDeposit::mark);
        UseBlockCallback.EVENT.register((p,w,h,hit)->FlintFetch.suppressPrediction(p,w,h)
            ?net.minecraft.util.ActionResult.SUCCESS:FlintFetch.command(p,w,h)
            ?net.minecraft.util.ActionResult.CONSUME:net.minecraft.util.ActionResult.PASS);
        UseItemCallback.EVENT.register((p,w,h)->FlintFetch.suppressPrediction(p,w,h)
            ?net.minecraft.util.TypedActionResult.success(p.getStackInHand(h)):FlintFetch.command(p,w,h)
            ?net.minecraft.util.TypedActionResult.consume(p.getStackInHand(h))
            :net.minecraft.util.TypedActionResult.pass(p.getStackInHand(h)));
        UseBlockCallback.EVENT.register(FlintConstruction::bookOnBlock);
        UseBlockCallback.EVENT.register(FlintConstruction::markFence);
        UseItemCallback.EVENT.register(FlintConstruction::bookInAir);
        UseBlockCallback.EVENT.register(FlintGather::markResource);
        UseBlockCallback.EVENT.register(FlintGather::mark);
        UseBlockCallback.EVENT.register(FlintGather::markWheat);
        UseItemCallback.EVENT.register((p,w,h)->FlintScout.recallNear(p,w,h)
            ?net.minecraft.util.TypedActionResult.consume(p.getStackInHand(h))
            :net.minecraft.util.TypedActionResult.pass(p.getStackInHand(h)));
        UseBlockCallback.EVENT.register((p,w,h,hit)->FlintScout.recallNear(p,w,h)
            ?net.minecraft.util.ActionResult.CONSUME:net.minecraft.util.ActionResult.PASS);
        FabricDefaultAttributeRegistry.register(FLINT, FlintEntity.attributes());
        var egg=Registry.register(Registries.ITEM, id("companion_spawn_egg"),
            new SpawnEggItem(FLINT,0x222326,0xDFDDDC,new Item.Settings()));
        ItemGroupEvents.modifyEntriesEvent(RegistryKey.of(RegistryKeys.ITEM_GROUP,Identifier.ofVanilla("spawn_eggs"))).register(entries -> entries.add(egg));
    }
}
