package dev.nsc64.ht1;

import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import org.lwjgl.glfw.GLFW;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public final class Ht1Client implements ClientModInitializer {
    public static final String MOD_ID = "ht1";
    public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);

    public static Ht1Config config = new Ht1Config();

    private static KeyMapping toggleKey;
    private static KeyMapping menuKey;

    @Override
    public void onInitializeClient() {
        config = Ht1Config.load();

        toggleKey = KeyBindingHelper.registerKeyBinding(new KeyMapping(
                "key.ht1.toggle",
                InputConstants.Type.KEYSYM,
                GLFW.GLFW_KEY_G,
                KeyMapping.Category.MISC));

        menuKey = KeyBindingHelper.registerKeyBinding(new KeyMapping(
                "key.ht1.menu",
                InputConstants.Type.KEYSYM,
                GLFW.GLFW_KEY_O,
                KeyMapping.Category.MISC));

        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            // Debug view: reuse vanilla's F3+B hitbox + gaze-line rendering.
            if (client.debugEntries != null && client.player != null
                    && client.debugEntries.isCurrentlyEnabled(net.minecraft.client.gui.components.debug.DebugScreenEntries.ENTITY_HITBOXES)
                    != config.debugHitboxes) {
                client.debugEntries.toggleStatus(net.minecraft.client.gui.components.debug.DebugScreenEntries.ENTITY_HITBOXES);
            }
            while (toggleKey.consumeClick()) {
                config.enabled = !config.enabled;
                config.save();
                flash(client, "HT1 " + (config.enabled ? "ON" : "OFF"));
            }
            while (menuKey.consumeClick()) {
                client.setScreen(new Ht1Screen(client.screen));
            }
            PvpBot.tick(client);
        });

        LOGGER.info("[ht1] loaded, enabled={}", config.enabled);
    }

    private static void flash(Minecraft client, String text) {
        if (client.player != null) {
            client.player.displayClientMessage(Component.literal("[HT1] " + text), true);
        }
    }
}
