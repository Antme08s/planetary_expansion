package dev.antme08.planetaryexpansion.rocks;

import dev.antme08.planetaryexpansion.PlanetaryExpansion;
import dev.antme08.planetaryexpansion.cerulea.CeruleaBlocks;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.event.BuildCreativeModeTabContentsEvent;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;

/**
 * Rocas de Marte e Ignis (1.0.5). Marte: roca marciana, ladrillos y pulida (con escaleras y losas); es la piedra base del
 * planeta. Ignis: roca de basalto oscuro, ladrillos, pulida y la corteza de lava (da luz), que cubre llanuras y cumbres.
 * Texturas de tools/designs/rock_families.py (a partir de las que cedió la autora del paquete); recetas, botín y etiquetas
 * en generate.py (build_rock_families).
 */
public final class RockBlocks {
    private RockBlocks() {}

    static final String MODID = PlanetaryExpansion.MODID;
    public static final DeferredRegister.Blocks BLOCKS = DeferredRegister.createBlocks(MODID);
    public static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(MODID);
    private static final List<DeferredItem<? extends Item>> TAB = new ArrayList<>();

    private static <B extends Block> DeferredBlock<B> block(String name, Function<BlockBehaviour.Properties, B> f, BlockBehaviour.Properties p) {
        DeferredBlock<B> b = BLOCKS.register(name, () -> f.apply(p));
        TAB.add(ITEMS.registerSimpleBlockItem(b));
        return b;
    }

    private static BlockBehaviour.Properties copy(Block b, MapColor c) {
        return BlockBehaviour.Properties.ofFullCopy(b).mapColor(c);
    }

    // ---- Marte ----
    public static final DeferredBlock<Block> MARTIAN_ROCK = block("martian_rock", Block::new, copy(Blocks.STONE, MapColor.TERRACOTTA_ORANGE));
    public static final DeferredBlock<Block> MARTIAN_BRICKS = block("martian_rock_bricks", Block::new, copy(Blocks.STONE_BRICKS, MapColor.TERRACOTTA_ORANGE));
    public static final DeferredBlock<Block> POLISHED_MARTIAN = block("polished_martian_rock", Block::new, copy(Blocks.POLISHED_ANDESITE, MapColor.TERRACOTTA_ORANGE));

    // ---- Ignis ----
    public static final DeferredBlock<Block> IGNIS_ROCK = block("ignis_rock", Block::new, copy(Blocks.BLACKSTONE, MapColor.COLOR_BLACK));
    public static final DeferredBlock<Block> IGNIS_BRICKS = block("ignis_rock_bricks", Block::new, copy(Blocks.POLISHED_BLACKSTONE_BRICKS, MapColor.COLOR_BLACK));
    public static final DeferredBlock<Block> POLISHED_IGNIS = block("polished_ignis_rock", Block::new, copy(Blocks.POLISHED_BLACKSTONE, MapColor.COLOR_BLACK));
    /** Corteza de lava: roca oscura con grietas encendidas; da luz (nivel 8). */
    public static final DeferredBlock<Block> IGNIS_CRUST = block("ignis_crust", Block::new,
            copy(Blocks.BLACKSTONE, MapColor.NETHER).lightLevel(s -> 8));

    static {
        stairsAndSlab("martian_rock", MARTIAN_ROCK, Blocks.STONE);
        stairsAndSlab("martian_rock_brick", MARTIAN_BRICKS, Blocks.STONE_BRICKS);
        stairsAndSlab("polished_martian_rock", POLISHED_MARTIAN, Blocks.POLISHED_ANDESITE);
        stairsAndSlab("ignis_rock", IGNIS_ROCK, Blocks.BLACKSTONE);
        stairsAndSlab("ignis_rock_brick", IGNIS_BRICKS, Blocks.POLISHED_BLACKSTONE_BRICKS);
        stairsAndSlab("polished_ignis_rock", POLISHED_IGNIS, Blocks.POLISHED_BLACKSTONE);
    }

    private static void stairsAndSlab(String prefix, DeferredBlock<? extends Block> base, Block props) {
        block(prefix + "_stairs", p -> new CeruleaBlocks.Stairs(base.get().defaultBlockState(), p), BlockBehaviour.Properties.ofFullCopy(props));
        block(prefix + "_slab", SlabBlock::new, BlockBehaviour.Properties.ofFullCopy(props));
    }

    public static void register(IEventBus modBus) {
        BLOCKS.register(modBus);
        ITEMS.register(modBus);
        modBus.addListener(RockBlocks::creativeTab);
    }

    private static void creativeTab(BuildCreativeModeTabContentsEvent event) {
        ResourceLocation tab = event.getTabKey().location();
        if (!(tab.getNamespace().equals("rocketnautics") && tab.getPath().equals("world_tab"))) return;
        try {
            for (DeferredItem<? extends Item> item : TAB)
                event.accept(item.get().getDefaultInstance(), CreativeModeTab.TabVisibility.PARENT_AND_SEARCH_TABS);
        } catch (Exception e) {
            PlanetaryExpansion.LOGGER.error("[Rocas] No se pudieron añadir los bloques a la pestaña {}", tab, e);
        }
    }
}
