package dev.antme08.planetaryexpansion.oxygen;

import com.simibubi.create.content.kinetics.base.RotatedPillarKineticBlock;
import com.simibubi.create.foundation.block.IBE;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Containers;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.neoforged.neoforge.fluids.FluidUtil;
import net.neoforged.neoforge.items.ItemStackHandler;

/** Extractor de oxígeno: máquina de Create con eje por los dos extremos. */
public class OxygenExtractorBlock extends RotatedPillarKineticBlock implements IBE<OxygenExtractorBlockEntity> {
    /** Hay otro extractor pegado por esa cara (solo para el aspecto: el modelo se une con el vecino). */
    private static final BooleanProperty[] SIDE = {BlockStateProperties.DOWN, BlockStateProperties.UP, BlockStateProperties.NORTH,
            BlockStateProperties.SOUTH, BlockStateProperties.WEST, BlockStateProperties.EAST};

    public OxygenExtractorBlock(Properties properties) {
        super(properties);
        BlockState def = defaultBlockState();
        for (BooleanProperty p : SIDE) def = def.setValue(p, false);
        registerDefaultState(def);
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        super.createBlockStateDefinition(builder);
        builder.add(SIDE);
    }

    private BlockState withSides(BlockState state, LevelAccessor level, BlockPos pos) {
        for (Direction d : Direction.values()) {
            state = state.setValue(SIDE[d.get3DDataValue()], level.getBlockState(pos.relative(d)).is(this));
        }
        return state;
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        BlockState state = super.getStateForPlacement(context);
        return state == null ? null : withSides(state, context.getLevel(), context.getClickedPos());
    }

    @Override
    protected BlockState updateShape(BlockState state, Direction direction, BlockState neighbor, LevelAccessor level,
                                     BlockPos pos, BlockPos neighborPos) {
        state = super.updateShape(state, direction, neighbor, level, pos, neighborPos);
        return state.setValue(SIDE[direction.get3DDataValue()], neighbor.is(this));
    }

    /**
     * Acepta (y pasa) el giro por cualquiera de sus 6 caras, como un conjunto de ejes cruzados: un eje que apunte
     * a cualquier lado lo mueve, y los extractores pegados se mueven entre sí. Así todo un conjunto gira si a uno solo
     * le llega rotación. El eje del bloque solo decide hacia dónde mira el modelo.
     */
    @Override
    public boolean hasShaftTowards(LevelReader world, BlockPos pos, BlockState state, Direction face) {
        return true;
    }

    @Override
    public Direction.Axis getRotationAxis(BlockState state) {
        return state.getValue(AXIS);
    }

    @Override
    public Class<OxygenExtractorBlockEntity> getBlockEntityClass() {
        return OxygenExtractorBlockEntity.class;
    }

    @Override
    public BlockEntityType<? extends OxygenExtractorBlockEntity> getBlockEntityType() {
        return OxygenExtractor.EXTRACTOR_BE.get();
    }

    /** Cubeta u otro recipiente en la mano: llena o vacía el depósito (del grupo entero). Lo demás abre el menú. */
    @Override
    protected ItemInteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos, Player player,
                                              InteractionHand hand, BlockHitResult hit) {
        if (!(level.getBlockEntity(pos) instanceof OxygenExtractorBlockEntity be)) return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        if (FluidUtil.getFluidHandler(stack).isPresent()
                && FluidUtil.interactWithFluidHandler(player, hand, be.outputTank())) {
            return ItemInteractionResult.sidedSuccess(level.isClientSide);
        }
        return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
    }

    /** Clic derecho: abre el menú de huecos (3 por bloque unido) con el botón de modo oxígeno / agua. */
    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (!(level.getBlockEntity(pos) instanceof OxygenExtractorBlockEntity be)) return InteractionResult.PASS;
        if (level.isClientSide) return InteractionResult.SUCCESS;
        if (player instanceof ServerPlayer sp) {
            int slots = be.members().size() * OxygenExtractorBlockEntity.SLOTS_PER_BLOCK;
            sp.openMenu(new SimpleMenuProvider((id, inv, p) -> new OxygenExtractorMenu(id, inv, be),
                    Component.translatable("container.planetary_expansion.oxygen_extractor")), buf -> {
                buf.writeBlockPos(pos);
                buf.writeVarInt(slots);
            });
        }
        return InteractionResult.CONSUME;
    }

    @Override
    public void onPlace(BlockState state, Level level, BlockPos pos, BlockState oldState, boolean movedByPiston) {
        super.onPlace(state, level, pos, oldState, movedByPiston);
        if (!level.isClientSide) OxygenExtractorBlockEntity.invalidateAround(level, pos);
    }

    @Override
    public void onRemove(BlockState state, Level level, BlockPos pos, BlockState newState, boolean movedByPiston) {
        if (!state.is(newState.getBlock()) && !level.isClientSide && level.getBlockEntity(pos) instanceof OxygenExtractorBlockEntity be) {
            ItemStackHandler inv = be.ownInventory();
            for (int i = 0; i < inv.getSlots(); i++) Containers.dropItemStack(level, pos.getX(), pos.getY(), pos.getZ(), inv.getStackInSlot(i));
        }
        super.onRemove(state, level, pos, newState, movedByPiston);
        if (!state.is(newState.getBlock()) && !level.isClientSide) OxygenExtractorBlockEntity.invalidateAround(level, pos);
    }
}
