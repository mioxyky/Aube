package dev.aude.sodium;

import dev.aude.lod.AudeOptions;
import net.caffeinemc.mods.sodium.api.config.ConfigEntryPoint;
import net.caffeinemc.mods.sodium.api.config.ConfigEntryPointForge;
import net.caffeinemc.mods.sodium.api.config.StorageEventHandler;
import net.caffeinemc.mods.sodium.api.config.structure.ConfigBuilder;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;

/** Réglages Aude dans le menu Sodium 0.8, sur Fabric et NeoForge. */
@ConfigEntryPointForge("aude")
public final class AudeSodiumConfig implements ConfigEntryPoint {
    private static final StorageEventHandler SAVE = AudeOptions::save;

    private static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath("aude", path);
    }

    @Override
    public void registerConfigLate(ConfigBuilder builder) {
        var enabled = builder.createBooleanOption(id("enabled"))
                .setName(Component.literal("Rendu LOD"))
                .setTooltip(Component.literal("Active le terrain lointain Aude."))
                .setDefaultValue(true)
                .setBinding(AudeOptions::setEnabled, AudeOptions::enabled)
                .setStorageHandler(SAVE);
        var distance = builder.createIntegerOption(id("distance"))
                .setName(Component.literal("Distance LOD"))
                .setTooltip(Component.literal("Distance maximale en chunks."))
                .setDefaultValue(48).setRange(8, 128, 8)
                .setValueFormatter(value -> Component.literal(value + " chunks"))
                .setBinding(AudeOptions::setDistance, AudeOptions::distance)
                .setStorageHandler(SAVE);
        var quality = builder.createIntegerOption(id("quality"))
                .setName(Component.literal("Qualité LOD"))
                .setTooltip(Component.literal("Détail du terrain lointain."))
                .setDefaultValue(2).setRange(1, 3, 1)
                .setValueFormatter(value -> Component.literal(switch (value) {
                    case 1 -> "Faible";
                    case 2 -> "Équilibrée";
                    default -> "Élevée";
                }))
                .setBinding(AudeOptions::setQuality, AudeOptions::quality)
                .setStorageHandler(SAVE);
        var page = builder.createOptionPage().setName(Component.literal("Aude"))
                .addOptionGroup(builder.createOptionGroup().addOption(enabled)
                        .addOption(distance).addOption(quality));
        builder.registerOwnModOptions().addPage(page);
    }
}