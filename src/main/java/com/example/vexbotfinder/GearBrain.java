package com.example.vexbotfinder;

import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.entity.EquipmentSlot;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.registry.tag.BlockTags;
import net.minecraft.registry.tag.ItemTags;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.text.Text;

import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Predicate;

/**
 * Autonomous gear progression: wood -> stone -> iron -> diamond.
 * Once a second each bot finds the first piece of gear it doesn't have, crafts it if it holds the
 * materials, otherwise tells FinderManager which resource to go and get.
 *
 * Crafting and smelting are VIRTUAL: materials are removed from the bot's inventory and the result is
 * added (armor is equipped). Bots don't place crafting tables or furnaces.
 */
public final class GearBrain {
    private GearBrain() {}

    private static final Set<UUID> ACTIVE = ConcurrentHashMap.newKeySet();

    // ---- resource goals handed to FinderManager ----
    private record Goal(String key, Predicate<BlockState> match, int y) {}

    private static final Goal LOGS = new Goal("gear:logs", s -> s.isIn(BlockTags.LOGS), FinderManager.SURFACE);
    private static final Goal STONE = new Goal("gear:stone",
            s -> s.isOf(Blocks.STONE) || s.isOf(Blocks.DEEPSLATE), 45);
    private static final Goal COAL = new Goal("gear:coal",
            s -> s.isOf(Blocks.COAL_ORE) || s.isOf(Blocks.DEEPSLATE_COAL_ORE), 45);
    private static final Goal IRON = new Goal("gear:iron",
            s -> s.isOf(Blocks.IRON_ORE) || s.isOf(Blocks.DEEPSLATE_IRON_ORE), 16);
    private static final Goal DIAMOND = new Goal("gear:diamond",
            s -> s.isOf(Blocks.DIAMOND_ORE) || s.isOf(Blocks.DEEPSLATE_DIAMOND_ORE), -58);

    // ---- gear plan ----
    private enum Mat { WOOD, STONE, IRON, DIAMOND }

    private static final Item[] PICK  = {Items.WOODEN_PICKAXE, Items.STONE_PICKAXE, Items.IRON_PICKAXE, Items.DIAMOND_PICKAXE};
    private static final Item[] SWORD = {Items.IRON_SWORD, Items.DIAMOND_SWORD};
    private static final Item[] HELM  = {Items.IRON_HELMET, Items.DIAMOND_HELMET};
    private static final Item[] CHEST = {Items.IRON_CHESTPLATE, Items.DIAMOND_CHESTPLATE};
    private static final Item[] LEGS  = {Items.IRON_LEGGINGS, Items.DIAMOND_LEGGINGS};
    private static final Item[] BOOTS = {Items.IRON_BOOTS, Items.DIAMOND_BOOTS};

    private record Step(Item[] cls, int tier, Mat mat, int cost, int sticks, EquipmentSlot slot) {
        Item item() { return cls[tier]; }
    }

    private static final List<Step> STEPS = List.of(
            new Step(PICK, 0, Mat.WOOD, 3, 2, null),
            new Step(PICK, 1, Mat.STONE, 3, 2, null),
            new Step(PICK, 2, Mat.IRON, 3, 2, null),
            new Step(SWORD, 0, Mat.IRON, 2, 1, null),
            new Step(HELM, 0, Mat.IRON, 5, 0, EquipmentSlot.HEAD),
            new Step(CHEST, 0, Mat.IRON, 8, 0, EquipmentSlot.CHEST),
            new Step(LEGS, 0, Mat.IRON, 7, 0, EquipmentSlot.LEGS),
            new Step(BOOTS, 0, Mat.IRON, 4, 0, EquipmentSlot.FEET),
            new Step(PICK, 3, Mat.DIAMOND, 3, 2, null),
            new Step(SWORD, 1, Mat.DIAMOND, 2, 1, null),
            new Step(HELM, 1, Mat.DIAMOND, 5, 0, EquipmentSlot.HEAD),
            new Step(CHEST, 1, Mat.DIAMOND, 8, 0, EquipmentSlot.CHEST),
            new Step(LEGS, 1, Mat.DIAMOND, 7, 0, EquipmentSlot.LEGS),
            new Step(BOOTS, 1, Mat.DIAMOND, 4, 0, EquipmentSlot.FEET)
    );

    // ---- public API ----
    public static void start(MinecraftServer server, String team) {
        for (ServerPlayerEntity bot : TeamBots.botsOf(server, team)) ACTIVE.add(bot.getUuid());
    }

    public static void forget(UUID id) { ACTIVE.remove(id); }

    public static void tick(MinecraftServer server) {
        if (ACTIVE.isEmpty() || server.getTicks() % 20 != 0) return;
        for (UUID id : ACTIVE) {
            ServerPlayerEntity bot = server.getPlayerManager().getPlayer(id);
            if (bot == null || bot.isDead()) continue; // resumes after respawn (gear is lost on death)
            Goal g = nextGoal(bot);
            if (g == null) {
                ACTIVE.remove(id);
                FinderManager.stopBot(id);
                server.getPlayerManager().broadcast(
                        Text.literal(bot.getName().getString() + " finished a full set of diamond gear."), false);
            } else {
                FinderManager.setGoal(id, g.key(), g.match(), true, g.y());
            }
        }
    }

    // ---- planning ----
    /** Crafts every step it can afford, returns the resource needed for the first one it can't. */
    private static Goal nextGoal(ServerPlayerEntity bot) {
        for (Step s : STEPS) {
            if (done(bot, s)) continue;
            Goal missing = tryCraft(bot, s);
            if (missing != null) return missing;
        }
        return null;
    }

    private static boolean done(ServerPlayerEntity bot, Step s) {
        for (int t = s.tier(); t < s.cls().length; t++) if (has(bot, s.cls()[t])) return true;
        return false;
    }

    private static boolean has(ServerPlayerEntity bot, Item item) {
        for (EquipmentSlot slot : EquipmentSlot.values()) {
            if (bot.getEquippedStack(slot).isOf(item)) return true;
        }
        return count(bot, st -> st.isOf(item)) > 0;
    }

    private static Goal tryCraft(ServerPlayerEntity bot, Step s) {
        // 1) wood for sticks (+ planks if the tool itself is wooden)
        int planksNeeded = (s.mat() == Mat.WOOD ? s.cost() : 0);
        int haveSticks = count(bot, st -> st.isOf(Items.STICK));
        int stickShort = Math.max(0, s.sticks() - haveSticks);
        planksNeeded += ((stickShort + 3) / 4) * 2;
        int supply = count(bot, st -> st.isIn(ItemTags.PLANKS)) + 4 * count(bot, st -> st.isIn(ItemTags.LOGS));
        boolean firstPick = s == STEPS.get(0);
        if (supply < Math.max(planksNeeded, firstPick ? 12 : 0)) return LOGS; // grab extra wood the first time

        // 2) the main material
        switch (s.mat()) {
            case STONE -> {
                if (count(bot, st -> st.isIn(ItemTags.STONE_TOOL_MATERIALS)) < s.cost()) return STONE;
            }
            case DIAMOND -> {
                if (count(bot, st -> st.isOf(Items.DIAMOND)) < s.cost()) return DIAMOND;
            }
            case IRON -> {
                int ingots = count(bot, st -> st.isOf(Items.IRON_INGOT));
                int short_ = s.cost() - ingots;
                if (short_ > 0) {
                    int raw = count(bot, st -> st.isOf(Items.RAW_IRON));
                    if (raw < short_) return IRON;
                    int coalNeeded = (short_ + 7) / 8; // 1 coal smelts 8
                    if (count(bot, st -> st.isOf(Items.COAL)) < coalNeeded) return COAL;
                    take(bot, st -> st.isOf(Items.RAW_IRON), short_);
                    take(bot, st -> st.isOf(Items.COAL), coalNeeded);
                    give(bot, new ItemStack(Items.IRON_INGOT, short_));
                }
            }
            default -> {}
        }

        // 3) everything is available: craft
        ensurePlanks(bot, planksNeeded);
        if (stickShort > 0) {
            take(bot, st -> st.isIn(ItemTags.PLANKS), ((stickShort + 3) / 4) * 2);
            give(bot, new ItemStack(Items.STICK, ((stickShort + 3) / 4) * 4));
        }
        switch (s.mat()) {
            case WOOD -> take(bot, st -> st.isIn(ItemTags.PLANKS), s.cost());
            case STONE -> take(bot, st -> st.isIn(ItemTags.STONE_TOOL_MATERIALS), s.cost());
            case IRON -> take(bot, st -> st.isOf(Items.IRON_INGOT), s.cost());
            case DIAMOND -> take(bot, st -> st.isOf(Items.DIAMOND), s.cost());
        }
        take(bot, st -> st.isOf(Items.STICK), s.sticks());

        ItemStack result = new ItemStack(s.item());
        if (s.slot() != null) {
            ItemStack old = bot.getEquippedStack(s.slot());
            if (!old.isEmpty()) give(bot, old.copy());
            bot.equipStack(s.slot(), result);
        } else {
            give(bot, result);
        }
        return null;
    }

    // ---- inventory helpers ----
    private static void ensurePlanks(ServerPlayerEntity bot, int needed) {
        int planks = count(bot, st -> st.isIn(ItemTags.PLANKS));
        while (planks < needed && take(bot, st -> st.isIn(ItemTags.LOGS), 1)) {
            give(bot, new ItemStack(Items.OAK_PLANKS, 4));
            planks += 4;
        }
    }

    private static int count(ServerPlayerEntity bot, Predicate<ItemStack> p) {
        int n = 0;
        for (int i = 0; i < bot.getInventory().size(); i++) {
            ItemStack st = bot.getInventory().getStack(i);
            if (!st.isEmpty() && p.test(st)) n += st.getCount();
        }
        return n;
    }

    private static boolean take(ServerPlayerEntity bot, Predicate<ItemStack> p, int amount) {
        int left = amount;
        for (int i = 0; i < bot.getInventory().size() && left > 0; i++) {
            ItemStack st = bot.getInventory().getStack(i);
            if (st.isEmpty() || !p.test(st)) continue;
            int d = Math.min(left, st.getCount());
            st.decrement(d);
            left -= d;
        }
        return left == 0;
    }

    private static void give(ServerPlayerEntity bot, ItemStack stack) {
        bot.getInventory().offerOrDrop(stack);
    }
}
