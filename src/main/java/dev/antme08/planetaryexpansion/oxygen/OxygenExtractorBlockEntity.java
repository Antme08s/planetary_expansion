package dev.antme08.planetaryexpansion.oxygen;

import com.simibubi.create.content.kinetics.base.KineticBlockEntity;
import dev.antme08.planetaryexpansion.PlanetaryExpansion;
import dev.antme08.planetaryexpansion.armor.SuitFluids;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.material.Fluids;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.capability.IFluidHandler;
import net.neoforged.neoforge.fluids.capability.templates.FluidTank;
import net.neoforged.neoforge.items.ItemStackHandler;

import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;
import net.neoforged.neoforge.items.IItemHandler;
import net.neoforged.neoforge.items.IItemHandlerModifiable;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Extractor de oxígeno: una oxilita cada {@link #WORK_TICKS} ticks a 16 RPM (más rápido con más RPM) da
 * {@link OxygenExtractor#FLUID_PER_ITEM} mB de oxígeno o de agua. Si el depósito de salida no tiene hueco para todo,
 * espera sin gastar la oxilita.
 */
public class OxygenExtractorBlockEntity extends KineticBlockEntity {
    /** Ticks de trabajo por tanda a 16 RPM. */
    private static final float WORK_TICKS = 100f;
    /** Huecos de oxilita por bloque. */
    public static final int SLOTS_PER_BLOCK = 3;
    /** Lado máximo del grupo (3x3x3). */
    public static final int MAX_SIDE = 3;
    private static final int TANK_PER_BLOCK = 4000;

    private final ItemStackHandler input = new ItemStackHandler(SLOTS_PER_BLOCK) {
        @Override
        public boolean isItemValid(int slot, ItemStack stack) {
            return stack.is(OxygenExtractor.RAW_OXYLITE.get());
        }

        @Override
        protected void onContentsChanged(int slot) {
            setChanged();
            notifyUpdate();
        }
    };

    /** Solo se puede sacar: por dentro se llena con la producción. */
    private final FluidTank tank = new FluidTank(TANK_PER_BLOCK) {
        @Override
        protected void onContentsChanged() {
            setChanged();
            notifyUpdate();
        }
    };

    /** Vista del grupo entero (huecos de todos los bloques unidos). Estable: la capacidad se guarda en caché. */
    private final IItemHandlerModifiable groupItems = new IItemHandlerModifiable() {
        private List<ItemStackHandler> hs() {
            List<ItemStackHandler> l = new ArrayList<>();
            for (OxygenExtractorBlockEntity m : members()) l.add(m.input);
            return l;
        }

        @Override public int getSlots() { return hs().size() * SLOTS_PER_BLOCK; }

        @Override public ItemStack getStackInSlot(int slot) {
            List<ItemStackHandler> l = hs();
            return slot / SLOTS_PER_BLOCK < l.size() ? l.get(slot / SLOTS_PER_BLOCK).getStackInSlot(slot % SLOTS_PER_BLOCK) : ItemStack.EMPTY;
        }

        @Override public ItemStack insertItem(int slot, ItemStack stack, boolean simulate) {
            List<ItemStackHandler> l = hs();
            return slot / SLOTS_PER_BLOCK < l.size() ? l.get(slot / SLOTS_PER_BLOCK).insertItem(slot % SLOTS_PER_BLOCK, stack, simulate) : stack;
        }

        @Override public ItemStack extractItem(int slot, int amount, boolean simulate) {
            List<ItemStackHandler> l = hs();
            return slot / SLOTS_PER_BLOCK < l.size() ? l.get(slot / SLOTS_PER_BLOCK).extractItem(slot % SLOTS_PER_BLOCK, amount, simulate) : ItemStack.EMPTY;
        }

        @Override public void setStackInSlot(int slot, ItemStack stack) {
            List<ItemStackHandler> l = hs();
            if (slot / SLOTS_PER_BLOCK < l.size()) l.get(slot / SLOTS_PER_BLOCK).setStackInSlot(slot % SLOTS_PER_BLOCK, stack);
        }

        @Override public int getSlotLimit(int slot) { return 64; }

        @Override public boolean isItemValid(int slot, ItemStack stack) { return stack.is(OxygenExtractor.RAW_OXYLITE.get()); }
    };

    /** Lo que ven tuberías y cubetas: el depósito del grupo, solo drenar. */
    private final IFluidHandler groupFluid = new IFluidHandler() {
        @Override public int getTanks() { return 1; }

        @Override public FluidStack getFluidInTank(int t) {
            FluidStack out = FluidStack.EMPTY;
            int total = 0;
            for (OxygenExtractorBlockEntity m : members()) {
                FluidStack f = m.tank.getFluid();
                if (f.isEmpty()) continue;
                if (out.isEmpty()) out = f.copy();
                total += f.getAmount();
            }
            if (!out.isEmpty()) out.setAmount(total);
            return out;
        }

        @Override public int getTankCapacity(int t) { return members().size() * TANK_PER_BLOCK; }
        @Override public boolean isFluidValid(int t, FluidStack s) { return false; }
        @Override public int fill(FluidStack r, FluidAction a) { return 0; }

        @Override public FluidStack drain(FluidStack r, FluidAction a) {
            FluidStack want = r.copy();
            FluidStack got = FluidStack.EMPTY;
            for (OxygenExtractorBlockEntity m : members()) {
                if (want.isEmpty()) break;
                FluidStack d = m.tank.drain(want, a);
                if (d.isEmpty()) continue;
                if (got.isEmpty()) got = d.copy(); else got.grow(d.getAmount());
                want.shrink(d.getAmount());
            }
            return got;
        }

        @Override public FluidStack drain(int max, FluidAction a) {
            FluidStack got = FluidStack.EMPTY;
            int left = max;
            for (OxygenExtractorBlockEntity m : members()) {
                if (left <= 0) break;
                FluidStack d = got.isEmpty() ? m.tank.drain(left, a) : m.tank.drain(new FluidStack(got.getFluid(), left), a);
                if (d.isEmpty()) continue;
                if (got.isEmpty()) got = d.copy(); else got.grow(d.getAmount());
                left -= d.getAmount();
            }
            return got;
        }
    };

    private boolean water;
    private float progress;

    // --- grupo (caché; se recalcula si cambia algo cerca o cada pocos ticks)
    private List<BlockPos> groupPositions = List.of();
    private boolean groupStale = true;
    private long nextGroupRefresh;

    public OxygenExtractorBlockEntity(BlockEntityType<?> type, BlockPos pos, BlockState state) {
        super(type, pos, state);
    }

    public IFluidHandler outputTank() {
        return groupFluid;
    }

    public FluidTank rawTank() {
        return tank;
    }

    public IItemHandler inputInventory() {
        return groupItems;
    }

    public ItemStackHandler ownInventory() {
        return input;
    }

    public boolean makesWater() {
        return controller().water;
    }

    /** Cambia el modo de todo el grupo. */
    public void toggleWater() {
        boolean now = !controller().water;
        for (OxygenExtractorBlockEntity m : members()) {
            m.water = now;
            m.setChanged();
            m.notifyUpdate();
        }
    }

    // ------------------------------------------------------------------ grupo

    /** Marca como pendiente de recalcular a todos los extractores conectados a esta posición (al poner o quitar uno). */
    public static void invalidateAround(Level level, BlockPos pos) {
        Set<BlockPos> seen = new HashSet<>();
        ArrayDeque<BlockPos> todo = new ArrayDeque<>();
        todo.add(pos);
        seen.add(pos);
        while (!todo.isEmpty() && seen.size() < 400) {
            BlockPos p = todo.poll();
            for (Direction d : Direction.values()) {
                BlockPos n = p.relative(d);
                if (!seen.add(n)) continue;
                if (level.getBlockEntity(n) instanceof OxygenExtractorBlockEntity be) {
                    be.groupStale = true;
                    todo.add(n);
                }
            }
        }
        if (level.getBlockEntity(pos) instanceof OxygenExtractorBlockEntity be) be.groupStale = true;
    }

    private List<BlockPos> computeGroup() {
        Set<BlockPos> seen = new HashSet<>();
        ArrayDeque<BlockPos> todo = new ArrayDeque<>();
        todo.add(worldPosition);
        seen.add(worldPosition);
        while (!todo.isEmpty() && seen.size() <= 64) {
            BlockPos p = todo.poll();
            for (Direction d : Direction.values()) {
                BlockPos n = p.relative(d);
                if (seen.contains(n)) continue;
                if (level.getBlockEntity(n) instanceof OxygenExtractorBlockEntity) {
                    seen.add(n);
                    todo.add(n);
                }
            }
        }
        int minX = Integer.MAX_VALUE, minY = Integer.MAX_VALUE, minZ = Integer.MAX_VALUE;
        int maxX = Integer.MIN_VALUE, maxY = Integer.MIN_VALUE, maxZ = Integer.MIN_VALUE;
        for (BlockPos p : seen) {
            minX = Math.min(minX, p.getX()); maxX = Math.max(maxX, p.getX());
            minY = Math.min(minY, p.getY()); maxY = Math.max(maxY, p.getY());
            minZ = Math.min(minZ, p.getZ()); maxZ = Math.max(maxZ, p.getZ());
        }
        // si se pasa de 3x3x3 el conjunto entero deja de unirse (todos simétricamente: cada uno trabaja solo)
        if (seen.size() > 27 || maxX - minX >= MAX_SIDE || maxY - minY >= MAX_SIDE || maxZ - minZ >= MAX_SIDE) {
            return List.of(worldPosition);
        }
        List<BlockPos> list = new ArrayList<>(seen);
        list.sort(Comparator.<BlockPos>comparingInt(BlockPos::getX).thenComparingInt(BlockPos::getY).thenComparingInt(BlockPos::getZ));
        return list;
    }

    /** Los extractores unidos a este (incluido él), ordenados; el primero es el controlador. */
    public List<OxygenExtractorBlockEntity> members() {
        if (level == null) return List.of(this);
        long now = level.getGameTime();
        if (groupStale || now >= nextGroupRefresh) {
            groupPositions = computeGroup();
            groupStale = false;
            nextGroupRefresh = now + 20 + (worldPosition.hashCode() & 7);
        }
        List<OxygenExtractorBlockEntity> out = new ArrayList<>(groupPositions.size());
        for (BlockPos p : groupPositions) {
            if (level.getBlockEntity(p) instanceof OxygenExtractorBlockEntity be) out.add(be);
            else { groupStale = true; }
        }
        if (out.isEmpty()) out.add(this);
        return out;
    }

    private OxygenExtractorBlockEntity controller() {
        return members().get(0);
    }

    public boolean isController() {
        return controller() == this;
    }

    // ------------------------------------------------------------------ trabajo

    private boolean running() {
        return Math.abs(getSpeed()) >= OxygenExtractor.MIN_SPEED && !isOverStressed();
    }

    private Fluid outputFluid(boolean water) {
        if (water) return Fluids.WATER;
        return BuiltInRegistries.FLUID.getTag(SuitFluids.OXYGEN).flatMap(t -> t.stream().findFirst()).map(h -> h.value()).orElse(Fluids.EMPTY);
    }

    /** Cuántos bloques del grupo están girando lo bastante rápido: cada uno suma una oxilita por tanda. */
    public int activeUnits() {
        int n = 0;
        for (OxygenExtractorBlockEntity m : members()) if (m.running()) n++;
        return n;
    }

    public int totalOxylite() {
        int n = 0;
        for (OxygenExtractorBlockEntity m : members()) {
            for (int i = 0; i < SLOTS_PER_BLOCK; i++) n += m.input.getStackInSlot(i).getCount();
        }
        return n;
    }

    public int groupFluidAmount() {
        int n = 0;
        for (OxygenExtractorBlockEntity m : members()) n += m.tank.getFluidAmount();
        return n;
    }

    /** Fluido que se ve en la ventana: el primero que haya en el grupo (los tanques del grupo comparten fluido). */
    public FluidStack shownFluid() {
        for (OxygenExtractorBlockEntity m : members()) if (!m.tank.isEmpty()) return m.tank.getFluid();
        return FluidStack.EMPTY;
    }

    /** Nivel animado de la ventana (solo cliente), 0..1 sobre la capacidad de todo el grupo. */
    public float shownFill;

    public int groupCapacity() {
        return members().size() * TANK_PER_BLOCK;
    }

    /** Progreso de la tanda actual, 0..1000. */
    public int progressPermille() {
        return Math.min(1000, (int) (controller().progress / WORK_TICKS * 1000f));
    }

    private void consumeOxylite(List<OxygenExtractorBlockEntity> list, int count) {
        for (OxygenExtractorBlockEntity m : list) {
            for (int i = 0; i < SLOTS_PER_BLOCK && count > 0; i++) {
                ItemStack got = m.input.extractItem(i, count, false);
                count -= got.getCount();
            }
            if (count <= 0) return;
        }
    }

    private int fillGroup(List<OxygenExtractorBlockEntity> list, FluidStack fluid, boolean simulate) {
        int left = fluid.getAmount();
        for (OxygenExtractorBlockEntity m : list) {
            if (left <= 0) break;
            left -= m.tank.fill(new FluidStack(fluid.getFluid(), left), simulate ? IFluidHandler.FluidAction.SIMULATE : IFluidHandler.FluidAction.EXECUTE);
        }
        return fluid.getAmount() - left;
    }

    @Override
    public void tick() {
        super.tick();
        if (level == null || level.isClientSide) return;
        List<OxygenExtractorBlockEntity> list = members();
        if (list.get(0) != this) return;            // solo trabaja el controlador del grupo
        int units = 0;
        float speed = 0f;
        for (OxygenExtractorBlockEntity m : list) {
            if (m.running()) { units++; speed += Math.abs(m.getSpeed()); }
        }
        int ore = 0;
        for (OxygenExtractorBlockEntity m : list) {
            for (int i = 0; i < SLOTS_PER_BLOCK; i++) ore += m.input.getStackInSlot(i).getCount();
        }
        if (units == 0 || ore == 0) {
            if (progress != 0f && ore == 0) {
                progress = 0f;
                setChanged();
            }
            return;
        }
        Fluid fluid = outputFluid(water);
        if (fluid == Fluids.EMPTY) return;
        // tanda: tantas oxilitas como bloques girando, limitado por lo que hay y lo que cabe
        int batch = Math.min(units, ore);
        while (batch > 0 && fillGroup(list, new FluidStack(fluid, batch * OxygenExtractor.FLUID_PER_ITEM), true) < batch * OxygenExtractor.FLUID_PER_ITEM) batch--;
        if (batch <= 0) return;                      // no cabe (o el depósito tiene otro fluido): espera
        progress += (speed / units) / OxygenExtractor.MIN_SPEED;
        if (progress >= WORK_TICKS) {
            progress = 0f;
            consumeOxylite(list, batch);
            fillGroup(list, new FluidStack(fluid, batch * OxygenExtractor.FLUID_PER_ITEM), false);
        }
    }

    @Override
    protected void write(CompoundTag tag, HolderLookup.Provider registries, boolean clientPacket) {
        super.write(tag, registries, clientPacket);
        tag.put("Input", input.serializeNBT(registries));
        tag.put("Tank", tank.writeToNBT(registries, new CompoundTag()));
        tag.putBoolean("Water", water);
        tag.putFloat("Progress", progress);
    }

    @Override
    protected void read(CompoundTag tag, HolderLookup.Provider registries, boolean clientPacket) {
        super.read(tag, registries, clientPacket);
        // los guardados de antes tenían 1 hueco: se amplía sin perder la oxilita
        input.deserializeNBT(registries, tag.getCompound("Input"));
        if (input.getSlots() != SLOTS_PER_BLOCK) {
            List<ItemStack> old = new ArrayList<>();
            for (int i = 0; i < input.getSlots(); i++) old.add(input.getStackInSlot(i).copy());
            input.setSize(SLOTS_PER_BLOCK);
            for (int i = 0; i < Math.min(old.size(), SLOTS_PER_BLOCK); i++) input.setStackInSlot(i, old.get(i));
        }
        tank.readFromNBT(registries, tag.getCompound("Tank"));
        water = tag.getBoolean("Water");
        progress = tag.getFloat("Progress");
        groupStale = true;
    }

    @Override
    public boolean addToGoggleTooltip(List<Component> tooltip, boolean isPlayerSneaking) {
        super.addToGoggleTooltip(tooltip, isPlayerSneaking);
        String base = "tooltip." + PlanetaryExpansion.MODID + ".oxygen_extractor.";
        List<OxygenExtractorBlockEntity> list = members();
        tooltip.add(Component.translatable(base + (makesWater() ? "mode_water" : "mode_oxygen")).withStyle(ChatFormatting.AQUA));
        if (list.size() > 1) {
            tooltip.add(Component.translatable(base + "group", list.size(), activeUnits()).withStyle(ChatFormatting.GOLD));
        }
        tooltip.add(Component.translatable(base + "oxylite", totalOxylite()).withStyle(ChatFormatting.GRAY));
        tooltip.add(Component.translatable(base + "tank", groupFluidAmount(), groupCapacity()).withStyle(ChatFormatting.GRAY));
        if (!running()) {
            tooltip.add(Component.translatable(base + "slow", (int) OxygenExtractor.MIN_SPEED).withStyle(ChatFormatting.RED));
        }
        return true;
    }
}
