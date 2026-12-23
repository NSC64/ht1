package dev.nsc64.ht1.mixin;

import dev.nsc64.ht1.PvpBot;
import net.minecraft.client.player.KeyboardInput;
import net.minecraft.world.entity.player.Input;
import net.minecraft.world.phys.Vec2;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Replaces the player's real key presses with the bot's desired inputs
 * while it is controlling. Runs after vanilla computed them, so the bot
 * sees the same state the game would have used.
 */
@Mixin(KeyboardInput.class)
public class KeyboardInputMixin {

    @Inject(method = "tick", at = @At("RETURN"))
    private void ht1$override(CallbackInfo ci) {
        PvpBot.Inputs want = PvpBot.desiredInputs();
        if (want == null) {
            return;
        }
        KeyboardInput self = (KeyboardInput) (Object) this;
        self.keyPresses = new Input(
                want.forward, want.backward, want.left, want.right,
                want.jump, want.shift, want.sprint);
        ((ClientInputAccessor) (Object) self).ht1$setMoveVector(new Vec2(
                (want.left ? 1 : 0) - (want.right ? 1 : 0),
                (want.forward ? 1 : 0) - (want.backward ? 1 : 0)));
    }
}
