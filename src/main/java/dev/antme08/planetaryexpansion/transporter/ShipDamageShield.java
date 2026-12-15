package dev.antme08.planetaryexpansion.transporter;

import dev.antme08.planetaryexpansion.PlanetaryExpansion;
import dev.antme08.planetaryexpansion.weather.StormConfig;
import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.companion.math.BoundingBox3d;
import dev.ryanhcode.sable.sublevel.SubLevel;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;

/**
 * 1.0.5.3: Cosmonautics hace daño a todo lo vivo que hay a menos de 5 bloques del centro de una nave que va rápido en la
 * atmósfera ("Max-Q", daño genérico cada medio segundo por encima de unos 25 bloques por segundo) y quema con el calor de
 * reentrada al bajar muy rápido. No distingue entre lo que va dentro de la nave y lo que no, así que los peces (3 de
 * vida) y a veces los animales que viajan en la nave mueren al subir o bajar rápido, con el daño "generic" o "onFire" y
 * sin ningún atacante. Aquí se anula ese daño para las criaturas (no los jugadores) que están dentro de la caja de una
 * nave que se mueve a más de 1 bloque por tick. La lava o el fuego de dentro de la nave siguen quemando cuando la nave va
 * despacio. Se puede apagar con {@code ships.shieldCreaturesOnFastShips}.
 */
@EventBusSubscriber(modid = PlanetaryExpansion.MODID)
public final class ShipDamageShield {
    private ShipDamageShield() {}

    private static boolean failed;
    private static int logged;
    private static int traced;
    private static int missed;

    /** Velocidad mínima (bloques por tick) a partir de la cual se protege a una criatura que va en una nave. */
    public static final double MIN_SPEED = 0.2;

    /** Diagnóstico: por qué no se encontró nave (o no iba suficientemente rápida) para una criatura. */
    private static String describeShip(LivingEntity e) {
        try {
            var c = Sable.HELPER.getContaining(e.level(), e.position());
            var t = Sable.HELPER.getTrackingSubLevel((net.minecraft.world.entity.Entity) e);
            var l = Sable.HELPER.getLastTrackingSubLevel((net.minecraft.world.entity.Entity) e);
            return "contenida=" + (c != null) + ", rastreada=" + (t != null) + ", últimaRastreada=" + (l != null);
        } catch (Throwable t) {
            return "(error al mirar la nave)";
        }
    }


    /**
     * Velocidad (bloques por tick) de la nave que lleva a esta criatura, o 0 si no va en ninguna: la nave en cuyas
     * coordenadas está, la que la tiene apoyada (o lo estuvo) y está a menos de 12 bloques de la criatura (así también
     * cuenta si ha quedado un momento fuera del casco siguiendo a la nave).
     */
    public static double fastShipSpeed(LivingEntity e) {
        if (failed) return 0;
        try {
            SubLevel ship = null;
            var acc = Sable.HELPER.getContaining(e.level(), e.position());
            if (acc == null) acc = Sable.HELPER.getTrackingSubLevel((net.minecraft.world.entity.Entity) e);
            if (acc == null) {
                var last = Sable.HELPER.getLastTrackingSubLevel((net.minecraft.world.entity.Entity) e);
                if (last instanceof SubLevel l && !l.isRemoved() && l.boundingBox().toMojang().inflate(12).contains(e.position())) acc = last;
            }
            if (acc != null && dev.ryanhcode.sable.api.sublevel.SubLevelContainer.getContainer(e.level()).getSubLevel(acc.getUniqueId()) instanceof SubLevel s2) ship = s2;
            if (ship == null || ship.isRemoved()) return 0;
            return ship.logicalPose().position().distance(ship.lastPose().position());
        } catch (Throwable t) {
            return 0;
        }
    }

    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void onDamage(LivingIncomingDamageEvent event) {
        if (failed) return;
        LivingEntity e = event.getEntity();
        if (e instanceof Player || e.level().isClientSide) return;
        var src = event.getSource();
        if (src.getEntity() != null || src.getDirectEntity() != null) return;
        if (!src.is(DamageTypes.GENERIC) && !src.is(DamageTypes.ON_FIRE) && !src.is(DamageTypes.DROWN)) return;
        if (traced < 8 && e instanceof net.minecraft.world.entity.animal.WaterAnimal) {
            // Diagnóstico: quién hace este daño (las primeras veces), con los métodos por los que se llegó hasta aquí.
            traced++;
            StringBuilder sb = new StringBuilder();
            int n = 0;
            for (StackTraceElement f : new Throwable().getStackTrace()) {
                String c = f.getClassName();
                if (c.startsWith("java.") || c.startsWith("jdk.") || c.contains("ShipDamageShield") || c.startsWith("net.neoforged.bus")) continue;
                sb.append("\n    ").append(c).append('.').append(f.getMethodName()).append(':').append(f.getLineNumber());
                if (++n >= 9) break;
            }
            dev.antme08.planetaryexpansion.Diag.info("[Daño] {} recibe {} de daño '{}' (sin atacante){}", e.getType().builtInRegistryHolder().key().location(),
                    String.format("%.1f", event.getAmount()), src.getMsgId(), sb);
        }
        try {
            if (!StormConfig.get(StormConfig.SHIELD_CREATURES_ON_SHIPS)) return;
            double speed = fastShipSpeed(e);
            if (speed < MIN_SPEED) {
                // Daño grande y sin atacante a un animal acuático que está en una estructura de Sable: es el de la nave rápida
                // aunque no se haya podido medir su velocidad (la nave frenó este mismo tick, o la criatura ha quedado fuera).
                boolean onStructure = false;
                try {
                    onStructure = Sable.HELPER.getContaining(e.level(), e.position()) != null
                            || Sable.HELPER.getTrackingSubLevel((net.minecraft.world.entity.Entity) e) != null
                            || Sable.HELPER.getLastTrackingSubLevel((net.minecraft.world.entity.Entity) e) != null;
                } catch (Throwable ignored) {}
                if (e instanceof net.minecraft.world.entity.animal.WaterAnimal && onStructure && !src.is(DamageTypes.GENERIC)) {
                    // un pez de una pecera de la nave que sigue ardiendo por el calor de la reentrada (o se ahoga fuera
                    // del agua un momento al recolocarlo): se le apaga y no se le hace daño
                    e.clearFire();
                    event.setCanceled(true);
                    if (missed++ < 60) dev.antme08.planetaryexpansion.Diag.info("[Naves] daño {} de {} anulado a {} (pez en una nave, nave a {} bloques/tick): se le apaga el fuego",
                            src.getMsgId(), String.format("%.1f", event.getAmount()), e.getType().builtInRegistryHolder().key().location(), String.format("%.2f", speed));
                    return;
                }
                if (e instanceof net.minecraft.world.entity.animal.WaterAnimal && onStructure && event.getAmount() >= 8.0f) {
                    event.setCanceled(true);
                    if (missed++ < 60) dev.antme08.planetaryexpansion.Diag.info("[Naves] daño {} de {} anulado a {} aunque la nave iba a {} bloques/tick (estaba en una estructura de Sable; {})",
                            src.getMsgId(), String.format("%.1f", event.getAmount()), e.getType().builtInRegistryHolder().key().location(),
                            String.format("%.2f", speed), describeShip(e));
                    return;
                }
                if (e instanceof net.minecraft.world.entity.animal.WaterAnimal && missed++ < 60)
                    dev.antme08.planetaryexpansion.Diag.info("[Daño] NO anulado: {} recibe {} de daño '{}': nave a {} bloques/tick, {}, posición {}",
                            e.getType().builtInRegistryHolder().key().location(), String.format("%.1f", event.getAmount()), src.getMsgId(),
                            String.format("%.2f", speed), describeShip(e), e.blockPosition().toShortString());
                return;
            }
            event.setCanceled(true);
            if (logged++ < 60) dev.antme08.planetaryexpansion.Diag.info("[Naves] daño {} de {} anulado a {}: va dentro de una nave a {} bloques/tick",
                    src.getMsgId(), String.format("%.1f", event.getAmount()), e.getType().builtInRegistryHolder().key().location(),
                    String.format("%.1f", speed));
        } catch (Throwable t) {
            failed = true;
            PlanetaryExpansion.LOGGER.warn("[Naves] No se pudo proteger a las criaturas de las naves rápidas (¿cambió Sable?)", t);
        }
    }
}
