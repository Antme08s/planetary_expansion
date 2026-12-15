package dev.antme08.planetaryexpansion.client;

import dev.antme08.planetaryexpansion.PlanetaryExpansion;
import dev.antme08.planetaryexpansion.transporter.FreezeWatchdog;
import net.minecraft.client.Minecraft;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;

/** 1.0.5.2 (diagnóstico): avisa a {@link FreezeWatchdog} de cada tick del juego para detectar congelaciones. */
@EventBusSubscriber(modid = PlanetaryExpansion.MODID, value = Dist.CLIENT)
public final class ClientFreezeTick {
    private ClientFreezeTick() {}

    @SubscribeEvent
    public static void onClientTick(ClientTickEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        FreezeWatchdog.clientTick(mc.isPaused(), mc.level != null && mc.player != null && mc.screen == null);
    }
}
