package dev.aude.lod;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexBuffer;
import com.mojang.blaze3d.vertex.VertexFormat;
import java.lang.ref.WeakReference;
import java.util.LinkedHashMap;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.culling.Frustum;

/** Rendu des surfaces LOD. Les maillages sont gardés sur le GPU entre les images. */
public final class LodRenderer {
    private record MeshKey(ChunkLod chunk, int grid) {}
    private static final int MAX_MESHES = 4096;
    private static final LinkedHashMap<MeshKey, VertexBuffer> MESHES = new LinkedHashMap<>(128, 0.75f, true);
    private static WeakReference<Object> world = new WeakReference<>(null);

    private LodRenderer() {}

    public static void render(PoseStack pose, Camera camera, Frustum frustum) {
        var minecraft = Minecraft.getInstance();
        if (pose == null || frustum == null || minecraft.level == null || !AudeOptions.enabled()) return;
        RenderSystem.assertOnRenderThread();
        if (world.get() != minecraft.level) {
            MESHES.values().forEach(VertexBuffer::close);
            MESHES.clear();
            world = new WeakReference<>(minecraft.level);
        }
        var shader = GameRenderer.getPositionColorShader();
        if (shader == null) return;
        var eye = camera.getPosition();
        int cx = (int) Math.floor(eye.x / 16.0);
        int cz = (int) Math.floor(eye.z / 16.0);
        int vanilla = minecraft.options.renderDistance().get();
        int distance = AudeOptions.distance();
        int quality = AudeOptions.quality();
        int uploads = 0;

        // On laisse Minecraft dessiner les chunks proches et on élimine ceux hors portée.
        for (var chunk : ClientLodCache.snapshot()) {
            int dx = chunk.chunkX() - cx;
            int dz = chunk.chunkZ() - cz;
            int ring = Math.max(Math.abs(dx), Math.abs(dz));
            if (ring <= vanilla || ring > distance) continue;
            int x = chunk.chunkX() * 16;
            int z = chunk.chunkZ() * 16;
            if (!frustum.isVisible(chunk.bounds())) continue;
            int grid = ring < 16 * quality ? 4 : ring < 32 * quality ? 2 : 1;
            var key = new MeshKey(chunk, grid);
            var mesh = MESHES.get(key);
            if (mesh == null) {
                // Limiter les envois au GPU évite un gros pic quand beaucoup de chunks arrivent.
                if (uploads >= 8) continue;
                mesh = createMesh(chunk, grid);
                MESHES.put(key, mesh);
                uploads++;
                if (MESHES.size() > MAX_MESHES) {
                    var oldest = MESHES.entrySet().iterator();
                    var entry = oldest.next();
                    entry.getValue().close();
                    oldest.remove();
                }
            }
            pose.pushPose();
            pose.translate(x - eye.x, -eye.y, z - eye.z);
            mesh.bind();
            mesh.drawWithShader(pose.last().pose(), RenderSystem.getProjectionMatrix(), shader);
            pose.popPose();
        }
        VertexBuffer.unbind();
    }

    private static VertexBuffer createMesh(ChunkLod chunk, int grid) {
        var builder = new BufferBuilder(4096);
        builder.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);
        int size = 16 / grid;
        for (int z = 0; z < grid; z++) for (int x = 0; x < grid; x++) {
            int startX = x * 4 / grid;
            int startZ = z * 4 / grid;
            int span = 4 / grid;
            int y = Integer.MIN_VALUE;
            int color = 0;
            int min = Integer.MAX_VALUE;
            // Une cellule lointaine regroupe plusieurs cellules fines.
            for (int j = 0; j < span; j++) for (int i = 0; i < span; i++) {
                int h = chunk.maxHeight(startX + i, startZ + j);
                min = Math.min(min, chunk.minHeight(startX + i, startZ + j));
                if (h > y) { y = h; color = chunk.surfaceColor(startX + i, startZ + j); }
            }
            int x0 = x * size, z0 = z * size, x1 = x0 + size, z1 = z0 + size;
            int top = y + 1;
            // La face supérieure et les petites jupes masquent les espaces entre cellules.
            vertex(builder, x0, top, z0, color); vertex(builder, x0, top, z1, color);
            vertex(builder, x1, top, z1, color); vertex(builder, x1, top, z0, color);
            int bottom = Math.min(min, top - 8);
            int side = shade(color);
            vertex(builder, x0, bottom, z0, side); vertex(builder, x0, bottom, z1, side);
            vertex(builder, x0, top, z1, side); vertex(builder, x0, top, z0, side);
            vertex(builder, x1, bottom, z1, side); vertex(builder, x1, bottom, z0, side);
            vertex(builder, x1, top, z0, side); vertex(builder, x1, top, z1, side);
            vertex(builder, x1, bottom, z0, side); vertex(builder, x0, bottom, z0, side);
            vertex(builder, x0, top, z0, side); vertex(builder, x1, top, z0, side);
            vertex(builder, x0, bottom, z1, side); vertex(builder, x1, bottom, z1, side);
            vertex(builder, x1, top, z1, side); vertex(builder, x0, top, z1, side);
        }
        var buffer = new VertexBuffer(VertexBuffer.Usage.STATIC);
        buffer.bind();
        buffer.upload(builder.end());
        VertexBuffer.unbind();
        return buffer;
    }

    private static void vertex(BufferBuilder out, int x, int y, int z, int color) {
        out.vertex(x, y, z).color((color >> 16) & 255, (color >> 8) & 255, color & 255, 255).endVertex();
    }

    private static int shade(int color) {
        return (((color >> 16) & 255) * 4 / 5 << 16)
                | (((color >> 8) & 255) * 4 / 5 << 8) | ((color & 255) * 4 / 5);
    }
}
