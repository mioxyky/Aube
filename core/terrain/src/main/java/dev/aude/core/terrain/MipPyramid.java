package dev.aude.core.terrain;

/** Construit les niveaux de détail d'une section voxel sans dépendance Minecraft. */
public final class MipPyramid {
    private MipPyramid() {}

    /** Résultat immuable par convention : chaque niveau est un tableau indépendant. */
    public record Result(byte[][] levels, boolean full) {}

    /**
     * Réduit une section 16³. L'identifiant zéro est vide; les autres identifiants
     * sont agrégés par majorité, avec au moins quatre voxels occupés sur huit.
     */
    public static Result build(byte[] blocks) {
        if (blocks.length == 1) {
            byte[][] mip = new byte[5][];
            for (int i = 0; i < mip.length; i++) mip[i] = new byte[] { blocks[0] };
            return new Result(mip, blocks[0] != 0);
        }
        if (blocks.length != 4096) {
            throw new IllegalArgumentException("Une section doit contenir 4096 voxels");
        }
        boolean full = true;
        boolean uniform = true;
        for (int i = 0; i < blocks.length; i++) {
            if (blocks[i] == 0) full = false;
            if (i > 0 && blocks[i] != blocks[0]) uniform = false;
        }
        byte[][] mip = new byte[5][];
        if (uniform) {
            for (int i = 0; i < mip.length; i++) mip[i] = new byte[] { blocks[0] };
            return new Result(mip, full);
        }

        mip[0] = blocks;
        for (int level = 1, size = 8; level <= 4; level++, size >>= 1) {
            byte[] previous = mip[level - 1];
            byte[] next = new byte[size * size * size];
            int width = size * 2;
            int[] counts = new int[256];
            int[] touched = new int[8];
            for (int y = 0; y < size; y++) {
                for (int z = 0; z < size; z++) {
                    for (int x = 0; x < size; x++) {
                        int count = 0, solid = 0, best = 0, bestCount = 0;
                        for (int dy = 0; dy < 2; dy++) {
                            for (int dz = 0; dz < 2; dz++) {
                                for (int dx = 0; dx < 2; dx++) {
                                    int id = previous[(((y * 2 + dy) * width + z * 2 + dz) * width + x * 2 + dx)] & 255;
                                    if (id == 0) continue;
                                    solid++;
                                    if (counts[id]++ == 0) touched[count++] = id;
                                    if (counts[id] > bestCount) { best = id; bestCount = counts[id]; }
                                }
                            }
                        }
                        next[(y * size + z) * size + x] = (byte) (solid >= 4 ? best : 0);
                        for (int i = 0; i < count; i++) counts[touched[i]] = 0;
                    }
                }
            }
            mip[level] = next;
        }
        return new Result(mip, full);
    }
}
