package dev.aude.lod;

import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.FogRenderer.FogMode;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.material.FogType;

/** Étend uniquement le brouillard de terrain ordinaire lorsque le LOD est actif. */
public final class FogPolicy {
    public static final float FAR = 1_000_000f;
    private FogPolicy() {}

    public static boolean extend(Camera camera, FogMode mode, FogType type, float far) {
        if (mode != FogMode.FOG_TERRAIN || type != FogType.NONE || far <= 10
                || Minecraft.getInstance().level == null || !AudeOptions.enabled()) return false;
        if (camera.getEntity() instanceof LivingEntity living
                && (living.hasEffect(MobEffects.BLINDNESS) || living.hasEffect(MobEffects.DARKNESS))) return false;
        return true;
    }
}