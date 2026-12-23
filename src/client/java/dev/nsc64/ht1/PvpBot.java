package dev.nsc64.ht1;

import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.protocol.game.ServerboundSetCarriedItemPacket;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.Random;

/**
 * Sword-PvP brain. Runs once per client tick (END), decides movement inputs
 * (applied by KeyboardInputMixin), rotation, attacks, shield, heals and
 * totems. All techniques are vanilla mechanics:
 * crit jump-attacks, half-swing timing, combo (wait for landing),
 * W-tap sprint reset, S-tap, jump-reset + hit-select when hit, strafing,
 * axe shield-break with follow-up, pre-gap, totem offhand, outnumbered flee.
 */
public final class PvpBot {

    public static final class Inputs {
        public boolean forward, backward, left, right, jump, shift, sprint;
    }

    private static final Random RNG = new Random();

    private static Inputs current;
    private static Entity target;
    private static int combo;
    private static int critJumpTick = -1;
    private static int sprintOffUntil;
    private static int sTapUntil;
    private static int strafeDir = 1;
    private static int strafeSwitchTick;
    private static int prevHurtTime;
    private static int airborneSince = -1;
    private static int lastAttackTick = -10;
    private static int shieldFollowUpUntil;
    private static int totemForTarget = -1;
    private static boolean targetWasBlocking;
    private static int ourShieldDisabledUntil;
    private static boolean wasBlocking;
    private static float threshold = 0.92f;
    private static int acquireTick;
    private static Vec3 aimPoint;
    private static int aimRefreshTick;

    // healing state
    private static boolean consuming;
    private static int consumeSlot = -1;
    private static int slotBeforeConsume = -1;

    // hud-visible snapshot
    private static String stateLine = "idle";
    private static double lastDistance = 0;
    private static float lastCooldown = 0;
    private static boolean lastBlocking = false;

    private PvpBot() {
    }

    /** Called by the input mixin during the player tick. Null = hands off. */
    public static Inputs desiredInputs() {
        return current;
    }

    public static Entity getTarget() {
        return target;
    }

    public static int getCombo() {
        return combo;
    }

    public static String getStateLine() {
        return stateLine;
    }

    public static double getLastDistance() {
        return lastDistance;
    }

    public static float getLastCooldown() {
        return lastCooldown;
    }

    public static boolean isBlocking() {
        return lastBlocking;
    }

    // ------------------------------------------------------------------

    public static void tick(Minecraft mc) {
        current = null;
        Ht1Config cfg = Ht1Client.config;
        LocalPlayer p = mc.player;
        if (p == null || mc.level == null || mc.gameMode == null || mc.screen != null) {
            resetOnHandoff(p);
            stateLine = "idle";
            return;
        }
        if (!cfg.enabled) {
            resetOnHandoff(p);
            stateLine = "off";
            return;
        }
        if (!p.isAlive()) {
            resetOnHandoff(p);
            stateLine = "dead";
            return;
        }
        current = new Inputs();
        int now = p.tickCount;

        lastCooldown = p.getAttackStrengthScale(0.5f);
        lastBlocking = p.isBlocking();

        // ---- hurt reaction: jump-reset, strafe flip, combo reset ----
        boolean justHit = p.hurtTime > prevHurtTime && p.hurtTime > 0;
        prevHurtTime = p.hurtTime;
        if (justHit) {
            combo = 0;
            strafeDir = -strafeDir;
            strafeSwitchTick = now + 6 + RNG.nextInt(8);
            if (cfg.jumpReset && p.onGround()) {
                current.jump = true;
            }
            if (wasBlocking && !p.isBlocking()) {
                ourShieldDisabledUntil = now + 100; // our shield got axe-disabled
            }
        }
        wasBlocking = p.isBlocking();
        if (now >= strafeSwitchTick) {
            strafeSwitchTick = now + 10 + RNG.nextInt(12);
            if (RNG.nextInt(100) < 35) {
                strafeDir = -strafeDir;
            }
        }

        // ---- target ----
        Entity picked = selectTarget(mc, p);
        if (picked != target) {
            target = picked;
            critJumpTick = -1;
            totemForTarget = -1;
            airborneSince = -1;
            acquireTick = now + (cfg.humanize ? 3 + RNG.nextInt(5) : 0);
            threshold = rollThreshold();
        }
        if (target != null && !target.isAlive()) {
            target = null;
        }

        if (target == null) {
            releaseWeaponBlock(p);
            if (cfg.heal) {
                healTick(mc, p);
            }
            if (consuming) {
                stateLine = "healing";
            } else {
                stateLine = "scanning";
                current = null; // no target: hand movement back to the player
            }
            return;
        }

        lastDistance = Math.sqrt(p.distanceToSqr(target));

        // ---- low health: run away (and heal if possible) ----
        if (p.getHealth() <= cfg.fleeAt) {
            stateLine = "fleeing";
            flee(mc, p);
            return;
        }

        aim(mc, p, target);
        manageWeapon(mc, p, target, now);
        manageTotem(p, target);
        manageShield(mc, p, target, now);
        move(p, target, now);
        attack(mc, p, target, now);
    }

    private static void resetOnHandoff(LocalPlayer p) {
        if (p != null && consuming && slotBeforeConsume >= 0) {
            p.stopUsingItem();
            selectSlot(p, slotBeforeConsume);
        }
        consuming = false;
        consumeSlot = -1;
        slotBeforeConsume = -1;
        target = null;
        combo = 0;
        critJumpTick = -1;
    }

    // ---------------- targeting ----------------

    private static Entity selectTarget(Minecraft mc, LocalPlayer p) {
        Ht1Config cfg = Ht1Client.config;
        double range = cfg.targetRange;
        Entity best = null;
        double bestScore = Double.MAX_VALUE;
        for (Entity e : mc.level.entitiesForRendering()) {
            if (e == null || !e.isAlive() || e == p) {
                continue;
            }
            double d = p.distanceToSqr(e);
            if (d > range * range) {
                continue;
            }
            double score;
            if (e instanceof Player other) {
                if (!cfg.targetPlayers || other.isSpectator() || other.isCreative()
                        || other.isAlliedTo(p) || !p.hasLineOfSight(e)) {
                    continue;
                }
                score = d * 0.5; // prefer players
            } else if (e instanceof Enemy) {
                if (!cfg.targetMobs) {
                    continue;
                }
                score = d;
            } else {
                continue;
            }
            if (score < bestScore) {
                bestScore = score;
                best = e;
            }
        }
        return best;
    }

    // ---------------- movement ----------------

    private static void move(LocalPlayer p, Entity t, int now) {
        Ht1Config cfg = Ht1Client.config;
        double dist = lastDistance;
        boolean sprintOk = now > sprintOffUntil && critJumpTick < 0;

        if (dist > 3.4) {
            current.forward = true;
            current.sprint = sprintOk;
        } else if (dist < 1.7) {
            current.backward = true;
        } else {
            // hold the ideal spacing and circle-strafe around them
            if (dist > 2.8) {
                current.forward = true;
            } else if (dist < 2.3) {
                current.backward = true;
            }
            if (cfg.strafe) {
                current.left = strafeDir > 0;
                current.right = strafeDir < 0;
            }
            current.sprint = false; // sprint-knockback needs fresh sprint, and strafing is precise
        }
        if (p.horizontalCollision && p.onGround()) {
            current.jump = true; // hop over blocks while chasing
        }
        if (t.getY() - p.getY() > 1.0 && p.horizontalCollision) {
            current.jump = true;
        }
    }

    private static void flee(Minecraft mc, LocalPlayer p) {
        Ht1Config cfg = Ht1Client.config;
        Vec3 away = p.position().subtract(target.position());
        double len = Math.sqrt(away.x * away.x + away.z * away.z);
        if (len > 0.001) {
            float yaw = (float) Math.toDegrees(Math.atan2(-away.x / len, away.z / len));
            p.setYRot(yaw);
            p.yRotO = yaw;
        }
        current.forward = true;
        current.sprint = true;
        if (p.horizontalCollision && p.onGround()) {
            current.jump = true;
        }
        if (cfg.heal && lastDistance > 10) {
            healTick(mc, p);
        }
    }

    // ---------------- aim ----------------

    private static void aim(Minecraft mc, LocalPlayer p, Entity t) {
        Ht1Config cfg = Ht1Client.config;
        int now = p.tickCount;
        Vec3 base = t.getBoundingBox().getCenter();
        double lead = Math.min(3.0, lastDistance * 0.12) * cfg.prediction;
        Vec3 predicted = base.add(t.getDeltaMovement().scale(lead));

        double jitter = (1.0 - cfg.aimAccuracy) * (t.getBbWidth() * 0.5);
        if (cfg.humanize && (aimPoint == null || now >= aimRefreshTick)) {
            aimRefreshTick = now + 3 + RNG.nextInt(4);
            aimPoint = new Vec3(
                    predicted.x + (RNG.nextDouble() - 0.5) * jitter,
                    predicted.y + (RNG.nextDouble() - 0.5) * jitter * 0.8,
                    predicted.z + (RNG.nextDouble() - 0.5) * jitter);
        } else if (!cfg.humanize) {
            aimPoint = predicted;
        } else if (aimPoint == null) {
            aimPoint = predicted;
        }

        Vec3 from = p.getEyePosition();
        Vec3 to = aimPoint;
        double dx = to.x - from.x;
        double dy = to.y - from.y;
        double dz = to.z - from.z;
        double horiz = Math.sqrt(dx * dx + dz * dz);
        float wantYaw = (float) Math.toDegrees(Math.atan2(-dx, dz));
        float wantPitch = (float) Math.toDegrees(Math.atan2(-dy, horiz));

        float speed = cfg.humanize ? (float) cfg.aimSpeed : 180f;
        float yaw = approachAngle(p.getYRot(), wantYaw, speed);
        float pitch = approachAngle(p.getXRot(), wantPitch, speed);
        p.setYRot(yaw);
        p.setXRot(pitch);
        p.yRotO = yaw;
        p.xRotO = pitch;
    }

    private static float approachAngle(float current, float want, float maxStep) {
        float diff = net.minecraft.util.Mth.wrapDegrees(want - current);
        if (diff > maxStep) {
            diff = maxStep;
        } else if (diff < -maxStep) {
            diff = -maxStep;
        }
        return current + diff;
    }

    // ---------------- weapons / tools ----------------

    private static int bestHotbarSlot(LocalPlayer p, boolean axe) {
        int best = -1;
        double bestScore = -1;
        for (int i = 0; i < 9; i++) {
            ItemStack s = p.getInventory().getItem(i);
            double score = axe ? axeScore(s) : swordScore(s);
            if (score > bestScore) {
                bestScore = score;
                best = i;
            }
        }
        return best;
    }

    private static void manageWeapon(Minecraft mc, LocalPlayer p, Entity t, int now) {
        Ht1Config cfg = Ht1Client.config;
        if (!cfg.autoWeapon || lastCooldown > 0.25f) {
            return; // switching resets the cooldown: only swap right after a hit
        }
        boolean targetBlocking = t instanceof LivingEntity le && le.isBlocking();
        if (targetWasBlocking && !targetBlocking) {
            shieldFollowUpUntil = now + 40;
        }
        targetWasBlocking = targetBlocking;
        boolean wantAxe = cfg.breakShields && (targetBlocking || now < shieldFollowUpUntil);
        int slot = bestHotbarSlot(p, wantAxe);
        if (slot >= 0 && slot != p.getInventory().getSelectedSlot()) {
            selectSlot(p, slot);
        }
    }

    private static double swordScore(ItemStack s) {
        if (s.isEmpty() || !s.is(ItemTags.SWORDS)) {
            return -1;
        }
        return 10 + materialScore(s);
    }

    private static double axeScore(ItemStack s) {
        if (s.isEmpty() || !s.is(ItemTags.AXES)) {
            return -1;
        }
        return 10 + materialScore(s);
    }

    private static int materialScore(ItemStack s) {
        if (s.is(ItemTags.NETHERITE_TOOL_MATERIALS)) {
            return 5;
        }
        if (s.is(ItemTags.DIAMOND_TOOL_MATERIALS)) {
            return 4;
        }
        if (s.is(ItemTags.IRON_TOOL_MATERIALS)) {
            return 3;
        }
        if (s.is(ItemTags.GOLD_TOOL_MATERIALS)) {
            return 2;
        }
        if (s.is(ItemTags.STONE_TOOL_MATERIALS)) {
            return 1;
        }
        return 0;
    }

    private static void selectSlot(LocalPlayer p, int slot) {
        if (p.getInventory().getSelectedSlot() == slot) {
            return;
        }
        p.getInventory().setSelectedSlot(slot);
        if (Minecraft.getInstance().getConnection() != null) {
            Minecraft.getInstance().getConnection().send(new ServerboundSetCarriedItemPacket(slot));
        }
    }

    private static void manageTotem(LocalPlayer p, Entity t) {
        if (!Ht1Client.config.autoTotem || t == null || totemForTarget == t.getId()) {
            return;
        }
        if (!p.getOffhandItem().isEmpty()) {
            return;
        }
        Inventory inv = p.getInventory();
        for (int i = 0; i < 36; i++) {
            if (inv.getItem(i).is(Items.TOTEM_OF_UNDYING)) {
                int menuSlot = i < 9 ? 36 + i : i;
                Minecraft.getInstance().gameMode.handleInventoryMouseClick(
                        p.inventoryMenu.containerId, menuSlot, 40, ClickType.SWAP, p);
                totemForTarget = t.getId();
                return;
            }
        }
    }

    // ---------------- shield ----------------

    private static void manageShield(Minecraft mc, LocalPlayer p, Entity t, int now) {
        Ht1Config cfg = Ht1Client.config;
        if (!cfg.shield || !p.getOffhandItem().is(Items.SHIELD) || now < ourShieldDisabledUntil) {
            return;
        }
        boolean near = lastDistance < 3.6;
        boolean wantBlock = near && lastCooldown < 0.55f && critJumpTick < 0;
        if (wantBlock && !p.isBlocking()) {
            mc.gameMode.useItem(p, InteractionHand.OFF_HAND);
        } else if (!wantBlock && p.isBlocking()) {
            p.stopUsingItem();
        }
    }

    private static void releaseWeaponBlock(LocalPlayer p) {
        if (p.isBlocking()) {
            p.stopUsingItem();
        }
    }

    // ---------------- attack ----------------

    private static float rollThreshold() {
        if (!Ht1Client.config.humanize) {
            return 0.95f;
        }
        return 0.86f + RNG.nextFloat() * 0.12f;
    }

    private static void attack(Minecraft mc, LocalPlayer p, Entity t, int now) {
        Ht1Config cfg = Ht1Client.config;
        float cd = p.getAttackStrengthScale(0.5f);
        boolean facing = isFacing(p, t);
        boolean inReach = eyeDistance(p, t) <= cfg.attackRange;
        boolean reacting = now < acquireTick;

        if (t instanceof LivingEntity le && !le.onGround()) {
            if (airborneSince < 0) {
                airborneSince = now;
            }
        } else {
            airborneSince = -1;
        }

        // crit jump
        if (cfg.crit && critJumpTick < 0 && p.onGround() && cd > 0.7f && lastDistance < 3.8 && !reacting) {
            critJumpTick = now;
            current.jump = true;
            stateLine = "crit jump";
            return;
        }
        boolean falling = !p.onGround() && p.getDeltaMovement().y < -0.02;
        boolean critReady = critJumpTick >= 0 && falling;
        if (critJumpTick >= 0 && now - critJumpTick > 25) {
            critJumpTick = -1;
        }

        // combo discipline: let a launched opponent land first
        boolean comboHold = cfg.combo && airborneSince >= 0 && now - airborneSince < 15 && !critReady;

        boolean critArmed = critJumpTick >= 0;
        boolean critSatisfied = !critArmed || critReady || now - critJumpTick > 12;

        if (!reacting && cd >= threshold && facing && inReach && !comboHold && critSatisfied) {
            mc.gameMode.attack(p, t);
            p.swing(InteractionHand.MAIN_HAND);
            combo++;
            lastAttackTick = now;
            boolean wasCrit = critReady;
            critJumpTick = -1;
            if (!wasCrit && cfg.wTap) {
                sprintOffUntil = now + 3;
                sTapUntil = now + 2;
            }
            threshold = rollThreshold();
            aimRefreshTick = 0;
            stateLine = wasCrit ? "crit hit!" : "hit";
        } else if (cd < threshold) {
            stateLine = "cooldown";
        } else if (comboHold) {
            stateLine = "waiting to combo";
        } else if (!inReach) {
            stateLine = "chasing";
        } else {
            stateLine = "waiting";
        }

        if (now <= sTapUntil) {
            current.backward = true;
            current.forward = false;
        }
    }

    private static boolean isFacing(LocalPlayer p, Entity t) {
        Vec3 to = t.getBoundingBox().getCenter().subtract(p.getEyePosition());
        double len = to.length();
        if (len < 0.001) {
            return true;
        }
        return p.getLookAngle().dot(to.scale(1 / len)) > 0.8;
    }

    private static double eyeDistance(LocalPlayer p, Entity t) {
        Vec3 eye = p.getEyePosition();
        AABB bb = t.getBoundingBox();
        double dx = Math.max(bb.minX - eye.x, Math.max(0, eye.x - bb.maxX));
        double dy = Math.max(bb.minY - eye.y, Math.max(0, eye.y - bb.maxY));
        double dz = Math.max(bb.minZ - eye.z, Math.max(0, eye.z - bb.maxZ));
        return Math.sqrt(dx * dx + dy * dy + dz * dz);
    }

    // ---------------- healing ----------------

    private static int findFoodSlot(LocalPlayer p, boolean preferGapple) {
        int best = -1;
        double bestScore = -1;
        for (int i = 0; i < 9; i++) {
            ItemStack s = p.getInventory().getItem(i);
            if (s.isEmpty() || s.get(DataComponents.FOOD) == null) {
                continue;
            }
            double score;
            if (s.is(Items.ENCHANTED_GOLDEN_APPLE)) {
                score = 100;
            } else if (s.is(Items.GOLDEN_APPLE)) {
                score = preferGapple ? 90 : 50;
            } else {
                score = 10;
            }
            if (score > bestScore) {
                bestScore = score;
                best = i;
            }
        }
        return best;
    }

    private static int findPotionSlot(LocalPlayer p) {
        for (int i = 0; i < 9; i++) {
            if (p.getInventory().getItem(i).is(Items.POTION)) {
                return i;
            }
        }
        return -1;
    }

    private static void healTick(Minecraft mc, LocalPlayer p) {
        if (p.getHealth() >= Ht1Client.config.healAt || p.getFoodData().getFoodLevel() < 6) {
            stopHealing(p);
            return;
        }
        int slot = p.getHealth() < 10 ? findPotionSlot(p) : -1;
        if (slot < 0) {
            slot = findFoodSlot(p, true);
        }
        if (slot < 0) {
            stopHealing(p);
            return;
        }
        if (!consuming) {
            consuming = true;
            slotBeforeConsume = p.getInventory().getSelectedSlot();
        }
        consumeSlot = slot;
        selectSlot(p, slot);
        if (!p.isUsingItem()) {
            mc.gameMode.useItem(p, InteractionHand.MAIN_HAND);
        }
    }

    private static void stopHealing(LocalPlayer p) {
        if (consuming) {
            if (p != null) {
                p.stopUsingItem();
                if (slotBeforeConsume >= 0) {
                    selectSlot(p, slotBeforeConsume);
                }
            }
            consuming = false;
            consumeSlot = -1;
            slotBeforeConsume = -1;
        }
    }
}
