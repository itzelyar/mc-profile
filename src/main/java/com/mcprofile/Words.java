package com.mcprofile;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.locale.Language;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** Says in words what is different in a profile, for example "FOV: 90". */
final class Words {
    /** What is different between a profile and the game as it is now. */
    record Differences(List<String> settings, List<String> keys, List<String> packs, List<String> mods) {
        int count() { return this.settings.size() + this.keys.size() + this.packs.size() + this.mods.size(); }
    }

    /** Names in the settings file that are not the same as in the menus. */
    private static final Map<String, String> NAMES = Map.ofEntries(
            Map.entry("mouseSensitivity", "options.sensitivity"), Map.entry("maxFps", "options.framerateLimit"), Map.entry("enableVsync", "options.vsync"), Map.entry("bobView", "options.viewBobbing"),
            Map.entry("invertXMouse", "options.invertMouseX"), Map.entry("invertYMouse", "options.invertMouseY"), Map.entry("toggleCrouch", "key.sneak"), Map.entry("toggleSprint", "key.sprint"),
            Map.entry("toggleAttack", "key.attack"), Map.entry("toggleUse", "key.use"), Map.entry("graphicsPreset", "options.graphics.preset"), Map.entry("chatVisibility", "options.chat.visibility"),
            Map.entry("chatOpacity", "options.chat.opacity"), Map.entry("chatLineSpacing", "options.chat.line_spacing"), Map.entry("chatScale", "options.chat.scale"), Map.entry("chatWidth", "options.chat.width"),
            Map.entry("chatHeightFocused", "options.chat.height.focused"), Map.entry("chatHeightUnfocused", "options.chat.height.unfocused"), Map.entry("chatDelay", "options.chat.delay"),
            Map.entry("chatColors", "options.chat.color"), Map.entry("chatLinks", "options.chat.links"), Map.entry("chatLinksPrompt", "options.chat.links.prompt"),
            Map.entry("textBackgroundOpacity", "options.accessibility.text_background_opacity"), Map.entry("menuBackgroundBlurriness", "options.accessibility.menu_background_blurriness"),
            Map.entry("highContrast", "options.accessibility.high_contrast"), Map.entry("narrator", "options.narrator"), Map.entry("fovEffectScale", "options.fovEffectScale"),
            Map.entry("attackIndicator", "options.attackIndicator"), Map.entry("ao", "options.ao"), Map.entry("showSubtitles", "options.showSubtitles"), Map.entry("directionalAudio", "options.directionalAudio"));

    /** Settings that are a number in the file and a word in the menus. */
    private static final Map<String, List<String>> CHOICES = Map.of(
            "attackIndicator", List.of("options.off", "options.attack.crosshair", "options.attack.hotbar"),
            "chatVisibility", List.of("options.chat.visibility.full", "options.chat.visibility.system", "options.chat.visibility.hidden"),
            "narrator", List.of("options.narrator.off", "options.narrator.all", "options.narrator.chat", "options.narrator.system"),
            "prioritizeChunkUpdates", List.of("options.prioritizeChunkUpdates.none", "options.prioritizeChunkUpdates.byPlayer", "options.prioritizeChunkUpdates.nearby"),
            "particles", List.of("options.particles.all", "options.particles.decreased", "options.particles.minimal"));

    private Words() {}

    static String name(String option) {
        for (String key : new String[]{NAMES.getOrDefault(option, "options." + option), "options." + snake(option)}) if (exists(key)) return clean(I18n.get(key));
        if (option.startsWith("soundCategory_")) {
            String key = "soundCategory." + option.substring(14);
            return exists(key) ? I18n.get(key) : option.substring(14);
        }
        if (option.startsWith("modelPart_") && exists("options.modelPart." + option.substring(10))) return I18n.get("options.modelPart." + option.substring(10));
        String words = snake(option).replace('_', ' ');
        return words.isEmpty() ? option : words.substring(0, 1).toUpperCase(Locale.ROOT) + words.substring(1);
    }

    private static boolean exists(String key) { return Language.getInstance().has(key); }

    private static String clean(String text) { return text.replaceAll("\\s*[:：]?\\s*%s.*", "").strip(); }

    /** renderDistance -> render_distance */
    private static String snake(String name) { return name.replaceAll("([a-z0-9])([A-Z])", "$1_$2").toLowerCase(Locale.ROOT); }

    static String value(String option, String value) {
        String v = value.length() > 1 && value.startsWith("\"") && value.endsWith("\"") ? value.substring(1, value.length() - 1) : value;
        if (option.startsWith("toggle") && exists("options.key.hold")) return I18n.get(v.equals("true") ? "options.key.toggle" : "options.key.hold");
        if (v.equals("true")) return I18n.get("options.on");
        if (v.equals("false")) return I18n.get("options.off");
        try {
            double number = Double.parseDouble(v);
            if (option.equals("fov")) return String.valueOf(Math.round(number * 40 + 70));
            if (option.equals("maxFps") && number >= 260) return I18n.get("options.framerateLimit.max");
            if (option.equals("mouseSensitivity")) return Math.round(number * 200) + "%";
            if (option.equals("guiScale") && number == 0) return I18n.get("options.guiScale.auto");
            List<String> choices = CHOICES.get(option);
            if (choices != null && number >= 0 && number < choices.size() && exists(choices.get((int) number))) return I18n.get(choices.get((int) number));
            if (v.contains(".")) return Math.round(number * 100) + "%";
            return v;
        } catch (NumberFormatException e) {
            return v.length() > 24 ? v.substring(0, 24) + "..." : v.replace('_', ' ');
        }
    }

    static String key(String saved) {
        try {
            return InputConstants.getKey(saved).getDisplayName().getString();
        } catch (Exception e) {
            return saved;
        }
    }

    /** file/Faithful 32x.zip -> Faithful 32x */
    static String pack(String id) { return id.replaceFirst("^file/", "").replaceFirst("\\.zip$", ""); }

    private static List<String> shownPacks(String json) {
        List<String> list = new ArrayList<>();
        for (String id : GameOptions.list(json)) if (!id.equals("vanilla") && !id.equals("fabric")) list.add(pack(id));
        return list;
    }

    static Differences differences(Profile p, Map<String, String> now) {
        Differences d = new Differences(new ArrayList<>(), new ArrayList<>(), new ArrayList<>(), new ArrayList<>());
        if (p.settings) p.options.forEach((name, value) -> {
            if (now.containsKey(name) && !now.get(name).equals(value) && GameOptions.part(name) == GameOptions.Part.SETTINGS) d.settings.add(name(name) + ": " + value(name, value));
        });
        if (p.keys) p.binds.forEach((name, value) -> {
            if (now.containsKey(name) && !now.get(name).equals(value) && GameOptions.part(name) == GameOptions.Part.KEYS) d.keys.add(I18n.get(name.substring(4)) + ": " + key(value));
        });
        String packs = p.looks.get("resourcePacks");
        if (p.packs && packs != null) {
            List<String> mine = shownPacks(packs);
            if (!mine.equals(shownPacks(now.get("resourcePacks")))) d.packs.addAll(mine.isEmpty() ? List.of(I18n.get("gui.mcprofile.no_packs")) : mine);
        }
        if (p.mods) for (Mods.Info mod : Mods.list()) {
            Boolean wanted = p.modsOn.get(mod.id());
            if (wanted != null && wanted != mod.on()) d.mods.add(mod.name() + ": " + I18n.get(wanted ? "options.on" : "options.off"));
        }
        return d;
    }
}
