package com.mcprofile;

import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.minecraft.client.KeyMapping;
import net.minecraft.resources.Identifier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** Profiles: each has its own settings, keys, resource packs and mods, and you change between them while the game runs. */
public final class McProfile implements ClientModInitializer {
    public static final String MODID = "mcprofile";
    public static final Logger LOGGER = LoggerFactory.getLogger("MC Profile");

    static KeyMapping openKey, nextKey;
    static Version version;

    public static Identifier id(String path) { return Identifier.fromNamespaceAndPath(MODID, path); }

    @Override
    public void onInitializeClient() {
        version = Version.find();
        KeyMapping.Category category = KeyMapping.Category.register(id("mcprofile"));
        openKey = key("open", InputConstants.getKey("key.keyboard.j"), category);
        nextKey = key("next", InputConstants.UNKNOWN, category);

        ClientLifecycleEvents.CLIENT_STARTED.register(client -> Store.load());
        ClientLifecycleEvents.CLIENT_STOPPING.register(client -> Switcher.stop());
        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            Switcher.tick();
            Shop.tick();
            while (openKey.consumeClick()) if (client.gui.screen() == null && Store.ready()) client.gui.setScreen(version.menu(null));
            while (nextKey.consumeClick()) Switcher.next();
        });
        version.hud(id("message"), Hud::draw);
        ScreenEvents.AFTER_INIT.register(MenuButton::add);
    }

    private static KeyMapping key(String name, InputConstants.Key key, KeyMapping.Category category) {
        return KeyMappingHelper.registerKeyMapping(new KeyMapping("key.mcprofile." + name, key.getType(), key.getValue(), category));
    }
}
