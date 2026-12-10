package dev.antme08.planetaryexpansion.oxygen;

import dev.antme08.planetaryexpansion.DeepSeasOxygenCompat;
import dev.devce.rocketnautics.api.orbit.AtmosphereFlags;
import dev.devce.rocketnautics.content.physics.GlobalSpacePhysicsHandler;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;

import java.util.EnumSet;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * "¿Tiene aire este jugador?" para todo el mod (1.0.5): sala con distribuidor, difusor o oxigenador creativo de Deep Seas sin
 * física, o compartimento sellado de una nave con oxígeno de Deep Seas.
 *
 * <p>{@code mixin/RoomAirFlagsMixin} usa esto para quitar la bandera DROWNING de Cosmonautics a quien está en una sala con aire.
 * Así no solo se puede respirar (antes se ponía "puede respirar" a mano, pero el casco de Create, con la ayuda de Cosmonautics,
 * seguía gastando el aire del traje y el cliente se desincronizaba): para todos los mods, ahí dentro no es un lugar sin aire.
 */
public final class RoomAir {
    private RoomAir() {}

    private record Entry(long tick, boolean air) {}

    private static final Map<UUID, Entry> SERVER = new ConcurrentHashMap<>();
    private static final Map<UUID, Entry> CLIENT = new ConcurrentHashMap<>();

    /** Mientras vale true, el mixin no toca las banderas (para que quien necesita saber si el lugar NO tiene aire pueda verlo). */
    private static final ThreadLocal<Boolean> RAW = ThreadLocal.withInitial(() -> Boolean.FALSE);

    public static boolean raw() {
        return RAW.get();
    }

    /** Banderas de atmósfera de Cosmonautics tal cual, sin el efecto de las salas con aire. */
    public static EnumSet<AtmosphereFlags> rawFlags(Player player) {
        RAW.set(Boolean.TRUE);
        try {
            return GlobalSpacePhysicsHandler.getFlags(player);
        } finally {
            RAW.set(Boolean.FALSE);
        }
    }

    private static final Map<String, Boolean> LAST = new ConcurrentHashMap<>();
    private static final Map<String, Long> LAST_LOG = new ConcurrentHashMap<>();

    /** Diagnóstico: apunta en el registro cuándo cambia el "hay aire" de un jugador (como mucho una vez por segundo y lado). */
    private static void logChange(Player player, boolean client, boolean air, long now) {
        String key = (client ? "C" : "S") + player.getUUID();
        Boolean before = LAST.put(key, air);
        if (before == null || before == air) return;
        Long last = LAST_LOG.get(key);
        if (last != null && now - last < 20) return;
        LAST_LOG.put(key, now);
        net.minecraft.world.phys.Vec3 e = player.getEyePosition();
        dev.antme08.planetaryexpansion.PlanetaryExpansion.LOGGER.info("[Oxígeno] {} {}: {} aire en {} ({}), bloque de la cabeza {}",
                client ? "cliente" : "servidor", player.getName().getString(), air ? "ahora hay" : "ya no hay",
                player.level().dimension().location(), String.format("%.1f %.1f %.1f", e.x, e.y, e.z), player.level().getBlockState(net.minecraft.core.BlockPos.containing(e)));
    }

    /** Una vez por tick y jugador como mucho (getFlags se llama muchas veces por tick). */
    public static boolean breathable(Player player) {
        Level level = player.level();
        long now = level.getGameTime();
        Map<UUID, Entry> cache = level.isClientSide ? CLIENT : SERVER;
        Entry e = cache.get(player.getUUID());
        if (e != null && e.tick() == now) return e.air();
        boolean air = false;
        try {
            air = OxygenRooms.hasAir(player) || DeepSeasOxygenCompat.breathableShip(player);
        } catch (Throwable ignored) {
        }
        if (cache.size() > 512) cache.clear();
        cache.put(player.getUUID(), new Entry(now, air));
        logChange(player, level.isClientSide, air, now);
        return air;
    }
}
