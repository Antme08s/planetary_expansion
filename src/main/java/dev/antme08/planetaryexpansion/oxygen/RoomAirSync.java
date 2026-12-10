package dev.antme08.planetaryexpansion.oxygen;

import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 1.0.5: el servidor le dice a cada jugador si está en una sala con aire (cada medio segundo si cambia, y cada segundo aunque
 * no cambie). El cliente se fía de eso: calcular la sala por su cuenta (lectura de bloques, difusores, chunks...) fallaba en
 * el cliente aunque el servidor la viera bien, y con eso el casco de Create gastaba el aire del traje dentro de la base.
 */
public final class RoomAirSync {
    private RoomAirSync() {}

    private static final Map<UUID, Boolean> SENT = new ConcurrentHashMap<>();

    @SubscribeEvent
    public static void onPlayerTick(PlayerTickEvent.Post event) {
        if (!(event.getEntity() instanceof ServerPlayer sp) || sp.tickCount % 10 != 3) return;
        boolean air = RoomAir.breathable(sp);
        Boolean before = SENT.put(sp.getUUID(), air);
        if (before == null || before != air || sp.tickCount % 20 == 3) {
            PacketDistributor.sendToPlayer(sp, new RoomAirPayload(air));
        }
    }

    @SubscribeEvent
    public static void onLogout(net.neoforged.neoforge.event.entity.player.PlayerEvent.PlayerLoggedOutEvent event) {
        SENT.remove(event.getEntity().getUUID());
    }

    // ---- cliente ----
    private static volatile boolean clientAir;
    private static volatile long clientTime = Long.MIN_VALUE;

    public static void receive(RoomAirPayload payload) {
        net.minecraft.client.Minecraft mc = net.minecraft.client.Minecraft.getInstance();
        if (mc.level == null) return;
        clientAir = payload.air();
        clientTime = mc.level.getGameTime();
    }

    /** ¿Ha llegado hace poco el aviso del servidor? (0 = no, 1 = sí hay aire, -1 = sí y no hay aire) */
    public static int serverSays(long now) {
        if (now < clientTime || now - clientTime > 30) return 0;
        return clientAir ? 1 : -1;
    }
}
