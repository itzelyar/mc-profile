package com.mcprofile;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;

/** One profile: a name, a picture, and how the game is in it. */
final class Profile {
    String id = UUID.randomUUID().toString().substring(0, 8);
    String name = "", icon = "home";
    /** The parts that this profile changes. A part that is off stays as it was in the profile before. */
    boolean settings = true, keys = true, packs = true, mods = true;
    /** The version of the settings file, so that the game can bring old settings up to date. */
    String version = "";
    /** Lines of the settings file: name and value. */
    Map<String, String> options = new LinkedHashMap<>(), binds = new LinkedHashMap<>(), looks = new LinkedHashMap<>();
    /** Which mods are on. A mod that isn't here stays as it is. */
    Map<String, Boolean> modsOn = new TreeMap<>();

    Profile copy(String name, String icon) {
        Profile p = new Profile();
        p.name = name;
        p.icon = icon;
        p.settings = this.settings;
        p.keys = this.keys;
        p.packs = this.packs;
        p.mods = this.mods;
        p.version = this.version;
        p.options.putAll(this.options);
        p.binds.putAll(this.binds);
        p.looks.putAll(this.looks);
        p.modsOn.putAll(this.modsOn);
        return p;
    }

    /** After reading a file: nothing may be missing. */
    void check() {
        if (this.id == null || this.id.isBlank()) this.id = UUID.randomUUID().toString().substring(0, 8);
        if (this.name == null) this.name = "";
        if (this.icon == null || !Icons.ALL.containsKey(this.icon)) this.icon = "home";
        if (this.version == null) this.version = "";
        if (this.options == null) this.options = new LinkedHashMap<>();
        if (this.binds == null) this.binds = new LinkedHashMap<>();
        if (this.looks == null) this.looks = new LinkedHashMap<>();
        if (this.modsOn == null) this.modsOn = new TreeMap<>();
        for (Map<String, ?> map : java.util.List.of(this.options, this.binds, this.looks, this.modsOn)) map.values().removeIf(java.util.Objects::isNull);
    }
}
