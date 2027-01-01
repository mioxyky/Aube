package dev.aude.lod;

import java.io.IOException;
import java.io.RandomAccessFile;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Base64;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;

/** Stockage local par régions. Les accès disque restent hors du thread de rendu. */
final class LodStorage {
    private static final int MAGIC = 0x41554431;
    private static final int RECORD_BYTES = 4 + 16 * 3 * 4;
    private final Path directory;
    private final ThreadPoolExecutor io = new ThreadPoolExecutor(1, 1, 0, TimeUnit.MILLISECONDS,
            new ArrayBlockingQueue<>(1024), task -> {
                var thread = new Thread(task, "Aude-LOD-IO");
                thread.setDaemon(true);
                return thread;
            });

    LodStorage(Path worldRoot, String dimension) {
        String encoded = Base64.getUrlEncoder().withoutPadding()
                .encodeToString(dimension.getBytes(StandardCharsets.UTF_8));
        directory = worldRoot.resolve("aude").resolve("lod-v2").resolve(encoded);
    }

    private Path region(int x, int z) {
        return directory.resolve("r." + Math.floorDiv(x, 32) + "." + Math.floorDiv(z, 32) + ".lod");
    }

    private long offset(int x, int z) {
        return (Math.floorMod(z, 32) * 32L + Math.floorMod(x, 32)) * RECORD_BYTES;
    }

    boolean save(ChunkLod lod) {
        return submit(() -> {
            try {
                Files.createDirectories(directory);
                try (var file = new RandomAccessFile(region(lod.chunkX(), lod.chunkZ()).toFile(), "rw")) {
                    file.seek(offset(lod.chunkX(), lod.chunkZ()));
                    file.writeInt(0);
                    lod.write(file);
                    file.seek(offset(lod.chunkX(), lod.chunkZ()));
                    file.writeInt(MAGIC);
                }
            } catch (IOException e) {
                report(e);
            }
        });
    }

    boolean load(int x, int z, Consumer<ChunkLod> callback) {
        return submit(() -> {
            ChunkLod result = null;
            Path path = region(x, z);
            if (Files.isRegularFile(path)) {
                try (var file = new RandomAccessFile(path.toFile(), "r")) {
                    long offset = offset(x, z);
                    if (file.length() >= offset + RECORD_BYTES) {
                        file.seek(offset);
                        if (file.readInt() == MAGIC) result = ChunkLod.read(x, z, file);
                    }
                } catch (IOException e) {
                    report(e);
                }
            }
            callback.accept(result);
        });
    }

    private boolean submit(Runnable task) {
        try {
            io.execute(task);
            return true;
        } catch (java.util.concurrent.RejectedExecutionException e) {
            return false;
        }
    }

    void close() { io.shutdown(); }

    private static void report(IOException e) {
        System.getLogger("Aude").log(System.Logger.Level.WARNING, "Erreur de stockage LOD", e);
    }
}
