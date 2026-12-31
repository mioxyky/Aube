package dev.aude.lod;

import java.lang.ref.WeakReference;
import java.util.LinkedHashMap;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.LevelChunk;

/** Cache temporaire des chunks visités. Il ne contient pas encore de rendu. */
public final class ClientLodCache {
    private static final int MAX_CHUNKS = 2048;
    private static WeakReference<ClientLevel> world = new WeakReference<>(null);
    private static final LinkedHashMap<Long, ChunkLod> CHUNKS =
            new LinkedHashMap<>(128, 0.75f, true) {
                @Override
                protected boolean removeEldestEntry(java.util.Map.Entry<Long, ChunkLod> eldest) {
                    return size() > MAX_CHUNKS;
                }
            };

    private ClientLodCache() {}

    public static synchronized void capture(ClientLevel level, LevelChunk chunk) {
        // Un changement de monde invalide les coordonnées déjà enregistrées.
        if (world.get() != level) {
            CHUNKS.clear();
            world = new WeakReference<>(level);
        }
        var lod = ChunkLod.capture(level, chunk);
        CHUNKS.put(ChunkPos.asLong(lod.chunkX(), lod.chunkZ()), lod);
    }

    public static synchronized ChunkLod get(int x, int z) {
        return CHUNKS.get(ChunkPos.asLong(x, z));
    }

    public static synchronized void clear() {
        CHUNKS.clear();
        world.clear();
    }
}
