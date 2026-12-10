package dev.antme08.planetaryexpansion.armor;

import dev.antme08.planetaryexpansion.client.ArmorModels;
import dev.devce.rocketnautics.content.items.JetpackItem;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.SlotAccess;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ClickAction;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ArmorMaterial;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.neoforged.neoforge.client.extensions.common.IClientItemExtensions;

import java.util.List;
import java.util.function.Consumer;

/**
 * Pechera de la Sea Diver Armor: hereda del Jetpack de Cosmonautics (vuelo con [G], combustible de lava, aire para el casco).
 * Cosmonautics reconoce el jetpack con "instanceof JetpackItem", así que todo su comportamiento se aplica.
 * Su capa de dibujo del jetpack se salta para esta pieza (JetpackLayerMixin): se ve el diseño propio.
 */
public class SeaDiverChestplateItem extends JetpackItem implements CustomSuitPiece {
    private static final ResourceLocation TEXTURE_LOC = ResourceLocation.fromNamespaceAndPath("planetary_expansion", "sea_diver_armor");

    /** Cosmonautics hasta la 26.12.310 (JetpackItem(Properties)). */
    public SeaDiverChestplateItem(Properties properties) {
        super(properties);
    }

    /** Cosmonautics desde la 26.12.332 (JetpackItem(Properties, ResourceLocation)); la textura no se usa, getArmorTexture se sobrescribe. */
    public SeaDiverChestplateItem(Properties properties, ResourceLocation textureLoc) {
        super(properties, textureLoc);
    }

    /** Elige el constructor que existe en el Cosmonautics instalado (ver JetpackCompat). */
    public static SeaDiverChestplateItem create(Properties properties) {
        return JetpackCompat.TEXTURE_CONSTRUCTOR ? new SeaDiverChestplateItem(properties, TEXTURE_LOC) : new SeaDiverChestplateItem(properties);
    }

    @Override
    public void initializeClient(Consumer<IClientItemExtensions> consumer) {
        consumer.accept(ArmorModels.extensions(SeaDiverPiece.DESIGN));
    }

    @Override
    public ResourceLocation getArmorTexture(ItemStack stack, Entity entity, EquipmentSlot slot, ArmorMaterial.Layer layer, boolean innerModel) {
        return SeaDiverPiece.TEXTURE;
    }

    /** Cosmonautics solo rellena la pechera con cubetas de lava; aquí también con oxígeno (SuitFluids). */
    @Override
    public boolean overrideOtherStackedOnMe(ItemStack stack, ItemStack other, Slot slot, ClickAction action, Player player, SlotAccess access) {
        return super.overrideOtherStackedOnMe(stack, other, slot, action, player, access)
                || SuitFluids.fillFromOxygenBucket(stack, other, action, player, access);
    }

    /** El aire del casco es el depósito de oxígeno, no el de lava (SuitFluids). */
    @Override
    public int getAir(ItemStack stack) {
        return SuitFluids.oxygen(stack);
    }

    @Override
    public Integer setAir(ItemStack stack, int air) {
        return SuitFluids.setOxygen(stack, air);
    }

    /** La barra de Cosmonautics (naranja, con el oxígeno) se sustituye por las dos de SuitTankBars. */
    @Override
    public boolean isBarVisible(ItemStack stack) {
        return false;
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
        super.appendHoverText(stack, context, tooltip, flag);
        SeaDiverPiece.tooltip("chestplate", tooltip);
        SuitFluids.tooltip(stack, tooltip);
    }
}
