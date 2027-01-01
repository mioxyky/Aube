package dev.aude.neoforge;

import dev.aude.Aude;
import dev.aude.lod.AudeOptionsScreen;
import dev.aude.lod.ClientLodCache;
import dev.aude.lod.LodRenderer;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.level.chunk.LevelChunk;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.event.level.ChunkEvent;
import org.lwjgl.glfw.GLFW;

/** Événements du client qui alimentent et dessinent les LOD. */
@EventBusSubscriber(modid = Aude.MOD_ID, value = Dist.CLIENT)
public final class ClientEvents {
    public static final KeyMapping OPTIONS = new KeyMapping(
            "key.aude.options", InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_F8, "key.categories.aude");

    private ClientEvents() {}

    @SubscribeEvent
    public static void onChunkLoad(ChunkEvent.Load event) {
        if (event.getLevel() instanceof ClientLevel level && event.getChunk() instanceof LevelChunk chunk) {
            ClientLodCache.capture(level, chunk);
        }
    }

    @SubscribeEvent
    public static void onRender(RenderLevelStageEvent event) {
        if (event.getStage() == RenderLevelStageEvent.Stage.AFTER_ENTITIES) {
            LodRenderer.render(event.getModelViewMatrix(), event.getProjectionMatrix(), event.getCamera(), event.getFrustum());
        }
    }

    @SubscribeEvent
    public static void onTick(ClientTickEvent.Post event) {
        var client = Minecraft.getInstance();
        if (client.level != null) ClientLodCache.tick(client.level);
        while (OPTIONS.consumeClick()) client.setScreen(new AudeOptionsScreen(client.screen));
    }

    @SubscribeEvent
    public static void onDisconnect(ClientPlayerNetworkEvent.LoggingOut event) {
        ClientLodCache.clear();
    }

    @SubscribeEvent
    public static void onFog(net.neoforged.neoforge.client.event.ViewportEvent.RenderFog event) {
        if (dev.aude.lod.FogPolicy.extend(event.getCamera(), event.getMode(), event.getType(), event.getFarPlaneDistance())) {
            event.setFarPlaneDistance(dev.aude.lod.FogPolicy.FAR);
            event.setCanceled(true);
        }
    }
}