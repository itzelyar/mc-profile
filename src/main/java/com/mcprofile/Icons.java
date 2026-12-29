package com.mcprofile;

import java.util.LinkedHashMap;
import java.util.Map;

/** The pictures that a profile can have, and the colour that goes with each of them. */
final class Icons {
    static final Map<String, Integer> ALL = new LinkedHashMap<>();

    static {
        String[] names = {"home", "sword", "bow", "shield", "pickaxe", "bricks", "bolt", "star", "heart", "camera", "crown", "skull", "gem", "fire", "leaf", "eye", "moon", "potion", "rocket", "globe", "bed", "gamepad", "flag", "gear"};
        int[] colors = {0xFF7A6E, 0xFF7A6E, 0xD49A5C, 0x7FA8FF, 0x7CE9F7, 0xFF7A6E, 0xFFDD5C, 0xFFDD5C, 0xFF7A8E, 0xC08DFF, 0xFFDD5C, 0xD3DBE6, 0x7CE9F7, 0xFFAD55, 0x74E274, 0x74E274, 0xFFDD5C, 0xFFA3DA, 0xFF7A6E, 0x7FA8FF, 0xFF7A6E, 0xB6C2D4, 0x74E274, 0xB6C2D4};
        for (int i = 0; i < names.length; i++) ALL.put(names[i], 0xFF000000 | colors[i]);
    }

    private Icons() {}

    static int color(String icon) { return ALL.getOrDefault(icon, 0xFFFFFFFF); }
}
