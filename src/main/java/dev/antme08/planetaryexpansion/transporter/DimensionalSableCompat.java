package dev.antme08.planetaryexpansion.transporter;

import dev.antme08.planetaryexpansion.PlanetaryExpansion;

/**
 * Qué Dimensional Sable hay instalado (issue #6). Cosmonautics trae dentro una copia antigua (paquete {@code dev.egg},
 * 1.0.x) con la que se hizo el mod. Algunas versiones parcheadas de Cosmonautics usan en su lugar Dimensional Sable
 * 1.1.0 aparte, que se reescribió entero (paquete {@code dev.egg.dimensionalsable}) y no tiene las clases antiguas: el mod
 * no arrancaba ({@code NoClassDefFoundError: dev/egg/registries/BlockEntityAccessor}). Lo que usa la API antigua solo se
 * carga si existe ({@link #LEGACY}); con la nueva se engancha lo que se puede ({@link #MODERN}).
 */
public final class DimensionalSableCompat {
    private DimensionalSableCompat() {}

    /** API antigua (la que va dentro de Cosmonautics hasta la 26.12.310). */
    public static final boolean LEGACY = exists("dev.egg.registries.BlockEntityRegistry");
    /** Dimensional Sable 1.1.0 o más nueva, instalado aparte. */
    public static final boolean MODERN = exists("dev.egg.dimensionalsable.SubLevelWarper");

    private static boolean exists(String name) {
        try {
            Class.forName(name, false, DimensionalSableCompat.class.getClassLoader());
            return true;
        } catch (Throwable t) {
            return false;
        }
    }

    public static void logDetected() {
        if (LEGACY) PlanetaryExpansion.LOGGER.info("[Naves] Dimensional Sable: API antigua (la de Cosmonautics)");
        else if (MODERN) PlanetaryExpansion.LOGGER.info("[Naves] Dimensional Sable 1.1.0 o más nueva: se usa su API nueva."
                + " Los arreglos de uniones de otros mods, de la altura de la nave y de las criaturas que viajan dependen de la"
                + " API antigua y no se aplican");
        else PlanetaryExpansion.LOGGER.warn("[Naves] No se encontró Dimensional Sable: las naves no cambiarán de dimensión con sus grupos");
    }
}
