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
    private static final int MAGIC = 0x41554434;
    private static final int RECORD_BYTES = 4 + ChunkLod.CELLS * 4 * 4;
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
        directory = worldRoot.resolve("aude").resolve("lod-v4").resolve(encoded);
    }

    private Path region(int x, int z) {
        return directory.resolve("r." + Math.floorDiv(x, 32) + "." + Math.floorDiv(z, 32) + ".lod");
    }

    private Path layers(int x, int z) {
        return directory.resolve("layers").resolve("r." + Math.floorDiv(x, 32) + "." + Math.floorDiv(z, 32) + ".layers");
    }

    private long layerIndex(int x, int z) {
        return (Math.floorMod(z, 32) * 32L + Math.floorMod(x, 32)) * Long.BYTES;
    }

    // L'index de région pointe vers le dernier enregistrement complet de chaque chunk.
    private void saveLayers(ChunkLod lod) throws IOException {
        Path path = layers(lod.chunkX(), lod.chunkZ());
        Files.createDirectories(path.getParent());
        try (var file = new RandomAccessFile(path.toFile(), "rw")) {
            if (file.length() < 1024L * Long.BYTES) file.setLength(1024L * Long.BYTES);
            long offset = file.length();
            file.seek(offset);
            file.writeInt(0x41554C34);
            lod.writePalette(file);
            lod.writeLayers(file);
            lod.writeVolume(file);
            file.seek(layerIndex(lod.chunkX(), lod.chunkZ()));
            file.writeLong(offset);
        }
    }

    private void loadLayers(ChunkLod lod, int x, int z) throws IOException {
        Path path = layers(x, z);
        if (!Files.isRegularFile(path)) return;
        try (var file = new RandomAccessFile(path.toFile(), "r")) {
            if (file.length() < 1024L * Long.BYTES) return;
            file.seek(layerIndex(x, z));
            long offset = file.readLong();
            if (offset < 1024L * Long.BYTES || offset > file.length() - 6) return;
            file.seek(offset);
            int magic = file.readInt();
            if (magic == 0x41554C34) { lod.readPalette(file); lod.readLayers(file); lod.readVolume(file); }
            else if (magic == 0x41554C33) { lod.readPalette(file); lod.readLayers(file); }
            else if (magic == 0x41554C32) lod.readLayers(file);
        }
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
                saveLayers(lod);
            } catch (IOException e) {
                report(e);
            }
        });
    }

    boolean load(int x, int z, Consumer<ChunkLod> callback) {
        return submit(() -> {
            ChunkLod result = readRecordVersion(region(x, z), x, z, 4);
            if (result == null) {
                Path old = directory.getParent().resolveSibling("lod-v3")
                        .resolve(directory.getFileName()).resolve(region(x, z).getFileName());
                result = readOldRecord(old, x, z, true);
            }
            if (result == null) {
                for (String version : new String[] {"lod-v2", "lod-v1"}) {
                    Path old = directory.getParent().resolveSibling(version)
                            .resolve(directory.getFileName()).resolve(region(x, z).getFileName());
                    result = readOldRecord(old, x, z, false);
                    if (result != null) break;
                }
            }
            if (result != null) {
                try { loadLayers(result, x, z); } catch (IOException e) { report(e); }
            }
            callback.accept(result);
        });
    }

    private ChunkLod readOldRecord(Path path, int x, int z, boolean v3) {
        return readRecordVersion(path, x, z, v3 ? 3 : 1);
    }

    private ChunkLod readRecordVersion(Path path, int x, int z, int version) {
        if (!Files.isRegularFile(path)) return null;
        int cells = version == 4 ? ChunkLod.CELLS : version == 3 ? 64 : 16;
        int recordBytes = 4 + cells * (version == 1 ? 3 : 4) * 4;
        long offset = (Math.floorMod(z, 32) * 32L + Math.floorMod(x, 32)) * recordBytes;
        try (var file = new RandomAccessFile(path.toFile(), "r")) {
            if (file.length() < offset + recordBytes) return null;
            file.seek(offset);
            int magic = file.readInt();
            if (magic != (version == 4 ? MAGIC : version == 3 ? 0x41554433 : 0x41554431)) return null;
            return version == 4 ? ChunkLod.read(x, z, file)
                    : version == 3 ? ChunkLod.readV3(x, z, file) : ChunkLod.readLegacy(x, z, file);
        } catch (IOException e) {
            report(e);
            return null;
        }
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
