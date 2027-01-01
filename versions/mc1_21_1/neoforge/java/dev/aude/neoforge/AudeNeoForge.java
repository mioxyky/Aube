package dev.aude.neoforge;

import dev.aude.Aude;
import net.neoforged.fml.common.Mod;

/** Point d'entrée du mod pour NeoForge. */
@Mod(Aude.MOD_ID)
public final class AudeNeoForge {
    public AudeNeoForge() {
        Aude.initialize();
    }
}