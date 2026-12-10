package dev.antme08.planetaryexpansion.weather;

import dev.antme08.planetaryexpansion.PlanetaryExpansion;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;

/**
 * 1.0.5, para encontrar un fallo: apunta en el registro la muerte de los animales y criaturas pacíficas (qué las mató, dónde,
 * si estaban dentro de una estructura de Sable, la tormenta del planeta y la distancia al jugador más cercano). Así, si algo
 * mata a los animales de una base mientras el jugador está lejos, se sabe qué fue. Máximo 60 líneas por sesión.
 */
public final class MobDeathLog {
    private MobDeathLog() {}

    private static int logged;
    private static int prevented;

    /**
     * 1.0.5: Sable calcula el daño por choque (flyIntoWall) de las criaturas contra las estructuras; con el jugador lejos las
     * ovejas de una base con físicas morían así (registro del 10 dic: dos ovejas a la vez, jugador a 270 bloques, tormenta ya
     * terminada). Si no hay ningún jugador a menos de 64 bloques, el daño por choque a criaturas no se aplica (nadie lo ve y es
     * un efecto de simulación, no de juego). Con jugadores cerca no cambia nada.
     */
    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onIncoming(net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent event) {
        LivingEntity e = event.getEntity();
        if (e.level().isClientSide || e instanceof Player || !(e.level() instanceof ServerLevel level)) return;
        if (!event.getSource().is(net.minecraft.world.damagesource.DamageTypes.FLY_INTO_WALL)) return;
        if (level.getNearestPlayer(e, 64.0) != null) return;
        event.setCanceled(true);
        if (prevented++ < 30) {
            Vec3 v = e.getDeltaMovement();
            PlanetaryExpansion.LOGGER.info("[Muertes] choque contra la pared evitado: {} en {} ({}, {}, {}), daño {}, velocidad {}/{}/{}, en estructura de Sable={}",
                    e.getType().builtInRegistryHolder().key().location(), level.dimension().location(),
                    Math.round(e.getX()), Math.round(e.getY()), Math.round(e.getZ()), event.getAmount(),
                    String.format(java.util.Locale.ROOT, "%.2f", v.x), String.format(java.util.Locale.ROOT, "%.2f", v.y), String.format(java.util.Locale.ROOT, "%.2f", v.z),
                    StormShelter.insideAnyShip(level, e.position()));
        }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onDeath(LivingDeathEvent event) {
        LivingEntity e = event.getEntity();
        if (e.level().isClientSide || e instanceof Player || !(e.level() instanceof ServerLevel level)) return;
        if (!(e instanceof Mob) || !e.getType().getCategory().isFriendly() && e.getType().getCategory() != MobCategory.WATER_CREATURE
                && e.getType().getCategory() != MobCategory.CREATURE && e.getType().getCategory() != MobCategory.AMBIENT) return;
        if (logged++ >= 60) return;
        Vec3 pos = e.position();
        double nearest = -1;
        for (ServerPlayer p : level.players()) {
            double d = p.position().distanceTo(pos);
            if (nearest < 0 || d < nearest) nearest = d;
        }
        StormType t = StormType.forDimension(level.dimension());
        String storm = t == null ? "sin tormentas" : t.name() + " intensidad " + String.format(java.util.Locale.ROOT, "%.2f", StormManager.intensity(t));
        var src = event.getSource();
        Vec3 vel = e.getDeltaMovement();
        PlanetaryExpansion.LOGGER.info("[Muertes] {} murió en {} ({}, {}, {}): causa={}, atacante={}, directo={}, en estructura de Sable={}, a cielo abierto={}, aire={}, jugador más cercano a {} bloques, velocidad {}/{}/{}, {}",
                e.getType().builtInRegistryHolder().key().location(), level.dimension().location(),
                Math.round(pos.x), Math.round(pos.y), Math.round(pos.z), src.getMsgId(),
                src.getEntity() == null ? "-" : src.getEntity().getType().builtInRegistryHolder().key().location(),
                src.getDirectEntity() == null ? "-" : src.getDirectEntity().getType().builtInRegistryHolder().key().location(),
                StormShelter.insideAnyShip(level, pos), StormShelter.underOpenSky(level, pos.add(0, e.getBbHeight() * 0.5, 0)),
                e.getAirSupply(), nearest < 0 ? -1 : Math.round(nearest),
                String.format(java.util.Locale.ROOT, "%.2f", vel.x), String.format(java.util.Locale.ROOT, "%.2f", vel.y), String.format(java.util.Locale.ROOT, "%.2f", vel.z), storm);
    }
}
