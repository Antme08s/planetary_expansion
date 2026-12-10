package dev.antme08.planetaryexpansion.client;

import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.devce.rocketnautics.client.DeepSpaceHandler;
import org.joml.Matrix4f;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.reflect.Field;
import java.util.Set;

/**
 * Textura distinta para las tapas de los planetas (1.0.5).
 *
 * <p>Cosmonautics pinta la misma imagen entera en cada una de las 6 caras del cubo (y del modo esfera, que usa los mismos
 * vértices normalizados). Con líneas de latitud (bandas de un gigante gaseoso) eso queda bien en los 4 lados y mal arriba y
 * abajo, donde las líneas deberían ser círculos alrededor del polo. Los planetas de {@link #ATLAS} traen una imagen de tres
 * partes lado a lado, {@code [laterales | tapa de arriba | tapa de abajo]} (3:1), y aquí se reparte cada cara a su parte.
 *
 * <p>Se leen los vértices de Cosmonautics por reflexión (su clase es privada del paquete). Cada cara se clasifica por el
 * centro de sus vértices: si apunta sobre todo hacia +Y es la tapa de arriba, hacia -Y la de abajo, y si no, un lado. Si algo
 * falla se devuelve false y Cosmonautics dibuja como siempre (la imagen de tres partes se vería entera en cada cara).
 */
public final class PlanetCapsRender {
    private static final Logger LOGGER = LoggerFactory.getLogger("PlanetaryExpansion/Caps");

    /** Planetas cuya imagen es un atlas de 3 partes (los nombres de tools/planet_textures.py: BANDAS). */
    public static final Set<String> ATLAS = Set.of("aurelia", "saturn", "venus", "titan");

    /** Margen dentro de cada parte, en fracción de la parte (medio píxel de 512) para que el filtro no mezcle vecinas. */
    private static final float INSET = 1f / 1024f;

    private record Data(float[] x, float[] y, float[] z, float[] u, float[] v, byte[] kind) {}

    private static Data cube, sphere;
    private static boolean failed;

    private PlanetCapsRender() {}

    /** Dibuja el cuerpo del planeta con el atlas. Devuelve false si no pudo (entonces no se ha dibujado nada). */
    public static boolean draw(VertexConsumer consumer, Matrix4f pose, float scale, float uOff, float vOff,
                               float r, float g, float b, float a, boolean isSphere) {
        Data d = data(isSphere);
        if (d == null) return false;
        for (int i = 0; i < d.kind.length; i++) {
            float u = (d.kind[i] + INSET + d.u[i] * (1f - 2f * INSET)) / 3f;
            consumer.addVertex(pose, d.x[i] * scale, d.y[i] * scale, d.z[i] * scale)
                    .setColor(r, g, b, a)
                    .setUv(u + uOff, d.v[i] + vOff);
        }
        return true;
    }

    private static Data data(boolean isSphere) {
        if (failed) return null;
        Data d = isSphere ? sphere : cube;
        if (d != null) return d;
        try {
            d = build(isSphere ? "SPHERE_VERTICES" : "CUBE_VERTICES");
            if (isSphere) sphere = d; else cube = d;
            return d;
        } catch (Throwable t) {
            failed = true;
            LOGGER.warn("[Caps] No se pudieron leer los vértices de Cosmonautics; las tapas usan la imagen entera", t);
            return null;
        }
    }

    private static Data build(String fieldName) throws Exception {
        Field arrField = DeepSpaceHandler.class.getDeclaredField(fieldName);
        arrField.setAccessible(true);
        Object[] arr = (Object[]) arrField.get(null);
        int n = arr.length;
        if (n == 0 || n % 6 != 0) throw new IllegalStateException("vértices inesperados: " + n);
        Class<?> cv = arr[0].getClass();
        Field fx = field(cv, "x"), fy = field(cv, "y"), fz = field(cv, "z"), fu = field(cv, "u"), fv = field(cv, "v");
        float[] x = new float[n], y = new float[n], z = new float[n], u = new float[n], v = new float[n];
        for (int i = 0; i < n; i++) {
            Object o = arr[i];
            x[i] = fx.getFloat(o);
            y[i] = fy.getFloat(o);
            z[i] = fz.getFloat(o);
            u[i] = fu.getFloat(o);
            v[i] = fv.getFloat(o);
        }
        // 6 caras seguidas; el tipo de cada una sale del centro de sus vértices
        byte[] kind = new byte[n];
        int per = n / 6;
        for (int f = 0; f < 6; f++) {
            double sx = 0, sy = 0, sz = 0;
            for (int i = f * per; i < (f + 1) * per; i++) {
                sx += x[i];
                sy += y[i];
                sz += z[i];
            }
            byte k = 0;
            if (Math.abs(sy) > Math.abs(sx) * 1.5 && Math.abs(sy) > Math.abs(sz) * 1.5) k = (byte) (sy > 0 ? 1 : 2);
            for (int i = f * per; i < (f + 1) * per; i++) kind[i] = k;
        }
        int caps = 0;
        for (int f = 0; f < 6; f++) if (kind[f * per] != 0) caps++;
        if (caps != 2) throw new IllegalStateException("se esperaban 2 tapas y hay " + caps);
        LOGGER.info("[Caps] {}: {} vértices, tapas detectadas", fieldName, n);
        return new Data(x, y, z, u, v, kind);
    }

    private static Field field(Class<?> c, String name) throws NoSuchFieldException {
        Field f = c.getDeclaredField(name);
        f.setAccessible(true);
        return f;
    }
}
