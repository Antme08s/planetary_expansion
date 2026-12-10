package dev.antme08.planetaryexpansion.client;

import dev.antme08.planetaryexpansion.armor.CustomSuitPiece;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.renderer.entity.player.PlayerRenderer;
import net.neoforged.neoforge.client.event.RenderArmEvent;
import net.minecraft.client.model.geom.ModelPart;
import net.neoforged.bus.api.EventPriority;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Player;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.client.event.RenderPlayerEvent;

/**
 * Oculta las partes del jugador que quedan dentro de un traje del mod (Impact Armor...), para que el pelo,
 * la chaqueta, las mangas o los pantalones de la skin no asomen por encima de la armadura.
 *
 * PlayerRenderer.render llama a setModelProperties (que vuelve a poner todo visible) justo antes de lanzar
 * RenderPlayerEvent.Pre, así que basta con cambiar la visibilidad aquí: en el siguiente fotograma, o al
 * quitarse la pieza, se restaura sola. Las capas de armadura usan su propio modelo y no se ven afectadas.
 * En primera persona (la mano) no se toca nada, igual que en vanilla.
 *
 * 0.4.3: al acabar de dibujar al jugador (RenderPlayerEvent.Post) se vuelven a poner visibles las partes
 * ocultadas. Algunos mods (TaCZ, los shaders de Iris con su pasada de sombras...) dibujan la mano en primera
 * persona con el mismo modelo sin pasar por setModelProperties, y veían el brazo oculto: la mano
 * desaparecía con la pechera puesta o parpadeaba.
 *
 * 0.4.4: con la pechera la mano seguía sin verse, así que algo dibuja la mano mientras se dibuja el cuerpo
 * del jugador. En primera persona (el propio jugador, sin ninguna pantalla abierta) ya no se oculta nada:
 * desde dentro del casco no se ve la skin. Además, al dibujar el brazo en primera persona se fuerza que
 * sea visible.
 */
public final class SuitBodyHider {
    private SuitBodyHider() {}

    /**
     * 1.0.5 (10 dic): con el ocultado activo en todas partes la mano en primera persona desaparecía; desactivado del todo ya se
     * veía bien (Antonio, 03:51), pero entonces el cuerpo atraviesa un poco la armadura al moverse (parpadeo). Se vuelve a
     * activar SIN tocar la vista previa del inventario (el muñeco del inventario y el momento de equipar la pieza, que es
     * cuando la mano fallaba: algún mod parece guardar el estado de los brazos al dibujar ese muñeco). Si la mano vuelve a
     * fallar con esto, poner false.
     */
    private static final boolean HIDE_BODY_PARTS = true;

    /**
     * Partes ocultadas en el último Pre, para devolverlas tal cual en el Post. Se ocultan con {@code skipDraw} (no se dibujan
     * los cubos de la parte) y no con {@code visible}: con {@code visible} la mano en primera persona desaparecía (F5 o el
     * muñeco del inventario; algún mod lee esa bandera y guarda el estado), y con la escala casi cero (1.0.5, prueba) el
     * {@code copyFrom} de {@code PlayerModel.setupAnim} (que copia la escala del brazo a la manga, etc.) y los cubos
     * diminutos dejaban parpadear la capa exterior de la skin al moverse. {@code setModelProperties} y {@code copyFrom} no
     * tocan {@code skipDraw}.
     */
    private static final ModelPart[] hidden = new ModelPart[14];
    private static int hiddenCount;

    private static void hide(ModelPart part) {
        if (!part.visible || part.skipDraw || hiddenCount >= hidden.length) return;
        part.skipDraw = true;
        hidden[hiddenCount++] = part;
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onRenderPlayerPost(RenderPlayerEvent.Post event) {
        restore();
    }

    private static void restore() {
        for (int i = 0; i < hiddenCount; i++) {
            hidden[i].skipDraw = false;
            hidden[i] = null;
        }
        hiddenCount = 0;
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onRenderPlayer(RenderPlayerEvent.Pre event) {
        restore(); // por si un Pre anterior no tuvo su Post
        if (!HIDE_BODY_PARTS || event.isCanceled()) return;
        Player player = event.getEntity();
        Minecraft mc = Minecraft.getInstance();
        // Primera persona: no tocar el modelo (la mano usa los mismos brazos). Solo se oculta en la vista previa
        // del jugador dentro del inventario (InventoryScreen.renderEntityInInventory, que usan también otros mods).
        // 0.4.4 miraba "mc.screen == null" (la mano desaparecía con el chat abierto); 0.4.7 miraba la proyección
        // ortográfica, pero la pasada de sombras de Iris también es ortográfica y la mano volvía a desaparecer.
        if (inInventoryPreview()) return;
        if (player == mc.getCameraEntity() && mc.options.getCameraType().isFirstPerson()) {
            return;
        }
        PlayerModel<?> model = event.getRenderer().getModel();

        if (isSuit(player, EquipmentSlot.HEAD)) {
            hide(model.head);
            hide(model.hat);
        }
        if (isSuit(player, EquipmentSlot.CHEST)) {
            hide(model.body);
            hide(model.jacket);
            hide(model.rightArm);
            hide(model.leftArm);
            hide(model.rightSleeve);
            hide(model.leftSleeve);
        }
        boolean legs = isSuit(player, EquipmentSlot.LEGS);
        boolean feet = isSuit(player, EquipmentSlot.FEET);
        if (legs || feet) {
            // La capa exterior de la pierna sobresale de los pantalones y de las botas.
            hide(model.rightPants);
            hide(model.leftPants);
        }
        if (legs && feet) {
            // Pantalones (parte de arriba) + botas (parte de abajo) cubren la pierna entera.
            hide(model.rightLeg);
            hide(model.leftLeg);
        }
    }

    private static final StackWalker WALKER = StackWalker.getInstance();

    private static boolean inInventoryPreview() {
        if (Minecraft.getInstance().screen == null) return false;
        return WALKER.walk(frames -> frames.limit(40).anyMatch(f -> f.getMethodName().startsWith("renderEntityInInventory")));
    }

    private static boolean loggedHiddenArm;

    /** Brazo en primera persona: siempre visible (si algo lo dejó oculto, se avisa una vez en el log). */
    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onRenderArm(RenderArmEvent event) {
        if (!(Minecraft.getInstance().getEntityRenderDispatcher().getRenderer(event.getPlayer()) instanceof PlayerRenderer renderer)) return;
        PlayerModel<?> model = renderer.getModel();
        ModelPart arm = event.getArm() == net.minecraft.world.entity.HumanoidArm.RIGHT ? model.rightArm : model.leftArm;
        logHandOnce(event.getPlayer(), arm);
        if (arm.skipDraw) { // un Post que no llegó a restaurar
            restore();
            arm.skipDraw = false;
            dev.antme08.planetaryexpansion.PlanetaryExpansion.LOGGER.warn("[Armaduras] El brazo en primera persona tenía el dibujo saltado (skipDraw); se restaura");
        }
        if (!arm.visible) {
            arm.visible = true;
            if (!loggedHiddenArm) {
                loggedHiddenArm = true;
                dev.antme08.planetaryexpansion.PlanetaryExpansion.LOGGER.warn("[Armaduras] El brazo en primera persona estaba oculto; se vuelve a mostrar");
            }
        }
    }

    private static final java.util.Set<String> LOGGED_HAND = new java.util.HashSet<>();

    /**
     * Diagnóstico de "desaparece la mano en primera persona": una vez por cada pechera distinta, apunta en el registro que el
     * juego SÍ pidió dibujar la mano (si con la pechera puesta la mano no se ve y esta línea no sale, la dibujada se salta antes,
     * en otro mod; si sale, lo que falla está en el dibujo del brazo) y si el brazo estaba visible y qué hay en cada ranura.
     */
    private static int handDraws;
    private static String lastHandState = "";
    // Diagnóstico 0.4.9: ¿llega RenderHandEvent (mano principal) y quién lo cancela?
    private static int handEvents;
    private static String handCancelAt = "";

    private static void seeHandEvent(net.neoforged.neoforge.client.event.RenderHandEvent e, String prio, boolean count) {
        if (e.getHand() != net.minecraft.world.InteractionHand.MAIN_HAND) return;
        if (count) handEvents++;
        if (e.isCanceled() && handCancelAt.isEmpty()) handCancelAt = prio;
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST, receiveCanceled = true)
    public static void hand1(net.neoforged.neoforge.client.event.RenderHandEvent e) { seeHandEvent(e, "HIGHEST", true); }
    @SubscribeEvent(priority = EventPriority.HIGH, receiveCanceled = true)
    public static void hand2(net.neoforged.neoforge.client.event.RenderHandEvent e) { seeHandEvent(e, "HIGH", false); }
    @SubscribeEvent(priority = EventPriority.NORMAL, receiveCanceled = true)
    public static void hand3(net.neoforged.neoforge.client.event.RenderHandEvent e) { seeHandEvent(e, "NORMAL", false); }
    @SubscribeEvent(priority = EventPriority.LOW, receiveCanceled = true)
    public static void hand4(net.neoforged.neoforge.client.event.RenderHandEvent e) { seeHandEvent(e, "LOW", false); }
    @SubscribeEvent(priority = EventPriority.LOWEST, receiveCanceled = true)
    public static void hand5(net.neoforged.neoforge.client.event.RenderHandEvent e) { seeHandEvent(e, "LOWEST", false); }

    /** Cada segundo, en primera persona con la mano vacía: apunta (si cambia) pechera, invisibilidad y si se pidió dibujar la mano. */
    @SubscribeEvent
    public static void onClientTick(net.neoforged.neoforge.client.event.ClientTickEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        Player p = mc.player;
        if (p == null || p.tickCount % 20 != 5) return;
        int draws = handDraws;
        handDraws = 0;
        int evs = handEvents;
        String canc = handCancelAt.isEmpty() ? "no" : "sí (ya cancelado al llegar a prioridad " + handCancelAt + ")";
        handEvents = 0;
        handCancelAt = "";
        if (!mc.options.getCameraType().isFirstPerson()) return;
        String state = "pantalla=" + (mc.screen == null ? "ninguna" : mc.screen.getClass().getSimpleName()) + ", objeto en mano=" + p.getMainHandItem().getItem()
                + ", pechera=" + p.getItemBySlot(EquipmentSlot.CHEST).getItem() + ", invisible=" + p.isInvisible()
                + ", espectador=" + p.isSpectator() + ", se pidió dibujar la mano=" + (draws > 0)
                + ", RenderHandEvent disparado=" + (evs > 0) + ", cancelado=" + canc
                + ", hideGui=" + mc.options.hideGui + ", cámara=jugador:" + (mc.getCameraEntity() == p) + ", apuntando=" + p.isScoping()
                + ", vehículo=" + p.getVehicle() + ", modo=" + (mc.gameMode == null ? "?" : mc.gameMode.getPlayerMode())
                + ", efectos=" + p.getActiveEffects().stream().map(e -> e.getEffect().getRegisteredName()).toList()
                + ", " + armInfo();
        if (!state.equals(lastHandState)) {
            lastHandState = state;
            dev.antme08.planetaryexpansion.PlanetaryExpansion.LOGGER.info("[Armaduras] primera persona, mano vacía: {}", state);
        }
    }

    /** Estado del brazo en el último dibujo de la mano (posición, escala, si se salta el dibujo, cancelado, skin). */
    private static String armInfo() {
        ModelPart a = lastArm;
        if (a == null || lastArmPlayer == null) return "brazo=sin datos";
        return String.format(java.util.Locale.ROOT, "brazo[visible=%s, skipDraw=%s, escala=%.2f/%.2f/%.2f, pos=%.1f/%.1f/%.1f, rot=%.2f/%.2f/%.2f, cancelado=%s, manga visible=%s, skin=%s]",
                a.visible, a.skipDraw, a.xScale, a.yScale, a.zScale, a.x, a.y, a.z, a.xRot, a.yRot, a.zRot, lastArmCanceled,
                lastSleeve != null && lastSleeve.visible, ((net.minecraft.client.player.AbstractClientPlayer) lastArmPlayer).getSkin().texture());
    }

    private static void logHandOnce(Player player, ModelPart arm) {
        handDraws++;
        String key = player.getItemBySlot(EquipmentSlot.CHEST).getItem().toString() + "|" + player.getItemBySlot(EquipmentSlot.HEAD).getItem();
        if (!LOGGED_HAND.add(key) || LOGGED_HAND.size() > 40) return;
        dev.antme08.planetaryexpansion.PlanetaryExpansion.LOGGER.info("[Armaduras] mano en primera persona: se dibuja (brazo visible={}, pechera={}, casco={}, piernas={}, botas={})",
                arm.visible, player.getItemBySlot(EquipmentSlot.CHEST).getItem(), player.getItemBySlot(EquipmentSlot.HEAD).getItem(),
                player.getItemBySlot(EquipmentSlot.LEGS).getItem(), player.getItemBySlot(EquipmentSlot.FEET).getItem());
    }

    private static boolean loggedCanceled;
    private static ModelPart lastArm;
    private static ModelPart lastSleeve;
    private static boolean lastArmCanceled;
    private static Player lastArmPlayer;

    @SubscribeEvent(priority = EventPriority.LOWEST, receiveCanceled = true)
    public static void onRenderArmLast(RenderArmEvent event) {
        if (Minecraft.getInstance().getEntityRenderDispatcher().getRenderer(event.getPlayer()) instanceof PlayerRenderer r) {
            boolean right = event.getArm() == net.minecraft.world.entity.HumanoidArm.RIGHT;
            lastArm = right ? r.getModel().rightArm : r.getModel().leftArm;
            lastSleeve = right ? r.getModel().rightSleeve : r.getModel().leftSleeve;
            lastArmCanceled = event.isCanceled();
            lastArmPlayer = event.getPlayer();
        }
        if (event.isCanceled() && !loggedCanceled && !event.getPlayer().getItemBySlot(EquipmentSlot.CHEST).isEmpty()) {
            loggedCanceled = true;
            dev.antme08.planetaryexpansion.PlanetaryExpansion.LOGGER.warn("[Armaduras] Otro mod ha cancelado el dibujo del brazo en primera persona con una pechera puesta ({})", event.getPlayer().getItemBySlot(EquipmentSlot.CHEST).getItem());
        }
    }

    private static boolean isSuit(Player player, EquipmentSlot slot) {
        return player.getItemBySlot(slot).getItem() instanceof CustomSuitPiece;
    }
}
