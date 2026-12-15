package dev.antme08.planetaryexpansion.oxygen;

import com.simibubi.create.api.equipment.goggles.IHaveGoggleInformation;
import dev.antme08.planetaryexpansion.PlanetaryExpansion;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.capability.IFluidHandler;
import net.neoforged.neoforge.fluids.capability.templates.FluidTank;

import java.util.List;

public class OxygenDetectorBlockEntity extends BlockEntity implements IHaveGoggleInformation {
    public static final int CAPACITY = 4000;
    /** Cada cuántos ticks se vuelve a mirar la habitación (y se gasta oxígeno). */
    private static final int PERIOD = 20;
    /** Cada cuántos periodos se vuelve a recorrer la habitación (si no, se reutiliza lo medido). */
    private static final int RESCAN_EVERY = 5;

    private final FluidTank tank = new FluidTank(CAPACITY, s -> s.is(dev.antme08.planetaryexpansion.armor.SuitFluids.OXYGEN)) {
        @Override
        protected void onContentsChanged() {
            setChanged();
        }
    };

    private OxygenRooms.Room room = OxygenRooms.Room.LEAKING;
    /** Lo último que se apuntó en OxygenRooms (para no volver a apuntar cada segundo la misma habitación), y una casilla suya de muestra. */
    private OxygenRooms.Room published;
    private long publishedProbe;
    private int sinceScan = RESCAN_EVERY;
    private boolean active;
    private boolean lastLit;
    private int lastSynced = -1;

    public OxygenDetectorBlockEntity(BlockEntityType<?> type, BlockPos pos, BlockState state) {
        super(type, pos, state);
    }

    public FluidTank tank() {
        return tank;
    }

    /** Nivel animado del depósito (solo cliente), 0..1. */
    public float shownFill;

    public boolean isActive() {
        return active;
    }

    public int analogLevel() {
        return tank.getFluidAmount() <= 0 ? 0 : 1 + (int) ((tank.getFluidAmount() - 1) * 14L / (CAPACITY - 1));
    }

    /** Oxígeno por segundo: un mínimo y algo más cuanto más grande es la habitación. */
    static int costPerSecond(int cells) {
        return 2 + cells / 100;
    }

    public static void serverTick(Level level, BlockPos pos, BlockState state, OxygenDetectorBlockEntity be) {
        if ((level.getGameTime() + pos.asLong()) % PERIOD != 0) return;
        be.secondTick(level, pos, state);
    }

    private void secondTick(Level level, BlockPos pos, BlockState state) {
        if (++sinceScan >= RESCAN_EVERY) {
            sinceScan = 0;
            OxygenRooms.Room scanned = OxygenRooms.scan(level, pos);
            if (scanned.sealed() != room.sealed() || scanned.cells().size() != room.cells().size()) {
                PlanetaryExpansion.LOGGER.info("[Oxígeno] detector en {}: habitación {} ({} bloques de aire)", pos,
                        scanned.sealed() ? "cerrada" : "abierta", scanned.cells().size());
            }
            // si la habitación es la misma, se conserva el objeto de antes: así se sabe que no hay que volver a apuntarla
            if (!(scanned.sealed() == room.sealed() && scanned.cells().equals(room.cells()))) room = scanned;
        }
        boolean wasActive = active;
        if (room.sealed() && tank.getFluidAmount() > 0) {
            int cost = Math.min(tank.getFluidAmount(), costPerSecond(room.cells().size()));
            tank.drain(cost, IFluidHandler.FluidAction.EXECUTE);
            active = true;
        } else {
            active = false;
        }
        // Se anota (o se quita) la habitación; si no tiene oxígeno no cuenta como respirable
        // (1.0.5.3) solo se vuelve a apuntar si cambió, o si otro distribuidor de la misma habitación borró las casillas
        OxygenRooms.Room want = active ? room : OxygenRooms.Room.LEAKING;
        if (want != published || (want.sealed() && !OxygenRooms.isPublished(level, publishedProbe))) {
            OxygenRooms.publish(level, pos, want);
            published = want;
            publishedProbe = want.sealed() && !want.cells().isEmpty() ? want.cells().iterator().nextLong() : 0L;
        }
        if (active != wasActive) {
            PlanetaryExpansion.LOGGER.info("[Oxígeno] detector en {}: {} ({} bloques de aire, {} mB)", pos,
                    active ? "habitación con aire" : (room.sealed() ? "sin oxígeno en el depósito" : "habitación abierta"),
                    room.cells().size(), tank.getFluidAmount());
        }
        boolean lit = active;
        if (state.getValue(OxygenDetectorBlock.LIT) != lit) {
            level.setBlock(pos, state.setValue(OxygenDetectorBlock.LIT, lit), 3);
            level.updateNeighborsAt(pos, state.getBlock());
        }
        if (tank.getFluidAmount() != lastSynced) {
            lastSynced = tank.getFluidAmount();
            level.sendBlockUpdated(pos, state, level.getBlockState(pos), 2);
            level.updateNeighbourForOutputSignal(pos, state.getBlock());
        }
    }

    @Override
    public void onLoad() {
        super.onLoad();
        if (level != null && level.isClientSide) OxygenRooms.clientAdd(worldPosition);
    }

    @Override
    public void setRemoved() {
        super.setRemoved();
        published = null;
        if (level != null && !level.isClientSide) OxygenRooms.unpublish(level, worldPosition);
        else if (level != null) OxygenRooms.clientRemove(worldPosition);
    }

    @Override
    public void onChunkUnloaded() {
        super.onChunkUnloaded();
        published = null;
        if (level != null && !level.isClientSide) OxygenRooms.unpublish(level, worldPosition);
        else if (level != null) OxygenRooms.clientRemove(worldPosition);
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        tag.put("Tank", tank.writeToNBT(registries, new CompoundTag()));
        tag.putBoolean("Active", active);
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        tank.readFromNBT(registries, tag.getCompound("Tank"));
        active = tag.getBoolean("Active");
    }

    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
        CompoundTag tag = super.getUpdateTag(registries);
        saveAdditional(tag, registries);
        return tag;
    }

    @Override
    public Packet<ClientGamePacketListener> getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }

    @Override
    public boolean addToGoggleTooltip(List<Component> tooltip, boolean isPlayerSneaking) {
        String base = "tooltip." + PlanetaryExpansion.MODID + ".oxygen_distributor.";
        tooltip.add(Component.translatable(base + "title").withStyle(ChatFormatting.GOLD));
        FluidStack fluid = tank.getFluid();
        tooltip.add(Component.translatable(base + "tank", fluid.getAmount(), CAPACITY).withStyle(ChatFormatting.GRAY));
        tooltip.add(Component.translatable(base + (getBlockState().getValue(OxygenDetectorBlock.LIT) ? "on" : "off"))
                .withStyle(getBlockState().getValue(OxygenDetectorBlock.LIT) ? ChatFormatting.GREEN : ChatFormatting.RED));
        return true;
    }
}
