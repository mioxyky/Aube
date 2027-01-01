package dev.aude.forge;

import dev.aude.Aude;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RegisterKeyMappingsEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** Enregistre le raccourci sur le bus de chargement Forge. */
@Mod.EventBusSubscriber(modid = Aude.MOD_ID, value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.MOD)
public final class ClientKeys {
    private ClientKeys() {}
    @SubscribeEvent
    public static void register(RegisterKeyMappingsEvent event) { event.register(ClientChunkEvents.OPTIONS); }
}
