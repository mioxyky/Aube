package dev.aude.fabric;

import dev.aude.Aude;
import net.fabricmc.api.ModInitializer;

/** Relie le démarrage de Fabric au code commun d'Aude. */
public final class AudeFabric implements ModInitializer {
    @Override
    public void onInitialize() {
        Aude.initialize();
    }
}
