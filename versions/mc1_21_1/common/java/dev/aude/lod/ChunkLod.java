package dev.aude.lod;

import java.io.DataInput;
import java.io.DataOutput;
import java.io.IOException;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.BiomeColors;
import net.minecraft.core.BlockPos;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;

/** Surface d'un chunk, échantillonnée à l'échelle du bloc pour conserver les arbres. */
public final class ChunkLod {
    static final int GRID = 16;
    static final int CELLS = GRID * GRID;
    private final int chunkX, chunkZ;
    private final int[] minHeight = new int[CELLS];
    private final int[] maxHeight = new int[CELLS];
    private final int[] surfaceHeight = new int[CELLS];
    private final int[] surfaceColor = new int[CELLS];
    // Chaque triplet décrit une couche au-dessus du terrain, de bas en haut inclus.
    private final int[][] layers = new int[CELLS][];
    private LodMaterials.Palette palette = new LodMaterials.Palette();
    private VoxelVolume volume;
    private VoxelVolume.Snapshot snapshot;
    private AABB bounds;
    private int[] sections;

    private ChunkLod(int x, int z) { chunkX = x; chunkZ = z; }

    public static ChunkLod capture(ClientLevel level, LevelChunk chunk, boolean volumetric) {
        var pos = chunk.getPos();
        var result = new ChunkLod(pos.x, pos.z);
        var block = new BlockPos.MutableBlockPos();
        for (int z = 0; z < GRID; z++) for (int x = 0; x < GRID; x++) {
            int y = Math.max(level.getMinBuildHeight(), chunk.getHeight(Heightmap.Types.WORLD_SURFACE, x, z));
            block.set(pos.getMinBlockX() + x, y, pos.getMinBlockZ() + z);
            var state = chunk.getBlockState(block);
            while (y > level.getMinBuildHeight() && state.isAir()) {
                block.setY(--y);
                state = chunk.getBlockState(block);
            }
            int i = z * GRID + x;
            // Conserve séparément les îlots, arbres et surplombs au-dessus du sol.
            int surface = y, solidRun = 0, base = y;
            int bottomLimit = Math.max(level.getMinBuildHeight(), y - 64);
            for (int scan = y; scan >= bottomLimit; scan--) {
                block.setY(scan);
                var test = chunk.getBlockState(block);
                boolean ground = !test.isAir() && !test.is(BlockTags.LEAVES) && !test.is(BlockTags.LOGS);
                solidRun = ground ? solidRun + 1 : 0;
                if (solidRun == 8 || (scan == level.getMinBuildHeight() && ground)) {
                    base = scan + solidRun - 1;
                    break;
                }
            }
            if (base < surface) {
                var spans = new java.util.ArrayList<Integer>();
                int start = -1, previous = 0;
                for (int scan = base + 1; scan <= surface + 1; scan++) {
                    block.setY(scan);
                    var layer = scan <= surface ? chunk.getBlockState(block) : null;
                    boolean empty = layer == null || layer.isAir();
                    int packed = empty ? 0 : result.palette.color(level, block, layer);
                    if (start >= 0 && (empty || packed != previous)) {
                        spans.add(start); spans.add(scan - 1); spans.add(previous); start = -1;
                    }
                    if (!empty && start < 0) { start = scan; previous = packed; }
                }
                if (!spans.isEmpty()) result.layers[i] = spans.stream().mapToInt(Integer::intValue).toArray();
                y = base;
                block.setY(y);
                state = chunk.getBlockState(block);
            }
            block.setY(y);
            result.minHeight[i] = result.maxHeight[i] = result.surfaceHeight[i] = y;
            result.surfaceColor[i] = result.palette.color(level, block, state);
        }
        if (volumetric) result.snapshot = VoxelVolume.snapshot(level, chunk, result.palette);
        result.palette.finish();
        return result;
    }

    VoxelVolume.Snapshot takeSnapshot() {
        var result = snapshot; snapshot = null; return result;
    }

    VoxelVolume volume() { return volume; }

    // Publie un nouveau chunk immuable afin d'invalider uniquement ses maillages voisins.
    ChunkLod withVolume(VoxelVolume data) {
        var copy = new ChunkLod(chunkX, chunkZ);
        System.arraycopy(minHeight, 0, copy.minHeight, 0, CELLS);
        System.arraycopy(maxHeight, 0, copy.maxHeight, 0, CELLS);
        System.arraycopy(surfaceHeight, 0, copy.surfaceHeight, 0, CELLS);
        System.arraycopy(surfaceColor, 0, copy.surfaceColor, 0, CELLS);
        System.arraycopy(layers, 0, copy.layers, 0, CELLS);
        copy.palette = palette; copy.volume = data;
        return copy;
    }

    void writeVolume(DataOutput out) throws IOException {
        out.writeBoolean(volume != null);
        if (volume != null) volume.write(out);
    }

    void readVolume(DataInput in) throws IOException {
        if (in.readBoolean()) volume = VoxelVolume.read(in);
    }

    LodMaterials.Material material(int id) { return palette.get(id); }
    void writePalette(DataOutput out) throws IOException { palette.write(out); }
    void readPalette(DataInput in) throws IOException { palette.read(in); }

    int[] layers(int x, int z) { return layers[z * GRID + x]; }

    boolean occupied(int x, int y, int z) {
        if (y <= surfaceHeight(x, z)) return true;
        int[] spans = layers(x, z);
        if (spans != null) for (int i = 0; i < spans.length; i += 3)
            if (y >= spans[i] && y <= spans[i + 1]) return true;
        return false;
    }

    void writeLayers(DataOutput out) throws IOException {
        int count = 0;
        for (int[] spans : layers) if (spans != null) count++;
        out.writeShort(count);
        for (int i = 0; i < CELLS; i++) {
            int[] spans = layers[i];
            if (spans == null) continue;
            out.writeShort(i); out.writeShort(spans.length);
            for (int value : spans) out.writeInt(value);
        }
    }

    void readLayers(DataInput in) throws IOException {
        int count = in.readUnsignedShort();
        if (count > CELLS) throw new IOException("Nombre de colonnes invalide");
        for (int n = 0; n < count; n++) {
            int i = in.readUnsignedShort(), length = in.readUnsignedShort();
            if (i >= CELLS) throw new IOException("Colonne LOD invalide");
            if (length < 0 || length > 195 || length % 3 != 0) throw new IOException("Couches LOD invalides");
            if (length == 0) continue;
            int[] spans = new int[length];
            for (int j = 0; j < length; j++) spans[j] = in.readInt();
            layers[i] = spans;
        }
    }

    private static int blend(int color, int target, int percent) {
        int r = (((color >> 16) & 255) * (100 - percent) + ((target >> 16) & 255) * percent) / 100;
        int g = (((color >> 8) & 255) * (100 - percent) + ((target >> 8) & 255) * percent) / 100;
        int b = ((color & 255) * (100 - percent) + (target & 255) * percent) / 100;
        return (r << 16) | (g << 8) | b;
    }
    public int chunkX() { return chunkX; }
    public int chunkZ() { return chunkZ; }
    int surfaceHeight(int x, int z) { return surfaceHeight[z * GRID + x]; }
    int surfaceColor(int x, int z) { return surfaceColor[z * GRID + x]; }

    int[] surfaceSections() {
        if (sections == null) {
            var found = new java.util.TreeSet<Integer>();
            for (int height : surfaceHeight) found.add(Math.floorDiv(height, 16));
            for (int[] spans : layers) if (spans != null)
                for (int i = 0; i < spans.length; i += 3)
                    for (int section = Math.floorDiv(spans[i], 16); section <= Math.floorDiv(spans[i + 1], 16); section++)
                        found.add(section);
            sections = found.stream().mapToInt(Integer::intValue).toArray();
        }
        return sections;
    }
    AABB bounds() {
        if (bounds == null) {
            int low = Integer.MAX_VALUE, high = Integer.MIN_VALUE;
            for (int i = 0; i < CELLS; i++) {
                low = Math.min(low, minHeight[i]); high = Math.max(high, maxHeight[i]);
                int[] spans = layers[i];
                if (spans != null) for (int j = 0; j < spans.length; j += 3)
                    high = Math.max(high, spans[j + 1]);
            }
            int x = chunkX * 16, z = chunkZ * 16;
            bounds = new AABB(x, volume == null ? low - 32 : Math.min(low - 32, volume.minY()), z,
                    x + 16, volume == null ? high + 2 : Math.max(high + 2, volume.maxY()), z + 16);
        }
        return bounds;
    }

    void write(DataOutput out) throws IOException {
        for (int i = 0; i < CELLS; i++) {
            out.writeInt(minHeight[i]); out.writeInt(maxHeight[i]);
            out.writeInt(surfaceHeight[i]); out.writeInt(surfaceColor[i]);
        }
    }

    // Les anciens résumés sont étendus sans inventer de détails absents du cache.
    static ChunkLod readLegacy(int x, int z, DataInput in) throws IOException {
        var lod = new ChunkLod(x, z);
        readGrid(lod, in, 4, false);
        return lod;
    }

    static ChunkLod readV3(int x, int z, DataInput in) throws IOException {
        var lod = new ChunkLod(x, z);
        readGrid(lod, in, 8, true);
        return lod;
    }

    static ChunkLod read(int x, int z, DataInput in) throws IOException {
        var lod = new ChunkLod(x, z);
        readGrid(lod, in, GRID, true);
        return lod;
    }

    private static void readGrid(ChunkLod lod, DataInput in, int grid, boolean hasSurface) throws IOException {
        int scale = GRID / grid;
        for (int z = 0; z < grid; z++) for (int x = 0; x < grid; x++) {
            int min = in.readInt(), max = in.readInt();
            int height = hasSurface ? in.readInt() : min + (max - min) / 2;
            int color = in.readInt();
            if (min < -4096 || max > 4096 || height < min || height > max)
                throw new IOException("Hauteur LOD invalide");
            for (int dz = 0; dz < scale; dz++) for (int dx = 0; dx < scale; dx++) {
                int i = (z * scale + dz) * GRID + x * scale + dx;
                lod.minHeight[i] = min; lod.maxHeight[i] = max;
                lod.surfaceHeight[i] = height; lod.surfaceColor[i] = color;
            }
        }
    }
}
