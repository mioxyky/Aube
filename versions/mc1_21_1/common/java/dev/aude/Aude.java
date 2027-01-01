package dev.aude;

/** Point d'entrée commun aux chargeurs de mods. */
public final class Aude {
    public static final String MOD_ID = "aude";

    private Aude() {
        // Cette classe contient uniquement des méthodes statiques.
    }

    public static void initialize() {
        // Le moteur LOD sera initialisé ici lorsqu'il sera prêt.
        System.getLogger("Aude").log(System.Logger.Level.INFO, "Aude initialisé.");
    }
}
