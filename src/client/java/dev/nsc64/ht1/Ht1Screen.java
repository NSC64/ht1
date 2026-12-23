package dev.nsc64.ht1;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/**
 * Tabbed config screen. Every change applies immediately and is saved to
 * config/ht1.properties.
 */
public final class Ht1Screen extends Screen {
    private static final int ROW = 22;
    private static final int ROW_H = 18;
    private static final int COL = 190;
    private static final int GAP = 10;

    private static final String[] TABS = {"Combat", "Aim", "Sustain", "HUD"};

    private final Screen parent;
    private int page;

    public Ht1Screen(Screen parent) {
        super(Component.literal("HT1 PvP Bot"));
        this.parent = parent;
    }

    private Ht1Config cfg() {
        return Ht1Client.config;
    }

    private void save() {
        cfg().save();
    }

    @Override
    protected void init() {
        Ht1Config c = cfg();
        int left = this.width / 2 - COL - GAP / 2;
        int right = this.width / 2 + GAP / 2;
        int top = 56;

        int tabW = 90;
        for (int i = 0; i < TABS.length; i++) {
            final int t = i;
            Button b = Button.builder(
                    Component.literal(page == i ? "[" + TABS[i] + "]" : TABS[i]),
                    btn -> {
                        page = t;
                        rebuildWidgets();
                    }).bounds(this.width / 2 - (TABS.length * (tabW + 2)) / 2 + i * (tabW + 2), 30, tabW, 18).build();
            if (page == i) {
                b.active = false;
            }
            addRenderableWidget(b);
        }

        int y = top;
        switch (page) {
            case 0:
                toggle(left, y, "Bot enabled", c.enabled, v -> c.enabled = v); y += ROW;
                toggle(left, y, "Target players", c.targetPlayers, v -> c.targetPlayers = v); y += ROW;
                toggle(left, y, "Target mobs", c.targetMobs, v -> c.targetMobs = v); y += ROW;
                toggle(left, y, "Crit jump attacks", c.crit, v -> c.crit = v); y += ROW;
                toggle(left, y, "Strafe", c.strafe, v -> c.strafe = v); y += ROW;
                toggle(left, y, "W-tap", c.wTap, v -> c.wTap = v); y += ROW;
                toggle(left, y, "Jump reset", c.jumpReset, v -> c.jumpReset = v);

                y = top;
                        toggle(right, y, "Shield counter (backstab)", c.breakShields, v -> c.breakShields = v); y += ROW;
                toggle(right, y, "Combo discipline", c.combo, v -> c.combo = v); y += ROW;
                toggle(right, y, "Humanize", c.humanize, v -> c.humanize = v); y += ROW;
                toggle(right, y, "Flee from mobs too", c.fleeFromMobs, v -> c.fleeFromMobs = v); y += ROW;
                toggle(right, y, "Auto weapon", c.autoWeapon, v -> c.autoWeapon = v); y += ROW;
                toggle(right, y, "Auto totem", c.autoTotem, v -> c.autoTotem = v); y += ROW;
                toggle(right, y, "Stealth (look human)", c.stealth, v -> c.stealth = v); y += ROW;
                tierRow(right, y);
                break;
            case 1:
                slider(left, y, "Attack range", 2.0, 6.0, c.attackRange, v -> c.attackRange = v); y += ROW;
                slider(left, y, "Target range", 3.0, 16.0, c.targetRange, v -> c.targetRange = v); y += ROW;
                slider(left, y, "Aim speed (deg/tick)", 5.0, 90.0, c.aimSpeed, v -> c.aimSpeed = v);
                slider(right, y - 2 * ROW, "Aim accuracy", 0.0, 1.0, c.aimAccuracy, v -> c.aimAccuracy = v); y -= ROW;
                slider(right, y, "Prediction", 0.0, 1.0, c.prediction, v -> c.prediction = v);
                break;
            case 2:
                toggle(left, y, "Heal (eat / potion)", c.heal, v -> c.heal = v); y += ROW;
                toggle(left, y, "Pre-gap vs players", c.pregap, v -> c.pregap = v); y += ROW;
                slider(left, y, "Heal at HP", 2.0, 20.0, c.healAt, v -> c.healAt = v); y += ROW;
                slider(left, y, "Flee at HP", 1.0, 16.0, c.fleeAt, v -> c.fleeAt = v);
                break;
            default:
                toggle(left, y, "HUD", c.hud, v -> c.hud = v); y += ROW;
                toggle(left, y, "HUD on the right", c.hudRight, v -> c.hudRight = v); y += ROW;
                toggle(left, y, "Keystrokes overlay", c.keystrokes, v -> c.keystrokes = v); y += ROW;
                toggle(left, y, "Hitboxes + gaze (F3+B)", c.debugHitboxes, v -> c.debugHitboxes = v);
                slider(right, top, "HUD X", 0.0, 200.0, c.hudX, v -> c.hudX = (int) v); y += ROW;
                slider(right, top + ROW, "HUD Y", 0.0, 120.0, c.hudY, v -> c.hudY = (int) v);
                break;
        }

        addRenderableWidget(Button.builder(Component.literal("Done"), b -> onClose())
                .bounds(this.width / 2 - 100, this.height - 30, 98, 20).build());
        addRenderableWidget(Button.builder(Component.literal("Defaults"), b -> {
            Ht1Config d = new Ht1Config();
            d.enabled = cfg().enabled;
            Ht1Client.config = d;
            save();
            rebuildWidgets();
        }).bounds(this.width / 2 + 2, this.height - 30, 98, 20).build());
    }

    private void tierRow(int x, int y) {
        Tier t = cfg().tier;
        addRenderableWidget(Button.builder(Component.literal("<"), b -> {
            Ht1Client.config.tier = t.stronger();
            save();
            rebuildWidgets();
        }).bounds(x, y, 20, ROW_H).build());
        addRenderableWidget(Button.builder(Component.literal("Tier: " + t.name()), b -> {
        }).bounds(x + 24, y, COL - 48, ROW_H).build());
        addRenderableWidget(Button.builder(Component.literal(">"), b -> {
            Ht1Client.config.tier = t.weaker();
            save();
            rebuildWidgets();
        }).bounds(x + COL - 20, y, 20, ROW_H).build());
    }

    private void toggle(int x, int y, String label, boolean value, java.util.function.Consumer<Boolean> setter) {
        addRenderableWidget(Button.builder(
                Component.literal(label + ": " + (value ? "ON" : "OFF")),
                b -> {
                    setter.accept(!value);
                    save();
                    rebuildWidgets();
                }).bounds(x, y, COL, ROW_H).build());
    }

    private void slider(int x, int y, String label, double min, double max, double value,
                        java.util.function.DoubleConsumer setter) {
        addRenderableWidget(new Ht1Slider(x, y, COL, ROW_H,
                Component.literal(label), min, max, value, v -> {
            setter.accept(v);
            save();
        }));
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        super.render(g, mouseX, mouseY, partialTick);
        g.drawCenteredString(this.font, "HT1 PvP Bot  \u00a78\u00b7 G toggle \u00b7 O menu", this.width / 2, 14, 0xFFFFFF);
        g.drawCenteredString(this.font, PvpBot.getStateLine() + "  \u00a78\u00b7 config/ht1.properties",
                this.width / 2, this.height - 46, 0xAAAAAA);
    }

    @Override
    public void onClose() {
        this.minecraft.setScreen(parent);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
