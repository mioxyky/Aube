package dev.aude.forge;

import dev.aude.Aude;
import net.minecraftforge.fml.common.Mod;

/** Forge découvre cette classe grâce à l'annotation Mod. */
@Mod(Aude.MOD_ID)
public final class AudeForge {
    public AudeForge() {
        // Toute la logique partagée reste dans le module commun.
        Aude.initialize();
    }
}
