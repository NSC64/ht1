package dev.nsc64.ht1.mixin;

import dev.nsc64.ht1.Ht1Hud;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.GuiGraphics;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Gui.class)
public class GuiMixin {

    @Inject(method = "render", at = @At("TAIL"))
    private void ht1$renderHud(GuiGraphics graphics, DeltaTracker deltaTracker, CallbackInfo ci) {
        try {
            Ht1Hud.render(graphics);
        } catch (Throwable ignored) {
            // never let a HUD bug crash the game
        }
    }
}
