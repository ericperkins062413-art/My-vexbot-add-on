# VexBot Finder (addon)

Adds `/vexbot team <team> finder` (op level 2). It opens a chest menu listing every ore (default tab)
or every block in the game. Click one and every online bot on that team finds the nearest one within
24 blocks, walks/tunnels to it, breaks it, and repeats.

Menu buttons: Previous/Next page, Mode toggle (MINE keeps drops, GRIND voids them), Ores tab,
All blocks tab, Stop team.

## Build
Requires JDK 21 and Gradle.

    gradle wrapper
    ./gradlew build

Jar lands in `build/libs/`. Drop it in `mods/` next to VexBot and Fabric API (server-side only).
Check https://fabricmc.net/develop and update `gradle.properties` if the versions don't resolve.

## Hooking into VexBot's real teams
`TeamBots.java` is the only integration point. By default a team is a vanilla scoreboard team and a bot
is a fake-player member of it. If VexBot stores teams in its own registry, change `teamNames()` and
`botsOf()` to read from it.

## Auto Gear
`/vexbot team <team> autogear` (or the chestplate button in the finder menu) makes every bot on the team
gear itself up with no input: wood > wooden pickaxe > stone pickaxe > iron pickaxe, sword, full armor >
diamond pickaxe, sword, full armor. Bots find logs, stone, coal, iron and diamond themselves, exploring
(surface for trees, down to y=45/16/-58 for stone/iron/diamond) when none are in range.
Stop with the Stop button in the menu. Picking a block in the menu overrides auto gear for that team.

Crafting and smelting are virtual: materials are consumed and the result appears (armor is equipped).
No crafting table or furnace is placed.

## Survival
Any bot with a mining or gear job also gets `Survival.java` (bots with no job are left to VexBot):
- Lava: lava touching a path or a block the bot breaks is plugged with cobblestone; a bot caught in lava climbs out.
- Drowning: surfaces when air runs low.
- Eating: eats food from its inventory when hurt or hungry; if it has none it hunts cows/pigs/sheep/chickens/rabbits.
- Combat: fights any hostile mob it can see, equipping its best sword/axe first.
- Pickup: collects nearby dropped items (mob loot, overflow drops).
Bots can still die (creepers, cave falls, big groups). A dead bot's job resumes after it respawns, but its gear is lost.

## Commands
`/vexfinder <team>` opens the menu (op level 2). `/vexfinder <team> autogear` starts auto gear.
The original `/vexbot team <team> finder|autogear` form is registered too, but `/vexfinder` always
works because VexBot can't clash with it.
