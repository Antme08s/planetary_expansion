package dev.antme08.planetaryexpansion.weather;

import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.companion.math.BoundingBox3dc;
import dev.ryanhcode.sable.sublevel.SubLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;

import java.util.function.BiPredicate;

/**
 * Decide quién está expuesto a la tormenta. Funciona igual en servidor y cliente.
 *
 * - Daño / congelación: a la intemperie (sin techo encima, como la lluvia) y NO dentro de un
 *   compartimento con oxígeno de Create Deep Seas.
 * - Empuje directo del viento: a la intemperie y no dentro de una nave de Sable (en ese caso el
 *   viento empuja a la nave entera, no al jugador dentro de ella).
 */
public final class StormShelter {
    /** Lo rellena la compatibilidad con Deep Seas si está instalado. */
    private static volatile BiPredicate<Level, Vec3> sealedCheck = (level, pos) -> false;

    private StormShelter() {}

    public static void setSealedCheck(BiPredicate<Level, Vec3> check) {
        sealedCheck = check;
    }

    /** 1.0.5: varias fuentes de aire (naves de Deep Seas, detectores de oxígeno): vale cualquiera de ellas. */
    public static synchronized void addSealedCheck(BiPredicate<Level, Vec3> check) {
        sealedCheck = sealedCheck.or(check);
    }

    /** Sin bloques que tapen el cielo justo encima (mismo criterio que la lluvia de Minecraft). */
    public static boolean underOpenSky(Level level, Vec3 pos) {
        BlockPos bp = BlockPos.containing(pos);
        return level.getHeight(Heightmap.Types.MOTION_BLOCKING, bp.getX(), bp.getZ()) <= bp.getY();
    }

    public static boolean inOxygenatedShip(Level level, Vec3 eyePos) {
        try {
            return sealedCheck.test(level, eyePos);
        } catch (Throwable t) {
            return false;
        }
    }

    /**
     * 1.0.5.2: las cajas de las estructuras se leen una vez por tick (y por hilo: el cliente y el servidor integrado corren
     * aparte) en lugar de pedirle a Sable la lista completa por cada entidad que se pregunta, que en tormenta son todas.
     */
    private static final class ShipBoxes {
        java.lang.ref.WeakReference<Level> level = new java.lang.ref.WeakReference<>(null);
        long time = Long.MIN_VALUE;
        double[] boxes = new double[0]; // minX, minY, minZ, maxX, maxY, maxZ por estructura
        int count;
    }

    private static final ThreadLocal<ShipBoxes> SHIP_BOXES = ThreadLocal.withInitial(ShipBoxes::new);

    private static ShipBoxes shipBoxes(Level level) {
        ShipBoxes sb = SHIP_BOXES.get();
        long now = level.getGameTime();
        if (sb.level.get() == level && sb.time == now) return sb;
        sb.level = new java.lang.ref.WeakReference<>(level);
        sb.time = now;
        sb.count = 0;
        SubLevelContainer container = SubLevelContainer.getContainer(level);
        if (container == null) return sb;
        for (SubLevel sub : container.getAllSubLevels()) {
            BoundingBox3dc b = sub.boundingBox();
            if (sb.boxes.length < (sb.count + 1) * 6) sb.boxes = java.util.Arrays.copyOf(sb.boxes, Math.max(48, sb.boxes.length * 2));
            int i = sb.count++ * 6;
            sb.boxes[i] = b.minX(); sb.boxes[i + 1] = b.minY(); sb.boxes[i + 2] = b.minZ();
            sb.boxes[i + 3] = b.maxX(); sb.boxes[i + 4] = b.maxY(); sb.boxes[i + 5] = b.maxZ();
        }
        return sb;
    }

    public static boolean insideAnyShip(Level level, Vec3 pos) {
        try {
            ShipBoxes sb = shipBoxes(level);
            double[] a = sb.boxes;
            for (int k = 0, n = sb.count * 6; k < n; k += 6) {
                if (pos.x >= a[k] && pos.x <= a[k + 3] && pos.y >= a[k + 1] && pos.y <= a[k + 4]
                        && pos.z >= a[k + 2] && pos.z <= a[k + 5]) {
                    return true;
                }
            }
        } catch (Throwable ignored) {
        }
        return false;
    }

    public static boolean exposedToHazards(Player player) {
        Vec3 eye = player.getEyePosition();
        return underOpenSky(player.level(), eye) && !inOxygenatedShip(player.level(), eye);
    }

    public static boolean exposedToWind(Entity entity) {
        Vec3 mid = entity.position().add(0, entity.getBbHeight() * 0.5, 0);
        return underOpenSky(entity.level(), mid) && !insideAnyShip(entity.level(), mid);
    }
}
