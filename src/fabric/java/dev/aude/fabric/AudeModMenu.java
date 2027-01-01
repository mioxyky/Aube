package dev.aude.fabric;

import com.terraformersmc.modmenu.api.ConfigScreenFactory;
import com.terraformersmc.modmenu.api.ModMenuApi;
import dev.aude.lod.AudeOptionsScreen;

/** Relie le bouton de configuration de Mod Menu au menu d'Aude. */
public final class AudeModMenu implements ModMenuApi {
    @Override
    public ConfigScreenFactory<?> getModConfigScreenFactory() {
        return AudeOptionsScreen::new;
    }
}