package dev.aude.lod;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.Heightmap;

/** Résumé d'un chunk en 4 × 4 cellules pour les futurs niveaux de détail. */
public final class ChunkLod {
    private static final int GRID_SIZE = 4;
    private static final int CELL_SIZE = 16 / GRID_SIZE;
    private final int chunkX;
    private final int chunkZ;
    private final int[] minHeight = new int[GRID_SIZE * GRID_SIZE];
    private final int[] maxHeight = new int[GRID_SIZE * GRID_SIZE];
    private final int[] surfaceBlock = new int[GRID_SIZE * GRID_SIZE];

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
                int representative = 0;
                for (int dz = 0; dz < CELL_SIZE; dz++) {
                    for (int dx = 0; dx < CELL_SIZE; dx++) {
                        int x = cellX * CELL_SIZE + dx;
                        int z = cellZ * CELL_SIZE + dz;
                        int y = chunk.getHeight(Heightmap.Types.WORLD_SURFACE, x, z);
                        min = Math.min(min, y);
                        if (y > max) {
                            max = y;
                            blockPos.set(pos.getMinBlockX() + x,
                                    Math.max(level.getMinBuildHeight(), y), pos.getMinBlockZ() + z);
                            representative = Block.getId(chunk.getBlockState(blockPos));
                        }
                    }
                }
                int index = cellZ * GRID_SIZE + cellX;
                result.minHeight[index] = min;
                result.maxHeight[index] = max;
                result.surfaceBlock[index] = representative;
            }
        }
        return result;
    }

    public int chunkX() { return chunkX; }
    public int chunkZ() { return chunkZ; }
    public int minHeight(int x, int z) { return minHeight[index(x, z)]; }
    public int maxHeight(int x, int z) { return maxHeight[index(x, z)]; }
    public int surfaceBlock(int x, int z) { return surfaceBlock[index(x, z)]; }

    private static int index(int x, int z) {
        if (x < 0 || x >= GRID_SIZE || z < 0 || z >= GRID_SIZE) {
            throw new IndexOutOfBoundsException("Cellule LOD hors limites");
        }
        return z * GRID_SIZE + x;
    }
}
