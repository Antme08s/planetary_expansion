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
 * 1.0.5.3: red de seguridad para los mobs que se quedan atrás en una nave muy rápida.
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
    private static int watchLogs;
    private static int censusLogs;
    private static int escapeLogs;

    private static String fmt(Vec3 v) {
        return String.format("%.1f/%.1f/%.1f", v.x, v.y, v.z);
    }

    private static final class Track {
        SubLevel ship;
        long seen;
        Vec3 before;
        /** Último sitio (coordenadas de la nave) donde Sable lo llevaba bien, apoyado y dentro de la caja de la nave. */
        Vec3 good;
        boolean armed;
        /** Si en el último tick estaba dentro de la caja de la nave (para avisar cuando sale). */
        boolean inside = true;
        long lastLog;
        /** Tras llegar de otra dimensión: hasta qué tick se le devuelve a su sitio aunque la nave vaya despacio. */
        long forceUntil;
    }

    private static final Map<Mob, Track> TRACKS = new WeakHashMap<>();


    /**
     * Tras llegar a otra dimensión Cosmonautics recoloca la nave (a veces unos 20 bloques) justo después de colocar a las
     * criaturas, y las que no van fijadas (ovejas, aldeanos) se quedaban fuera, cayendo, sin que nadie las llevara. Se las
     * apunta aquí con su sitio dentro de la nave para que la red de seguridad las devuelva durante los 10 s siguientes.
     */
    /**
     * Un sitio (pies, en coordenadas de la nave) vale como "sitio bueno" si está dentro de la caja de la nave o un poco por
     * encima (sobre una cubierta abierta). Por debajo del casco o a los lados, no: un aldeano se devolvía una y otra vez a
     * un sitio 2 bloques por debajo de la nave, sin aire.
     */
    private static boolean goodOk(SubLevel ship, Vec3 g) {
        var b = ship.getPlot().getBoundingBox();
        return g.x >= b.minX() - 0.5 && g.x <= b.maxX() + 1.5 && g.z >= b.minZ() - 0.5 && g.z <= b.maxZ() + 1.5
                && g.y >= b.minY() - 0.5 && g.y <= b.maxY() + 3.0;
    }

    public static void watch(Mob mob, SubLevel ship, Vec3 localFeet) {
        if (failed || mob instanceof WaterAnimal) return;
        try {
            Track tr = new Track();
            tr.ship = ship;
            long now = mob.level().getGameTime();
            tr.seen = now;
            // solo se guarda como sitio bueno si está dentro de la caja de la nave (si no, la red lo devolvería fuera)
            tr.good = goodOk(ship, localFeet) ? localFeet : null;
            if (tr.good == null && watchLogs++ < 40) dev.antme08.planetaryexpansion.Diag.info("[Naves] mob {} ({}): su sitio de llegada queda fuera de la caja de la nave; no se usa como sitio bueno",
                    mob.getType().builtInRegistryHolder().key().location(), mob.getUUID().toString().substring(0, 4));
            tr.forceUntil = now + 200;
            TRACKS.put(mob, tr);
        } catch (Throwable e) {
            fail(e);
        }
    }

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
                if (mob.onGround() || true) {
                    Vec3 g = t.logicalPose().transformPositionInverse(mob.position());
                    var b = t.getPlot().getBoundingBox();
                    if (g.x >= b.minX() - 1 && g.y >= b.minY() - 1 && g.z >= b.minZ() - 1
                            && g.x <= b.maxX() + 2 && g.y <= b.maxY() + 2 && g.z <= b.maxZ() + 2) tr.good = g;
                }
            }
            if (tr == null) return;
            tr.armed = tr.ship != null && !tr.ship.isRemoved() && now - tr.seen <= 200;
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
            // Red 1.0.5.3 (b): si la nave va rápida y el mob ha salido de la caja de la nave (se ha caído a través del suelo
            // o lo ha soltado Sable) se le vuelve a su último sitio bueno, esté apoyado o en el aire.
            double shipSpeed = ship.logicalPose().position().distance(ship.lastPose().position());
            Vec3 nowLocal = ship.logicalPose().transformPositionInverse(mob.position());
            var bb = ship.getPlot().getBoundingBox();
            double mg = 1.5;
            boolean insideNow = nowLocal.x >= bb.minX() - mg && nowLocal.y >= bb.minY() - mg && nowLocal.z >= bb.minZ() - mg
                    && nowLocal.x <= bb.maxX() + 1 + mg && nowLocal.y <= bb.maxY() + 1 + mg && nowLocal.z <= bb.maxZ() + 1 + mg;
            long nowT = mob.level().getGameTime();
            if (tr.inside && !insideNow && (shipSpeed >= 0.3 || nowT <= tr.forceUntil) && censusLogs++ < 150) {
                dev.antme08.planetaryexpansion.Diag.info("[Censo] {} ({}) ha salido de la caja de su nave: sitio en la nave {}, caja {}..{}, nave a {} bloques/tick, apoyado={}, rastreado={}, aire={}, sitio bueno guardado={}",
                        mob.getType().builtInRegistryHolder().key().location(), mob.getUUID().toString().substring(0, 4), fmt(nowLocal),
                        fmt(new Vec3(bb.minX(), bb.minY(), bb.minZ())), fmt(new Vec3(bb.maxX() + 1, bb.maxY() + 1, bb.maxZ() + 1)),
                        round(shipSpeed), mob.onGround(), tracked, mob.getAirSupply(), tr.good != null);
            }
            tr.inside = insideNow;
            if (tr.good != null && !goodOk(ship, tr.good)) {
                if (watchLogs++ < 40) dev.antme08.planetaryexpansion.Diag.info("[Naves] mob {} ({}): su sitio bueno guardado está fuera de la caja de la nave; se descarta",
                        mob.getType().builtInRegistryHolder().key().location(), mob.getUUID().toString().substring(0, 4));
                tr.good = null;
            }
            if (!insideNow && (shipSpeed >= 0.25 || nowT <= tr.forceUntil) && tr.good != null && nowLocal.distanceTo(tr.good) < 120.0) {
                mob.setPos(ship.logicalPose().transformPosition(tr.good));
                mob.setDeltaMovement(Vec3.ZERO);
                mob.fallDistance = 0;
                tr.seen = nowT;
                if (escapeLogs++ < 80) dev.antme08.planetaryexpansion.Diag.info("[Naves] mob {} ({}) estaba fuera de la nave a {} bloques/tick: se le devuelve a su último sitio dentro (rastreado={})",
                        mob.getType().builtInRegistryHolder().key().location(), mob.getUUID().toString().substring(0, 4), round(shipSpeed), tracked);
                return;
            }
            if (!tracked && !mob.onGround()) return;                  // sin apoyo y en el aire: lo lleva ShipSwimmers

            Vec3 before = tr.before;
            Vec3 local = ship.lastPose().transformPositionInverse(before);
            Vec3 carried = ship.logicalPose().transformPosition(local);   // dónde estaría si la nave lo hubiera llevado
            Vec3 s = carried.subtract(before);                            // lo que la nave movió ese punto
            double sl = s.length();
            if (sl < 1.0 || sl > 200.0) return;                           // la nave no fue rápida, o fue un salto enorme
            Vec3 after = mob.position();
            if (after.subtract(before).length() > 0.5 * sl) return;       // el mob sí se movió (Sable lo llevó, o se teletransportó)

            var b = ship.getPlot().getBoundingBox();
            if (local.x < b.minX() - 2 || local.y < b.minY() - 2 || local.z < b.minZ() - 2
                    || local.x > b.maxX() + 3 || local.y > b.maxY() + 3 || local.z > b.maxZ() + 3) {
                TRACKS.remove(mob);                                       // no estaba dentro de la nave
                return;
            }
            // Se le deja en el último sitio donde iba bien apoyado (no donde haya ido a parar): así un mob que se queda
            // atrás no sigue a la nave por fuera del casco (sin aire) ni se mete en una pared.
            mob.setPos(tr.good != null ? ship.logicalPose().transformPosition(tr.good) : carried);
            tr.seen = now2(mob);               // sigue en la nave: se le sigue vigilando
            if (logged < 20) {
                logged++;
                dev.antme08.planetaryexpansion.Diag.info("[Naves] mob {} devuelto a la nave: la nave se movió {} bloques en un tick y el mob solo {} (apoyado={})",
                        mob.getType().builtInRegistryHolder().key().location(), round(sl), round(after.subtract(before).length()), tracked);
            }
        } catch (Throwable e) {
            fail(e);
        }
    }

    private static long now2(Mob mob) {
        return mob.level().getGameTime();
    }

    private static double round(double v) {
        return Math.round(v * 100.0) / 100.0;
    }

    private static void fail(Throwable e) {
        failed = true;
        PlanetaryExpansion.LOGGER.warn("[Naves] No se pudo mantener a los mobs en las naves rápidas (¿cambió Sable?)", e);
    }
}
