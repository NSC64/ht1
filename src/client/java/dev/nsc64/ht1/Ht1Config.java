package dev.nsc64.ht1;

import net.fabricmc.loader.api.FabricLoader;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;

/**
 * All tunables for the bot, persisted to config/ht1.properties.
 * Every field is both a runtime knob (config screen) and a saved setting.
 */
public final class Ht1Config {

    // master
    public boolean enabled = false;
    public Tier tier = Tier.HT1;
    public boolean hud = true;
    public int hudX = 4;
    public int hudY = 4;
    public boolean hudRight = true;
    public boolean keystrokes = true;

    // targets
    public boolean targetPlayers = true;
    public boolean targetMobs = false;
    public double targetRange = 10.0;
    public double attackRange = 3.0;

    // aim / human
    public boolean humanize = true;
    public double aimSpeed = 32.0;      // max degrees per tick
    public double aimAccuracy = 0.85;   // 0..1, 1 = dead center of hitbox
    public double prediction = 0.6;     // 0..1 lead of the target's velocity

    // sword pvp techniques
    public boolean crit = true;
    public boolean combo = true;
    public boolean strafe = true;
    public boolean wTap = true;
    public boolean jumpReset = true;
    public boolean breakShields = true;
    public boolean debugHitboxes = false;
    /**
     * Deliberate imperfection: a small hesitation on some swings, slightly
     * slower turns and reactions. Keeps all techniques, just looks human.
     */
    public boolean stealth = true;

    // sustain
    public boolean autoWeapon = true;
    public boolean autoTotem = true;
    public boolean heal = true;
    public boolean pregap = true;
    public double healAt = 14.0;
    public double fleeAt = 6.0;
    public boolean fleeFromMobs = false;

    private static final String[] KEYS = {
            // name, type handled by reflection below
    };

    // ---------- persistence ----------

    private static Path path() {
        return FabricLoader.getInstance().getConfigDir().resolve("ht1.properties");
    }

    public static Ht1Config load() {
        Ht1Config c = new Ht1Config();
        Path p = path();
        if (!Files.exists(p)) {
            return c;
        }
        Properties props = new Properties();
        try (InputStream in = Files.newInputStream(p)) {
            props.load(in);
            // one-time migrations of tuning defaults
            if (!props.containsKey("cfgVersion")) {
                c.targetRange = 10.0;
                c.prediction = 0.6;
            }
            if (!"3".equals(props.getProperty("cfgVersion"))) {
                // v3: aim speed slowed to human levels (was 28/55)
                c.aimSpeed = 32.0;
            }
            c.enabled = bool(props, "enabled", c.enabled);
            c.tier = Tier.byName(props.getProperty("tier", c.tier.name()));
            c.hud = bool(props, "hud", c.hud);
            c.hudX = intVal(props, "hudX", c.hudX);
            c.hudY = intVal(props, "hudY", c.hudY);
            c.hudRight = bool(props, "hudRight", c.hudRight);
            c.keystrokes = bool(props, "keystrokes", c.keystrokes);
            c.targetPlayers = bool(props, "targetPlayers", c.targetPlayers);
            c.targetMobs = bool(props, "targetMobs", c.targetMobs);
            c.targetRange = dbl(props, "targetRange", c.targetRange);
            c.attackRange = dbl(props, "attackRange", c.attackRange);
            c.humanize = bool(props, "humanize", c.humanize);
            c.aimSpeed = dbl(props, "aimSpeed", c.aimSpeed);
            c.aimAccuracy = dbl(props, "aimAccuracy", c.aimAccuracy);
            c.prediction = dbl(props, "prediction", c.prediction);
            c.crit = bool(props, "crit", c.crit);
            c.combo = bool(props, "combo", c.combo);
            c.strafe = bool(props, "strafe", c.strafe);
            c.wTap = bool(props, "wTap", c.wTap);
            c.jumpReset = bool(props, "jumpReset", c.jumpReset);
            c.debugHitboxes = bool(props, "debugHitboxes", c.debugHitboxes);
            c.stealth = bool(props, "stealth", c.stealth);
            c.breakShields = bool(props, "breakShields", c.breakShields);
            c.autoWeapon = bool(props, "autoWeapon", c.autoWeapon);
            c.autoTotem = bool(props, "autoTotem", c.autoTotem);
            c.heal = bool(props, "heal", c.heal);
            c.pregap = bool(props, "pregap", c.pregap);
            c.healAt = dbl(props, "healAt", c.healAt);
            c.fleeAt = dbl(props, "fleeAt", c.fleeAt);
            c.fleeFromMobs = bool(props, "fleeFromMobs", c.fleeFromMobs);
        } catch (IOException e) {
            Ht1Client.LOGGER.warn("[ht1] could not read config: {}", e.toString());
        }
        return c;
    }

    public void save() {
        Properties props = new Properties();
        props.setProperty("cfgVersion", "3");
        props.setProperty("enabled", String.valueOf(enabled));
        props.setProperty("tier", tier.name());
        props.setProperty("hud", String.valueOf(hud));
        props.setProperty("hudX", String.valueOf(hudX));
        props.setProperty("hudY", String.valueOf(hudY));
        props.setProperty("hudRight", String.valueOf(hudRight));
        props.setProperty("keystrokes", String.valueOf(keystrokes));
        props.setProperty("targetPlayers", String.valueOf(targetPlayers));
        props.setProperty("targetMobs", String.valueOf(targetMobs));
        props.setProperty("targetRange", String.valueOf(targetRange));
        props.setProperty("attackRange", String.valueOf(attackRange));
        props.setProperty("humanize", String.valueOf(humanize));
        props.setProperty("aimSpeed", String.valueOf(aimSpeed));
        props.setProperty("aimAccuracy", String.valueOf(aimAccuracy));
        props.setProperty("prediction", String.valueOf(prediction));
        props.setProperty("crit", String.valueOf(crit));
        props.setProperty("combo", String.valueOf(combo));
        props.setProperty("strafe", String.valueOf(strafe));
        props.setProperty("wTap", String.valueOf(wTap));
        props.setProperty("jumpReset", String.valueOf(jumpReset));
        props.setProperty("debugHitboxes", String.valueOf(debugHitboxes));
        props.setProperty("stealth", String.valueOf(stealth));
        props.setProperty("breakShields", String.valueOf(breakShields));
        props.setProperty("autoWeapon", String.valueOf(autoWeapon));
        props.setProperty("autoTotem", String.valueOf(autoTotem));
        props.setProperty("heal", String.valueOf(heal));
        props.setProperty("pregap", String.valueOf(pregap));
        props.setProperty("healAt", String.valueOf(healAt));
        props.setProperty("fleeAt", String.valueOf(fleeAt));
        props.setProperty("fleeFromMobs", String.valueOf(fleeFromMobs));
        try {
            Files.createDirectories(path().getParent());
            try (OutputStream out = Files.newOutputStream(path())) {
                props.store(out, "HT1 PvP Bot settings");
            }
        } catch (IOException e) {
            Ht1Client.LOGGER.warn("[ht1] could not save config: {}", e.toString());
        }
    }

    private static boolean bool(Properties p, String k, boolean def) {
        String v = p.getProperty(k);
        return v == null ? def : Boolean.parseBoolean(v);
    }

    private static int intVal(Properties p, String k, int def) {
        try {
            String v = p.getProperty(k);
            return v == null ? def : Integer.parseInt(v);
        } catch (NumberFormatException e) {
            return def;
        }
    }

    private static double dbl(Properties p, String k, double def) {
        try {
            String v = p.getProperty(k);
            return v == null ? def : Double.parseDouble(v);
        } catch (NumberFormatException e) {
            return def;
        }
    }
}
