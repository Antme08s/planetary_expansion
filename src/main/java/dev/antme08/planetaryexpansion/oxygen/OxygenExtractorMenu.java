package dev.antme08.planetaryexpansion.oxygen;

import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerData;
import net.minecraft.world.inventory.SimpleContainerData;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.items.IItemHandler;
import net.neoforged.neoforge.items.ItemStackHandler;
import net.neoforged.neoforge.items.SlotItemHandler;

/**
 * Menú del extractor de oxígeno: 3 huecos de oxilita por cada bloque unido, el estado del depósito y el botón de modo.
 * Los datos van por {@link ContainerData} (cortos de 16 bits, por eso las cantidades grandes se parten en dos).
 */
public class OxygenExtractorMenu extends AbstractContainerMenu {
    public static final int BUTTON_TOGGLE_MODE = 0;
    public static final int COLS_MAX = 9;

    private static final int D_WATER = 0, D_PROGRESS = 1, D_FLUID_LO = 2, D_FLUID_HI = 3, D_CAP_LO = 4, D_CAP_HI = 5,
            D_UNITS = 6, D_BLOCKS = 7, D_COUNT = 8;

    private final OxygenExtractorBlockEntity be;       // solo en el servidor
    private final BlockPos pos;
    private final int machineSlots;
    private final ContainerData data;

    /** Servidor. */
    public OxygenExtractorMenu(int id, Inventory inv, OxygenExtractorBlockEntity be) {
        super(OxygenExtractor.MENU.get(), id);
        this.be = be;
        this.pos = be.getBlockPos();
        this.machineSlots = be.members().size() * OxygenExtractorBlockEntity.SLOTS_PER_BLOCK;
        this.data = new ContainerData() {
            @Override public int get(int i) {
                return switch (i) {
                    case D_WATER -> be.makesWater() ? 1 : 0;
                    case D_PROGRESS -> be.progressPermille();
                    case D_FLUID_LO -> be.groupFluidAmount() & 0xFFFF;
                    case D_FLUID_HI -> be.groupFluidAmount() >>> 16;
                    case D_CAP_LO -> be.groupCapacity() & 0xFFFF;
                    case D_CAP_HI -> be.groupCapacity() >>> 16;
                    case D_UNITS -> be.activeUnits();
                    case D_BLOCKS -> be.members().size();
                    default -> 0;
                };
            }
            @Override public void set(int i, int v) {}
            @Override public int getCount() { return D_COUNT; }
        };
        addSlots(be.inputInventory(), inv);
    }

    /** Cliente. */
    public OxygenExtractorMenu(int id, Inventory inv, RegistryFriendlyByteBuf buf) {
        super(OxygenExtractor.MENU.get(), id);
        this.be = null;
        this.pos = buf.readBlockPos();
        this.machineSlots = buf.readVarInt();
        this.data = new SimpleContainerData(D_COUNT);
        addSlots(new ItemStackHandler(machineSlots), inv);
    }

    // ---- disposición (la usa también la pantalla)
    public static int cols(int machineSlots) { return Math.min(COLS_MAX, machineSlots); }
    public static int rows(int machineSlots) { return (machineSlots + COLS_MAX - 1) / COLS_MAX; }
    public static int slotX(int machineSlots, int i) { return (176 - cols(machineSlots) * 18) / 2 + 1 + (i % COLS_MAX) * 18; }
    public static int slotY(int i) { return 20 + (i / COLS_MAX) * 18; }
    public static int infoY(int machineSlots) { return 20 + rows(machineSlots) * 18 + 6; }
    public static int invY(int machineSlots) { return infoY(machineSlots) + 36 + 12; }
    public static int imageHeight(int machineSlots) { return invY(machineSlots) + 76 + 6 + 2; }

    private void addSlots(IItemHandler handler, Inventory inv) {
        for (int i = 0; i < machineSlots; i++) {
            addSlot(new SlotItemHandler(handler, i, slotX(machineSlots, i), slotY(i)));
        }
        int y0 = invY(machineSlots);
        for (int r = 0; r < 3; r++) for (int c = 0; c < 9; c++) addSlot(new Slot(inv, c + r * 9 + 9, 8 + c * 18, y0 + r * 18));
        for (int c = 0; c < 9; c++) addSlot(new Slot(inv, c, 8 + c * 18, y0 + 58));
        addDataSlots(data);
    }

    public int machineSlots() { return machineSlots; }
    public boolean water() { return data.get(D_WATER) != 0; }
    public int progressPermille() { return data.get(D_PROGRESS); }
    public int fluid() { return (data.get(D_FLUID_LO) & 0xFFFF) | (data.get(D_FLUID_HI) << 16); }
    public int capacity() { return (data.get(D_CAP_LO) & 0xFFFF) | (data.get(D_CAP_HI) << 16); }
    public int units() { return data.get(D_UNITS); }
    public int blocks() { return data.get(D_BLOCKS); }

    @Override
    public boolean clickMenuButton(Player player, int id) {
        if (id == BUTTON_TOGGLE_MODE && be != null) {
            be.toggleWater();
            broadcastChanges();
            return true;
        }
        return false;
    }

    @Override
    public ItemStack quickMoveStack(Player player, int index) {
        Slot slot = slots.get(index);
        if (slot == null || !slot.hasItem()) return ItemStack.EMPTY;
        ItemStack stack = slot.getItem();
        ItemStack copy = stack.copy();
        if (index < machineSlots) {
            if (!moveItemStackTo(stack, machineSlots, slots.size(), true)) return ItemStack.EMPTY;
        } else {
            if (!stack.is(OxygenExtractor.RAW_OXYLITE.get()) || !moveItemStackTo(stack, 0, machineSlots, false)) return ItemStack.EMPTY;
        }
        if (stack.isEmpty()) slot.setByPlayer(ItemStack.EMPTY); else slot.setChanged();
        return copy;
    }

    @Override
    public boolean stillValid(Player player) {
        if (be == null) return true;
        if (be.isRemoved() || player.distanceToSqr(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5) > 64.0) return false;
        // si el grupo cambió de tamaño los huecos ya no coinciden: se cierra
        return be.members().size() * OxygenExtractorBlockEntity.SLOTS_PER_BLOCK == machineSlots;
    }
}
