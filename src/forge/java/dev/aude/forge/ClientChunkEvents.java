package dev.aude.forge;

import dev.aude.Aude;
import dev.aude.lod.ClientLodCache;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.level.ChunkEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** Forge signale les chargements de chunks sur son bus d'événements. */
@Mod.EventBusSubscriber(modid = Aude.MOD_ID, value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class ClientChunkEvents {
    private ClientChunkEvents() {}

    @SubscribeEvent
    public static void onChunkLoad(ChunkEvent.Load event) {
        // Ignorer le serveur intégré pour ne capturer que les données du client.
        if (event.getLevel() instanceof ClientLevel level && event.getChunk() instanceof LevelChunk chunk) {
            ClientLodCache.capture(level, chunk);
        }
    }
}
