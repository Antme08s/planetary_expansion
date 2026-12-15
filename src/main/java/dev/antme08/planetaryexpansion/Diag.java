package dev.antme08.planetaryexpansion;

import net.neoforged.neoforge.common.ModConfigSpec;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * 1.0.5.3: registros de diagnóstico de las naves (criaturas y jugadores que viajan, agua, congelaciones, censo...).
 * Sirven para encontrar fallos en las pruebas pero llenan el registro, así que están apagados salvo que se active
 * {@code debug.shipDiagnostics} en {@code config/planetary_expansion-common.toml}.
 */
public final class Diag {
    private Diag() {}

    public static final Logger LOG = LoggerFactory.getLogger("PlanetaryExpansion/Diag");
    public static final ModConfigSpec SPEC;
    public static final ModConfigSpec.BooleanValue SHIP_DIAGNOSTICS;

    static {
        ModConfigSpec.Builder b = new ModConfigSpec.Builder();
        b.comment("Debugging").push("debug");
        SHIP_DIAGNOSTICS = b.comment("Write detailed ship diagnostics to the log (creatures and players travelling with ships, swimming,"
                        + " freezes, ship census...). Only useful when looking for bugs; it fills the log and costs a little performance")
                .define("shipDiagnostics", false);
        b.pop();
        SPEC = b.build();
    }

    public static boolean on() {
        try {
            return SPEC.isLoaded() && SHIP_DIAGNOSTICS.get();
        } catch (Throwable t) {
            return false;
        }
    }

    public static void info(String msg, Object... args) {
        if (on()) LOG.info(msg, args);
    }

    public static void warn(String msg, Object... args) {
        if (on()) LOG.warn(msg, args);
    }
}
