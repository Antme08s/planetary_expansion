package dev.antme08.planetaryexpansion.transporter;

import dev.antme08.planetaryexpansion.PlanetaryExpansion;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

/**
 * 1.0.5.3 (diagnóstico): si el juego (la parte que dibuja, "Render thread") o el servidor ("Server thread") se queda
 * parado más de 2 segundos sin terminar un tick, se anota en el registro qué está haciendo en ese momento (los métodos en
 * los que está metido). Así, cuando el juego se congela, se puede ver qué mod lo está frenando. Se mira cada medio segundo
 * desde un hilo aparte que no hace nada más; se anota como mucho cada 3 segundos y 40 veces por partida.
 */
@EventBusSubscriber(modid = PlanetaryExpansion.MODID)
public final class FreezeWatchdog {
    private FreezeWatchdog() {}

    private static volatile Thread serverThread, clientThread;
    private static volatile long serverLast, clientLast;
    private static volatile long serverDumped, clientDumped;
    private static int dumps;
    private static volatile boolean clientPaused;
    /** Solo se vigila el juego mientras se está jugando en un mundo (cargar, guardar y salir tardan a propósito). */
    private static volatile boolean clientActive;

    @SubscribeEvent
    public static void onServerStopping(net.neoforged.neoforge.event.server.ServerStoppingEvent event) {
        serverThread = null;
        serverLast = 0;
    }
    private static Thread watcher;

    @SubscribeEvent
    public static void onServerTick(ServerTickEvent.Post event) {
        if (!dev.antme08.planetaryexpansion.Diag.on()) return;
        serverThread = Thread.currentThread();
        long now = System.currentTimeMillis();
        if (serverDumped != 0) {
            dev.antme08.planetaryexpansion.Diag.info("[Congelado] el servidor vuelve a ir: estuvo parado {} ms", now - serverLast);
            serverDumped = 0;
        }
        serverLast = now;
        start();
    }

    /** Lo llama la parte de cliente en cada tick (ver ClientFreezeTick). */
    public static void clientTick(boolean paused, boolean inWorld) {
        if (!dev.antme08.planetaryexpansion.Diag.on()) return;
        clientPaused = paused;
        clientActive = inWorld && !paused;
        if (paused) serverLast = System.currentTimeMillis(); // con el menú de pausa el servidor del mundo propio se para a propósito
        clientThread = Thread.currentThread();
        long now = System.currentTimeMillis();
        if (clientDumped != 0) {
            dev.antme08.planetaryexpansion.Diag.info("[Congelado] el juego vuelve a ir: estuvo parado {} ms", now - clientLast);
            clientDumped = 0;
        }
        clientLast = now;
        start();
    }

    private static synchronized void start() {
        if (watcher != null) return;
        watcher = new Thread(FreezeWatchdog::run, "PlanetaryExpansion-Congelados");
        watcher.setDaemon(true);
        watcher.start();
    }

    private static void run() {
        while (true) {
            try {
                Thread.sleep(500);
                long now = System.currentTimeMillis();
                if (clientActive) check("juego (cliente)", clientThread, clientLast, now, true);
                if (!clientPaused) check("servidor", serverThread, serverLast, now, false);
            } catch (InterruptedException e) {
                return;
            } catch (Throwable ignored) {
            }
        }
    }

    private static void check(String what, Thread t, long last, long now, boolean client) {
        if (t == null || last == 0 || !t.isAlive() || dumps >= 40) return;
        long stalled = now - last;
        if (stalled < 2000) return;
        long dumped = client ? clientDumped : serverDumped;
        if (dumped != 0 && now - dumped < 3000) return;
        if (client) clientDumped = now; else serverDumped = now;
        // pausa del menú o ventana minimizada: el cliente sigue haciendo ticks, así que esto solo salta si está atascado
        StackTraceElement[] st = t.getStackTrace();
        StringBuilder sb = new StringBuilder();
        int n = 0;
        for (StackTraceElement f : st) {
            sb.append("\n    ").append(f.getClassName()).append('.').append(f.getMethodName()).append(':').append(f.getLineNumber());
            if (++n >= 45) break;
        }
        dumps++;
        dev.antme08.planetaryexpansion.Diag.warn("[Congelado] el {} lleva {} ms sin terminar un tick ({}); está en:{}", what, stalled, t.getState(), sb);
    }
}
