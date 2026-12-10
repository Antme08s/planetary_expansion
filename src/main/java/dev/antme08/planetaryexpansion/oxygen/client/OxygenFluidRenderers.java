package dev.antme08.planetaryexpansion.oxygen.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import com.simibubi.create.content.kinetics.base.IRotate;
import dev.antme08.planetaryexpansion.PlanetaryExpansion;
import dev.antme08.planetaryexpansion.oxygen.OxygenDetectorBlockEntity;
import dev.antme08.planetaryexpansion.oxygen.OxygenExtractorBlock;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.Level;
import dev.antme08.planetaryexpansion.oxygen.OxygenExtractorBlockEntity;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.level.block.PipeBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.neoforged.neoforge.client.extensions.common.IClientFluidTypeExtensions;
import net.neoforged.neoforge.fluids.FluidStack;

import java.util.List;

/**
 * 1.0.5: nivel visible del oxígeno (distribuidor) y del oxígeno o agua (extractor), como los tanques del motor de
 * distorsión: un bloque de fluido que sube y baja dentro del cristal. Se dibuja en un BlockEntityRenderer con la
 * textura del propio fluido; los modelos solo ponen el cristal y el fondo oscuro.
 */
public final class OxygenFluidRenderers {
    private OxygenFluidRenderers() {}

    /** Suaviza el nivel mostrado hacia el real (por fotograma). */
    private static float approach(float shown, float target) {
        if (Math.abs(target - shown) < 0.004f) return target;
        return shown + (target - shown) * 0.12f;
    }

    /** Caja de fluido en coordenadas de bloque (0..16). No dibuja la cara de abajo. */
    static void box(PoseStack ms, MultiBufferSource buffers, FluidStack fluid, int light,
                    float x0, float y0, float z0, float x1, float y1, float z1) {
        box(ms, buffers, fluid, light, x0, y0, z0, x1, y1, z1, true, true, true, true, true);
    }

    /** Igual, pero se puede omitir cada cara (las que tocan a otro bloque del mismo fluido se ven desde dentro y dejan huecos). */
    static void box(PoseStack ms, MultiBufferSource buffers, FluidStack fluid, int light,
                    float x0, float y0, float z0, float x1, float y1, float z1,
                    boolean top, boolean south, boolean north, boolean east, boolean west) {
        if (fluid.isEmpty() || y1 - y0 < 0.01f) return;
        IClientFluidTypeExtensions ext = IClientFluidTypeExtensions.of(fluid.getFluid());
        TextureAtlasSprite sprite = Minecraft.getInstance().getTextureAtlas(InventoryMenu.BLOCK_ATLAS).apply(ext.getStillTexture(fluid));
        int tint = ext.getTintColor(fluid);
        int r = tint >> 16 & 255, g = tint >> 8 & 255, b = tint & 255;
        int a = 235;
        if (r == 255 && g == 255 && b == 255 && !fluid.getFluid().isSame(net.minecraft.world.level.material.Fluids.WATER)) { r = 175; g = 232; b = 245; } // oxígeno: tinte cian suave
        int lit = LightTexture.pack(Math.max(LightTexture.block(light), 11), LightTexture.sky(light));
        VertexConsumer vc = buffers.getBuffer(RenderType.translucent());
        PoseStack.Pose pose = ms.last();
        float s = 1f / 16f;
        // arriba
        if (top) quad(vc, pose, sprite, lit, r, g, b, a, 0, 1, 0, x0, y1, z0, x0, y1, z1, x1, y1, z1, x1, y1, z0, x0, z0, x1, z1);
        // sur (z1)
        if (south) quad(vc, pose, sprite, lit, r, g, b, a, 0, 0, 1, x0, y0, z1, x1, y0, z1, x1, y1, z1, x0, y1, z1, x0, y0, x1, y1);
        // norte (z0)
        if (north) quad(vc, pose, sprite, lit, r, g, b, a, 0, 0, -1, x1, y0, z0, x0, y0, z0, x0, y1, z0, x1, y1, z0, x0, y0, x1, y1);
        // este (x1)
        if (east) quad(vc, pose, sprite, lit, r, g, b, a, 1, 0, 0, x1, y0, z1, x1, y0, z0, x1, y1, z0, x1, y1, z1, z0, y0, z1, y1);
        // oeste (x0)
        if (west) quad(vc, pose, sprite, lit, r, g, b, a, -1, 0, 0, x0, y0, z0, x0, y0, z1, x0, y1, z1, x0, y1, z0, z0, y0, z1, y1);
    }

    private static void quad(VertexConsumer vc, PoseStack.Pose pose, TextureAtlasSprite sp, int light, int r, int g, int b, int a,
                             float nx, float ny, float nz,
                             float ax, float ay, float az, float bx, float by, float bz,
                             float cx, float cy, float cz, float dx, float dy, float dz,
                             float u0, float v0, float u1, float v1) {
        float s = 1f / 16f;
        float U0 = sp.getU(Mth.clamp(u0, 0, 16) / 16f), U1 = sp.getU(Mth.clamp(u1, 0, 16) / 16f);
        float V0 = sp.getV(Mth.clamp(v0, 0, 16) / 16f), V1 = sp.getV(Mth.clamp(v1, 0, 16) / 16f);
        vertex(vc, pose, ax * s, ay * s, az * s, U0, V1, r, g, b, a, light, nx, ny, nz);
        vertex(vc, pose, bx * s, by * s, bz * s, U1, V1, r, g, b, a, light, nx, ny, nz);
        vertex(vc, pose, cx * s, cy * s, cz * s, U1, V0, r, g, b, a, light, nx, ny, nz);
        vertex(vc, pose, dx * s, dy * s, dz * s, U0, V0, r, g, b, a, light, nx, ny, nz);
    }

    private static void vertex(VertexConsumer vc, PoseStack.Pose pose, float x, float y, float z, float u, float v,
                               int r, int g, int b, int a, int light, float nx, float ny, float nz) {
        vc.addVertex(pose, x, y, z).setColor(r, g, b, a).setUv(u, v).setLight(light).setNormal(pose, nx, ny, nz);
    }

    // ------------------------------------------------------------------ distribuidor

    public static final class Distributor implements BlockEntityRenderer<OxygenDetectorBlockEntity> {
        public Distributor(BlockEntityRendererProvider.Context ctx) {}

        @Override
        public void render(OxygenDetectorBlockEntity be, float pt, PoseStack ms, MultiBufferSource buffers, int light, int overlay) {
            FluidStack fluid = be.tank().getFluid();
            float target = Mth.clamp(be.tank().getFluidAmount() / (float) OxygenDetectorBlockEntity.CAPACITY, 0f, 1f);
            be.shownFill = approach(be.shownFill, target);
            if (fluid.isEmpty() || be.shownFill <= 0.001f) return;
            // depósito de cristal: de 3 a 13 en horizontal y de 2,5 a 12,5 en vertical
            float h = Math.max(0.4f, 10f * be.shownFill);
            box(ms, buffers, fluid, light, 3f, 2.5f, 3f, 13f, 2.5f + h, 13f);
        }
    }

    // ------------------------------------------------------------------ extractor

    public static final class Extractor implements BlockEntityRenderer<OxygenExtractorBlockEntity> {
        public Extractor(BlockEntityRendererProvider.Context ctx) {}

        private static Direction rx(Direction d) {
            return switch (d) { case UP -> Direction.NORTH; case NORTH -> Direction.DOWN; case DOWN -> Direction.SOUTH; case SOUTH -> Direction.UP; default -> d; };
        }

        private static Direction ry(Direction d) {
            return switch (d) { case NORTH -> Direction.EAST; case EAST -> Direction.SOUTH; case SOUTH -> Direction.WEST; case WEST -> Direction.NORTH; default -> d; };
        }

        /** Cara del mundo a la que va a parar una cara del modelo (mismo cálculo que el blockstate generado). */
        private static Direction world(Direction g, int xr, int yr) {
            for (int i = 0; i < xr / 90; i++) g = rx(g);
            for (int i = 0; i < yr / 90; i++) g = ry(g);
            return g;
        }

        private static final ResourceLocation COLLAR = ResourceLocation.fromNamespaceAndPath(PlanetaryExpansion.MODID, "block/oxygen_extractor_collar");

        /** Collar (cubo algo más grande que el eje) en cada cara donde entra un eje de Create. */
        private static void collars(OxygenExtractorBlockEntity be, PoseStack ms, MultiBufferSource buffers, int light) {
            Level level = be.getLevel();
            if (level == null) return;
            BlockPos pos = be.getBlockPos();
            TextureAtlasSprite sprite = null;
            for (Direction d : Direction.values()) {
                BlockPos np = pos.relative(d);
                BlockState ns = level.getBlockState(np);
                if (ns.getBlock() instanceof OxygenExtractorBlock) continue;
                if (!(ns.getBlock() instanceof IRotate rot) || !rot.hasShaftTowards(level, np, ns, d.getOpposite())) continue;
                if (sprite == null) sprite = Minecraft.getInstance().getTextureAtlas(InventoryMenu.BLOCK_ATLAS).apply(COLLAR);
                VertexConsumer vc = buffers.getBuffer(RenderType.solid());
                // 6x6 px centrado, desde 13,5 hasta 15,95 contra el borde del bloque (el cabo de la tapa llega justo a 16)
                float lo = 5f, hi = 11f, in = 13.5f, out = 15.95f;
                float[] min = {lo, lo, lo}, max = {hi, hi, hi};
                int ax = d.getAxis().ordinal();
                if (d.getAxisDirection() == Direction.AxisDirection.POSITIVE) { min[ax] = in; max[ax] = out; }
                else { min[ax] = 16f - out; max[ax] = 16f - in; }
                solidBox(ms.last(), vc, sprite, light, ax, min[0], min[1], min[2], max[0], max[1], max[2]);
            }
        }

        private static void solidBox(PoseStack.Pose pose, VertexConsumer vc, TextureAtlasSprite sp, int light, int ax,
                                     float x0, float y0, float z0, float x1, float y1, float z1) {
            face(pose, vc, sp, light, ax, 1.00f, 1, 1, x0, y1, z0, x0, y1, z1, x1, y1, z1, x1, y1, z0);
            face(pose, vc, sp, light, ax, 0.50f, 1, -1, x0, y0, z1, x0, y0, z0, x1, y0, z0, x1, y0, z1);
            face(pose, vc, sp, light, ax, 0.80f, 2, 1, x0, y0, z1, x1, y0, z1, x1, y1, z1, x0, y1, z1);
            face(pose, vc, sp, light, ax, 0.80f, 2, -1, x1, y0, z0, x0, y0, z0, x0, y1, z0, x1, y1, z0);
            face(pose, vc, sp, light, ax, 0.65f, 0, 1, x1, y0, z1, x1, y0, z0, x1, y1, z0, x1, y1, z1);
            face(pose, vc, sp, light, ax, 0.65f, 0, -1, x0, y0, z0, x0, y0, z1, x0, y1, z1, x0, y1, z0);
        }

        private static float fold(float c) { return c > 8f ? c : 16f - c; }

        /** ax: eje del collar (0 x, 1 y, 2 z); n: eje de la normal de esta cara y su signo. */
        private static void face(PoseStack.Pose pose, VertexConsumer vc, TextureAtlasSprite sp, int light, int ax, float shade,
                                 int n, int sign, float... p) {
            int c = (int) (255 * shade);
            float nx = n == 0 ? sign : 0, ny = n == 1 ? sign : 0, nz = n == 2 ? sign : 0;
            for (int i = 0; i < 4; i++) {
                float[] q = {p[i * 3], p[i * 3 + 1], p[i * 3 + 2]};
                float u, v;
                if (n == ax) {                       // cara de la punta: zona 5..11 de las dos coordenadas del plano
                    int t1 = (n + 1) % 3, t2 = (n + 2) % 3;
                    u = q[t1]; v = q[t2];
                } else {                             // cara lateral: ancho en la otra coordenada, largo (espejado) en el eje del collar
                    int other = 3 - n - ax;
                    u = q[other]; v = fold(q[ax]);
                }
                vc.addVertex(pose, q[0] / 16f, q[1] / 16f, q[2] / 16f).setColor(c, c, c, 255)
                        .setUv(sp.getU(u / 16f), sp.getV(v / 16f)).setLight(light).setNormal(pose, nx, ny, nz);
            }
        }

        @Override
        public void render(OxygenExtractorBlockEntity be, float pt, PoseStack ms, MultiBufferSource buffers, int light, int overlay) {
            collars(be, ms, buffers, light);
            BlockState st = be.getBlockState();
            if (!st.hasProperty(BlockStateProperties.AXIS)) return;
            int xr, yr;
            switch (st.getValue(BlockStateProperties.AXIS)) {
                case X -> { xr = 90; yr = 90; }
                case Z -> { xr = 90; yr = 0; }
                default -> { xr = 0; yr = 0; }
            }
            // la ventana solo existe en la cara "sur" del modelo, y solo si ahí no hay otro extractor pegado
            if (st.getValue(PipeBlock.PROPERTY_BY_DIRECTION.get(world(Direction.SOUTH, xr, yr)))) return;

            List<OxygenExtractorBlockEntity> members = be.members();
            int cap = Math.max(1, be.groupCapacity());
            FluidStack fluid = be.shownFluid();
            float target = Mth.clamp(be.groupFluidAmount() / (float) cap, 0f, 1f);
            be.shownFill = approach(be.shownFill, target);
            if (fluid.isEmpty() || be.shownFill <= 0.001f) return;

            boolean a = st.getValue(PipeBlock.PROPERTY_BY_DIRECTION.get(world(Direction.WEST, xr, yr)));
            boolean b = st.getValue(PipeBlock.PROPERTY_BY_DIRECTION.get(world(Direction.EAST, xr, yr)));
            boolean lo = st.getValue(PipeBlock.PROPERTY_BY_DIRECTION.get(world(Direction.DOWN, xr, yr)));
            boolean hi = st.getValue(PipeBlock.PROPERTY_BY_DIRECTION.get(world(Direction.UP, xr, yr)));
            // mismos márgenes que la ventana del modelo (oxygen_models.py, ext_cap 'south')
            float g0 = a ? 0 : 4, g1 = b ? 16 : 12, h0 = lo ? 0 : 4, h1 = hi ? 16 : 12;

            // altura de este bloque dentro de la ventana continua del conjunto (a lo largo del "arriba" del modelo)
            Direction up = world(Direction.UP, xr, yr);
            BlockPos p = be.getBlockPos();
            int mine = along(p, up), min = mine, max = mine;
            for (OxygenExtractorBlockEntity m : members) {
                int v = along(m.getBlockPos(), up);
                min = Math.min(min, v);
                max = Math.max(max, v);
            }
            float total = 16f * (max - min) + 8f;                    // de 4 en el de abajo a 12 en el de arriba
            float topAbs = 4f + be.shownFill * total;                // nivel (en px desde la base del bloque de abajo)
            float cellBase = 16f * (mine - min);
            float rel = topAbs - cellBase;                           // nivel dentro de este bloque, en px
            if (rel <= h0 && mine != min) return;                    // este bloque queda por encima del nivel: nada que dibujar
            float fluidTop = Mth.clamp(rel, h0, h1);
            if (fluidTop - h0 < 0.3f) fluidTop = Math.min(h1, h0 + 0.3f);   // un hilo de fluido en el de abajo si hay algo
            // la tapa solo se ve si el nivel acaba dentro de este bloque (si sigue hacia arriba no hay superficie)
            boolean surface = !(hi && rel >= h1);

            ms.pushPose();
            ms.translate(0.5, 0.5, 0.5);
            ms.mulPose(Axis.YP.rotationDegrees(-yr));
            ms.mulPose(Axis.XP.rotationDegrees(-xr));
            ms.translate(-0.5, -0.5, -0.5);
            box(ms, buffers, fluid, light, g0 + (a ? 0 : 0.15f), h0, 14.15f, g1 - (b ? 0 : 0.15f), fluidTop, 14.65f,
                    surface, true, false, !b, !a);
            ms.popPose();
        }

        private static int along(BlockPos p, Direction d) {
            return p.getX() * d.getStepX() + p.getY() * d.getStepY() + p.getZ() * d.getStepZ();
        }
    }
}
