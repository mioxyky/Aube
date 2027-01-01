package dev.aude.lod;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexBuffer;
import com.mojang.blaze3d.vertex.VertexFormat;
import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.Executors;
import java.util.concurrent.ExecutorService;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.phys.AABB;
import org.joml.Matrix4f;

/** Maillages de surface hiérarchiques regroupés par tuiles de 4 × 4 chunks. */
public final class LodRenderer {
    private static final int TILE = 4, MAX_MESHES = 512;
    private record Tile(int x, int z) {}
    private static final class BatchKey {
        final Tile tile;
        final int grid, hash;
        final List<ChunkLod> chunks, halo;
        BatchKey(Tile tile, int grid, List<ChunkLod> chunks, List<ChunkLod> halo) {
            this.tile = tile; this.grid = grid; this.chunks = chunks; this.halo = halo;
            this.hash = java.util.Objects.hash(tile, grid, chunks, halo);
        }
        public int hashCode() { return hash; }
        public boolean equals(Object other) {
            return this == other || other instanceof BatchKey k && hash == k.hash && grid == k.grid
                    && tile.equals(k.tile) && chunks.equals(k.chunks) && halo.equals(k.halo);
        }
    }
    private record Batch(BatchKey key, AABB bounds) {}
    private static final LinkedHashMap<BatchKey, VertexBuffer> MESHES = new LinkedHashMap<>(128, 0.75f, true);
    private record CpuMesh(ByteBufferBuilder bytes, MeshData mesh) implements AutoCloseable {
        public void close() { if (mesh != null) mesh.close(); if (bytes != null) bytes.close(); }
    }
    private record Completed(long generation, BatchKey key, CpuMesh mesh) {}
    private static final ExecutorService WORKER = Executors.newSingleThreadExecutor(task -> {
        var thread = new Thread(task, "Aude-LOD-Meshing");
        thread.setDaemon(true);
        return thread;
    });
    private static final ConcurrentLinkedQueue<Completed> COMPLETED = new ConcurrentLinkedQueue<>();
    private static final Set<BatchKey> PENDING = new HashSet<>();
    private static final Set<BatchKey> EMPTY = new HashSet<>();
    private static volatile Set<BatchKey> active = Set.of();
    private static volatile long meshGeneration;
    private static WeakReference<Object> world = new WeakReference<>(null);
    private static List<ChunkLod> source;
    private static List<ChunkLod> nearbyReady = List.of();
    private static Set<Long> hidden = Set.of();
    private static List<Batch> batches = List.of();
    private static int lastX, lastZ, lastVanilla, lastQuality;
    private static boolean reportedDraw;
    private static boolean reportedVolume;
    private static long lastReport;
    private static long nextVisibilityCheck;

    private LodRenderer() {}

    public static void render(Matrix4f view, Matrix4f projection, Camera camera, Frustum frustum) {
        var minecraft = Minecraft.getInstance();
        if (view == null || projection == null || minecraft.level == null || !AudeOptions.enabled()) return;
        RenderSystem.assertOnRenderThread();
        if (world.get() != minecraft.level) {
            meshGeneration++;
            PENDING.clear(); EMPTY.clear(); active = Set.of();
            MESHES.values().forEach(VertexBuffer::close);
            MESHES.clear(); source = null; batches = List.of(); hidden = Set.of(); nearbyReady = List.of();
            world = new WeakReference<>(minecraft.level);
            reportedDraw = false; reportedVolume = false; lastReport = System.nanoTime();
            System.getLogger("Aude").log(System.Logger.Level.INFO, "Étape de rendu LOD active.");
        }
        if (LodMaterials.refresh()) {
            meshGeneration++;
            PENDING.clear(); EMPTY.clear(); active = Set.of();
            MESHES.values().forEach(VertexBuffer::close);
            MESHES.clear();
            source = null;
        }
        var shader = GameRenderer.getPositionTexColorShader();
        if (shader == null) return;
        Completed completed;
        for (int uploaded = 0; uploaded < 2 && (completed = COMPLETED.poll()) != null; uploaded++) {
            if (completed.generation != meshGeneration) { if (completed.mesh != null) completed.mesh.close(); continue; }
            PENDING.remove(completed.key);
            if (completed.mesh == null) continue;
            if (!active.contains(completed.key)) { completed.mesh.close(); continue; }
            if (completed.mesh.mesh == null) { completed.mesh.close(); EMPTY.add(completed.key); continue; }
            var cpu = completed.mesh;
            try {
                var buffer = new VertexBuffer(VertexBuffer.Usage.STATIC);
                buffer.bind(); buffer.upload(cpu.mesh);
                MESHES.put(completed.key, buffer);
                if (MESHES.size() > MAX_MESHES) {
                    var oldest = MESHES.entrySet().iterator();
                    var entry = oldest.next(); entry.getValue().close(); oldest.remove();
                }
            } finally {
                // VertexBuffer.upload ferme les données du maillage.
                cpu.bytes.close();
            }
        }
        var eye = camera.getPosition();
        int cx = (int) Math.floor(eye.x / 16.0), cz = (int) Math.floor(eye.z / 16.0);
        int vanilla = minecraft.options.renderDistance().get();
        int distance = AudeOptions.distance(), quality = AudeOptions.quality();
        var chunks = ClientLodCache.nearby(cx, cz, distance);
        boolean changed = source != chunks || cx != lastX || cz != lastZ
                || vanilla != lastVanilla || quality != lastQuality;
        if (changed) {
            var close = new ArrayList<ChunkLod>();
            for (var chunk : chunks) {
                int ring = Math.max(Math.abs(chunk.chunkX() - cx), Math.abs(chunk.chunkZ() - cz));
                if (ring <= vanilla + 4) close.add(chunk);
            }
            nearbyReady = List.copyOf(close);
        }
        // La compilation des chunks est contrôlée périodiquement, sans réflexion à chaque image.
        long visibilityTime = System.nanoTime();
        if (changed || visibilityTime >= nextVisibilityCheck) {
            nextVisibilityCheck = visibilityTime + 150_000_000L;
            var ready = new HashSet<Long>();
            for (var chunk : nearbyReady) {
                if (ChunkVisibility.ready(minecraft, chunk))
                    ready.add(ChunkPos.asLong(chunk.chunkX(), chunk.chunkZ()));
            }
            if (changed || !ready.equals(hidden)) {
                hidden = ready;
                batches = buildBatches(chunks, cx, cz, quality, hidden);
                var keys = new HashSet<BatchKey>();
                for (var batch : batches) keys.add(batch.key);
                active = Set.copyOf(keys);
                EMPTY.retainAll(active);
                var meshes = MESHES.entrySet().iterator();
                while (meshes.hasNext()) {
                    var entry = meshes.next();
                    if (!active.contains(entry.getKey())) {
                        entry.getValue().close(); meshes.remove();
                    }
                }
                source = chunks; lastX = cx; lastZ = cz; lastVanilla = vanilla; lastQuality = quality;
            }
        }
        int uploads = 0, drawn = 0;
        var model = new Matrix4f();
        RenderSystem.enableDepthTest();
        // Le même maillage suit la luminosité du ciel sans être reconstruit la nuit.
        float[] previousColor = RenderSystem.getShaderColor().clone();
        int previousTexture = RenderSystem.getShaderTexture(0);
        RenderSystem.setShaderTexture(0, TextureAtlas.LOCATION_BLOCKS);
        float daylight = minecraft.level.dimensionType().hasSkyLight() ? minecraft.level.getSkyDarken(1.0f) : 1.0f;
        float light = 0.32f + 0.68f * daylight;
        RenderSystem.setShaderColor(light * (0.90f + 0.10f * daylight),
                light * (0.94f + 0.06f * daylight), light, 1.0f);
        try {
            for (var batch : batches) {
                if (frustum != null && !frustum.isVisible(batch.bounds)) continue;
                var key = batch.key;
                var mesh = MESHES.get(key);
                if (mesh == null) {
                    if (!EMPTY.contains(key) && PENDING.size() < 24 && PENDING.add(key)) {
                        long generation = meshGeneration;
                        WORKER.execute(() -> {
                            if (generation != meshGeneration || !active.contains(key)) {
                                COMPLETED.add(new Completed(generation, key, null));
                                return;
                            }
                            try {
                                COMPLETED.add(new Completed(generation, key, buildMesh(key)));
                            } catch (RuntimeException error) {
                                System.getLogger("Aude").log(System.Logger.Level.WARNING, "Maillage LOD impossible", error);
                                COMPLETED.add(new Completed(generation, key, new CpuMesh(null, null)));
                            }
                        });
                    }
                    continue;
                }
                model.set(view).translate((float) (key.tile.x * TILE * 16 - eye.x), (float) -eye.y,
                        (float) (key.tile.z * TILE * 16 - eye.z));
                mesh.bind(); mesh.drawWithShader(model, projection, shader); drawn++;
                if (!reportedVolume) for (var part : key.chunks) {
                    if (part.volume() != null) {
                        reportedVolume = true;
                        System.getLogger("Aude").log(System.Logger.Level.INFO, "Premier volume LOD dessiné.");
                        break;
                    }
                }
            }

        } finally {
            VertexBuffer.unbind();
            RenderSystem.setShaderTexture(0, previousTexture);
            RenderSystem.setShaderColor(previousColor[0], previousColor[1], previousColor[2], previousColor[3]);
        }
        if (drawn > 0 && !reportedDraw) {
            reportedDraw = true;
            System.getLogger("Aude").log(System.Logger.Level.INFO, "Premier LOD dessiné (" + drawn + " tuiles).");
        }
        long now = System.nanoTime();
        if (!reportedDraw && now - lastReport > 30_000_000_000L) {
            lastReport = now;
            System.getLogger("Aude").log(System.Logger.Level.INFO, "LOD en attente : " + chunks.size()
                    + " chunks connus, " + batches.size() + " tuiles.");
        }
    }

    private static List<Batch> buildBatches(List<ChunkLod> chunks, int cx, int cz, int quality, Set<Long> hidden) {
        var grouped = new LinkedHashMap<Tile, ArrayList<ChunkLod>>();
        var all = new HashMap<Long, ChunkLod>();
        for (var chunk : chunks) {
            long id = ChunkPos.asLong(chunk.chunkX(), chunk.chunkZ());
            all.put(id, chunk);
            if (hidden.contains(id)) continue;
            var tile = new Tile(Math.floorDiv(chunk.chunkX(), TILE), Math.floorDiv(chunk.chunkZ(), TILE));
            grouped.computeIfAbsent(tile, ignored -> new ArrayList<>()).add(chunk);
        }
        var result = new ArrayList<Batch>();
        grouped.forEach((tile, parts) -> {
            int ring = Math.max(Math.abs(tile.x * TILE + TILE / 2 - cx), Math.abs(tile.z * TILE + TILE / 2 - cz));
            int grid = ring < 10 * quality ? 16 : ring < 24 * quality ? 8 : ring < 48 * quality ? 4 : ring < 96 * quality ? 2 : 1;
            AABB bounds = parts.getFirst().bounds();
            for (int i = 1; i < parts.size(); i++) bounds = bounds.minmax(parts.get(i).bounds());
            // Le voisinage évite de créer une grande paroi à la limite des tuiles.
            var halo = new ArrayList<ChunkLod>();
            for (int z = -1; z <= TILE; z++) for (int x = -1; x <= TILE; x++) {
                var neighbor = all.get(ChunkPos.asLong(tile.x * TILE + x, tile.z * TILE + z));
                if (neighbor != null) halo.add(neighbor);
            }
            result.add(new Batch(new BatchKey(tile, grid, List.copyOf(parts), List.copyOf(halo)), bounds));
        });
        return List.copyOf(result);
    }
    private static CpuMesh buildMesh(BatchKey key) {
        var bytes = new ByteBufferBuilder(1024 * 1024);
        try {
            var out = new BufferBuilder(bytes, VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX_COLOR);
            var neighbors = new HashMap<Long, ChunkLod>();
            for (var chunk : key.halo) neighbors.put(ChunkPos.asLong(chunk.chunkX(), chunk.chunkZ()), chunk);
            for (var chunk : key.chunks) {
                int ox = (chunk.chunkX() - key.tile.x * TILE) * 16;
                int oz = (chunk.chunkZ() - key.tile.z * TILE) * 16;
                appendChunk(out, chunk, key.grid, ox, oz, neighbors);
            }
            return new CpuMesh(bytes, out.build());
        } catch (RuntimeException error) {
            bytes.close();
            throw error;
        }
    }

    private static void appendChunk(BufferBuilder out, ChunkLod chunk, int grid, int ox, int oz, Map<Long, ChunkLod> neighbors) {
        if (chunk.volume() != null) {
            appendVolume(out, chunk, grid, ox, oz, neighbors);
            return;
        }
        int span = ChunkLod.GRID / grid, size = 16 / grid;
        int[][] heights = new int[grid][grid], colors = new int[grid][grid];
        for (int z = 0; z < grid; z++) for (int x = 0; x < grid; x++) {
            int sum = 0, count = span * span;
            for (int j = 0; j < span; j++) for (int i = 0; i < span; i++)
                sum += chunk.surfaceHeight(x * span + i, z * span + j);
            int h = Math.round((float) sum / count), best = Integer.MAX_VALUE;
            for (int j = 0; j < span; j++) for (int i = 0; i < span; i++) {
                int delta = Math.abs(chunk.surfaceHeight(x * span + i, z * span + j) - h);
                if (delta < best) { best = delta; colors[z][x] = chunk.surfaceColor(x * span + i, z * span + j); }
            }
            heights[z][x] = h + 1;
        }
        // Les faces internes sont émises uniquement lorsqu'une marche est visible.
        for (int z = 0; z < grid; z++) for (int x = 0; x < grid; x++) {
            int x0 = ox + x * size, z0 = oz + z * size, x1 = x0 + size, z1 = z0 + size;
            int top = heights[z][x], packed = colors[z][x], color = packed & 0xFFFFFF;
            int side = shade(color, 72), front = shade(color, 82);
            quad(out, LodMaterials.sprite(chunk, packed, false), color,
                    x0, top, z0, x0, top, z1, x1, top, z1, x1, top, z0);
            int left = x == 0 ? edgeHeight(neighbors, chunk.chunkX() - 1, chunk.chunkZ(), grid - 1, z, grid, top) : heights[z][x - 1];
            int right = x == grid - 1 ? edgeHeight(neighbors, chunk.chunkX() + 1, chunk.chunkZ(), 0, z, grid, top) : heights[z][x + 1];
            int north = z == 0 ? edgeHeight(neighbors, chunk.chunkX(), chunk.chunkZ() - 1, x, grid - 1, grid, top) : heights[z - 1][x];
            int south = z == grid - 1 ? edgeHeight(neighbors, chunk.chunkX(), chunk.chunkZ() + 1, x, 0, grid, top) : heights[z + 1][x];
            if (left < top) {
                quad(out, LodMaterials.sprite(chunk, packed, true), side,
                        x0, left, z0, x0, left, z1, x0, top, z1, x0, top, z0);
            }
            if (right < top) {
                quad(out, LodMaterials.sprite(chunk, packed, true), side,
                        x1, right, z1, x1, right, z0, x1, top, z0, x1, top, z1);
            }
            if (north < top) {
                quad(out, LodMaterials.sprite(chunk, packed, true), front,
                        x1, north, z0, x0, north, z0, x0, top, z0, x1, top, z0);
            }
            if (south < top) {
                quad(out, LodMaterials.sprite(chunk, packed, true), front,
                        x0, south, z1, x1, south, z1, x1, top, z1, x0, top, z1);
            }
        }
        // Les couches séparées gardent un dessous et ne créent pas de murs jusqu'au sol.
        if (grid >= 4) appendLayers(out, chunk, ox, oz, neighbors);
    }

    // Chaque niveau utilise des cubes de 1, 2, 4, 8 ou 16 blocs de côté.
    private static void appendVolume(BufferBuilder out, ChunkLod chunk, int grid, int ox, int oz,
                                     Map<Long, ChunkLod> neighbors) {
        var volume = chunk.volume();
        int step = 16 / grid;
        for (int section = 0; section < volume.sectionCount(); section++) {
            if (!volume.hasSection(section)) continue;
            int bottom = volume.sectionY(section);
            if (volume.fullAt(bottom) && volume.fullAt(bottom - 16) && volume.fullAt(bottom + 16)
                    && fullNeighbor(neighbors, chunk.chunkX() - 1, chunk.chunkZ(), bottom)
                    && fullNeighbor(neighbors, chunk.chunkX() + 1, chunk.chunkZ(), bottom)
                    && fullNeighbor(neighbors, chunk.chunkX(), chunk.chunkZ() - 1, bottom)
                    && fullNeighbor(neighbors, chunk.chunkX(), chunk.chunkZ() + 1, bottom)) continue;
            for (int y = bottom; y < bottom + 16; y += step)
                for (int z = 0; z < 16; z += step) for (int x = 0; x < 16; x += step) {
                    int packed = volume.sample(x, y, z, grid);
                    if (packed == 0) continue;
                    int color = packed & 0xFFFFFF, side = shade(color, 72), front = shade(color, 82);
                    int x0 = ox + x, x1 = x0 + step, z0 = oz + z, z1 = z0 + step, y1 = y + step;
                    if (voxel(chunk, neighbors, x, y1, z, grid) == 0)
                        quad(out, LodMaterials.sprite(chunk, packed, false), color,
                                x0, y1, z0, x0, y1, z1, x1, y1, z1, x1, y1, z0);
                    if (voxel(chunk, neighbors, x, y - step, z, grid) == 0)
                        quad(out, LodMaterials.sprite(chunk, packed, true), side,
                                x0, y, z1, x0, y, z0, x1, y, z0, x1, y, z1);
                    if (voxel(chunk, neighbors, x - step, y, z, grid) == 0)
                        quad(out, LodMaterials.sprite(chunk, packed, true), side,
                                x0, y, z0, x0, y, z1, x0, y1, z1, x0, y1, z0);
                    if (voxel(chunk, neighbors, x + step, y, z, grid) == 0)
                        quad(out, LodMaterials.sprite(chunk, packed, true), side,
                                x1, y, z1, x1, y, z0, x1, y1, z0, x1, y1, z1);
                    if (voxel(chunk, neighbors, x, y, z - step, grid) == 0)
                        quad(out, LodMaterials.sprite(chunk, packed, true), front,
                                x1, y, z0, x0, y, z0, x0, y1, z0, x1, y1, z0);
                    if (voxel(chunk, neighbors, x, y, z + step, grid) == 0)
                        quad(out, LodMaterials.sprite(chunk, packed, true), front,
                                x0, y, z1, x1, y, z1, x1, y1, z1, x0, y1, z1);
                }
        }
    }

    private static boolean fullNeighbor(Map<Long, ChunkLod> neighbors, int x, int z, int y) {
        var chunk = neighbors.get(ChunkPos.asLong(x, z));
        return chunk != null && chunk.volume() != null && chunk.volume().fullAt(y);
    }

    private static int voxel(ChunkLod chunk, Map<Long, ChunkLod> neighbors, int x, int y, int z, int grid) {
        int dx = Math.floorDiv(x, 16), dz = Math.floorDiv(z, 16);
        ChunkLod target = dx == 0 && dz == 0 ? chunk :
                neighbors.get(ChunkPos.asLong(chunk.chunkX() + dx, chunk.chunkZ() + dz));
        if (target == null) return 0;
        x = Math.floorMod(x, 16); z = Math.floorMod(z, 16);
        if (target.volume() != null) return target.volume().sample(x, y, z, grid);
        return target.occupied(x, y, z) ? 1 : 0;
    }

    private static void appendLayers(BufferBuilder out, ChunkLod chunk, int ox, int oz,
                                     Map<Long, ChunkLod> neighbors) {
        for (int z = 0; z < 16; z++) for (int x = 0; x < 16; x++) {
            int[] spans = chunk.layers(x, z);
            if (spans == null) continue;
            int x0 = ox + x, x1 = x0 + 1, z0 = oz + z, z1 = z0 + 1;
            for (int i = 0; i < spans.length; i += 3) {
                int packed = spans[i + 2], color = packed & 0xFFFFFF;
                int side = shade(color, 72), front = shade(color, 82);
                var topSprite = LodMaterials.sprite(chunk, packed, false);
                var sideSprite = LodMaterials.sprite(chunk, packed, true);
                for (int y = spans[i]; y <= spans[i + 1]; y++) {
                    if (!chunk.occupied(x, y + 1, z))
                        quad(out, topSprite, color, x0, y + 1, z0, x0, y + 1, z1, x1, y + 1, z1, x1, y + 1, z0);
                    if (!chunk.occupied(x, y - 1, z))
                        quad(out, topSprite, side, x0, y, z1, x0, y, z0, x1, y, z0, x1, y, z1);
                    if (!occupied(chunk, neighbors, x - 1, y, z))
                        quad(out, sideSprite, side, x0, y, z0, x0, y, z1, x0, y + 1, z1, x0, y + 1, z0);
                    if (!occupied(chunk, neighbors, x + 1, y, z))
                        quad(out, sideSprite, side, x1, y, z1, x1, y, z0, x1, y + 1, z0, x1, y + 1, z1);
                    if (!occupied(chunk, neighbors, x, y, z - 1))
                        quad(out, sideSprite, front, x1, y, z0, x0, y, z0, x0, y + 1, z0, x1, y + 1, z0);
                    if (!occupied(chunk, neighbors, x, y, z + 1))
                        quad(out, sideSprite, front, x0, y, z1, x1, y, z1, x1, y + 1, z1, x0, y + 1, z1);
                }
            }
        }
    }

    private static boolean occupied(ChunkLod chunk, Map<Long, ChunkLod> neighbors, int x, int y, int z) {
        int cx = chunk.chunkX() + Math.floorDiv(x, 16), cz = chunk.chunkZ() + Math.floorDiv(z, 16);
        var target = cx == chunk.chunkX() && cz == chunk.chunkZ() ? chunk : neighbors.get(ChunkPos.asLong(cx, cz));
        return target != null && target.occupied(Math.floorMod(x, 16), y, Math.floorMod(z, 16));
    }

    // Lit la cellule voisine dans la tuile pour éviter les faces cachées entre chunks.
    private static int edgeHeight(Map<Long, ChunkLod> neighbors, int cx, int cz,
                                  int x, int z, int grid, int fallback) {
        var chunk = neighbors.get(ChunkPos.asLong(cx, cz));
        if (chunk == null) return fallback;
        int span = ChunkLod.GRID / grid, sum = 0;
        for (int dz = 0; dz < span; dz++) for (int dx = 0; dx < span; dx++)
            sum += chunk.surfaceHeight(x * span + dx, z * span + dz);
        return Math.round((float) sum / (span * span)) + 1;
    }

    // Les UV restent à l'intérieur du sprite pour éviter les pixels des voisins dans l'atlas.
    private static void quad(BufferBuilder out, TextureAtlasSprite sprite, int color,
                             int ax, int ay, int az, int bx, int by, int bz,
                             int cx, int cy, int cz, int dx, int dy, int dz) {
        float u0 = sprite.getU0(), u1 = sprite.getU1(), v0 = sprite.getV0(), v1 = sprite.getV1();
        int r = (color >> 16) & 255, g = (color >> 8) & 255, b = color & 255;
        out.addVertex(ax, ay, az).setUv(u0, v1).setColor(r, g, b, 255);
        out.addVertex(bx, by, bz).setUv(u1, v1).setColor(r, g, b, 255);
        out.addVertex(cx, cy, cz).setUv(u1, v0).setColor(r, g, b, 255);
        out.addVertex(dx, dy, dz).setUv(u0, v0).setColor(r, g, b, 255);
    }

    private static int shade(int c, int percent) {
        return (((c >> 16) & 255) * percent / 100 << 16)
                | (((c >> 8) & 255) * percent / 100 << 8) | ((c & 255) * percent / 100);
    }
}
