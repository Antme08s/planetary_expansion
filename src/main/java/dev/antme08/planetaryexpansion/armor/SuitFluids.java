package dev.antme08.planetaryexpansion.armor;

import dev.antme08.planetaryexpansion.PlanetaryExpansion;
import dev.devce.rocketnautics.api.capability.JetpackFluidHandlerItemStack;
import dev.devce.rocketnautics.registry.RocketDataComponents;
import net.minecraft.ChatFormatting;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.SlotAccess;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ClickAction;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.material.Fluids;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.SimpleFluidContent;
import net.neoforged.neoforge.fluids.capability.IFluidHandler;
import net.neoforged.neoforge.fluids.capability.IFluidHandlerItem;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

import java.util.List;

/**
 * Dos depósitos en las pecheras de los trajes (1.0.5).
 *
 * <p>La pechera de Cosmonautics (JetpackItem) tiene un solo depósito, solo de lava, que es a la vez el combustible del
 * vuelo y el "aire" que gasta el casco (IBacktank: getAir/setAir). Aquí se separan:
 * <ul>
 *   <li><b>Depósito 0, lava</b>: el de siempre ({@code JETPACK_FUEL}); solo para volar. Lo gasta Cosmonautics sin saber que
 *       hay otro: {@code drain(int)} del manejador solo devuelve lava.</li>
 *   <li><b>Depósito 1, oxígeno</b> (etiqueta {@code c:oxygen}, la de la cubeta de Deep Seas): componente propio
 *       {@link #OXYGEN_TANK}; es el aire del casco. Las pecheras de los trajes redefinen getAir/setAir (lo que usa
 *       Create para gastar el aire del casco y dibujar la barra) para que lean este depósito.</li>
 * </ul>
 * {@link Handler} reparte lo que entra por tuberías, cubetas o surtidores según el fluido; no se mezclan.
 */
public final class SuitFluids {
    public static final TagKey<Fluid> OXYGEN = TagKey.create(Registries.FLUID, ResourceLocation.fromNamespaceAndPath("c", "oxygen"));

    public static final DeferredRegister.DataComponents COMPONENTS = DeferredRegister.createDataComponents(PlanetaryExpansion.MODID);
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<SimpleFluidContent>> OXYGEN_TANK =
            COMPONENTS.registerComponentType("oxygen_tank", b -> b.persistent(SimpleFluidContent.CODEC)
                    .networkSynchronized(SimpleFluidContent.STREAM_CODEC));

    private SuitFluids() {}

    public static void register(IEventBus modBus) {
        COMPONENTS.register(modBus);
    }

    /** Depósito de oxígeno: mismo tamaño que el de lava (8000 mB, +4000 por nivel de Capacidad), solo admite oxígeno. */
    static class OxygenTank extends JetpackFluidHandlerItemStack {
        OxygenTank(ItemStack stack) {
            super(OXYGEN_TANK::get, stack, 8000, 4000);
        }

        @Override
        public boolean isFluidValid(int tank, FluidStack fluid) {
            return fluid.is(OXYGEN);
        }
    }

    /** Las dos mitades juntas: tanque 0 = lava, tanque 1 = oxígeno. */
    public static class Handler implements IFluidHandlerItem {
        private final ItemStack stack;
        private final JetpackFluidHandlerItemStack fuel;
        private final OxygenTank oxygen;

        public Handler(ItemStack stack) {
            this.stack = stack;
            this.fuel = new JetpackFluidHandlerItemStack(() -> RocketDataComponents.JETPACK_FUEL, stack, 8000, 4000);
            this.oxygen = new OxygenTank(stack);
        }

        @Override
        public ItemStack getContainer() {
            return stack;
        }

        @Override
        public int getTanks() {
            return 2;
        }

        private IFluidHandler tank(int i) {
            return i == 1 ? oxygen : fuel;
        }

        @Override
        public FluidStack getFluidInTank(int tank) {
            return tank(tank).getFluidInTank(0);
        }

        @Override
        public int getTankCapacity(int tank) {
            return tank(tank).getTankCapacity(0);
        }

        @Override
        public boolean isFluidValid(int tank, FluidStack stack) {
            return tank(tank).isFluidValid(0, stack);
        }

        @Override
        public int fill(FluidStack resource, FluidAction action) {
            return (resource.is(OXYGEN) ? oxygen : fuel).fill(resource, action);
        }

        @Override
        public FluidStack drain(FluidStack resource, FluidAction action) {
            return (resource.is(OXYGEN) ? oxygen : fuel).drain(resource, action);
        }

        /** Sin indicar fluido solo sale lava: es lo que gasta el vuelo y lo que Cosmonautics espera encontrar. */
        @Override
        public FluidStack drain(int maxDrain, FluidAction action) {
            return fuel.drain(maxDrain, action);
        }
    }

    // ------------------------------------------------------------------ aire del casco (IBacktank)

    public static int oxygen(ItemStack stack) {
        SimpleFluidContent c = stack.get(OXYGEN_TANK.get());
        return c == null ? 0 : c.copy().getAmount();
    }

    /** Pone el oxígeno del depósito y devuelve lo que había (lo que espera IBacktank.setAir). */
    public static Integer setOxygen(ItemStack stack, int amount) {
        int before = oxygen(stack);
        int cap = new OxygenTank(stack).getTankCapacity(0);
        int n = Math.max(0, Math.min(amount, cap));
        if (n <= 0) {
            stack.remove(OXYGEN_TANK.get());
        } else {
            Fluid fluid = BuiltInRegistries.FLUID.getTag(OXYGEN).flatMap(t -> t.stream().findFirst())
                    .map(h -> h.value()).orElse(Fluids.EMPTY);
            SimpleFluidContent cur = stack.get(OXYGEN_TANK.get());
            FluidStack now = cur == null ? FluidStack.EMPTY : cur.copy();
            FluidStack fs = now.isEmpty() ? new FluidStack(fluid, n) : now.copyWithAmount(n);
            if (!fs.isEmpty()) stack.set(OXYGEN_TANK.get(), SimpleFluidContent.copyOf(fs));
        }
        return before;
    }

    /**
     * Pechera recién sacada del creativo: los dos depósitos al 100 % (lava para volar, oxígeno para el casco). Las demás
     * piezas se devuelven tal cual.
     */
    public static ItemStack charged(ItemStack stack) {
        if (!(stack.getItem() instanceof dev.devce.rocketnautics.content.items.JetpackItem)) return stack;
        try {
            JetpackFluidHandlerItemStack fuel = new JetpackFluidHandlerItemStack(() -> RocketDataComponents.JETPACK_FUEL, stack, 8000, 4000);
            fuel.fill(new FluidStack(Fluids.LAVA, fuel.getTankCapacity(0)), IFluidHandler.FluidAction.EXECUTE);
            setOxygen(stack, new OxygenTank(stack).getTankCapacity(0));
        } catch (RuntimeException e) {
            PlanetaryExpansion.LOGGER.error("[Armaduras] No se pudo llenar la pechera del creativo", e);
        }
        return stack;
    }

    public static void tooltip(ItemStack stack, List<Component> tooltip) {
        String base = "tooltip." + PlanetaryExpansion.MODID + ".suit.";
        tooltip.add(Component.translatable(base + "tanks").withStyle(ChatFormatting.DARK_AQUA));
        try {
            IFluidHandlerItem h = stack.getCapability(Capabilities.FluidHandler.ITEM);
            if (h != null && h.getTanks() >= 2) {
                tooltip.add(Component.translatable(base + "lava", h.getFluidInTank(0).getAmount(), h.getTankCapacity(0)).withStyle(ChatFormatting.GOLD));
                tooltip.add(Component.translatable(base + "oxygen_level", h.getFluidInTank(1).getAmount(), h.getTankCapacity(1)).withStyle(ChatFormatting.AQUA));
            }
        } catch (RuntimeException ignored) {
        }
    }

    /**
     * Clic derecho con una cubeta de oxígeno en el cursor sobre la pechera: pasa todo el oxígeno que quepa de la cubeta
     * al depósito de oxígeno y deja la cubeta vacía en el cursor. Devuelve true si hizo algo (el clic se da por gastado).
     */
    public static boolean fillFromOxygenBucket(ItemStack suit, ItemStack carried, ClickAction action, Player player, SlotAccess carriedAccess) {
        if (action != ClickAction.SECONDARY || carried.isEmpty()) return false;
        IFluidHandlerItem source = carried.getCapability(Capabilities.FluidHandler.ITEM);
        IFluidHandlerItem tank = suit.getCapability(Capabilities.FluidHandler.ITEM);
        if (source == null || tank == null) return false;

        FluidStack offered = source.drain(Integer.MAX_VALUE, IFluidHandler.FluidAction.SIMULATE);
        if (offered.isEmpty() || !offered.is(OXYGEN)) return false;
        int fits = tank.fill(offered, IFluidHandler.FluidAction.SIMULATE);
        if (fits <= 0) return false;

        FluidStack taken = source.drain(offered.copyWithAmount(fits), IFluidHandler.FluidAction.EXECUTE);
        if (taken.isEmpty()) return false;
        tank.fill(taken, IFluidHandler.FluidAction.EXECUTE);
        carriedAccess.set(source.getContainer());
        player.level().playSound(null, player.blockPosition(), SoundEvents.BUCKET_EMPTY, SoundSource.PLAYERS, 1.0f, 1.0f);
        return true;
    }
}
