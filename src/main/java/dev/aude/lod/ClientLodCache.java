package dev.aude.lod;

import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.SectionPos;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.storage.LevelResource;

/** Cache des terrains connus et coordination des lectures locales. */
public final class ClientLodCache {
    private static final int MAX_CHUNKS = 16384;
    private static final LinkedHashMap<Long, ChunkLod> CHUNKS = new LinkedHashMap<>(128, 0.75f, true);
    private static final HashSet<Long> REQUESTED = new HashSet<>();
    private static WeakReference<ClientLevel> world = new WeakReference<>(null);
    private static LodStorage storage;
    private static int generation;
    private static int cursor;

    private ClientLodCache() {}

    private static boolean useWorld(ClientLevel level) {
        var server = Minecraft.getInstance().getSingleplayerServer();
        // La V1 ne lit ni n'enregistre de données pour les serveurs distants.
        if (server == null || level == null) {
            if (world.get() != null) clear();
            return false;
        }
        if (world.get() != level || storage == null) {
            clear();
            world = new WeakReference<>(level);
            storage = new LodStorage(server.getWorldPath(LevelResource.ROOT), level.dimension().location().toString());
        }
        return true;
    }

    public static synchronized void capture(ClientLevel level, LevelChunk chunk) {
        if (!useWorld(level)) return;
        var lod = ChunkLod.capture(level, chunk);
        put(lod);
        storage.save(lod);
    }

    private static void put(ChunkLod lod) {
        long key = ChunkPos.asLong(lod.chunkX(), lod.chunkZ());
        CHUNKS.put(key, lod);
        if (CHUNKS.size() > MAX_CHUNKS) {
            var oldest = CHUNKS.keySet().iterator();
            long removed = oldest.next();
            oldest.remove();
            REQUESTED.remove(removed);
        }
    }

    public static synchronized void tick(ClientLevel level) {
        if (!useWorld(level) || !AudeOptions.enabled()) return;
        var player = Minecraft.getInstance().player;
        if (player == null) return;
        int cx = SectionPos.blockToSectionCoord(player.getBlockX());
        int cz = SectionPos.blockToSectionCoord(player.getBlockZ());
        int radius = AudeOptions.distance();
        int width = radius * 2 + 1;
        int area = width * width;
        int token = generation;
        // Un petit nombre de demandes par tick évite de bloquer le rendu au déplacement.
        for (int i = 0; i < 32; i++) {
            int n = cursor++ % area;
            if (cursor >= area) cursor = 0;
            int x = cx + n % width - radius;
            int z = cz + n / width - radius;
            long key = ChunkPos.asLong(x, z);
            if (CHUNKS.containsKey(key) || !REQUESTED.add(key)) continue;
            if (REQUESTED.size() > 65536) REQUESTED.clear();
            boolean accepted = storage.load(x, z, lod -> {
                synchronized (ClientLodCache.class) {
                    // Un résultat d'un ancien monde ne doit jamais entrer dans le nouveau.
                    if (generation == token && lod != null && !CHUNKS.containsKey(key)) put(lod);
                }
            });
            if (!accepted) REQUESTED.remove(key);
        }
    }

    public static synchronized List<ChunkLod> snapshot() {
        return new ArrayList<>(CHUNKS.values());
    }

    public static synchronized void clear() {
        generation++;
        CHUNKS.clear();
        REQUESTED.clear();
        world.clear();
        cursor = 0;
        if (storage != null) storage.close();
        storage = null;
    }
}
