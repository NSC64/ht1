package dev.nsc64.ht1;

import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.HashMap;
import java.util.Map;
import java.util.Random;

/**
 * Sword-PvP brain. Runs once per client tick (END), decides movement inputs
 * (applied by KeyboardInputMixin), rotation, attacks, shield, heals and
 * totems. All techniques are vanilla mechanics: crit jump-attacks,
 * half-swing timing, combo (wait for landing), W-tap sprint reset, S-tap,
 * jump-reset when hit, strafing, axe shield-break then sword punish,
 * pre-gap, totem offhand, smart potion use, hysteresis fleeing.
 */
public final class PvpBot {

    public static final class Inputs {
        public boolean forward, backward, left, right, jump, shift, sprint;
    }

    private static final Random RNG = new Random();

    // input handoff
    private static Inputs current;

    private static Tier tier() {
        return Ht1Client.config.tier;
    }

    private static boolean stealth() {
        return Ht1Client.config.stealth;
    }

    // combat state
    private static Entity target;
    private static int combo;
    private static int critJumpTick = -1;
    private static int sprintOffUntil;
    private static int strafeDir = 1;
    private static int strafeSwitchTick;
    private static int strafePauseUntil;
    private static int prevHurtTime;
    private static int airborneSince = -1;
    private static int punishUntil;
    private static int totemForTarget = -1;
    private static boolean targetWasBlocking;
    private static int ourShieldDisabledUntil;
    private static boolean wasBlocking;
    private static float threshold = 0.92f;
    private static Vec3 aimError;
    private static int aimRefreshTick;
    private static int attackDelayUntil;

    // fleeing (hysteresis: enter low, exit high, so it can't flap)
    private static boolean fleeing;
    private static boolean defensive;

    // advanced sword tech state
    private static int pcritUntil;           // window after taking a hit: falling attack = crit
    private static int noKbUntil;            // after a crit, push into them
    private static int sprintCritChainUntil; // holding sprint after a sprint hit enables crits
    private static int lastHitTick = -10;
    private static int lastHitTakenTick = -100;
    private static int sHoldUntil;        // purposeful, bounded S-hold escape
    private static int sHoldCooldownUntil;
    private static int disableCounterUntil;  // our shield disabled: 10t knockback immunity -> push
    private static int critJumpCooldownUntil;
    private static boolean lastAttackWasCrit;
    private static int nextCollisionJump;
    private static int wallStuck;
    private static int retreatCooldownUntil;
    private static double distAtOurHit;
    private static boolean predictedShieldNow;
    private static int wantOverrideTrade;
    private static int nextPredictiveJump;
    private static int dodgeUntil;
    private static int nextDodge;
    private static boolean oppAimingAtUs;
    private static float aimOverYaw;
    private static float aimOverPitch;
    private static int ourPing = -1;
    private static int targetPing = -1;
    private static int pingUpdatedTick;
    private static int turnbackUntil;
    private static int turnbackCooldownUntil;
    private static int pearlCooldownUntil;
    private static int pendingPearlTick;
    private static int lastUseItemTick = -10;
    private static int consumeAttemptTick = -10;
    private static int slotSwitchedTick = -10;
    private static float yawAtTickStart;
    private static float pitchAtTickStart;

    // opponent cooldown model, inferred from their swing animation
    // (LivingEntity.swingTime) and from hits we take. A sword is ready
    // again ~12-13 ticks after a swing.
    private static final int OPP_SWORD_COOLDOWN = 12;
    private static int oppSwingAge = 99;
    private static int prevOppSwingTime;
    private static Entity oppTrackedEntity;
    private static boolean canHitNow;

    // keystrokes overlay: mouse buttons aren't in Inputs, so flash them
    private static int currentTick;
    private static int leftClickFlashUntil;
    private static int rightClickFlashUntil;

    // target retention: after knockback the target is out of range but we
    // still know where they are and must chase back instead of idling.
    private static Entity retainedTarget;
    private static int retainedUntil;
    private static Vec3 retainedPos;

    // fighting retreat
    private static int fleeBlocked;
    private static int fleeSinceTick;
    private static double prevFleeDist;
    private static int noChaseTicks;

    // healing
    private static boolean consuming;
    private static int slotBeforeConsume = -1;

    enum OppState {APPROACH, RETREAT, STRAFE, JUMP, FALL, BLOCK, ATTACK, IDLE}

    // opponent pattern model ("reads"), sampled per player entity
    private static final class OpponentModel {
        int hitSamples;       // times they hit us
        int shieldAfterHit;   // ... and raised a shield right after
        int jumpSamples;      // times they jumped while we were close
        int retreatAfterHit;  // times they backed off after landing a hit

        // Markov chain over observed states: what do they do after what?
        final java.util.EnumMap<OppState, java.util.EnumMap<OppState, Integer>> transitions =
                new java.util.EnumMap<>(OppState.class);
        OppState lastState = OppState.IDLE;

        void observe(OppState now) {
            if (now == lastState) {
                return;
            }
            transitions.computeIfAbsent(lastState, k -> new java.util.EnumMap<>(OppState.class))
                    .merge(now, 1, Integer::sum);
            lastState = now;
        }

        /** Most likely next state, or null without enough evidence. */
        OppState predictNext() {
            var from = transitions.get(lastState);
            if (from == null) {
                return null;
            }
            int total = from.values().stream().mapToInt(Integer::intValue).sum();
            if (total < 3) {
                return null;
            }
            return from.entrySet().stream()
                    .max(java.util.Map.Entry.comparingByValue())
                    .map(java.util.Map.Entry::getKey)
                    .orElse(null);
        }
    }

    private static OppState markovNext;

    private static OppState classify(LocalPlayer p, Entity t, int now) {
        if (t instanceof LivingEntity le && le.isBlocking()) {
            return OppState.BLOCK;
        }
        if (oppSwingAge <= 2) {
            return OppState.ATTACK;
        }
        if (!t.onGround()) {
            return t.getDeltaMovement().y > 0.02 ? OppState.JUMP : OppState.FALL;
        }
        Vec3 toUs = p.position().subtract(t.position());
        Vec3 vel = t.getDeltaMovement();
        if (vel.horizontalDistanceSqr() > 0.0025 && toUs.lengthSqr() > 0.01) {
            double dot = vel.dot(toUs.normalize());
            if (dot > 0.03) {
                return OppState.APPROACH;
            }
            if (dot < -0.03) {
                return OppState.RETREAT;
            }
            return OppState.STRAFE;
        }
        return OppState.IDLE;
    }

    private static final Map<Integer, OpponentModel> OPPONENTS = new HashMap<>();
    private static int pendingHitSampleUntil;
    private static boolean hitSampleShielded;
    private static boolean prevTargetOnGround;
    private static String readLabel = "";



    private static OpponentModel modelFor(Entity e) {
        OpponentModel m = OPPONENTS.get(e.getId());
        if (m == null) {
            if (OPPONENTS.size() > 32) {
                OPPONENTS.clear(); // long session: forget old opponents
            }
            m = new OpponentModel();
            OPPONENTS.put(e.getId(), m);
        }
        return m;
    }

    private static boolean predictShield() {
        if (!tier().allows(6) || !(target instanceof Player)) {
            return false;
        }
        OpponentModel m = OPPONENTS.get(target.getId());
        return markovNext == OppState.BLOCK
                || (m != null && m.hitSamples >= 3 && m.shieldAfterHit * 2 >= m.hitSamples);
    }

    private static boolean predictJump() {
        return tier().allows(6) && target instanceof Player
                && (markovNext == OppState.JUMP || (OPPONENTS.containsKey(target.getId())
                && OPPONENTS.get(target.getId()).jumpSamples >= 3));
    }

    private static boolean predictRetreat() {
        return tier().allows(6) && target instanceof Player
                && (markovNext == OppState.RETREAT || (OPPONENTS.containsKey(target.getId())
                && OPPONENTS.get(target.getId()).retreatAfterHit >= 3));
    }

    public static String getReadLabel() {
        return readLabel;
    }

    // hud snapshot
    private static String stateLine = "idle";
    private static double lastDistance;
    private static float lastCooldown;
    private static boolean lastBlocking;

    private PvpBot() {
    }

    /** Called by the input mixin during the player tick. Null = hands off. */
    public static Inputs desiredInputs() {
        if (current != null && current.backward) {
            // Never S+W / S+A / S+D: conflicting keys cancel out and look
            // robotic. Backing up means backing up.
            current.forward = false;
            current.left = false;
            current.right = false;
        }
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

    public static boolean isConsuming() {
        return consuming;
    }

    public static boolean canHitNow() {
        return canHitNow;
    }

    /** Snapshot for the keystrokes overlay (null when the bot isn't controlling). */
    public static Inputs getCurrentInputs() {
        return desiredInputs();
    }

    public static boolean isLeftClickDown() {
        return currentTick <= leftClickFlashUntil;
    }

    public static boolean isRightClickDown() {
        return currentTick <= rightClickFlashUntil;
    }

    /** What the bot is doing with WASD right now, for the HUD. */
    public static String getMoveIndicator() {
        if (current == null) {
            return "-";
        }
        StringBuilder sb = new StringBuilder();
        if (current.forward) {
            sb.append("W");
        }
        if (current.backward) {
            sb.append("S");
        }
        if (current.left) {
            sb.append("A");
        }
        if (current.right) {
            sb.append("D");
        }
        if (current.jump) {
            sb.append("J");
        }
        if (current.sprint) {
            sb.append("^");
        }
        return sb.length() == 0 ? "-" : sb.toString();
    }

    /** Estimated opponent cooldown in ticks (0 = they can hit now). */
    public static int opponentReadyIn() {
        return Math.max(0, OPP_SWORD_COOLDOWN - oppSwingAge);
    }

    public static boolean isFleeing() {
        return fleeing;
    }

    public static boolean isDefensive() {
        return defensive;
    }

    public static boolean isOpponentAimingAtUs() {
        return oppAimingAtUs;
    }

    public static int getOurPing() {
        return ourPing;
    }

    public static int getTargetPing() {
        return targetPing;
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
        currentTick = now;
        yawAtTickStart = p.getYRot();
        pitchAtTickStart = p.getXRot();
        lastCooldown = p.getAttackStrengthScale(0.5f);
        lastBlocking = p.isBlocking();

        // ---- hurt reaction: jump-reset, strafe flip, combo reset ----
        boolean justHit = p.hurtTime > prevHurtTime && p.hurtTime > 0;
        prevHurtTime = p.hurtTime;
        if (justHit) {
            combo = 0;
            strafeDir = -strafeDir;
            strafeSwitchTick = now + 6 + RNG.nextInt(8);
            pcritUntil = now + 12; // their knockback lifts us -> crit on the way down
            oppSwingAge = 0;       // they just used their attack
            if (now - lastHitTakenTick < 20 && now >= sHoldCooldownUntil
                    && lastDistance < 3.5 && p.getHealth() < 10) {
                // comboed twice in a row while hurt: briefly S-hold to eat
                // the knockback and break the combo (6 ticks, 5s cooldown)
                sHoldUntil = now + 6;
                sHoldCooldownUntil = now + 100;
            }
            // Comboed and low: pearl out (one tick after the slot switch so
            // the server has the right held item).
            if (now - lastHitTakenTick < 20 && p.getHealth() < 10 && now >= pearlCooldownUntil
                    && tier().allows(5) && findHotbarItem(p, Items.ENDER_PEARL) >= 0) {
                selectSlot(p, findHotbarItem(p, Items.ENDER_PEARL));
                pendingPearlTick = now + 2;
                pearlCooldownUntil = now + 80;
            }
            lastHitTakenTick = now;
            if (target instanceof Player) {
                modelFor(target).hitSamples++;
                pendingHitSampleUntil = now + 10;
                hitSampleShielded = false;
            }
            if (cfg.jumpReset && p.onGround()) {
                current.jump = true;
            }
            if (wasBlocking && !p.isBlocking()) {
                // our shield got axe-disabled: 10 ticks of knockback immunity
                ourShieldDisabledUntil = now + 100;
                disableCounterUntil = now + 10;
                punishUntil = now + 15;
            }
        }
        wasBlocking = p.isBlocking();
        if (now >= strafeSwitchTick) {
            strafeSwitchTick = now + 9 + RNG.nextInt(14);
            int roll = RNG.nextInt(100);
            if (roll < 30) {
                strafeDir = -strafeDir;
            } else if (roll < 45) {
                strafePauseUntil = now + 3 + RNG.nextInt(5); // keep them guessing
            }
        }

        // ---- target ----
        Entity picked = selectTarget(mc, p, now);
        if (picked != null) {
            retainedTarget = picked;
            retainedPos = picked.position();
            retainedUntil = now + 60;
        }
        if (picked != target) {
            target = picked;
            combo = 0;
            critJumpTick = -1;
            totemForTarget = -1;
            airborneSince = -1;
            sHoldUntil = 0; // a new opponent is never a reason to keep holding S
            dodgeUntil = 0;
            nextDodge = 0;
            aimOverYaw = 0;
            aimOverPitch = 0;
            nextPredictiveJump = 0;
            // human reaction time before the first swing on a new target
            Tier tr = tier();
            attackDelayUntil = now + (cfg.humanize
                    ? tr.reactionMin() + RNG.nextInt(Math.max(1, tr.reactionMax() - tr.reactionMin() + 1))
                      + (stealth() ? 1 + RNG.nextInt(2) : 0)
                    : 0);
            threshold = rollThreshold();
            if (target == null) {
                fleeing = false;
            }
        }
        if (target != null && !target.isAlive()) {
            target = null;
            fleeing = false;
        }

        if (target == null) {
            releaseWeaponBlock(p);
            if (cfg.heal && nearestThreat(p, 12) == null) {
                healTick(mc, p, false);
            } else if (consuming) {
                stopHealing(p);
            }
            stateLine = consuming ? "healing" : "scanning";
            current = null; // no target: hand movement back to the player
            return;
        }

        lastDistance = Math.sqrt(p.distanceToSqr(target));

        // ---- pattern sampling (players only) ----
        if (target instanceof Player) {
            OpponentModel m = modelFor(target);
            m.observe(classify(p, target, now));
            markovNext = tier().allows(6) ? m.predictNext() : null;
            if (now < pendingHitSampleUntil && target instanceof LivingEntity le
                    && le.isBlocking() && !hitSampleShielded) {
                hitSampleShielded = true;
                m.shieldAfterHit++;
            }
            boolean onGround = target.onGround();
            if (prevTargetOnGround && !onGround && lastDistance < 4.5 && now - lastHitTick > 8) {
                m.jumpSamples++;
            }
            prevTargetOnGround = onGround;
            // Retreat read AFTER our knockback has decayed (16 ticks), and
            // only if they're still actively moving away - otherwise a
            // target running toward us looks like a retreat.
            Vec3 away = target.position().subtract(p.position());
            if (now - lastHitTick == 16 && away.lengthSqr() > 0.01
                    && lastDistance > distAtOurHit + 2.0
                    && target.getDeltaMovement().dot(away.normalize()) > 0.0) {
                m.retreatAfterHit++;
            }
            StringBuilder rd = new StringBuilder();
            if (predictShield()) {
                rd.append("shield ");
            }
            if (predictJump()) {
                rd.append("jump ");
            }
            if (predictRetreat()) {
                rd.append("retreat ");
            }
            readLabel = rd.toString().trim();
            predictedShieldNow = predictShield() && now - lastHitTakenTick < 8;
        } else {
            readLabel = "";
            predictedShieldNow = false;
            markovNext = null;
        }

        // ---- opponent cooldown tracking (from their swing animation) ----
        if (target instanceof LivingEntity opp) {
            if (opp != oppTrackedEntity) {
                oppTrackedEntity = opp;
                oppSwingAge = 99;
                prevOppSwingTime = opp.swingTime;
            }
            if (opp.swingTime < prevOppSwingTime) {
                oppSwingAge = 0; // new swing started
            } else if (oppSwingAge < 99) {
                oppSwingAge++;
            }
            prevOppSwingTime = opp.swingTime;
        }

        // fire a queued pearl throw
        if (pendingPearlTick > 0 && now >= pendingPearlTick) {
            pendingPearlTick = 0;
            if (p.getMainHandItem().is(Items.ENDER_PEARL)) {
                mc.gameMode.useItem(p, InteractionHand.MAIN_HAND);
                rightClickFlashUntil = now + 2;
            }
        }

        // ---- ping (read from the tab list, refreshed once a second) ----
        if (now - pingUpdatedTick >= 20) {
            pingUpdatedTick = now;
            if (mc.getConnection() != null) {
                var self = mc.getConnection().getPlayerInfo(p.getUUID());
                ourPing = self == null ? -1 : self.getLatency();
                if (target instanceof Player tp) {
                    var info = mc.getConnection().getPlayerInfo(tp.getUUID());
                    targetPing = info == null ? -1 : info.getLatency();
                } else {
                    targetPing = -1;
                }
            }
        }

        // ---- turnback fake-out: sprint away for a few ticks, then whip
        // back into a crit (the report's fake-turnback setup) ----
        if (turnbackUntil > 0 && now >= turnbackUntil) {
            turnbackUntil = 0;
            punishUntil = now + 10;
            // Only commit the jump-crit if their swing isn't waiting for us.
            if (!(opponentLookingAtUs(target, p) && oppSwingAge >= OPP_SWORD_COOLDOWN - 4)) {
                current.jump = true; // jump-crit as we turn back
            }
        }
        if (turnbackUntil == 0 && target instanceof Player && now >= turnbackCooldownUntil
                && lastDistance > 3.0 && lastDistance < 4.5 && lastCooldown > 0.8f
                && tier().allows(8) && RNG.nextInt(100) < 5) {
            turnbackUntil = now + 5;
            turnbackCooldownUntil = now + 120;
        }
        if (turnbackUntil > now) {
            Vec3 away = p.position().subtract(target.position());
            double len = Math.sqrt(away.x * away.x + away.z * away.z);
            if (len > 0.001) {
                float yaw = (float) Math.toDegrees(Math.atan2(-away.x / len, away.z / len));
                p.setYRot(yaw);
                p.yRotO = yaw;
            }
            current.forward = true;
            current.sprint = true;
            stateLine = "turnback fake";
            return;
        }

        // ---- pre-gap: absorption buffer before engaging a player ----
        if (cfg.pregap && target instanceof Player && lastDistance > 6
                && p.getAbsorptionAmount() <= 0 && !consuming && p.getHealth() >= 10) {
            int slot = findGappleSlot(p);
            if (slot >= 0) {
                selectSlot(p, slot);
                if (!p.isUsingItem()) {
                    mc.gameMode.useItem(p, InteractionHand.MAIN_HAND);
                    rightClickFlashUntil = now + 2;
                }
            }
        }

        // ---- low health: short retreat, or a defensive fight ----
        // Retreat is the exception, not the rule: only near death, only
        // briefly, and only while the opponent keeps pressing. Otherwise
        // fight defensively (shield, counter-crit) instead of being passive.
        defensive = false;
        float fleeAt = effectiveFleeHealth(p);
        if (fleeAt > 0) {
            boolean winning = target instanceof LivingEntity le && le.getHealth() <= 6
                    && p.getHealth() > le.getHealth() + 4;
            float veryLow = Math.max(2f, fleeAt - 4f);
            if (!winning && p.getHealth() <= veryLow && lastDistance < 12 && now >= retreatCooldownUntil) {
                if (!fleeing) {
                    fleeing = true;
                    fleeSinceTick = now;
                    fleeBlocked = 0;
                    noChaseTicks = 0;
                    prevFleeDist = lastDistance;
                }
                boolean done = now - fleeSinceTick > 40
                        || noChaseTicks > 8
                        || p.getHealth() > veryLow + 2
                        || fleeBlocked > 12; // cornered: fight
                if (!done) {
                    stateLine = "retreating";
                    retreat(p, now);
                    return;
                }
                fleeing = false;
                punishUntil = now + 15;
                retreatCooldownUntil = now + 80; // don't retreat-loop while bleeding
            } else if (p.getHealth() <= fleeAt && !winning) {
                defensive = true;
                stateLine = "defensive";
            } else {
                fleeing = false;
            }
        } else {
            fleeing = false;
        }

        aim(mc, p, target);
        manageWeapon(mc, p, target, now);
        manageTotem(p, target);
        move(p, target, now);
        attack(mc, p, target, now);
        if (now < sHoldUntil) {
            stateLine = "escaping combo";
        }
    }

    private static float effectiveFleeHealth(LocalPlayer p) {
        Ht1Config cfg = Ht1Client.config;
        if (target instanceof Player) {
            return (float) cfg.fleeAt;
        }
        // mobs: only run when nearly dead (unless fleeFromMobs)
        return cfg.fleeFromMobs ? (float) cfg.fleeAt : Math.min(4f, (float) cfg.fleeAt / 2);
    }

    private static void resetOnHandoff(LocalPlayer p) {
        if (p != null && consuming && slotBeforeConsume >= 0) {
            p.stopUsingItem();
            selectSlot(p, slotBeforeConsume);
        }
        consuming = false;
        slotBeforeConsume = -1;
        target = null;
        combo = 0;
        critJumpTick = -1;
        fleeing = false;
        dodgeUntil = 0;
        nextDodge = 0;
        aimOverYaw = 0;
        aimOverPitch = 0;
    }

    // ---------------- targeting ----------------

    private static Entity selectTarget(Minecraft mc, LocalPlayer p, int now) {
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
                        || other.isAlliedTo(p)) {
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
            if (e == target) {
                score *= 0.35; // stickiness: don't lose focus mid-fight
            }
            if (score < bestScore) {
                bestScore = score;
                best = e;
            }
        }
        // Hard lock: once fighting someone, don't wander off to a slightly
        // closer entity. Only a player that just attacked us (best is a
        // player within 6 blocks) can steal focus, or the target dying /
        // leaving 1.5x range.
        if (target != null && target.isAlive()
                && p.distanceToSqr(target) < range * range * 2.25) {
            if (best instanceof Player && p.distanceToSqr(best) < 36) {
                return best;
            }
            return target;
        }
        if (best != null) {
            return best;
        }
        // knocked out of range: keep chasing whoever we were fighting
        if (retainedTarget != null && retainedTarget.isAlive() && now < retainedUntil
                && p.distanceToSqr(retainedTarget) < 32 * 32) {
            return retainedTarget;
        }
        return null;
    }

    private static Entity nearestThreat(LocalPlayer p, double range) {
        Entity best = null;
        double bestSq = range * range;
        for (Entity e : ((net.minecraft.client.multiplayer.ClientLevel) p.level()).entitiesForRendering()) {
            if (e == null || !e.isAlive() || e == p || !(e instanceof LivingEntity)) {
                continue;
            }
            boolean threat = e instanceof Player other && !other.isSpectator() && !other.isCreative() && !other.isAlliedTo(p)
                    || e instanceof Enemy;
            if (!threat) {
                continue;
            }
            double d = p.distanceToSqr(e);
            if (d <= bestSq) {
                bestSq = d;
                best = e;
            }
        }
        return best;
    }

    // ---------------- movement ----------------

    private static void move(LocalPlayer p, Entity t, int now) {
        Ht1Config cfg = Ht1Client.config;
        double dist = lastDistance;
        boolean punish = now < punishUntil;
        boolean pushing = now < noKbUntil || now < disableCounterUntil;
        boolean comboing = now - lastHitTick < 8;

        // Keep it simple and aggressive: always close to sword reach and
        // stay there. The opponent's cooldown only drives the shield, not
        // whether we approach (hovering at the edge just whiffs forever).
        if (critJumpTick >= 0) {
            // crit-spacing: jump TOWARD them, not away
            current.forward = true;
        } else if (now < sHoldUntil) {
            // S-hold combo escape: the one deliberate, bounded use of S
            current.backward = true;
        } else if (dist > 2.6) {
            current.forward = true;
        } else if (dist < 1.2) {
            // walk through them (inside the hitbox) instead of moonwalking
            current.forward = true;
            current.left = strafeDir > 0;
            current.right = strafeDir < 0;
        } else {
            // Reach priority: forward momentum extends the registered hit
            // boundary, so when a swing is nearly ready, press in.
            if (dist > 2.4 && lastCooldown > 0.8f) {
                current.forward = true;
            }
            if (cfg.strafe && now >= strafePauseUntil) {
                current.left = strafeDir > 0;
                current.right = strafeDir < 0;
            }
        }
        if (comboing && cfg.strafe) {
            // circle-strafe while combo-ing: keep one direction, stay close
            current.left = strafeDir > 0;
            current.right = strafeDir < 0;
            if (dist > 2.6) {
                current.forward = true;
            }
        }
        if (cfg.breakShields && t instanceof LivingEntity le
                && (le.isBlocking() || predictedShieldNow)) {
            // shield up (or predicted): orbit them to get behind the guard
            current.left = strafeDir > 0;
            current.right = strafeDir < 0;
            current.forward = dist > 2.2;
            current.backward = false;
        }
        // Wall handling: hop it; if still stuck after a few tries, slide
        // sideways around it (jumping alone cannot clear a 2-block wall).
        if (p.horizontalCollision && p.onGround()) {
            wallStuck++;
            if (now >= nextCollisionJump) {
                current.jump = true;
                nextCollisionJump = now + 4;
            }
            if (wallStuck > 6) {
                boolean leftBlocked = blockedSide(p, true);
                boolean rightBlocked = blockedSide(p, false);
                if (!leftBlocked) {
                    current.left = true;
                    current.right = false;
                } else if (!rightBlocked) {
                    current.right = true;
                    current.left = false;
                }
            }
        } else {
            wallStuck = 0;
        }
        // Sprint only while actually moving - the server never sees a
        // sprinting-but-standing player from a vanilla client. And NEVER
        // sprint during a crit jump: vanilla canCriticalAttack requires
        // !isSprinting(), so sprinting makes the crit silently fail.
        boolean wantSprint = critJumpTick < 0 && now > sprintOffUntil;
        current.sprint = wantSprint && !current.shift
                && (current.forward || current.left || current.right);
    }

    /**
     * Retreat like a human: turn away and run (sprint), hopping obstacles.
     * Never backpedals. Ends via the caller when cornered or not chased.
     */
    private static void retreat(LocalPlayer p, int now) {
        // Track whether they're actually chasing (tick() ends the retreat
        // when they stop - being passive is worse than fighting).
        if (lastDistance < prevFleeDist - 0.05) {
            noChaseTicks = 0;
        } else {
            noChaseTicks++;
        }
        prevFleeDist = lastDistance;

        Vec3 away = p.position().subtract(target.position());
        double len = Math.sqrt(away.x * away.x + away.z * away.z);
        if (len > 0.001) {
            float yaw = (float) Math.toDegrees(Math.atan2(-away.x / len, away.z / len));
            p.setYRot(yaw);
            p.yRotO = yaw;
        }
        current.forward = true;
        current.sprint = true;
        if (p.horizontalCollision) {
            fleeBlocked++;
            if (p.onGround() && now >= nextCollisionJump) {
                current.jump = true;
                nextCollisionJump = now + 8;
            }
        } else if (fleeBlocked > 0) {
            fleeBlocked--;
        }
    }

    // ---------------- aim ----------------

    private static void aim(Minecraft mc, LocalPlayer p, Entity t) {
        Ht1Config cfg = Ht1Client.config;
        int now = p.tickCount;
        AABB bb = t.getBoundingBox();
        Vec3 eyeNow = p.getEyePosition();
        // Pythagorean aiming: aim at the nearest point of the hitbox, not a
        // fixed chest height. If they're above you, that's their legs - the
        // 3D distance is shortest there, so horizontal reach is maximal.
        double aimY = Mth.clamp(eyeNow.y, bb.minY + 0.05, bb.maxY - 0.05);
        if (Math.abs(aimY - eyeNow.y) < 0.6) {
            aimY = bb.minY + bb.getYsize() * 0.72; // same height: normal chest aim
        }
        Vec3 base = new Vec3(bb.getCenter().x, aimY, bb.getCenter().z);
        double lead = Math.min(4.0, lastDistance * 0.35) * cfg.prediction;
        Vec3 predicted = base.add(t.getDeltaMovement().scale(lead));

        // The aim BASE tracks the target every tick (no lag); only the
        // human error wanders, refreshed every few ticks. Lower tiers have
        // much bigger error and staler updates - a bad player, not an aimbot.
        double tierAcc = tier().rank / 10.0;
        double effectiveAccuracy = cfg.aimAccuracy * (0.3 + 0.7 * tierAcc);
        double jitter = (1.0 - effectiveAccuracy) * (t.getBbWidth() * 0.5 + 0.2);
        int refreshGap = 2 + (10 - tier().rank) / 3;
        if (cfg.humanize && (aimError == null || now >= aimRefreshTick)) {
            aimRefreshTick = now + refreshGap + RNG.nextInt(2);
            aimError = new Vec3(
                    (RNG.nextDouble() - 0.5) * jitter,
                    (RNG.nextDouble() - 0.5) * jitter * 0.8,
                    (RNG.nextDouble() - 0.5) * jitter);
            // Small overshoot/undershoot: every so often the crosshair goes
            // a fraction past (or short of) the target before settling, the
            // way a hand on a mouse does. Bigger in stealth mode.
            if (RNG.nextFloat() < 0.32f) {
                float mag = 0.5f + RNG.nextFloat() * (stealth() ? 1.6f : 1.1f);
                aimOverYaw = (RNG.nextBoolean() ? 1 : -1) * mag;
                aimOverPitch = (RNG.nextBoolean() ? 1 : -1) * mag * 0.55f;
            } else {
                aimOverYaw = 0;
                aimOverPitch = 0;
            }
        }
        Vec3 to = cfg.humanize && aimError != null ? predicted.add(aimError) : predicted;

        Vec3 from = p.getEyePosition();
        double dx = to.x - from.x;
        double dy = to.y - from.y;
        double dz = to.z - from.z;
        double horiz = Math.sqrt(dx * dx + dz * dz);
        float wantYaw = (float) Math.toDegrees(Math.atan2(-dx, dz)) + aimOverYaw;
        float wantPitch = (float) Math.toDegrees(Math.atan2(-dy, horiz)) + aimOverPitch;

        float yaw;
        float pitch;
        if (cfg.humanize) {
            // flick when far off, then a damped settle: like a hand on a mouse
            float absYaw = Math.abs(Mth.wrapDegrees(wantYaw - p.getYRot()));
            float absPitch = Math.abs(Mth.wrapDegrees(wantPitch - p.getXRot()));
            // occasional gain > 1 deliberately overshoots the target a bit
            boolean overYaw = RNG.nextFloat() < 0.06f;
            float gainYaw = absYaw > 25 ? 0.85f
                    : overYaw ? 1.03f + RNG.nextFloat() * 0.07f
                    : 0.58f + RNG.nextFloat() * 0.16f;
            float gainPitch = absPitch > 20 ? 0.9f
                    : 0.62f + RNG.nextFloat() * 0.16f;
            // hard human caps: no 55-degree snaps, ever
            float aimCap = (float) Math.min(cfg.aimSpeed, tier().aimCap());
            if (stealth()) {
                aimCap *= 0.85f;
            }
            float capYaw = Math.min(aimCap, 30f);
            float capPitch = Math.min(aimCap, 18f);
            yaw = approachAngle(p.getYRot(), wantYaw, capYaw, gainYaw);
            pitch = approachAngle(p.getXRot(), wantPitch, capPitch, gainPitch);
            // micro tremor
            yaw += (RNG.nextFloat() - 0.5f) * 0.2f;
            pitch += (RNG.nextFloat() - 0.5f) * 0.15f;
        } else {
            yaw = wantYaw;
            pitch = wantPitch;
        }
        p.setYRot(yaw);
        p.setXRot(Mth.clamp(pitch, -90, 90));
        p.yRotO = p.getYRot();
        p.xRotO = p.getXRot();
    }

    private static float approachAngle(float current, float want, float maxStep, float gain) {
        float diff = Mth.wrapDegrees(want - current);
        float step = diff * gain;
        if (step > maxStep) {
            step = maxStep;
        } else if (step < -maxStep) {
            step = -maxStep;
        }
        return current + step;
    }

    // ---------------- weapons / tools ----------------

    private static int bestSwordSlot(LocalPlayer p) {
        int best = -1;
        double bestScore = -1;
        for (int i = 0; i < 9; i++) {
            double score = swordScore(p.getInventory().getItem(i));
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
            // their shield just broke: rush and punish with the sword
            punishUntil = now + 30;
        }
        targetWasBlocking = targetBlocking;
        // Sword PvP: always the best sword. (Shields are beaten by circling
        // behind, not by an axe.)
        int slot = bestSwordSlot(p);
        if (slot >= 0 && slot != p.getInventory().getSelectedSlot()) {
            selectSlot(p, slot);
        }
    }

    private static double swordScore(ItemStack s) {
        if (s.isEmpty() || !s.is(ItemTags.SWORDS)) {
            return -1;
        }
        double score = 10 + materialScore(s);
        if (hasKnockback(s)) {
            // KB sword applies combo pressure; prefer it while they're airborne.
            score += airborneSince >= 0 ? 4 : 1;
        }
        return score;
    }

    private static boolean hasKnockback(ItemStack s) {
        for (var e : s.getEnchantments().entrySet()) {
            if (e.getKey().is(net.minecraft.world.item.enchantment.Enchantments.KNOCKBACK)) {
                return true;
            }
        }
        return false;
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
        // The game sends the SetCarriedItem packet itself on its next tick;
        // sending it here too looks like a duplicate/invalid packet to
        // anticheats. Just switch locally and give the sync one tick.
        p.getInventory().setSelectedSlot(slot);
        slotSwitchedTick = currentTick;
    }

    private static void manageTotem(LocalPlayer p, Entity t) {
        if (!Ht1Client.config.autoTotem || t == null || totemForTarget == t.getId()) {
            return;
        }
        if (!p.getOffhandItem().isEmpty()) {
            return;
        }
        if (p.containerMenu != p.inventoryMenu) {
            return; // a chest etc. is open: the container id would be wrong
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
        if (RNG.nextInt(20) == 0) {
            return 0.99f; // occasional hesitation: waits for a near-full charge
        }
        return 0.86f + RNG.nextFloat() * 0.12f;
    }

    private static void attack(Minecraft mc, LocalPlayer p, Entity t, int now) {
        Ht1Config cfg = Ht1Client.config;
        float cd = p.getAttackStrengthScale(0.5f);
        boolean facing = isFacingAt(p, t, yawAtTickStart, pitchAtTickStart);
        // Never attack past vanilla's 3-block reach (that's what gets you
        // accused of a reach hack); jitter it a little so it isn't robotic.
        double reach = Math.min(cfg.attackRange, 2.9) - (cfg.humanize ? RNG.nextDouble() * 0.1 : 0);
        boolean inReach = eyeDistance(p, t) <= reach;
        boolean los = p.hasLineOfSight(t);
        // 1.21.11 i-frames ("red mode"): hurtServer ignores damage <= lastHurt
        // while invulnerableTime > 10. The client receives invulnerableTime=20
        // on the damage event, so this is the exact server immunity window.
        // Lead by half our ping (in ticks) so the swing arrives on the first
        // vulnerable server tick instead of one tick late (max 2t).
        int pingLead = ourPing > 0 ? Math.min(2, ourPing / 100) : 0;
        boolean targetRed = t instanceof LivingEntity tle && tle.invulnerableTime > 10;
        boolean vulnerable = !(t instanceof LivingEntity tle)
                || tle.invulnerableTime <= 10 + pingLead;

        boolean wasAirborne = airborneSince >= 0;
        if (t instanceof LivingEntity le && !le.onGround()) {
            if (airborneSince < 0) {
                airborneSince = now;
            }
        } else {
            airborneSince = -1;
        }
        boolean justLanded = wasAirborne && airborneSince < 0;
        if (justLanded && oppSwingAge <= 8) {
            // Crit deflection: they cancelled sprint to crit us, so they eat
            // full knockback the moment they land.
            punishUntil = now + 8;
        }

        boolean falling = !p.onGround() && p.getDeltaMovement().y < -0.02;
        boolean rising = !p.onGround() && p.getDeltaMovement().y > 0.02;
        boolean hpAdvantage = t instanceof LivingEntity hl && p.getHealth() > hl.getHealth() + 4;

        boolean theyAimAtUs = opponentLookingAtUs(t, p);
        oppAimingAtUs = theyAimAtUs;
        // oppSwingAge is 99 when we have not seen a swing yet or in 5s.
        // That means UNKNOWN, not "about to hit" - treating it as ready
        // made the bot crouch at match start and jump every 12 ticks.
        boolean swingKnown = oppSwingAge < 99;
        // They can hit us now-ish: swing ready from our observation, facing
        // us, and close enough for sword reach (plus a little approach room).
        boolean oppThreat = theyAimAtUs && lastDistance < 3.9
                && (!swingKnown || oppSwingAge >= OPP_SWORD_COOLDOWN - 4);

        // Anti-crit: never just eat jump crits.
        //  - they are coming DOWN at us: hit them first with a sprint hit
        //    (a normal hit while they're airborne pushes them away before
        //    their crit resolves), or crouch so their head-aim misses
        Vec3 targetVel = t.getDeltaMovement();
        boolean fallingAtUs = t instanceof LivingEntity vf
                && vf.getDeltaMovement().y < -0.08
                && lastDistance < 2.9
                && (targetVel.horizontalDistanceSqr() > 0.002
                    ? targetVel.dot(p.position().subtract(t.position()).normalize()) >= -0.05
                    : lastDistance < 2.2);
        if (airborneSince >= 0 && fallingAtUs) {
            if (p.onGround() && cd >= 0.8f) {
                wantOverrideTrade = now + 3; // hit them before the crit resolves
            } else if (p.onGround() && t instanceof Player && now >= nextDodge
                    && swingKnown && oppSwingAge >= OPP_SWORD_COOLDOWN - 1
                    && theyAimAtUs) {
                // Can't trade AND their falling crit can actually land on
                // us: 1 tick of crouch lowers the head hurtbox, 15t cooldown.
                dodgeUntil = now + 1;
                nextDodge = now + 15;
            }
        }
        if (now < dodgeUntil) {
            current.shift = true;
        }

        // Vertical mixups against an opponent who jumped at us:
        //  - ahead on HP: match the jump (QZ protocol) and lead with sprint hits
        //  - behind on HP: crouch-dodge; the lowered head hurtbox negates their crit
        if (airborneSince >= 0 && t instanceof LivingEntity vl && vl.getDeltaMovement().y > 0.02
                && lastDistance < 3.5) {
            if (hpAdvantage && p.onGround() && !oppThreat && RNG.nextFloat() < 0.5f) {
                current.jump = true; // QZ protocol: match the jump
            }
            // No crouching here: they haven't committed to a crit yet, and
            // shifting early just hands them a free hit.
        }

        // Uppercut: sprint-jump at them from just out of reach; the burst of
        // speed closes the gap faster than they expect. Never into a ready
        // swing - that just feeds them a free hit.
        if (p.onGround() && now > sprintOffUntil && lastDistance > 2.9 && lastDistance < 4.5
                && !oppThreat && tier().allows(5) && RNG.nextFloat() < 0.25f) {
            current.jump = true;
        }

        // Crit jump: opportunistic only, and only into a real window. If
        // their swing is ready and they're looking at us, jump-critting
        // just means eating a hit mid-jump on repeat - trade on the ground
        // instead (sprint hit) or wait for their cooldown.
        // Read: they jump at us when we get close -> don't gift them an early crit.
        boolean jumpRead = predictJump() && lastDistance < 3.2;
        // Don't waste a jump at a target in red mode (i-frames) either: by
        // the time we land they may still be immune and the jump was free.
        if (cfg.crit && critJumpTick < 0 && p.onGround() && cd > 0.75f
                && now >= critJumpCooldownUntil
                && lastDistance > 2.0 && lastDistance < 3.4 && !targetRed && !jumpRead
                && !oppThreat && !hpAdvantage
                && tier().allows(4) && RNG.nextFloat() < 0.6f) {
            critJumpTick = now;
            current.jump = true;
            current.sprint = false; // sprinting on the jump tick would cancel the crit
        }
        boolean critReady = critJumpTick >= 0 && falling;
        if (critJumpTick >= 0 && (now - critJumpTick > 14 || (!falling && now - critJumpTick > 6))) {
            critJumpTick = -1;
        }

        boolean targetBlocking = t instanceof LivingEntity le && le.isBlocking();

        // Predictive jump-reset: jump before a hit only when the Markov
        // model predicts ATTACK and they're aimed at us in reach. (The old
        // "cooldown nearly ready" and "just swung" triggers fired every
        // ~12t / after every swing, turning the bot into a hopping pinata;
        // reactive jumpReset already covers the actual hit.)
        boolean attackIncoming = markovNext == OppState.ATTACK
                && theyAimAtUs && lastDistance < 3.2;
        if (attackIncoming && p.onGround() && now >= nextPredictiveJump && tier().allows(6)) {
            current.jump = true;
            nextPredictiveJump = now + 20;
        }
        // Walkthrough timing: from inside/behind the hitbox a hit lands
        // regardless of the shield, so never hold the swing there.
        boolean insideHitbox = eyeDistance(p, t) < 1.0;
        // Read: they shield right after hitting us -> orbit before they raise it.
        boolean blockHold = (targetBlocking || predictedShieldNow) && cfg.breakShields
                && !isBehind(t, p) && !insideHitbox && now >= punishUntil;
        // Corner pinning: a wall behind them stops their knockback escaping,
        // so press the combo instead of waiting.
        boolean pinned = isCornered(t, p);

        float want = threshold;
        if (now < punishUntil || oppSwingAge <= 5 || p.hurtTime > 0) {
            want = Math.min(want, 0.85f);
        }
        if (!theyAimAtUs) {
            want = Math.min(want, 0.85f); // they're looking elsewhere: free window
        }
        if (pinned) {
            want = Math.min(want, 0.85f); // wall behind them: keep the combo
        }
        if (airborneSince >= 0 && falling) {
            want = Math.min(want, 0.8f);
        }
        // "Kit" hit: a sub-90% charge swing on an airborne target freezes their
        // knockback vector, keeping them inside our reach for the ground combo.
        if (airborneSince >= 0 && cd >= 0.55f && cd < 0.9f && tier().allows(7) && RNG.nextFloat() < 0.2f) {
            want = Math.min(want, 0.55f);
        }
        boolean targetEating = t instanceof LivingEntity el && el.isUsingItem() && !el.isBlocking();
        boolean targetWeak = t instanceof LivingEntity wl && wl.getHealth() <= 6;
        if (targetEating || targetWeak) {
            want = Math.min(want, 0.85f); // punish eating, finish the wounded
        }

        // ---- sweeps and netcode-dependent hit choice ----
        // Sweep happens when attacking grounded without a sprint hit: low KB,
        // wide coverage, good hit-select. Useful vs receding opponents.
        Vec3 awayFromTarget = p.position().subtract(t.position());
        boolean targetReceding = awayFromTarget.lengthSqr() > 0.01
                && t.getDeltaMovement().dot(awayFromTarget.normalize()) < -0.02;
        boolean targetLowPing = targetPing >= 0 && targetPing < 60;
        boolean targetHighPing = targetPing >= 100;
        boolean wantSweep = !targetBlocking
                && (predictRetreat() || targetReceding)
                && RNG.nextFloat() < 0.5f;
        if (wantSweep) {
            current.sprint = false; // no sprint hit -> the engine sweeps
            want = Math.min(want, 0.86f);
            stateLine = "sweep";
        } else if (airborneSince >= 0) {
            if (targetHighPing) {
                // vs high ping: falling sprint hit, extra KB prevents the
                // immediate counter-attack
                want = Math.min(want, 0.8f);
            } else if (targetLowPing && !p.onGround()) {
                // vs low ping: back sweep, lower KB keeps them in follow-up range
                current.backward = true;
            }
        }
        if (rising && inReach) {
            want = Math.min(want, 0.8f); // uppercut: KB hit while still going up
        }
        if (now < wantOverrideTrade) {
            want = Math.min(want, 0.8f); // trade into their falling crit
        }
        // If we're falling with a crit armed (or were knocked into the air
        // and are coming back down), wait for the >0.9 attack strength that
        // vanilla canCriticalAttack requires - swinging at 0.86 turns the
        // crit into a normal hit and eats the i-frame window.
        if (critReady || (falling && critPossible(p, t))) {
            want = Math.max(want, 0.91f);
        }
        // facing is evaluated against the rotation the server already has
        // (start of this tick), so an attack can never look like killaura
        // even though we aim every tick.
        // NEVER swing while they're in red mode: in 1.21.11 the hit is
        // fully ignored but still resets our sword cooldown. Hold full
        // charge and hit on the first tick after invulnerableTime drops.
        boolean waitCrit = critReady && !critPossible(p, t);
        boolean canHit = cd >= want && facing && inReach && los && !blockHold
                && vulnerable && !waitCrit;
        canHitNow = cd > 0.9f && facing && inReach && vulnerable && los;

        if (canHit && now < attackDelayUntil) {
            stateLine = "reacting"; // human reaction time, only ever a few ticks
            return;
        }
        if (canHit && RNG.nextDouble() < tier().missChance() + (stealth() ? 0.02 : 0)) {
            // lower tiers flinch: a beat of hesitation instead of the swing
            attackDelayUntil = now + 2 + RNG.nextInt(2);
            stateLine = "hesitating";
            return;
        }
        if (canHit) {
            mc.gameMode.attack(p, t);
            p.swing(InteractionHand.MAIN_HAND);
            leftClickFlashUntil = now + 2;
            combo++;
            // Exact vanilla crit check at the moment the attack is sent.
            boolean wasCrit = critPossible(p, t);
            critJumpTick = -1;
            if (wasCrit) {
                noKbUntil = now + 6; // no-KB crit: keep pushing into them
            } else if (cfg.wTap && airborneSince < 0) {
                sprintOffUntil = now + 2 + RNG.nextInt(2); // W-tap: vary the cadence
            } else {
                sprintCritChainUntil = now + 20; // sprint-crit chain
            }
            lastHitTick = now;
            distAtOurHit = lastDistance;
            lastAttackWasCrit = wasCrit;
            critJumpCooldownUntil = now + 6;
            if (predictRetreat()) {
                noKbUntil = now + 10; // read: they back off after being hit -> chase
            }
            threshold = rollThreshold();
            // occasionally hold the next swing one tick, like a hand
            attackDelayUntil = now + (cfg.humanize && RNG.nextInt(4) == 0 ? 1 : 0);
            aimRefreshTick = 0;
            stateLine = wasCrit ? "crit hit!" : "hit";
        } else if (!vulnerable) {
            stateLine = "waiting (iframes)";
        } else if (blockHold) {
            stateLine = "going behind shield";
        } else if (!los) {
            stateLine = "no line of sight";
        } else if (cd < want) {
            stateLine = "cooldown";
        } else if (!inReach) {
            stateLine = "chasing";
        } else {
            stateLine = "waiting";
        }
    }

    /** True when the block to one side of the player is solid (feet or head). */
    private static boolean blockedSide(LocalPlayer p, boolean left) {
        double rad = Math.toRadians(p.getYRot());
        double fx = -Math.sin(rad);
        double fz = Math.cos(rad);
        double px = left ? fz : -fz;
        double pz = left ? -fx : fx;
        for (double dy : new double[]{0.1, 1.0}) {
            BlockPos probe = BlockPos.containing(
                    p.getX() + px * 0.9, p.getY() + dy, p.getZ() + pz * 0.9);
            if (p.level().getBlockState(probe).blocksMotion()) {
                return true;
            }
        }
        return false;
    }

    /** Exact clone of vanilla Player.canCriticalAttack conditions. */
    private static boolean critPossible(LocalPlayer p, Entity t) {
        return t instanceof LivingEntity
                && p.fallDistance > 0 && !p.onGround()
                && !p.onClimbable() && !p.isInWater()
                && !p.isMobilityRestricted() && !p.isPassenger()
                && !p.isSprinting();
    }

    /** True when there's a wall right behind the target (their knockback stacks). */
    private static boolean isCornered(Entity t, LocalPlayer p) {
        Vec3 away = t.position().subtract(p.position());
        if (away.lengthSqr() < 0.01) {
            return false;
        }
        away = away.normalize();
        for (double d : new double[]{0.9, 1.5}) {
            for (double dy : new double[]{0.1, 1.1}) {
                BlockPos probe = BlockPos.containing(
                        t.getX() + away.x * d, t.getY() + dy, t.getZ() + away.z * d);
                BlockState state = p.level().getBlockState(probe);
                if (state.blocksMotion()) {
                    return true;
                }
            }
        }
        return false;
    }

    /**
     * Where the opponent is actually looking (head yaw, not body yaw) and
     * whether that is at us. The client receives head rotations for
     * rendering, so this is legitimate information.
     */
    private static boolean opponentLookingAtUs(Entity t, LocalPlayer p) {
        Vec3 toUs = p.getEyePosition().subtract(t.getEyePosition());
        if (toUs.lengthSqr() < 0.01) {
            return true;
        }
        Vec3 look = t instanceof LivingEntity le
                ? Vec3.directionFromRotation(le.getXRot(), le.yHeadRot)
                : t.getViewVector(1f);
        return look.dot(toUs.normalize()) > 0.7;
    }

    /** True when the target is facing away from us (a backstab ignores shields). */
    private static boolean isBehind(Entity t, LocalPlayer p) {
        Vec3 theirLook = Vec3.directionFromRotation(t.getXRot(), t.getYRot());
        Vec3 toUs = p.position().subtract(t.position());
        if (toUs.lengthSqr() < 0.01) {
            return true;
        }
        return theirLook.dot(toUs.normalize()) < -0.1;
    }

    /**
     * Aimed at the target's nearest hitbox point, not its center: once we
     * walk through them the center is behind us, and a center-based check
     * would veto every swing forever.
     */
    private static boolean isFacingAt(LocalPlayer p, Entity t, float yaw, float pitch) {
        Vec3 eye = p.getEyePosition();
        AABB bb = t.getBoundingBox();
        Vec3 nearest = new Vec3(
                Mth.clamp(eye.x, bb.minX, bb.maxX),
                Mth.clamp(eye.y, bb.minY, bb.maxY),
                Mth.clamp(eye.z, bb.minZ, bb.maxZ));
        Vec3 to = nearest.subtract(eye);
        if (to.lengthSqr() < 0.25) {
            return true; // touching or inside: can always hit
        }
        return Vec3.directionFromRotation(pitch, yaw).dot(to.normalize()) > 0.75;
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

    private static boolean usefulPotion(ItemStack s) {
        if (s.isEmpty() || !s.is(Items.POTION)) {
            return false;
        }
        PotionContents contents = s.get(DataComponents.POTION_CONTENTS);
        if (contents == null) {
            return false;
        }
        for (MobEffectInstance effect : contents.getAllEffects()) {
            var id = effect.getEffect().value();
            if (id == MobEffects.INSTANT_HEALTH.value()
                    || id == MobEffects.REGENERATION.value()
                    || id == MobEffects.ABSORPTION.value()
                    || id == MobEffects.RESISTANCE.value()) {
                return true;
            }
        }
        return false;
    }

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

    static boolean isGapple(ItemStack s) {
        return s.is(Items.GOLDEN_APPLE) || s.is(Items.ENCHANTED_GOLDEN_APPLE);
    }

    private static int findHotbarItem(LocalPlayer p, net.minecraft.world.item.Item item) {
        for (int i = 0; i < 9; i++) {
            if (p.getInventory().getItem(i).is(item)) {
                return i;
            }
        }
        return -1;
    }

    private static int findGappleSlot(LocalPlayer p) {
        for (int i = 0; i < 9; i++) {
            if (p.getInventory().getItem(i).is(Items.ENCHANTED_GOLDEN_APPLE)) {
                return i;
            }
        }
        for (int i = 0; i < 9; i++) {
            if (p.getInventory().getItem(i).is(Items.GOLDEN_APPLE)) {
                return i;
            }
        }
        return -1;
    }

    private static int findPotionSlot(LocalPlayer p) {
        for (int i = 0; i < 9; i++) {
            if (usefulPotion(p.getInventory().getItem(i))) {
                return i;
            }
        }
        return -1;
    }

    /**
     * Eats / drinks to recover. {@code urgent} (fleeing) keeps going while
     * hurt; the normal case stops at healAt.
     */
    private static void healTick(Minecraft mc, LocalPlayer p, boolean urgent) {
        Ht1Config cfg = Ht1Client.config;
        double goal = urgent ? p.getMaxHealth() : cfg.healAt;
        if (p.getHealth() >= goal || p.getFoodData().getFoodLevel() < 6) {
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
        boolean gapple = isGapple(p.getInventory().getItem(slot));
        if (!gapple && p.getFoodData().getFoodLevel() >= 20) {
            // regular food does nothing at full hunger: don't retry forever
            stopHealing(p);
            return;
        }
        if (!consuming) {
            consuming = true;
            slotBeforeConsume = p.getInventory().getSelectedSlot();
        }
        selectSlot(p, slot);
        int now = p.tickCount;
        if (!p.isUsingItem() && now - lastUseItemTick >= 4 && now - slotSwitchedTick >= 1) {
            lastUseItemTick = now;
            consumeAttemptTick = now;
            mc.gameMode.useItem(p, InteractionHand.MAIN_HAND);
            rightClickFlashUntil = now + 2;
        } else if (!p.isUsingItem() && now - consumeAttemptTick > 8) {
            // the item refused to start (not edible right now): give up
            stopHealing(p);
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
            slotBeforeConsume = -1;
        }
    }
}
