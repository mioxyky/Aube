package dev.aude.lod;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;
import net.minecraft.client.Minecraft;

/** Réglages du rendu. Ils sont enregistrés lors d'une modification dans le menu. */
public final class AudeOptions {
    private static boolean loaded;
    private static boolean enabled = true;
    private static int distance = 48;
    private static int quality = 2;

    private AudeOptions() {}

    private static Path file() {
        return Minecraft.getInstance().gameDirectory.toPath().resolve("config").resolve("aude.properties");
    }

    private static void load() {
        if (loaded) return;
        loaded = true;
        var properties = new Properties();
        try {
            if (Files.isRegularFile(file())) {
                try (var in = Files.newInputStream(file())) { properties.load(in); }
            }
            enabled = Boolean.parseBoolean(properties.getProperty("enabled", "true"));
            distance = Math.max(8, Math.min(128, Integer.parseInt(properties.getProperty("distance", "48"))));
            quality = Math.max(1, Math.min(3, Integer.parseInt(properties.getProperty("quality", "2"))));
        } catch (IOException | NumberFormatException e) {
            System.getLogger("Aude").log(System.Logger.Level.WARNING, "Réglages LOD illisibles", e);
        }
    }

    public static boolean enabled() { load(); return enabled; }
    public static int distance() { load(); return distance; }
    public static int quality() { load(); return quality; }

    public static void setEnabled(boolean value) { load(); enabled = value; }
    public static void setDistance(int value) { load(); distance = Math.max(8, Math.min(128, value)); }
    public static void setQuality(int value) { load(); quality = Math.max(1, Math.min(3, value)); }

    public static void toggle() { load(); enabled = !enabled; save(); }
    public static void nextDistance() { load(); distance = distance >= 128 ? 16 : distance + 16; save(); }
    public static void nextQuality() { load(); quality = quality % 3 + 1; save(); }

    public static void save() {
        var properties = new Properties();
        properties.setProperty("enabled", Boolean.toString(enabled));
        properties.setProperty("distance", Integer.toString(distance));
        properties.setProperty("quality", Integer.toString(quality));
        try {
            Files.createDirectories(file().getParent());
            try (var out = Files.newOutputStream(file())) { properties.store(out, "Aude LOD"); }
        } catch (IOException e) {
            System.getLogger("Aude").log(System.Logger.Level.WARNING, "Impossible d'enregistrer les réglages", e);
        }
    }
}
