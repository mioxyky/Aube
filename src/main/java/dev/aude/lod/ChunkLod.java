package dev.aude.lod;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.tags.BlockTags;
import java.io.DataInput;
import java.io.DataOutput;
import java.io.IOException;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;

/** Résumé d'un chunk en 4 × 4 cellules pour les futurs niveaux de détail. */
public final class ChunkLod {
    private static final int GRID_SIZE = 4;
    private static final int CELL_SIZE = 16 / GRID_SIZE;
    private final int chunkX;
    private final int chunkZ;
    private final int[] minHeight = new int[GRID_SIZE * GRID_SIZE];
    private final int[] maxHeight = new int[GRID_SIZE * GRID_SIZE];
    private final int[] surfaceColor = new int[GRID_SIZE * GRID_SIZE];
    private AABB bounds;

    private ChunkLod(int chunkX, int chunkZ) {
        this.chunkX = chunkX;
        this.chunkZ = chunkZ;
    }

    public static ChunkLod capture(ClientLevel level, LevelChunk chunk) {
        var pos = chunk.getPos();
        var result = new ChunkLod(pos.x, pos.z);
        var blockPos = new BlockPos.MutableBlockPos();

        // Chaque cellule résume 16 colonnes de terrain.
        for (int cellZ = 0; cellZ < GRID_SIZE; cellZ++) {
            for (int cellX = 0; cellX < GRID_SIZE; cellX++) {
                int min = Integer.MAX_VALUE;
                int max = Integer.MIN_VALUE;
                int topX = 0;
                int topZ = 0;
                for (int dz = 0; dz < CELL_SIZE; dz++) {
                    for (int dx = 0; dx < CELL_SIZE; dx++) {
                        int x = cellX * CELL_SIZE + dx;
                        int z = cellZ * CELL_SIZE + dz;
                        int y = chunk.getHeight(Heightmap.Types.WORLD_SURFACE, x, z);
                        // Les cimes et les troncs ne doivent pas devenir des plateaux flottants.
                        blockPos.set(pos.getMinBlockX() + x, y, pos.getMinBlockZ() + z);
                        var state = chunk.getBlockState(blockPos);
                        while (y > level.getMinBuildHeight()
                                && (state.is(BlockTags.LEAVES) || state.is(BlockTags.LOGS) || state.isAir())) {
                            blockPos.setY(--y);
                            state = chunk.getBlockState(blockPos);
                        }
                        min = Math.min(min, y);
                        if (y > max) {
                            max = y;
                            topX = x;
                            topZ = z;
                        }
                    }
                }
                int index = cellZ * GRID_SIZE + cellX;
                result.minHeight[index] = min;
                result.maxHeight[index] = max;
                blockPos.set(pos.getMinBlockX() + topX, Math.max(level.getMinBuildHeight(), max),
                        pos.getMinBlockZ() + topZ);
                var state = chunk.getBlockState(blockPos);
                int tint = Minecraft.getInstance().getBlockColors().getColor(state, level, blockPos, 0);
                result.surfaceColor[index] = tint == -1 ? state.getMapColor(level, blockPos).col : tint;
            }
        }
        return result;
    }

    public int chunkX() { return chunkX; }
    public int chunkZ() { return chunkZ; }
    public int minHeight(int x, int z) { return minHeight[index(x, z)]; }
    public int maxHeight(int x, int z) { return maxHeight[index(x, z)]; }
    public int surfaceColor(int x, int z) { return surfaceColor[index(x, z)]; }

    AABB bounds() {
        if (bounds == null) {
            int low = Integer.MAX_VALUE, high = Integer.MIN_VALUE;
            for (int i = 0; i < GRID_SIZE * GRID_SIZE; i++) {
                low = Math.min(low, minHeight[i]);
                high = Math.max(high, maxHeight[i]);
            }
            int x = chunkX * 16, z = chunkZ * 16;
            bounds = new AABB(x, low - 8, z, x + 16, high + 2, z + 16);
        }
        return bounds;
    }

    // Le format disque conserve uniquement des nombres stables entre deux sessions.
    void write(DataOutput out) throws IOException {
        for (int i = 0; i < GRID_SIZE * GRID_SIZE; i++) {
            out.writeInt(minHeight[i]);
            out.writeInt(maxHeight[i]);
            out.writeInt(surfaceColor[i]);
        }
    }

    static ChunkLod read(int x, int z, DataInput in) throws IOException {
        var lod = new ChunkLod(x, z);
        for (int i = 0; i < GRID_SIZE * GRID_SIZE; i++) {
            lod.minHeight[i] = in.readInt();
            lod.maxHeight[i] = in.readInt();
            lod.surfaceColor[i] = in.readInt();
            if (lod.minHeight[i] > lod.maxHeight[i] || lod.minHeight[i] < -4096 || lod.maxHeight[i] > 4096) {
                throw new IOException("Hauteur LOD invalide");
            }
        }
        return lod;
    }

    private static int index(int x, int z) {
        if (x < 0 || x >= GRID_SIZE || z < 0 || z >= GRID_SIZE) {
            throw new IndexOutOfBoundsException("Cellule LOD hors limites");
        }
        return z * GRID_SIZE + x;
    }
}
