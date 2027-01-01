package dev.aude.lod;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import java.io.DataInput;
import java.io.DataOutput;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/** Matériaux de surface et sprites du pack de ressources actif. */
final class LodMaterials {
    private static final String[] TOP = {
        "white_concrete", "grass_block_top", "oak_leaves", "water_still",
        "sand", "red_sand", "stone", "deepslate", "dirt", "snow", "oak_log_top",
        "cobblestone", "gravel"
    };
    private static final String[] SIDE = {
        "white_concrete", "grass_block_side", "oak_leaves", "water_still",
        "sand", "red_sand", "stone", "deepslate", "dirt", "snow", "oak_log",
        "cobblestone", "gravel"
    };
    private static volatile TextureAtlas atlas;
    private static volatile ConcurrentHashMap<ResourceLocation, TextureAtlasSprite> sprites = new ConcurrentHashMap<>();
    // Utilisé uniquement lors de la capture sur le thread client.
    private static final HashMap<BlockState, Optional<Material>> MODELS = new HashMap<>();
    private static TextureAtlasSprite[] tops, sides;

    private LodMaterials() {}

    record Material(ResourceLocation top, ResourceLocation side, int tint) {}

    /** Palette locale au chunk, dérivée des modèles de blocs du pack actif. */
    static final class Palette {
        private final ArrayList<Material> entries = new ArrayList<>();
        private HashMap<BlockState, Integer> ids = new HashMap<>();
        private final RandomSource random = RandomSource.create(42);

        int color(ClientLevel level, BlockPos pos, BlockState state) {
            if (state.is(Blocks.WATER)) return pack(state,
                    net.minecraft.client.renderer.BiomeColors.getAverageWaterColor(level, pos));
            int id = ids.computeIfAbsent(state, this::register);
            if (id < TOP.length) {
                int tint = Minecraft.getInstance().getBlockColors().getColor(state, level, pos, 0);
                return pack(state, tint == -1 ? state.getMapColor(level, pos).col : tint);
            }
            Material material = entries.get(id - TOP.length);
            int tint = material.tint < 0 ? 0xFFFFFF :
                    Minecraft.getInstance().getBlockColors().getColor(state, level, pos, material.tint);
            return (id << 24) | (tint == -1 ? 0xFFFFFF : tint & 0xFFFFFF);
        }

        private int register(BlockState state) {
            if (entries.size() + TOP.length >= 255) return 0;
            var found = MODELS.computeIfAbsent(state, s -> {
                try { return Optional.ofNullable(modelMaterial(s)); }
                catch (RuntimeException error) { return Optional.empty(); }
            });
            if (found.isEmpty()) return 0;
            entries.add(found.get());
            return TOP.length + entries.size() - 1;
        }

        private Material modelMaterial(BlockState state) {
            BakedModel model = Minecraft.getInstance().getBlockRenderer().getBlockModel(state);
            random.setSeed(42);
            var top = model.getQuads(state, Direction.UP, random);
            random.setSeed(42);
            var side = model.getQuads(state, Direction.NORTH, random);
            if (top.isEmpty() || side.isEmpty()) return null;
            var upper = top.getFirst();
            var lateral = side.getFirst();
            return new Material(upper.getSprite().contents().name(),
                    lateral.getSprite().contents().name(), upper.getTintIndex());
        }

        void finish() { ids = null; }

        Material get(int id) {
            int index = id - TOP.length;
            return index >= 0 && index < entries.size() ? entries.get(index) : null;
        }

        void write(DataOutput out) throws IOException {
            out.writeByte(entries.size());
            for (Material m : entries) {
                out.writeUTF(m.top.toString()); out.writeUTF(m.side.toString()); out.writeInt(m.tint);
            }
        }

        void read(DataInput in) throws IOException {
            int count = in.readUnsignedByte();
            if (count > 255 - TOP.length) throw new IOException("Palette LOD invalide");
            for (int i = 0; i < count; i++) {
                try {
                    entries.add(new Material(ResourceLocation.parse(in.readUTF()),
                            ResourceLocation.parse(in.readUTF()), in.readInt()));
                } catch (RuntimeException e) { throw new IOException("Sprite LOD invalide", e); }
            }
        }
    }

    static int pack(BlockState state, int color) {
        int id = state.is(Blocks.GRASS_BLOCK) ? 1 :
                state.is(BlockTags.LEAVES) ? 2 :
                state.is(Blocks.WATER) ? 3 :
                state.is(Blocks.SAND) ? 4 :
                state.is(Blocks.RED_SAND) ? 5 :
                state.is(Blocks.STONE) ? 6 :
                state.is(Blocks.DEEPSLATE) ? 7 :
                state.is(Blocks.DIRT) ? 8 :
                state.is(Blocks.SNOW_BLOCK) ? 9 :
                state.is(BlockTags.LOGS) ? 10 :
                state.is(Blocks.COBBLESTONE) ? 11 :
                state.is(Blocks.GRAVEL) ? 12 : 0;
        // Les textures non teintées contiennent déjà leur couleur.
        int tint = id >= 4 ? 0xFFFFFF : color & 0xFFFFFF;
        return (id << 24) | tint;
    }

    static int id(int packed) {
        int id = packed >>> 24;
        return id < TOP.length ? id : 0;
    }

    // Un changement de pack invalide aussi les coordonnées UV des maillages.
    static boolean refresh() {
        var current = Minecraft.getInstance().getModelManager().getAtlas(TextureAtlas.LOCATION_BLOCKS);
        if (current == atlas) return false;
        var top = new TextureAtlasSprite[TOP.length];
        var side = new TextureAtlasSprite[SIDE.length];
        for (int i = 0; i < TOP.length; i++) {
            top[i] = current.getSprite(ResourceLocation.withDefaultNamespace("block/" + TOP[i]));
            side[i] = current.getSprite(ResourceLocation.withDefaultNamespace("block/" + SIDE[i]));
        }
        MODELS.clear();
        tops = top; sides = side; sprites = new ConcurrentHashMap<>(); atlas = current;
        return true;
    }

    static TextureAtlasSprite sprite(ChunkLod chunk, int packed, boolean side) {
        int raw = packed >>> 24;
        Material material = chunk.material(raw);
        if (material == null) return (side ? sides : tops)[id(packed)];
        var currentAtlas = atlas;
        var cache = sprites;
        return cache.computeIfAbsent(side ? material.side : material.top, currentAtlas::getSprite);
    }
}
