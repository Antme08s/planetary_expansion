package dev.antme08.planetaryexpansion.transporter;

import dev.antme08.planetaryexpansion.PlanetaryExpansion;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;

/**
 * 1.0.5.2 (diagnóstico del agua de las naves): mientras el jugador pulsa espacio en el agua de una nave, cada vez que algo
 * le cambia de golpe la velocidad vertical (más de 0,25 de un tirón) se anota quién lo ha hecho (los métodos por los que
 * se llegó). En los registros se veía que la velocidad pasaba de +0,2 a -0,45 dentro del mismo tick sin saber por qué.
 */
public final class SwimTrace {
    private SwimTrace() {}

    /** El jugador local que se está vigilando (lo pone la parte de cliente), o null. */
    public static volatile Entity watched;
    private static int logs;

    public static void onSet(Entity self, Vec3 oldV, Vec3 newV) {
        if (self != watched || logs >= 40 || oldV == null || newV == null) return;
        double dy = newV.y - oldV.y;
        if (Math.abs(dy) < 0.25) return;
        logs++;
        StringBuilder sb = new StringBuilder();
        int n = 0;
        for (StackTraceElement f : new Throwable().getStackTrace()) {
            String c = f.getClassName();
            if (c.contains("SwimTrace") || c.startsWith("java.")) continue;
            sb.append("\n    ").append(c).append('.').append(f.getMethodName()).append(':').append(f.getLineNumber());
            if (++n >= 14) break;
        }
        dev.antme08.planetaryexpansion.Diag.info("[Nadar] la velocidad vertical cambia de golpe {} -> {} (en agua={}, apoyado={}); lo hace:{}",
                String.format("%.3f", oldV.y), String.format("%.3f", newV.y), self.isInWater(), self.onGround(), sb);
    }
}
