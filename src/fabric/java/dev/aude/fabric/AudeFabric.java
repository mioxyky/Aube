package dev.aude.fabric;

import dev.aude.Aude;
import dev.aude.lod.LodRenderer;
import dev.aude.lod.ClientLodCache;
import dev.aude.lod.AudeOptionsScreen;
import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.minecraft.client.KeyMapping;
import org.lwjgl.glfw.GLFW;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderEvents;
import net.fabricmc.api.ClientModInitializer;

/** Relie le démarrage de Fabric au code commun d'Aude. */
public final class AudeFabric implements ClientModInitializer {
    @Override
    public void onInitializeClient() {
        Aude.initialize();
        // Cet événement permet à Fabric et aux moteurs de rendu comme Sodium de coopérer.
        WorldRenderEvents.AFTER_ENTITIES.register(context ->
                LodRenderer.render(context.positionMatrix(), context.projectionMatrix(), context.camera(), context.frustum()));
        var optionsKey = KeyBindingHelper.registerKeyBinding(new KeyMapping(
                "key.aude.options", InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_F8, "key.categories.aude"));
        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            if (client.level != null) ClientLodCache.tick(client.level);
            while (optionsKey.consumeClick()) client.setScreen(new AudeOptionsScreen(client.screen));
        });
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> ClientLodCache.clear());
    }
}
