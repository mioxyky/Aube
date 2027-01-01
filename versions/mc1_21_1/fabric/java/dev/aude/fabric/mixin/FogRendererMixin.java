package dev.aude.fabric.mixin;

import com.mojang.blaze3d.systems.RenderSystem;
import dev.aude.lod.FogPolicy;
import net.minecraft.client.Camera;
import net.minecraft.client.renderer.FogRenderer;
import net.minecraft.client.renderer.FogRenderer.FogMode;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Retire le brouillard de distance du terrain lorsque le LOD est actif. */
@Mixin(FogRenderer.class)
public abstract class FogRendererMixin {
    @Inject(method = "setupFog", at = @At("RETURN"))
    private static void aude$extendTerrainFog(Camera camera, FogMode mode, float distance,
                                               boolean thickFog, float partialTick, CallbackInfo ci) {
        if (!thickFog && FogPolicy.extend(camera, mode, camera.getFluidInCamera(), RenderSystem.getShaderFogEnd()))
            RenderSystem.setShaderFogEnd(FogPolicy.FAR);
    }
}