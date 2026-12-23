package dev.nsc64.ht1;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;

/**
 * Right-aligned combat panel with the keystrokes block directly below it:
 * <pre>
 *  HT1  FIGHTING
 *  Steve          14.0 HP
 *  [##########------]
 *  2.9m  cd[#####-]76%
 *  opp 4t  combo 3
 *      [W]
 *   [A][S][D]  [L][R]
 *   [ JUMP ][ SPR ]
 * </pre>
 */
public final class Ht1Hud {

    private static final int PAD = 4;
    private static final int LINE = 10;
    private static final int PANEL_W = 150;
    private static final int KEY = 13;
    private static final int GAP = 2;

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

        String title;
        int accent;
        String targetLine = null;
        String hpText = null;
        float hpFrac = -1;
        String midLine = null;
        float cdFrac = -1;
        String cdText = null;
        String bottomLine = null;

        Entity target = PvpBot.getTarget();
        if (!cfg.enabled) {
            title = "OFF";
            accent = 0xFF777777;
            bottomLine = "G toggle   O menu";
        } else if (target != null) {
            boolean retreat = PvpBot.isFleeing();
            boolean defensive = PvpBot.isDefensive();
            title = retreat ? "RETREAT" : defensive ? "DEFENSIVE" : "FIGHTING";
            accent = retreat ? 0xFFFF5555 : defensive ? 0xFFFFAA55 : 0xFF55FF55;
            targetLine = target.getName().getString();
            if (target instanceof LivingEntity le) {
                hpFrac = Math.max(0, Math.min(1, le.getHealth() / le.getMaxHealth()));
                hpText = String.format("%.1f HP", le.getHealth());
            }
            cdFrac = Math.max(0, Math.min(1, PvpBot.getLastCooldown()));
            cdText = (int) (PvpBot.getLastCooldown() * 100) + "%";
            midLine = String.format("%.1fm", PvpBot.getLastDistance());
            int opp = PvpBot.opponentReadyIn();
            StringBuilder b = new StringBuilder();
            b.append("opp ").append(opp == 0 ? "READY" : opp + "t");
            if (PvpBot.getCombo() > 0) {
                b.append("  combo ").append(PvpBot.getCombo());
            }
            if (PvpBot.canHitNow()) {
                b.append("  HIT!");
            }
            String reads = PvpBot.getReadLabel();
            if (!reads.isEmpty()) {
                b.append("  read:").append(reads);
            }
            if (PvpBot.isOpponentAimingAtUs()) {
                b.append("  aimed");
            }
            int ourPing = PvpBot.getOurPing();
            int theirPing = PvpBot.getTargetPing();
            if (ourPing >= 0) {
                b.append("  ping ").append(ourPing);
                if (theirPing >= 0) {
                    b.append("/").append(theirPing);
                }
            }
            bottomLine = b.toString();
        } else {
            title = "ON";
            accent = 0xFFAAAAAA;
            bottomLine = PvpBot.isConsuming() ? "healing" : PvpBot.getStateLine();
        }

        int lines = 1
                + (targetLine != null ? 1 : 0)
                + (hpFrac >= 0 ? 1 : 0)
                + (midLine != null ? 1 : 0)
                + (bottomLine != null ? 1 : 0);
        int h = PAD * 2 + lines * LINE;
        int sw = mc.getWindow().getGuiScaledWidth();
        int x = cfg.hudRight ? sw - PANEL_W - cfg.hudX : cfg.hudX;
        int y = cfg.hudY;

        g.fill(x, y, x + PANEL_W, y + h, 0x99101010);
        g.fill(x, y, x + 2, y + h, accent);
        g.fill(x, y, x + PANEL_W, y + 1, 0x33FFFFFF);

        int tx = x + PAD + 2;
        int ty = y + PAD;

        g.drawString(mc.font, "HT1", tx, ty, 0xFFFFFFFF, true);
        g.drawString(mc.font, title, tx + 20, ty, accent, true);
        String tier = "tier " + cfg.tier.name();
        g.drawString(mc.font, tier, x + PANEL_W - PAD - mc.font.width(tier), ty, 0xFF888888, true);
        ty += LINE;

        if (targetLine != null) {
            String name = targetLine.length() > 18 ? targetLine.substring(0, 17) + "." : targetLine;
            g.drawString(mc.font, name, tx, ty, 0xFFFFFFFF, true);
            if (hpText != null) {
                g.drawString(mc.font, hpText, x + PANEL_W - PAD - mc.font.width(hpText), ty, 0xFFFFAA55, true);
            }
            ty += LINE;
        }
        if (hpFrac >= 0) {
            bar(g, tx, ty + 2, PANEL_W - PAD * 2 - 2, 3, hpFrac, hpFrac > 0.5f ? 0xFF66CC44 : hpFrac > 0.25f ? 0xFFCCAA33 : 0xFFCC3333);
            ty += LINE;
        }
        if (midLine != null) {
            g.drawString(mc.font, midLine, tx, ty, 0xFFAAAAAA, true);
            if (cdFrac >= 0) {
                String cdLabel = "cd";
                int bx = tx + mc.font.width(midLine) + 6;
                g.drawString(mc.font, cdLabel, bx, ty, 0xFFAAAAAA, true);
                bx += mc.font.width(cdLabel) + 2;
                int barW = x + PANEL_W - PAD - mc.font.width(cdText) - 2 - bx;
                bar(g, bx, ty + 3, Math.max(0, barW), 3, cdFrac, 0xFFFFCC33);
                g.drawString(mc.font, cdText, x + PANEL_W - PAD - mc.font.width(cdText), ty, 0xFFAAAAAA, true);
            }
            ty += LINE;
        }
        if (bottomLine != null) {
            g.drawString(mc.font, bottomLine, tx, ty, 0xFFCCCCCC, true);
        }

        // keystrokes: right column, directly below the panel
        keystrokes(g, mc, cfg, x + PANEL_W, y + h + 4);
    }

    private static void bar(GuiGraphics g, int x, int y, int w, int h, float frac, int color) {
        g.fill(x, y, x + w, y + h, 0x66000000);
        g.fill(x, y, x + Math.round(w * frac), y + h, color);
    }

    // ---------------- brainrot keystrokes ----------------

    private static void keystrokes(GuiGraphics g, Minecraft mc, Ht1Config cfg, int right, int top) {
        if (!cfg.keystrokes) {
            return;
        }
        PvpBot.Inputs in = PvpBot.getCurrentInputs();
        int step = KEY + GAP;
        int blockW = KEY * 3 + GAP * 2;
        int x = cfg.hudRight ? right - blockW : 4;
        int y = top;

        key(g, mc, x + step, y, KEY, "W", in != null && in.forward);
        key(g, mc, x, y + step, KEY, "A", in != null && in.left);
        key(g, mc, x + step, y + step, KEY, "S", in != null && in.backward);
        key(g, mc, x + 2 * step, y + step, KEY, "D", in != null && in.right);
        key(g, mc, x + 3 * step + 4, y, KEY, "L", PvpBot.isLeftClickDown(), 0xCCFF5555);
        key(g, mc, x + 3 * step + 4, y + step, KEY, "R", PvpBot.isRightClickDown(), 0xCC5555FF);
        key(g, mc, x, y + 2 * step, blockW, "JUMP", in != null && in.jump);
        key(g, mc, x, y + 3 * step, blockW / 2, "SPR", in != null && in.sprint);
        key(g, mc, x + blockW / 2 + GAP, y + 3 * step, blockW / 2 - GAP, "SNK", in != null && in.shift);
    }

    private static void key(GuiGraphics g, Minecraft mc, int x, int y, int w, String label, boolean down) {
        key(g, mc, x, y, w, label, down, 0xCC55FF55);
    }

    private static void key(GuiGraphics g, Minecraft mc, int x, int y, int w, String label, boolean down, int accent) {
        g.fill(x, y, x + w, y + KEY, down ? accent : 0x99000000);
        int color = down ? 0xFF000000 : 0xFFAAAAAA;
        int tx = x + (w - mc.font.width(label)) / 2;
        int ty = y + (KEY - 8) / 2 + 1;
        g.drawString(mc.font, label, tx, ty, color, false);
    }
}
