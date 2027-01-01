package dev.aude.lod;

import java.lang.reflect.Method;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.chunk.status.ChunkStatus;

/** Vérifie les sections compilées avant de masquer le LOD d'un chunk. */
final class ChunkVisibility {
    private static Method sodiumInstance, sodiumReady;
    static {
        try {
            Class<?> type = Class.forName("net.caffeinemc.mods.sodium.client.render.SodiumWorldRenderer");
            sodiumInstance = type.getMethod("instanceNullable");
            sodiumReady = type.getMethod("isSectionReady", int.class, int.class, int.class);
        } catch (ReflectiveOperationException | LinkageError ignored) {
            // Forge sans Sodium utilise le suivi vanilla.
        }
    }

    private ChunkVisibility() {}

    static boolean ready(Minecraft client, ChunkLod lod) {
        if (client.level == null || client.level.getChunkSource()
                .getChunk(lod.chunkX(), lod.chunkZ(), ChunkStatus.FULL, false) == null) return false;
        Object sodium = null;
        if (sodiumReady != null) {
            try {
                sodium = sodiumInstance.invoke(null);
                if (sodium == null) return false;
            } catch (ReflectiveOperationException | LinkageError e) { return false; }
        }
        try {
            for (int section : lod.surfaceSections()) {
                if (sodium != null) {
                    if (!(boolean) sodiumReady.invoke(sodium, lod.chunkX(), section, lod.chunkZ())) return false;
                } else {
                    var pos = new BlockPos(lod.chunkX() * 16, section * 16, lod.chunkZ() * 16);
                    if (!client.levelRenderer.isSectionCompiled(pos)) return false;
                }
            }
            return true;
        } catch (ReflectiveOperationException | RuntimeException e) {
            return false;
        }
    }
}