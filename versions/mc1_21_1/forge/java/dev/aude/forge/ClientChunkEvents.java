package dev.aude.forge;

import dev.aude.Aude;
import dev.aude.lod.ClientLodCache;
import dev.aude.lod.LodRenderer;
import dev.aude.lod.AudeOptionsScreen;
import net.minecraft.client.Minecraft;
import net.minecraft.client.KeyMapping;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.event.TickEvent;
import org.lwjgl.glfw.GLFW;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.level.ChunkEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** Forge signale les chargements de chunks sur son bus d'événements. */
@Mod.EventBusSubscriber(modid = Aude.MOD_ID, value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class ClientChunkEvents {
    static final KeyMapping OPTIONS = new KeyMapping("key.aude.options", InputConstants.Type.KEYSYM,
            GLFW.GLFW_KEY_F8, "key.categories.aude");
    private ClientChunkEvents() {}

    @SubscribeEvent
    public static void onChunkLoad(ChunkEvent.Load event) {
        // Ignorer le serveur intégré pour ne capturer que les données du client.
        if (event.getLevel() instanceof ClientLevel level && event.getChunk() instanceof LevelChunk chunk) {
            ClientLodCache.capture(level, chunk);
        }
    }

    @SubscribeEvent
    public static void onRender(RenderLevelStageEvent event) {
        if (event.getStage() == RenderLevelStageEvent.Stage.AFTER_SOLID_BLOCKS) {
            LodRenderer.render(event.getPoseStack(), com.mojang.blaze3d.systems.RenderSystem.getProjectionMatrix(),
                    event.getCamera(), event.getFrustum());
        }
    }

    @SubscribeEvent
    public static void onTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        var client = Minecraft.getInstance();
        if (client.level != null) ClientLodCache.tick(client.level);
        while (OPTIONS.consumeClick()) client.setScreen(new AudeOptionsScreen(client.screen));
    }

    @SubscribeEvent
    public static void onDisconnect(ClientPlayerNetworkEvent.LoggingOut event) { ClientLodCache.clear(); }

    @SubscribeEvent
    public static void onFog(net.minecraftforge.client.event.ViewportEvent.RenderFog event) {
        if (dev.aude.lod.FogPolicy.extend(event.getCamera(), event.getMode(), event.getType(), event.getFarPlaneDistance())) {
            event.setFarPlaneDistance(dev.aude.lod.FogPolicy.FAR);
            event.setCanceled(true);
        }
    }
}
