package dev.antme08.planetaryexpansion.transporter;

import dev.antme08.planetaryexpansion.PlanetaryExpansion;
import dev.antme08.planetaryexpansion.weather.StormConfig;
import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.sublevel.SubLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.animal.WaterAnimal;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.tick.EntityTickEvent;

import java.util.Map;
import java.util.WeakHashMap;

/**
 * 1.0.5.1: red de seguridad para los mobs que se quedan atrás en una nave muy rápida.
 * <p>
 * Sable lleva con la nave a lo que está apoyado en ella. Si en un tick la nave se mueve 1,5 bloques o más en el punto donde
 * estaba un mob que estaba apoyado en ella y el mob casi no se ha movido en el mundo (menos del 40 % de lo que se movió la
 * nave), es que se ha quedado atrás: se le vuelve a poner en el mismo sitio dentro de la nave. Un teletransporte del mob
 * (enderman, /tp) no cumple la condición, porque el mob sí se mueve mucho. Si Sable ya lo lleva, esto no hace nada.
 * Las criaturas de agua y las que vuelan sin apoyo las lleva {@link ShipSwimmers}.
 */
@EventBusSubscriber(modid = PlanetaryExpansion.MODID)
public final class ShipMobCarry {
    private ShipMobCarry() {}

    private static boolean failed;
    private static int logged;

    private static final class Track {
        SubLevel ship;
        long seen;
        Vec3 before;
        boolean armed;
    }

    private static final Map<Mob, Track> TRACKS = new WeakHashMap<>();

    @SubscribeEvent
    public static void beforeTick(EntityTickEvent.Pre event) {
        if (failed || !(event.getEntity() instanceof Mob mob) || mob instanceof WaterAnimal) return;
        if (mob.level().isClientSide || mob.isPassenger() || !StormConfig.get(StormConfig.KEEP_MOBS_ON_SHIPS)) return;
        try {
            long now = mob.level().getGameTime();
            SubLevel t = Sable.HELPER.getTrackingSubLevel((Entity) mob);
            Track tr = TRACKS.get(mob);
            if (t != null && !t.isRemoved()) {
                if (tr == null) TRACKS.put(mob, tr = new Track());
                tr.ship = t;
                tr.seen = now;
            }
            if (tr == null) return;
            tr.armed = tr.ship != null && !tr.ship.isRemoved() && now - tr.seen <= 10;
            if (tr.armed) tr.before = mob.position();
            else TRACKS.remove(mob);
        } catch (Throwable e) {
            fail(e);
        }
    }

    @SubscribeEvent
    public static void afterTick(EntityTickEvent.Post event) {
        if (failed || !(event.getEntity() instanceof Mob mob)) return;
        if (mob.level().isClientSide) return;
        Track tr = TRACKS.get(mob);
        if (tr == null || !tr.armed) return;
        tr.armed = false;
        try {
            SubLevel ship = tr.ship;
            if (ship == null || ship.isRemoved() || mob.isPassenger()) return;
            boolean tracked = Sable.HELPER.getTrackingSubLevel((Entity) mob) != null;
            if (!tracked && !mob.onGround()) return;                  // sin apoyo y en el aire: lo lleva ShipSwimmers

            Vec3 before = tr.before;
            Vec3 local = ship.lastPose().transformPositionInverse(before);
            Vec3 carried = ship.logicalPose().transformPosition(local);   // dónde estaría si la nave lo hubiera llevado
            Vec3 s = carried.subtract(before);                            // lo que la nave movió ese punto
            double sl = s.length();
            if (sl < 1.5 || sl > 200.0) return;                           // la nave no fue rápida, o fue un salto enorme
            Vec3 after = mob.position();
            if (after.subtract(before).length() > 0.4 * sl) return;       // el mob sí se movió (Sable lo llevó, o se teletransportó)

            var b = ship.getPlot().getBoundingBox();
            if (local.x < b.minX() - 2 || local.y < b.minY() - 2 || local.z < b.minZ() - 2
                    || local.x > b.maxX() + 3 || local.y > b.maxY() + 3 || local.z > b.maxZ() + 3) {
                TRACKS.remove(mob);                                       // no estaba dentro de la nave
                return;
            }
            mob.setPos(carried);
            if (logged < 20) {
                logged++;
                PlanetaryExpansion.LOGGER.info("[Naves] mob {} devuelto a la nave: la nave se movió {} bloques en un tick y el mob solo {} (apoyado={})",
                        mob.getType().builtInRegistryHolder().key().location(), round(sl), round(after.subtract(before).length()), tracked);
            }
        } catch (Throwable e) {
            fail(e);
        }
    }

    private static double round(double v) {
        return Math.round(v * 100.0) / 100.0;
    }

    private static void fail(Throwable e) {
        failed = true;
        PlanetaryExpansion.LOGGER.warn("[Naves] No se pudo mantener a los mobs en las naves rápidas (¿cambió Sable?)", e);
    }
}
