package com.mcprofile;

import java.util.List;
import java.util.Map;

/** Ready-made profiles. They start as a copy of the profile that you use, and then a few settings are different. */
enum Templates {
    COPY("home", Map.of()),
    PVP("sword", Map.ofEntries(Map.entry("fov", "0.5"), Map.entry("fovEffectScale", "0.0"), Map.entry("bobView", "false"), Map.entry("damageTiltStrength", "0.0"), Map.entry("screenEffectScale", "0.0"),
            Map.entry("renderClouds", "\"false\""), Map.entry("particles", "2"), Map.entry("entityShadows", "false"), Map.entry("autoJump", "false"), Map.entry("vignette", "false"),
            Map.entry("enableVsync", "false"), Map.entry("maxFps", "260"), Map.entry("graphicsPreset", "\"custom\""))),
    FPS("bolt", Map.ofEntries(Map.entry("graphicsPreset", "\"custom\""), Map.entry("renderDistance", "6"), Map.entry("simulationDistance", "5"), Map.entry("renderClouds", "\"false\""), Map.entry("particles", "2"),
            Map.entry("entityShadows", "false"), Map.entry("ao", "false"), Map.entry("biomeBlendRadius", "0"), Map.entry("entityDistanceScaling", "0.5"), Map.entry("cutoutLeaves", "false"), Map.entry("improvedTransparency", "false"),
            Map.entry("vignette", "false"), Map.entry("weatherRadius", "3"), Map.entry("chunkSectionFadeInTime", "0.0"), Map.entry("menuBackgroundBlurriness", "0"), Map.entry("enableVsync", "false"), Map.entry("maxFps", "260"))),
    NICE("star", Map.ofEntries(Map.entry("graphicsPreset", "\"custom\""), Map.entry("renderDistance", "16"), Map.entry("simulationDistance", "10"), Map.entry("renderClouds", "\"true\""), Map.entry("particles", "0"),
            Map.entry("entityShadows", "true"), Map.entry("ao", "true"), Map.entry("biomeBlendRadius", "4"), Map.entry("entityDistanceScaling", "1.5"), Map.entry("cutoutLeaves", "true"), Map.entry("improvedTransparency", "true"),
            Map.entry("vignette", "true"), Map.entry("weatherRadius", "10"), Map.entry("bobView", "true")));

    static final List<Templates> ALL = List.of(values());

    final String icon;
    private final Map<String, String> options;

    Templates(String icon, Map<String, String> options) {
        this.icon = icon;
        this.options = options;
    }

    String key() { return "gui.mcprofile.new." + this.name().toLowerCase(java.util.Locale.ROOT); }

    /** Only settings that this version of the game has. */
    Profile make(Profile from, String name) {
        Profile p = from.copy(name, this == COPY ? from.icon : this.icon);
        if (this != COPY) p.settings = true;
        this.options.forEach((option, value) -> p.options.computeIfPresent(option, (o, old) -> value));
        return p;
    }
}
