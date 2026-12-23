package dev.nsc64.ht1;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;

/**
 * Combat panel, anchored to the top-right corner by default:
 * <pre>
 *  HT1  FIGHT                    |
 *  Steve                 14.0 HP |
 *  [############------]          |
 *  2.9m            cd [######--] |
 *  combo 3   shield   eating     |
 * </pre>
 */
public final class Ht1Hud {

    private static final int PAD = 4;
    private static final int LINE = 10;
    private static final int PANEL_W = 152;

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

        // ---- collect the lines ----
        String title;
        int accent;
        String targetLine = null;
        float hpFrac = -1;
        String hpText = null;
        String distLine = null;
        float cdFrac = -1;
        String cdText = null;
        String statusLine = null;

        Entity target = PvpBot.getTarget();
        if (!cfg.enabled) {
            title = "OFF";
            accent = 0xFF666666;
            statusLine = "G toggle   O menu";
        } else if (target != null) {
            boolean fleeing = PvpBot.isFleeing();
            boolean defensive = PvpBot.isDefensive();
            title = fleeing ? "RETREAT" : defensive ? "DEFENSIVE" : "FIGHTING";
            accent = fleeing ? 0xFFFF5555 : defensive ? 0xFFFFAA55 : 0xFF55FF55;
            targetLine = target.getName().getString();
            if (target instanceof LivingEntity le) {
                hpFrac = Math.max(0, Math.min(1, le.getHealth() / le.getMaxHealth()));
                hpText = String.format("%.1f HP", le.getHealth());
            }
            distLine = String.format("%.1fm", PvpBot.getLastDistance());
            cdFrac = Math.max(0, Math.min(1, PvpBot.getLastCooldown()));
            cdText = (int) (PvpBot.getLastCooldown() * 100) + "%";
            StringBuilder st = new StringBuilder();
            if (PvpBot.getCombo() > 0) {
                st.append("combo ").append(PvpBot.getCombo()).append("  ");
            }
            if (PvpBot.isBlocking()) {
                st.append("shield  ");
            }
            if (PvpBot.isConsuming()) {
                st.append("eating  ");
            }
            st.append(PvpBot.getStateLine());
            int opp = PvpBot.opponentReadyIn();
            st.append("   opp ").append(opp == 0 ? "READY" : opp + "t");
            if (PvpBot.canHitNow()) {
                st.append("   HIT!");
            }
            st.append("   [").append(PvpBot.getMoveIndicator()).append("]");
            statusLine = st.toString().trim();
        } else {
            title = "ON";
            accent = 0xFFAAAAAA;
            statusLine = PvpBot.isConsuming() ? "healing" : PvpBot.getStateLine();
        }

        int lines = 1 + (targetLine != null ? 1 : 0) + (hpFrac >= 0 ? 1 : 0)
                + (distLine != null ? 1 : 0) + (statusLine != null ? 1 : 0);
        int w = PANEL_W;
        int h = PAD * 2 + lines * LINE;
        int sw = mc.getWindow().getGuiScaledWidth();
        int x = cfg.hudRight ? sw - w - cfg.hudX : cfg.hudX;
        int y = cfg.hudY;

        // ---- panel ----
        g.fill(x, y, x + w, y + h, 0x99101010);
        g.fill(x, y, x + 2, y + h, accent);
        g.fill(x, y, x + w, y + 1, 0x55FFFFFF);

        int tx = x + PAD + 2;
        int ty = y + PAD;

        g.drawString(mc.font, "HT1", tx, ty, 0xFFFFFFFF, true);
        g.drawString(mc.font, title, tx + 22, ty, accent, true);
        ty += LINE;

        if (targetLine != null) {
            String name = targetLine.length() > 20 ? targetLine.substring(0, 19) + "." : targetLine;
            g.drawString(mc.font, name, tx, ty, 0xFFFFFFFF, true);
            if (hpText != null) {
                g.drawString(mc.font, hpText, x + w - PAD - mc.font.width(hpText), ty, 0xFFFFAA55, true);
            }
            ty += LINE;
        }
        if (hpFrac >= 0) {
            bar(g, tx, ty + 2, w - PAD * 2 - 2, 4, hpFrac, 0xFFCC3333);
            ty += LINE;
        }
        if (distLine != null) {
            g.drawString(mc.font, distLine, tx, ty, 0xFFAAAAAA, true);
            if (cdFrac >= 0) {
                String label = "cd ";
                int bw = w - PAD * 2 - 2 - mc.font.width(distLine) - 8 - mc.font.width(label) - mc.font.width(cdText) - 2;
                int bx = tx + mc.font.width(distLine) + 8;
                g.drawString(mc.font, label, bx, ty, 0xFFAAAAAA, true);
                bx += mc.font.width(label);
                bar(g, bx, ty + 3, Math.max(0, bw), 4, cdFrac, 0xFFFFCC33);
                g.drawString(mc.font, cdText, bx + Math.max(0, bw) + 2, ty, 0xFFAAAAAA, true);
            }
            ty += LINE;
        }
        if (statusLine != null) {
            g.drawString(mc.font, statusLine, tx, ty, 0xFFCCCCCC, true);
        }
    }

    private static void bar(GuiGraphics g, int x, int y, int w, int h, float frac, int color) {
        g.fill(x, y, x + w, y + h, 0x66000000);
        g.fill(x, y, x + Math.round(w * frac), y + h, color);
    }
}
