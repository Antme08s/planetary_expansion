package dev.antme08.planetaryexpansion.mixin;

import dev.antme08.planetaryexpansion.PlanetaryExpansion;
import dev.antme08.planetaryexpansion.transporter.ShipGroups;
import dev.antme08.planetaryexpansion.transporter.ShipPassengers;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import dev.ryanhcode.sable.sublevel.SubLevel;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.ArrayList;
import java.util.List;

/**
 * Issue #6: con Dimensional Sable 1.1.0 (instalado aparte, en lugar del que trae Cosmonautics) el grupo de naves que
 * cambia de dimensión junto lo calcula {@code getSubLevelGroup}: las que se tocan y las unidas por bloques que declaran la
 * unión. Aquí se le añade lo que añade el mod con la API antigua ({@link ShipGroups}): las sujetas con imanes, lo que va
 * aparcado encima o dentro y las patas sueltas de Let It Walk.
 */
@Mixin(targets = "dev.egg.dimensionalsable.SubLevelWarper", remap = false)
public abstract class ModernSubLevelWarperMixin {
    private static int planetaryExpansion$logs;

    @Inject(method = "getSubLevelGroup", at = @At("RETURN"), require = 0)
    private static void planetaryExpansion$addGroup(ServerSubLevel start, CallbackInfoReturnable<List<ServerSubLevel>> cir) {
        try {
            List<ServerSubLevel> group = cir.getReturnValue();
            if (group == null) return;
            List<ServerSubLevel> out = new ArrayList<>(group);
            int added = 0;
            for (ServerSubLevel s : group) {
                for (SubLevel extra : ShipGroups.group(s, false)) {
                    if (extra instanceof ServerSubLevel ss && !ss.isRemoved() && !out.contains(ss)) {
                        out.add(ss);
                        added++;
                    }
                }
            }
            if (added > 0) {
                if (planetaryExpansion$logs++ < 40) PlanetaryExpansion.LOGGER.info("[Naves] Dimensional Sable 1.1.0: el grupo que viaja tenía {} naves; se le añaden {} (imanes, lo que va encima o dentro, patas sueltas)",
                        group.size(), added);
                cir.setReturnValue(out);
            }
        } catch (Throwable t) {
            PlanetaryExpansion.LOGGER.warn("[Naves] No se pudo completar el grupo de naves de Dimensional Sable 1.1.0", t);
        }
    }

    @Inject(method = "teleportEntity", at = @At("HEAD"), require = 0)
    private static void planetaryExpansion$passenger(Entity entity, net.minecraft.server.level.ServerLevel from, net.minecraft.server.level.ServerLevel to,
                                                    org.joml.Quaterniond rotation, org.joml.Vector3d oldPos, org.joml.Vector3d newPos, CallbackInfo ci) {
        ShipPassengers.moving(entity);
    }
}
