package dev.aude.lod;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/** Petit menu client des réglages LOD. Accessible avec F8. */
public final class AudeOptionsScreen extends Screen {
    private final Screen parent;

    public AudeOptionsScreen(Screen parent) {
        super(Component.literal("Aude · Rendu LOD"));
        this.parent = parent;
    }

    private Component enabledLabel() { return Component.literal("Rendu LOD : " + (AudeOptions.enabled() ? "activé" : "désactivé")); }
    private Component distanceLabel() { return Component.literal("Distance LOD : " + AudeOptions.distance() + " chunks"); }
    private Component qualityLabel() { return Component.literal("Qualité : " + switch (AudeOptions.quality()) {
        case 1 -> "faible"; case 2 -> "équilibrée"; default -> "élevée";
    }); }

    @Override
    protected void init() {
        int x = width / 2 - 110;
        int y = height / 4;
        addRenderableWidget(Button.builder(enabledLabel(), b -> { AudeOptions.toggle(); b.setMessage(enabledLabel()); })
                .bounds(x, y, 220, 20).build());
        addRenderableWidget(Button.builder(distanceLabel(), b -> { AudeOptions.nextDistance(); b.setMessage(distanceLabel()); })
                .bounds(x, y + 24, 220, 20).build());
        addRenderableWidget(Button.builder(qualityLabel(), b -> { AudeOptions.nextQuality(); b.setMessage(qualityLabel()); })
                .bounds(x, y + 48, 220, 20).build());
        addRenderableWidget(Button.builder(Component.literal("Retour"), b -> onClose())
                .bounds(x, y + 84, 220, 20).build());
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float delta) {
        renderBackground(graphics, mouseX, mouseY, delta);
        graphics.drawCenteredString(font, title, width / 2, height / 4 - 24, 0xFFFFFF);
        super.render(graphics, mouseX, mouseY, delta);
    }

    @Override
    public void onClose() { if (minecraft != null) minecraft.setScreen(parent); }
}
