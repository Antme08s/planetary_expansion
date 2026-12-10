package dev.antme08.planetaryexpansion.oxygen;

import com.simibubi.create.api.stress.BlockStressValues;
import dev.antme08.planetaryexpansion.PlanetaryExpansion;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.event.lifecycle.FMLCommonSetupEvent;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.capabilities.RegisterCapabilitiesEvent;
import net.neoforged.neoforge.common.extensions.IMenuTypeExtension;
import net.neoforged.neoforge.event.BuildCreativeModeTabContentsEvent;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;

import java.util.List;
import java.util.function.Supplier;

/**
 * Oxilita y extractor de oxígeno (1.0.5).
 *
 * <p>Deep Seas saca el oxígeno del agua, pero muchos mundos del mod no tienen agua. La <b>oxilita</b> es un mineral que
 * aparece en los mundos secos (Ignis, Venus, Mundo helado, Titán, Marte, Luna, Ferra, Velo y Fulgor; ver
 * {@code build_oxylite} en tools/generate.py). El <b>extractor de oxígeno</b> es una máquina de Create (gira a 16 RPM o más)
 * que gasta una oxilita cada 5 s de trabajo y da 1000 mB de oxígeno (la cubeta de Deep Seas) o, en el otro modo, de agua.
 * Clic derecho abre un menú con 3 huecos por bloque y el botón de modo. Varios extractores pegados (hasta 3x3x3) se unen:
 * suman huecos y depósito, y cada bloque que gira suma una oxilita y 1000 mB por tanda.
 */
public final class OxygenExtractor {
    private OxygenExtractor() {}

    /** Estrés por RPM del extractor: 4 SU/RPM, 64 SU a 16 RPM. */
    public static final double STRESS_IMPACT = 4.0;
    /** RPM mínimas para trabajar. */
    public static final float MIN_SPEED = 16f;
    /** mB que da cada oxilita. */
    public static final int FLUID_PER_ITEM = 1000;

    public static final DeferredRegister.Blocks BLOCKS = DeferredRegister.createBlocks(PlanetaryExpansion.MODID);
    public static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(PlanetaryExpansion.MODID);
    public static final DeferredRegister<BlockEntityType<?>> BLOCK_ENTITIES =
            DeferredRegister.create(Registries.BLOCK_ENTITY_TYPE, PlanetaryExpansion.MODID);

    public static final DeferredRegister<MenuType<?>> MENUS = DeferredRegister.create(Registries.MENU, PlanetaryExpansion.MODID);
    public static final DeferredHolder<MenuType<?>, MenuType<OxygenExtractorMenu>> MENU =
            MENUS.register("oxygen_extractor", () -> IMenuTypeExtension.create(OxygenExtractorMenu::new));

    public static final DeferredBlock<Block> ORE = BLOCKS.register("oxylite_ore",
            () -> new Block(BlockBehaviour.Properties.of().mapColor(MapColor.STONE).strength(3.0f, 3.0f)
                    .sound(SoundType.STONE).requiresCorrectToolForDrops()));
    public static final DeferredBlock<Block> DARK_ORE = BLOCKS.register("dark_oxylite_ore",
            () -> new Block(BlockBehaviour.Properties.of().mapColor(MapColor.DEEPSLATE).strength(4.0f, 3.0f)
                    .sound(SoundType.DEEPSLATE).requiresCorrectToolForDrops()));
    public static final DeferredBlock<OxygenExtractorBlock> EXTRACTOR = BLOCKS.register("oxygen_extractor",
            () -> new OxygenExtractorBlock(BlockBehaviour.Properties.of().mapColor(MapColor.COLOR_ORANGE).strength(3.5f, 6.0f)
                    .sound(SoundType.COPPER).requiresCorrectToolForDrops().noOcclusion()));

    public static final DeferredItem<BlockItem> ORE_ITEM = ITEMS.registerSimpleBlockItem(ORE, new Item.Properties());
    public static final DeferredItem<BlockItem> DARK_ORE_ITEM = ITEMS.registerSimpleBlockItem(DARK_ORE, new Item.Properties());
    public static final DeferredItem<BlockItem> EXTRACTOR_ITEM = ITEMS.registerSimpleBlockItem(EXTRACTOR, new Item.Properties());
    public static final DeferredItem<Item> RAW_OXYLITE = ITEMS.registerSimpleItem("raw_oxylite", new Item.Properties());

    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<OxygenExtractorBlockEntity>> EXTRACTOR_BE =
            BLOCK_ENTITIES.register("oxygen_extractor", () -> BlockEntityType.Builder.of(
                    (pos, state) -> new OxygenExtractorBlockEntity(OxygenExtractor.EXTRACTOR_BE.get(), pos, state), EXTRACTOR.get()).build(null));

    public static void register(IEventBus modBus) {
        BLOCKS.register(modBus);
        ITEMS.register(modBus);
        BLOCK_ENTITIES.register(modBus);
        MENUS.register(modBus);
        modBus.addListener((FMLCommonSetupEvent event) -> event.enqueueWork(() ->
                BlockStressValues.IMPACTS.register(EXTRACTOR.get(), () -> STRESS_IMPACT)));
        modBus.addListener(OxygenExtractor::registerCapabilities);
        modBus.addListener(EventPriority.LOWEST, OxygenExtractor::addToCreativeTab);
    }

    private static void registerCapabilities(RegisterCapabilitiesEvent event) {
        event.registerBlockEntity(Capabilities.FluidHandler.BLOCK, EXTRACTOR_BE.get(), (be, side) -> be.outputTank());
        event.registerBlockEntity(Capabilities.ItemHandler.BLOCK, EXTRACTOR_BE.get(), (be, side) -> be.inputInventory());
    }

    private static void addToCreativeTab(BuildCreativeModeTabContentsEvent event) {
        ResourceLocation tab = event.getTabKey().location();
        if (!tab.getNamespace().equals("rocketnautics") || !tab.getPath().equals("world_tab")) return;
        for (Supplier<? extends Item> item : List.<Supplier<? extends Item>>of(RAW_OXYLITE, ORE_ITEM, DARK_ORE_ITEM, EXTRACTOR_ITEM)) {
            try {
                event.accept(item.get().getDefaultInstance(), CreativeModeTab.TabVisibility.PARENT_AND_SEARCH_TABS);
            } catch (RuntimeException e) {
                PlanetaryExpansion.LOGGER.error("[Oxígeno] No se pudo añadir {} a la pestaña {}", item, tab, e);
            }
        }
    }
}
