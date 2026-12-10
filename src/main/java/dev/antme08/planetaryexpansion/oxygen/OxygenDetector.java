package dev.antme08.planetaryexpansion.oxygen;

import dev.antme08.planetaryexpansion.PlanetaryExpansion;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.capabilities.RegisterCapabilitiesEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.BuildCreativeModeTabContentsEvent;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;

/**
 * Detector de oxígeno (1.0.5) para bases fijas, es decir, hechas de bloques normales y no de una nave de Sable.
 *
 * <p>Create Deep Seas solo calcula el aire de las naves; en una base sobre el suelo de un planeta sin atmósfera el único
 * aire es el del traje. Este bloque cubre ese hueco: cada segundo mira qué habitación cerrada tiene a su alrededor y,
 * mientras su depósito tenga oxígeno ({@code c:oxygen}: cubeta de Deep Seas o tuberías), esa habitación se puede respirar
 * (como dentro de una nave con difusor: el traje no gasta aire) y también protege de las tormentas. Da una señal de
 * redstone mientras la habitación tiene aire y su nivel de depósito al comparador.
 */
public final class OxygenDetector {
    private OxygenDetector() {}

    public static final DeferredRegister.Blocks BLOCKS = DeferredRegister.createBlocks(PlanetaryExpansion.MODID);
    public static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(PlanetaryExpansion.MODID);
    public static final DeferredRegister<BlockEntityType<?>> BLOCK_ENTITIES =
            DeferredRegister.create(Registries.BLOCK_ENTITY_TYPE, PlanetaryExpansion.MODID);

    public static final DeferredBlock<OxygenDetectorBlock> BLOCK = BLOCKS.register("oxygen_distributor",
            () -> new OxygenDetectorBlock(BlockBehaviour.Properties.of().mapColor(MapColor.COLOR_CYAN).strength(3.0f, 6.0f)
                    .sound(SoundType.COPPER).requiresCorrectToolForDrops().noOcclusion()
                    .lightLevel(s -> s.getValue(OxygenDetectorBlock.LIT) ? 7 : 0)));
    public static final DeferredItem<BlockItem> ITEM = ITEMS.registerSimpleBlockItem(BLOCK, new Item.Properties());

    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<OxygenDetectorBlockEntity>> BE =
            BLOCK_ENTITIES.register("oxygen_distributor", () -> BlockEntityType.Builder.of(
                    (pos, state) -> new OxygenDetectorBlockEntity(OxygenDetector.BE.get(), pos, state), BLOCK.get()).build(null));

    public static void register(IEventBus modBus) {
        BLOCKS.register(modBus);
        ITEMS.register(modBus);
        BLOCK_ENTITIES.register(modBus);
        modBus.addListener(OxygenDetector::registerCapabilities);
        modBus.addListener(net.neoforged.bus.api.EventPriority.LOWEST, OxygenDetector::addToCreativeTab);
        NeoForge.EVENT_BUS.register(OxygenRooms.class);
        NeoForge.EVENT_BUS.register(FixedSources.class);
        NeoForge.EVENT_BUS.register(RoomAirSync.class);
        dev.antme08.planetaryexpansion.weather.StormShelter.addSealedCheck(OxygenRooms::breathable);
    }

    private static void registerCapabilities(RegisterCapabilitiesEvent event) {
        event.registerBlockEntity(Capabilities.FluidHandler.BLOCK, BE.get(), (be, side) -> be.tank());
    }

    private static void addToCreativeTab(BuildCreativeModeTabContentsEvent event) {
        ResourceLocation tab = event.getTabKey().location();
        if (!tab.getNamespace().equals("rocketnautics") || !tab.getPath().equals("world_tab")) return;
        try {
            event.accept(ITEM.get().getDefaultInstance(), CreativeModeTab.TabVisibility.PARENT_AND_SEARCH_TABS);
        } catch (RuntimeException e) {
            PlanetaryExpansion.LOGGER.error("[Oxígeno] No se pudo añadir el detector a la pestaña {}", tab, e);
        }
    }
}
