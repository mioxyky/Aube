package dev.aude.lod;

import java.io.DataInput;
import java.io.DataOutput;
import java.io.IOException;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.util.zip.DeflaterOutputStream;
import java.util.zip.InflaterInputStream;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.PalettedContainer;

/** Sections de 16³ voxels, avec cinq résolutions de 16³ à 1³. */
final class VoxelVolume {
    record Snapshot(int minSection, PalettedContainer<BlockState>[] sections, Map<BlockState, Integer> colors) {}

    private static final class Section {
        final int y;
        final int[] palette;
        final byte[][] mip;
        final boolean full;
        Section(int y, int[] palette, byte[] blocks) {
            this.y = y; this.palette = palette;
            boolean allOccupied = true;
            for (byte block : blocks) if (block == 0) { allOccupied = false; break; }
            full = allOccupied;
            mip = new byte[5][];
            boolean uniform = true;
            for (int i = 1; i < blocks.length; i++) if (blocks[i] != blocks[0]) { uniform = false; break; }
            if (uniform) {
                for (int i = 0; i < mip.length; i++) mip[i] = new byte[] {blocks[0]};
                return;
            }
            mip[0] = blocks;
            for (int level = 1, size = 8; level <= 4; level++, size >>= 1) {
                byte[] prev = mip[level - 1], next = new byte[size * size * size];
                int width = size * 2;
                int[] counts = new int[256], touched = new int[8];
                for (int yy = 0; yy < size; yy++) for (int zz = 0; zz < size; zz++) for (int xx = 0; xx < size; xx++) {
                    int n = 0, solid = 0, best = 0, bestCount = 0;
                    for (int dy = 0; dy < 2; dy++) for (int dz = 0; dz < 2; dz++) for (int dx = 0; dx < 2; dx++) {
                        int id = prev[(((yy * 2 + dy) * width + zz * 2 + dz) * width + xx * 2 + dx)] & 255;
                        if (id == 0) continue;
                        solid++;
                        if (counts[id]++ == 0) touched[n++] = id;
                        if (counts[id] > bestCount) { best = id; bestCount = counts[id]; }
                    }
                    next[(yy * size + zz) * size + xx] = (byte) (solid >= 4 ? best : 0);
                    for (int i = 0; i < n; i++) counts[touched[i]] = 0;
                }
                mip[level] = next;
            }
        }
    }

    private final int minSection;
    private final Section[] sections;
    private final long memoryBytes;
    private VoxelVolume(int minSection, Section[] sections) {
        this.minSection = minSection; this.sections = sections;
        long bytes = 64L + sections.length * 8L;
        for (Section section : sections) if (section != null) {
            bytes += 128L + section.palette.length * 4L;
            for (byte[] mip : section.mip) bytes += 16L + mip.length;
        }
        memoryBytes = bytes;
    }
    long memoryBytes() { return memoryBytes; }

    @SuppressWarnings("unchecked")
    static Snapshot snapshot(ClientLevel level, LevelChunk chunk, LodMaterials.Palette palette) {
        var source = chunk.getSections();
        var copies = (PalettedContainer<BlockState>[]) new PalettedContainer<?>[source.length];
        var colors = new HashMap<BlockState, Integer>();
        int min = Math.floorDiv(level.getMinBuildHeight(), 16);
        var pos = new BlockPos.MutableBlockPos();
        for (int i = 0; i < source.length; i++) {
            if (source[i].hasOnlyAir()) continue;
            copies[i] = source[i].getStates().copy();
            pos.set(chunk.getPos().getMinBlockX() + 8, (min + i) * 16 + 8, chunk.getPos().getMinBlockZ() + 8);
            copies[i].getAll(state -> {
                if (!state.isAir() && !colors.containsKey(state)) colors.put(state, palette.color(level, pos, state));
            });
        }
        return new Snapshot(min, copies, Map.copyOf(colors));
    }

    // Travaille uniquement sur les copies des sections et des couleurs.
    static VoxelVolume build(Snapshot snapshot) {
        Section[] sections = new Section[snapshot.sections.length];
        for (int sy = 0; sy < sections.length; sy++) {
            var source = snapshot.sections[sy];
            if (source == null) continue;
            var states = new ArrayList<BlockState>();
            source.getAll(states::add);
            if (states.size() == 1) {
                var state = states.getFirst();
                if (!state.isAir()) {
                    int color = snapshot.colors.getOrDefault(state, 0x00FFFFFF);
                    sections[sy] = new Section((snapshot.minSection + sy) * 16,
                            new int[] {0, color}, new byte[] {1});
                }
                continue;
            }
            var ids = new HashMap<Integer, Integer>();
            var colors = new ArrayList<Integer>();
            colors.add(0);
            byte[] blocks = new byte[4096];
            for (int y = 0; y < 16; y++) for (int z = 0; z < 16; z++) for (int x = 0; x < 16; x++) {
                var state = source.get(x, y, z);
                if (state.isAir()) continue;
                int color = snapshot.colors.getOrDefault(state, 0x00FFFFFF);
                Integer id = ids.get(color);
                if (id == null) {
                    if (colors.size() >= 256) id = 1;
                    else { id = colors.size(); colors.add(color); ids.put(color, id); }
                }
                blocks[(y * 16 + z) * 16 + x] = id.byteValue();
            }
            int[] palette = colors.stream().mapToInt(Integer::intValue).toArray();
            sections[sy] = new Section((snapshot.minSection + sy) * 16, palette, blocks);
        }
        return new VoxelVolume(snapshot.minSection, sections);
    }

    int sectionCount() { return sections.length; }
    int sectionY(int i) { return (minSection + i) * 16; }
    boolean hasSection(int i) { return sections[i] != null; }
    boolean fullAt(int y) {
        int i = Math.floorDiv(y, 16) - minSection;
        return i >= 0 && i < sections.length && sections[i] != null && sections[i].full;
    }
    int minY() {
        for (int i = 0; i < sections.length; i++) if (sections[i] != null) return sectionY(i);
        return minSection * 16;
    }
    int maxY() {
        for (int i = sections.length - 1; i >= 0; i--) if (sections[i] != null) return sectionY(i) + 16;
        return minSection * 16;
    }

    // Les coordonnées X/Z sont locales au chunk, Y est la hauteur du monde.
    int sample(int x, int y, int z, int grid) {
        int sy = Math.floorDiv(y, 16) - minSection;
        if (sy < 0 || sy >= sections.length || sections[sy] == null) return 0;
        var section = sections[sy];
        int level = 4 - Integer.numberOfTrailingZeros(grid);
        int lx = Math.floorMod(x, 16) >> level, ly = Math.floorMod(y, 16) >> level, lz = Math.floorMod(z, 16) >> level;
        byte[] data = section.mip[level];
        int id = data[data.length == 1 ? 0 : (ly * grid + lz) * grid + lx] & 255;
        return section.palette[id];
    }

    void write(DataOutput out) throws IOException {
        var buffer = new ByteArrayOutputStream();
        try (var compressed = new DataOutputStream(new DeflaterOutputStream(buffer))) {
            writeSections(compressed);
        }
        byte[] bytes = buffer.toByteArray();
        out.writeInt(bytes.length); out.write(bytes);
    }

    private void writeSections(DataOutput out) throws IOException {
        out.writeInt(minSection); out.writeInt(sections.length);
        for (Section section : sections) {
            out.writeBoolean(section != null);
            if (section == null) continue;
            out.writeShort(section.palette.length);
            for (int color : section.palette) out.writeInt(color);
            boolean uniform = section.mip[0].length == 1;
            out.writeBoolean(uniform);
            out.write(section.mip[0]);
        }
    }

    static VoxelVolume read(DataInput in) throws IOException {
        int length = in.readInt();
        if (length < 0 || length > 4 * 1024 * 1024) throw new IOException("Volume compressé invalide");
        byte[] bytes = new byte[length]; in.readFully(bytes);
        try (var decoded = new DataInputStream(new InflaterInputStream(new ByteArrayInputStream(bytes)))) {
            return readSections(decoded);
        }
    }

    private static VoxelVolume readSections(DataInput in) throws IOException {
        int min = in.readInt(), count = in.readInt();
        if (min < -256 || min > 256 || count < 0 || count > 512) throw new IOException("Volume LOD invalide");
        Section[] sections = new Section[count];
        for (int i = 0; i < count; i++) {
            if (!in.readBoolean()) continue;
            int size = in.readUnsignedShort();
            if (size < 1 || size > 256) throw new IOException("Palette de section invalide");
            int[] palette = new int[size];
            for (int j = 0; j < size; j++) palette[j] = in.readInt();
            boolean uniform = in.readBoolean();
            byte[] blocks = new byte[uniform ? 1 : 4096]; in.readFully(blocks);
            for (byte block : blocks) if ((block & 255) >= size) throw new IOException("Voxel invalide");
            sections[i] = new Section((min + i) * 16, palette, blocks);
        }
        return new VoxelVolume(min, sections);
    }
}
