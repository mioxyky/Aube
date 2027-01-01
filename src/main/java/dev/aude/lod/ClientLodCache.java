package dev.aude.lod;

import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.RejectedExecutionException;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.SectionPos;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.storage.LevelResource;

/** Cache des terrains connus et coordination des lectures locales. */
public final class ClientLodCache {
    private static final int MAX_CHUNKS = 16384;
    private static final long MAX_VOLUME_BYTES = 384L * 1024 * 1024;
    private static final LinkedHashMap<Long, Long> VOLUME_SIZES = new LinkedHashMap<>();
    private static long volumeBytes;
    private static final LinkedHashMap<Long, ChunkLod> CHUNKS = new LinkedHashMap<>(128, 0.75f, true);
    private static final HashSet<Long> REQUESTED = new HashSet<>();
    private static WeakReference<ClientLevel> world = new WeakReference<>(null);
    private static LodStorage storage;
    private static int generation;
    private static int cursor;
    private static long revision, candidateRevision = -1;
    private static long lastSelection;
    private static int candidateX, candidateZ, candidateRadius;
    private static List<ChunkLod> candidates = List.of();
    private static final LinkedHashMap<Long, LevelChunk> VOLUME_RETRY = new LinkedHashMap<>();
    private static final ThreadPoolExecutor VOLUMES = new ThreadPoolExecutor(1, 1, 0, TimeUnit.MILLISECONDS,
            new ArrayBlockingQueue<>(64), task -> {
                var thread = new Thread(task, "Aude-LOD-Voxels");
                thread.setDaemon(true);
                return thread;
            });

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
        boolean canBuild = VOLUMES.getQueue().remainingCapacity() > 0;
        var lod = ChunkLod.capture(level, chunk, canBuild);
        put(lod);
        storage.save(lod);
        var snapshot = lod.takeSnapshot();
        long key = ChunkPos.asLong(lod.chunkX(), lod.chunkZ());
        if (snapshot == null) { queueVolume(key, chunk); return; }
        int token = generation;
        try {
            VOLUMES.execute(() -> {
                try {
                    var volume = VoxelVolume.build(snapshot);
                    synchronized (ClientLodCache.class) {
                        if (generation != token || CHUNKS.get(key) != lod) return;
                        var updated = lod.withVolume(volume);
                        put(updated);
                        if (storage != null) storage.save(updated);
                    }
                } catch (RuntimeException error) {
                    System.getLogger("Aude").log(System.Logger.Level.WARNING, "Volume LOD impossible", error);
                }
            });
        } catch (RejectedExecutionException e) { queueVolume(key, chunk); }
    }

    private static void queueVolume(long key, LevelChunk chunk) {
        if (VOLUME_RETRY.size() < 512) VOLUME_RETRY.put(key, chunk);
    }

    private static void put(ChunkLod lod) {
        long key = ChunkPos.asLong(lod.chunkX(), lod.chunkZ());
        Long oldSize = VOLUME_SIZES.remove(key);
        if (oldSize != null) volumeBytes -= oldSize;
        if (lod.volume() != null) {
            long size = lod.volume().memoryBytes();
            VOLUME_SIZES.put(key, size); volumeBytes += size;
        }
        CHUNKS.put(key, lod);
        revision++;
        if (CHUNKS.size() > MAX_CHUNKS) {
            var oldest = CHUNKS.keySet().iterator();
            long removed = oldest.next();
            oldest.remove();
            REQUESTED.remove(removed);
            Long size = VOLUME_SIZES.remove(removed);
            if (size != null) volumeBytes -= size;
        }
        while (volumeBytes > MAX_VOLUME_BYTES && !VOLUME_SIZES.isEmpty()) {
            var oldest = VOLUME_SIZES.entrySet().iterator();
            var entry = oldest.next();
            long removed = entry.getKey();
            volumeBytes -= entry.getValue(); oldest.remove();
            var cached = CHUNKS.get(removed);
            if (cached != null) { CHUNKS.put(removed, cached.withVolume(null)); revision++; }
        }
    }

    public static synchronized void tick(ClientLevel level) {
        if (!useWorld(level) || !AudeOptions.enabled()) return;
        if (VOLUMES.getQueue().remainingCapacity() > 8 && !VOLUME_RETRY.isEmpty()) {
            var iterator = VOLUME_RETRY.entrySet().iterator();
            var entry = iterator.next();
            var chunk = entry.getValue(); iterator.remove();
            var pos = chunk.getPos();
            if (level.getChunkSource().getChunk(pos.x, pos.z, false) == chunk) capture(level, chunk);
        }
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

    // La sélection spatiale est réutilisée tant que la caméra reste dans le même chunk.
    public static synchronized List<ChunkLod> nearby(int x, int z, int radius) {
        long now = System.nanoTime();
        boolean moved = candidateX != x || candidateZ != z || candidateRadius != radius;
        if (moved || candidateRevision < 0 ||
                (candidateRevision != revision && now - lastSelection >= 150_000_000L)) {
            var selected = new ArrayList<ChunkLod>();
            for (var lod : CHUNKS.values()) {
                if (Math.max(Math.abs(lod.chunkX() - x), Math.abs(lod.chunkZ() - z)) <= radius) selected.add(lod);
            }
            candidates = List.copyOf(selected);
            candidateX = x; candidateZ = z; candidateRadius = radius; candidateRevision = revision;
            lastSelection = now;
        }
        return candidates;
    }

    public static synchronized void clear() {
        generation++;
        revision++;
        candidates = List.of();
        candidateRevision = -1;
        CHUNKS.clear();
        REQUESTED.clear();
        VOLUME_RETRY.clear();
        VOLUME_SIZES.clear(); volumeBytes = 0;
        VOLUMES.getQueue().clear();
        world.clear();
        cursor = 0;
        if (storage != null) storage.close();
        storage = null;
    }
}
