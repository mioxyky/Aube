package dev.aude.fabric;

import com.google.common.collect.ImmutableList;
import dev.aude.lod.AudeOptions;
import me.jellysquid.mods.sodium.client.gui.options.OptionGroup;
import me.jellysquid.mods.sodium.client.gui.options.OptionImpl;
import me.jellysquid.mods.sodium.client.gui.options.OptionPage;
import me.jellysquid.mods.sodium.client.gui.options.control.SliderControl;
import me.jellysquid.mods.sodium.client.gui.options.control.TickBoxControl;
import me.jellysquid.mods.sodium.client.gui.options.storage.OptionStorage;
import net.minecraft.network.chat.Component;

/** Page Aude du menu vidéo Sodium, également accessible avec Iris. */
public final class AudeSodiumOptions {
    private static final Object DATA = new Object();
    private static final OptionStorage<Object> STORAGE = new OptionStorage<>() {
        public Object getData() { return DATA; }
        public void save() { AudeOptions.save(); }
    };

    private AudeSodiumOptions() {}

    public static OptionPage page() {
        var enabled = OptionImpl.createBuilder(Boolean.class, STORAGE)
                .setName(Component.literal("Rendu LOD"))
                .setTooltip(Component.literal("Active le rendu des terrains lointains par Aude."))
                .setBinding((data, value) -> AudeOptions.setEnabled(value), data -> AudeOptions.enabled())
                .setControl(TickBoxControl::new).build();
        var distance = OptionImpl.createBuilder(Integer.class, STORAGE)
                .setName(Component.literal("Distance LOD"))
                .setTooltip(Component.literal("Distance maximale du terrain Aude, en chunks."))
                .setBinding((data, value) -> AudeOptions.setDistance(value), data -> AudeOptions.distance())
                .setControl(option -> new SliderControl(option, 8, 128, 8, value -> value + " chunks")).build();
        var quality = OptionImpl.createBuilder(Integer.class, STORAGE)
                .setName(Component.literal("Qualité LOD"))
                .setTooltip(Component.literal("Niveau de détail du terrain lointain, de 1 à 3."))
                .setBinding((data, value) -> AudeOptions.setQuality(value), data -> AudeOptions.quality())
                .setControl(option -> new SliderControl(option, 1, 3, 1, value -> switch (value) {
                    case 1 -> "Faible";
                    case 2 -> "Équilibrée";
                    default -> "Élevée";
                })).build();
        var group = OptionGroup.createBuilder().add(enabled).add(distance).add(quality).build();
        return new OptionPage(Component.literal("Aude"), ImmutableList.of(group));
    }
}