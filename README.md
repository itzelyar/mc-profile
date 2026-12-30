# MC Profile

Profiles for Minecraft **Fabric 26.2, 26.3 and 26.4**. Every profile has its own settings, key binds, resource packs and mods, and you change between them while you play. No restart.

## What it does

- **J** opens the menu. Click a profile, or press its number: **J**, then **2**, and you play with your second profile
- You also find it at the top right of the title screen and of the pause menu
- **Settings:** FOV, sounds, render distance, mouse, chat and so on. Every profile has its own
- **Key binds:** also the keys of other mods. Only the keys of MC Profile itself are the same everywhere, so you always find the menu
- **Resource packs**
- **Mods:** choose which ones are on in a profile. They go on and off while the game runs. The mod [Hotwire](https://modrinth.com/mod/irenehotwire) does that part, so you need it too
- **Get mods:** the second tab of the mods screen finds mods on [Modrinth](https://modrinth.com) for your version of the game. Click **Get**, and the mod is downloaded and comes into the game, together with the mods that it needs. It is on in the profile that you got it for, and off in your other ones. This needs Hotwire too
- **It saves by itself.** What you change belongs to the profile that you use at that moment
- **New profile** starts as a copy of the one you use, or as one of the ready-made ones: PvP, More FPS, Beautiful
- Every part of a profile can be turned off. A profile can, for example, only change your mods and leave your settings alone
- Point at a profile to see what is different in it
- There is also a key for "Next profile". It has no button at first, you can choose one in the Minecraft controls

These are always the same in all profiles: language, fullscreen, the sound device, and things that need a restart.

## What you need

- [Fabric Loader](https://fabricmc.net/use/installer/) for Minecraft 26.2, 26.3 or 26.4
- [Fabric API](https://modrinth.com/mod/fabric-api) for your version, in your `mods` folder
- [Hotwire](https://modrinth.com/mod/irenehotwire) in your `mods` folder, if your profiles should have different mods. Without it everything else still works

The first time that a profile changes your mods, Hotwire shows a short note. Read it and click "I understand". The same goes for the first time that you get a mod. Only get mods that you trust: Modrinth checks them, but nobody can promise that every mod is safe.

## Good to know

- Some mods can't be turned off while the game runs, for example mods with new blocks or items, and Sodium. The list shows that next to the mod. Hotwire's own menu (**H**) can turn off mods with blocks for your next start, and your profile remembers it
- A few mods can only change when you are not on a server or not in a world. Then the menu tells you and has a button for it
- Some mods that you get, for example Sodium, Lithium and mods with blocks, can only come in when the game starts. Your mods screen shows them with "At the next start", and there you can also say that you don't want them
- To delete a mod from your computer, take its jar out of your `mods` folder
- The settings that other mods keep in their own files (for example the extra settings of Sodium) are the same in all profiles
- Your profiles are in `config/mcprofile/profiles.json`. The first time, MC Profile also makes a copy of your old settings: `config/mcprofile/options-before.txt`

## Get the jar

**Actions** tab, newest green build of "Build mod jar", download **mcprofile-jar** at the bottom, unzip it, and put the jar into your `mods` folder.

MC Profile uses Hotwire through its official API for other mods. Hotwire is made by Moonshee and is not a part of this mod. The mods in the "Get mods" tab come straight from Modrinth, and each one has a button that opens its page there. MC Profile is not made by Modrinth.

## For developers

`src/main/java` is the mod, built for 26.2. The few things that are different in 26.4 are in `v264`, and both come into the same jar. Everything outside of `com.mcprofile.v262` and `com.mcprofile.v264` has to compile to exactly the same classes for both versions. `gradle build` checks that.
