package dev.aude.fabric.mixin;

import dev.aude.lod.ClientLodCache;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientChunkCache;
import net.minecraft.world.level.chunk.LevelChunk;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Observe les chunks reçus par le client Fabric. */
@Mixin(ClientChunkCache.class)
public abstract class ClientChunkCacheMixin {
    @Inject(method = "replaceWithPacketData", at = @At("RETURN"))
    private void aude$capture(CallbackInfoReturnable<LevelChunk> callback) {
        var level = Minecraft.getInstance().level;
        var chunk = callback.getReturnValue();
        if (level != null && chunk != null) {
            ClientLodCache.capture(level, chunk);
        }
    }
}
