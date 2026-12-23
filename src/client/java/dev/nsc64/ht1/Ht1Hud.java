package dev.nsc64.ht1;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.world.entity.Entity;

import java.util.ArrayList;
import java.util.List;

/** Compact combat readout in the corner while the bot is on. */
public final class Ht1Hud {

    private Ht1Hud() {
    }

    public static void render(GuiGraphics g) {
        Ht1Config cfg = Ht1Client.config;
        if (!cfg.hud) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.debugEntries.isOverlayVisible()) {
            return;
        }
        List<String> lines = new ArrayList<>();
        Entity target = PvpBot.getTarget();
        if (!cfg.enabled) {
            lines.add("\u00a78[HT1] off  \u00a77(G toggle, O menu)");
        } else if (target == null) {
            lines.add("\u00a7a[HT1] on \u00a77- " + PvpBot.getStateLine());
        } else {
            String hp = target instanceof net.minecraft.world.entity.LivingEntity le
                    ? String.format(" %.0f\u2764", le.getHealth()) : "";
            lines.add("\u00a7a[HT1] \u00a7f" + target.getName().getString() + hp
                    + String.format(" \u00a77%.1fm", PvpBot.getLastDistance()));
            String shield = PvpBot.isBlocking() ? " \u00a7bshield" : "";
            lines.add(String.format("\u00a77combo \u00a7f%d \u00a77cd \u00a7f%d%%%s \u00a77%s",
                    PvpBot.getCombo(), (int) (PvpBot.getLastCooldown() * 100),
                    shield, PvpBot.getStateLine()));
        }
        int x = cfg.hudX;
        int y = cfg.hudY;
        for (String line : lines) {
            g.drawString(mc.font, line, x + 1, y + 1, 0x66000000, false);
            g.drawString(mc.font, line, x, y, 0xFFFFFF, true);
            y += 10;
        }
    }
}
