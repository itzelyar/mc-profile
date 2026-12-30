package com.mcprofile;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import net.fabricmc.loader.api.FabricLoader;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/** All profiles, in config/mcprofile/profiles.json. */
final class Store {
    static final class Data {
        String active = "";
        List<Profile> profiles = new ArrayList<>();
        /** True while the game goes to another profile. If it is still true at the start, the game was closed in the middle. */
        boolean unfinished;
        /** True while mods are turned on or off. */
        boolean changingMods;
        /** At the start of the game, turn mods on and off by itself. False after the game was closed while it did that. */
        boolean modsAtStart = true;
        /** The button on the title screen and in the pause menu. */
        boolean menuButton = true;
        /** Mods that were downloaded and aren't in the lists of the profiles yet, and the profile that they are for. */
        Map<String, String> newMods = new TreeMap<>();
    }

    private static final Path FOLDER = FabricLoader.getInstance().getConfigDir().resolve("mcprofile");
    private static final Path FILE = FOLDER.resolve("profiles.json");
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();

    static Data data = new Data();
    private static boolean ready;

    private Store() {}

    /** False until the game has started. */
    static boolean ready() { return ready; }

    static void load() {
        try {
            if (Files.exists(FILE)) {
                Data read = GSON.fromJson(Files.readString(FILE), Data.class);
                if (read != null) data = read;
            }
        } catch (Exception e) {
            McProfile.LOGGER.warn("Can't read {}", FILE, e);
            try {
                Files.move(FILE, FILE.resolveSibling("profiles.json.broken"), StandardCopyOption.REPLACE_EXISTING);
            } catch (Exception ignored) { }
        }
        if (data.profiles == null) data.profiles = new ArrayList<>();
        if (data.newMods == null) data.newMods = new TreeMap<>();
        data.profiles.removeIf(p -> p == null);
        data.profiles.forEach(Profile::check);
        if (data.profiles.isEmpty()) { // the first time: the game as it is now is the first profile
            GameOptions.backUp(FOLDER.resolve("options-before.txt"));
            Profile first = new Profile();
            first.name = "Normal";
            data.profiles.add(first);
            data.active = first.id;
            GameOptions.capture(first);
            data.unfinished = false;
            ready = true;
            save();
        }
        ready = true;
    }

    static Profile active() {
        for (Profile p : data.profiles) if (p.id.equals(data.active)) return p;
        Profile first = data.profiles.getFirst();
        data.active = first.id;
        return first;
    }

    static void save() {
        if (!ready) return;
        try {
            Files.createDirectories(FOLDER);
            Path temporary = FILE.resolveSibling("profiles.json.new");
            Files.writeString(temporary, GSON.toJson(data));
            Files.move(temporary, FILE, StandardCopyOption.REPLACE_EXISTING);
        } catch (Exception e) {
            McProfile.LOGGER.warn("Can't save {}", FILE, e);
        }
    }

    /** "PvP", and if there is one already "PvP 2". */
    static String freeName(String name) {
        for (int i = 1; ; i++) {
            String n = i == 1 ? name : name + " " + i;
            if (data.profiles.stream().noneMatch(p -> p.name.equalsIgnoreCase(n))) return n;
        }
    }
}
