package com.mcprofile;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonParser;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Options;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Reads and changes the settings of the running game. It uses the game's own settings file (options.txt) for that, so it works
 * with every setting and with the keys of every mod.
 */
final class GameOptions {
    enum Part { SETTINGS, KEYS, PACKS, SHARED }

    /** These belong to your computer or to the game itself. They are the same in all profiles. */
    private static final Set<String> SHARED = Set.of("version", "lang", "lastServer", "soundDevice",
            "fullscreen", "exclusiveFullscreen", "fullscreenResolution", "macFullscreenMenuVisibility", "overrideWidth", "overrideHeight", "debugGuiScale", // the window
            "preferredGraphicsBackend", "preferDXGIPresent", "useNativeTransport", "syncChunkWrites", "glDebugVerbosity", "startedCleanly", "quitShortcuts", "ctrlClickEmulatesRightClick", // the computer
            "tutorialStep", "skipMultiplayerWarning", "skipRealms32bitWarning", "joinedFirstServer", "hideBundleTutorial", "onboardAccessibility", // what you have seen already
            "telemetryOptInExtra", "allowServerListing", "hideMatchedNames", "hideServerAddress", "onlyShowSecureChat", "realmsNotifications", "inGameNotification", "sharePresence");

    private GameOptions() {}

    static Part part(String name) {
        if (name.startsWith("key_")) return name.startsWith("key_key.mcprofile.") ? Part.SHARED : Part.KEYS; // our own keys are always the same, or you couldn't find the way back
        if (name.equals("resourcePacks") || name.equals("incompatibleResourcePacks")) return Part.PACKS;
        return SHARED.contains(name) ? Part.SHARED : Part.SETTINGS;
    }

    private static Path file() { return Minecraft.getInstance().options.getFile().toPath(); }

    /** All settings as they are in the game now. */
    static Map<String, String> read() {
        Map<String, String> lines = new LinkedHashMap<>();
        try {
            Minecraft.getInstance().options.save();
            for (String line : Files.readAllLines(file())) {
                int i = line.indexOf(':');
                if (i > 0) lines.put(line.substring(0, i), line.substring(i + 1));
            }
        } catch (Exception e) {
            McProfile.LOGGER.warn("Can't read the settings", e);
        }
        return lines;
    }

    static void backUp(Path to) {
        try {
            if (Files.exists(to) || !Files.exists(file())) return;
            Files.createDirectories(to.getParent());
            Files.copy(file(), to);
        } catch (Exception e) {
            McProfile.LOGGER.warn("Can't make a copy of the settings", e);
        }
    }

    /** Puts the game as it is now into this profile. Keys of mods that are off stay as they were. */
    static void capture(Profile p) {
        Map<String, String> now = read();
        if (now.isEmpty()) return;
        p.version = now.getOrDefault("version", p.version);
        now.forEach((name, value) -> {
            switch (part(name)) {
                case SETTINGS -> { if (p.settings) p.options.put(name, value); }
                case KEYS -> { if (p.keys) p.binds.put(name, value); }
                case PACKS -> { if (p.packs) p.looks.put(name, value); }
                case SHARED -> { }
            }
        });
    }

    /** What this profile wants, without the resource packs. */
    private static Map<String, String> wanted(Profile p) {
        Map<String, String> wanted = new LinkedHashMap<>();
        if (p.settings) wanted.putAll(p.options);
        if (p.keys) wanted.putAll(p.binds);
        wanted.keySet().removeIf(name -> part(name) == Part.SHARED || part(name) == Part.PACKS);
        return wanted;
    }

    private static boolean isOlder(String version, String than) {
        try {
            return Integer.parseInt(version) < Integer.parseInt(than);
        } catch (NumberFormatException e) {
            return false;
        }
    }

    /** Changes the settings and keys of the running game to those of this profile. */
    static void apply(Profile p) {
        Minecraft mc = Minecraft.getInstance();
        Options options = mc.options;
        Map<String, String> lines = read();
        if (lines.isEmpty()) return;
        // a profile from an older version of the game: the game itself knows the new names of the settings, when the file says how old it is
        boolean old = isOlder(p.version, lines.get("version")), same = !old;
        if (old) {
            lines.keySet().removeIf(name -> p.settings && part(name) == Part.SETTINGS || p.keys && part(name) == Part.KEYS);
            lines.put("version", p.version);
        }
        for (var e : wanted(p).entrySet()) {
            if (!lines.containsKey(e.getKey()) && !old) continue; // the key of a mod that is off, or a setting from another version
            if (!e.getValue().equals(lines.put(e.getKey(), e.getValue()))) same = false;
        }
        if (same) return;
        int scale = options.guiScale().get(), mipmaps = options.mipmapLevels().get();
        boolean unicode = options.forceUnicodeFont().get();
        try {
            StringBuilder text = new StringBuilder();
            lines.forEach((name, value) -> text.append(name).append(':').append(value).append('\n'));
            Files.writeString(file(), text);
        } catch (Exception e) {
            McProfile.LOGGER.warn("Can't write the settings", e);
            return;
        }
        KeyMapping.releaseAll();
        options.load();
        if (options.guiScale().get() != scale || options.forceUnicodeFont().get() != unicode) mc.resizeGui();
        if (options.mipmapLevels().get() != mipmaps) {
            mc.updateMaxMipLevel(options.mipmapLevels().get());
            mc.delayTextureReload();
        }
        options.save(); // this also tells the server about your skin parts and so on
    }

    /** The names of all keys that the game knows now. */
    static Set<String> keys() {
        Set<String> names = new HashSet<>();
        for (KeyMapping key : Minecraft.getInstance().options.keyMappings) names.add(key.getName());
        return names;
    }

    /** Mods that were turned on bring their keys. They get what this profile has for them, and nothing else changes. */
    static void applyNewKeys(Profile p, Set<String> before) {
        if (!p.keys) return;
        Options options = Minecraft.getInstance().options;
        boolean changed = false;
        for (KeyMapping key : options.keyMappings) {
            String wanted = p.binds.get("key_" + key.getName());
            if (before.contains(key.getName()) || wanted == null || wanted.equals(key.saveString()) || part("key_" + key.getName()) == Part.SHARED) continue;
            key.setKey(InputConstants.getKey(wanted));
            changed = true;
        }
        if (!changed) return;
        KeyMapping.resetMapping();
        options.save();
    }

    /** Resource packs: true when the game loads them now. */
    static boolean applyPacks(Profile p) {
        String packs = p.looks.get("resourcePacks");
        if (!p.packs || packs == null) return false;
        Minecraft mc = Minecraft.getInstance();
        var repository = mc.getResourcePackRepository();
        List<String> before = List.copyOf(repository.getSelectedIds());
        repository.reload(); // finds packs that are new in the folder
        mc.options.resourcePacks = new ArrayList<>(list(packs));
        mc.options.incompatibleResourcePacks = new ArrayList<>(list(p.looks.get("incompatibleResourcePacks")));
        mc.options.loadSelectedResourcePacks(repository);
        mc.options.save();
        if (before.equals(List.copyOf(repository.getSelectedIds()))) return false;
        mc.reloadResourcePacks();
        return true;
    }

    /** ["vanilla","file/Faithful.zip"] */
    static List<String> list(String json) {
        List<String> list = new ArrayList<>();
        try {
            if (json != null && JsonParser.parseString(json) instanceof JsonArray array) for (JsonElement e : array) list.add(e.getAsString());
        } catch (Exception e) {
            McProfile.LOGGER.warn("Can't read the list of resource packs: {}", json);
        }
        return list;
    }
}
