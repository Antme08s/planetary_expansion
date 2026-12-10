package dev.antme08.planetaryexpansion.oxygen;

import dev.antme08.planetaryexpansion.PlanetaryExpansion;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/** Servidor → cliente: "estás dentro de una sala con aire". El cliente no tiene que calcularlo por su cuenta (1.0.5). */
public record RoomAirPayload(boolean air) implements CustomPacketPayload {
    public static final Type<RoomAirPayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(PlanetaryExpansion.MODID, "room_air"));

    public static final StreamCodec<ByteBuf, RoomAirPayload> CODEC = StreamCodec.composite(
            ByteBufCodecs.BOOL, RoomAirPayload::air, RoomAirPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
