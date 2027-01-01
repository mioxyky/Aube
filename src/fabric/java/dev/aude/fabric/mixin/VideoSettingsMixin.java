package dev.aude.fabric.mixin;

import dev.aude.lod.AudeOptionsScreen;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.VideoSettingsScreen;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Ajoute l'accès à Aude aux paramètres vidéo classiques. */
@Mixin(VideoSettingsScreen.class)
public abstract class VideoSettingsMixin extends Screen {
    protected VideoSettingsMixin(Component title) { super(title); }

    @Inject(method = "init", at = @At("TAIL"))
    private void aude$button(CallbackInfo ci) {
        addRenderableWidget(Button.builder(Component.literal("Aude"), b -> {
            if (minecraft != null) minecraft.setScreen(new AudeOptionsScreen(this));
        }).bounds(width - 76, 6, 70, 20).build());
    }
}
