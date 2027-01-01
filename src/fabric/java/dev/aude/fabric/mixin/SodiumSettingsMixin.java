package dev.aude.fabric.mixin;

import dev.aude.fabric.AudeSodiumOptions;
import java.util.List;
import me.jellysquid.mods.sodium.client.gui.options.OptionPage;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Ajoute une seule page Aude aux paramètres vidéo de Sodium. */
@Pseudo
@Mixin(targets = "me.jellysquid.mods.sodium.client.gui.SodiumOptionsGUI", remap = false)
public abstract class SodiumSettingsMixin {
    @Shadow @Final private List<OptionPage> pages;
    @Unique private OptionPage aude$page;

    // Sodium reconstruit les boutons lors d'un redimensionnement, notamment
    // quand l'échelle GUI change. Réutiliser la page évite de modifier la liste
    // pendant que Sodium applique les réglages.
    @Inject(method = "rebuildGUIPages", at = @At("HEAD"), remap = false)
    private void aude$addPage(CallbackInfo ci) {
        if (aude$page == null) aude$page = AudeSodiumOptions.page();
        if (!pages.contains(aude$page)) pages.add(aude$page);
    }
}