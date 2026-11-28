package com.example.vexbotfinder;

import net.minecraft.block.Blocks;
import net.minecraft.command.argument.EntityAnchorArgumentType;
import net.minecraft.component.DataComponentTypes;
import net.minecraft.component.type.FoodComponent;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.EquipmentSlot;
import net.minecraft.entity.ItemEntity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.mob.MobEntity;
import net.minecraft.entity.mob.Monster;
import net.minecraft.entity.passive.AnimalEntity;
import net.minecraft.inventory.Inventory;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.registry.tag.FluidTags;
import net.minecraft.registry.tag.ItemTags;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.Hand;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.Vec3d;

import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Keeps working bots alive. Runs first every tick for any bot that has a mining/gear job:
 * escape lava + drowning, pick up nearby drops, eat, fight hostile mobs, hunt animals when starving.
 * Bots with no job (plain VexBot bots) are never touched.
 */
public final class Survival {
    private Survival() {}

    private static final Item[] WEAPONS = {
            Items.DIAMOND_SWORD, Items.IRON_SWORD, Items.STONE_SWORD, Items.WOODEN_SWORD,
            Items.DIAMOND_AXE, Items.IRON_AXE, Items.STONE_AXE, Items.WOODEN_AXE
    };
    private static final Set<EntityType<?>> FOOD_ANIMALS =
            Set.of(EntityType.COW, EntityType.PIG, EntityType.SHEEP, EntityType.CHICKEN, EntityType.RABBIT);

    private static final Map<UUID, Long> NEXT_EAT = new ConcurrentHashMap<>();

    /** @return true if the bot spent this tick on survival (so the mining loop should skip it). */
    public static boolean tick(ServerPlayerEntity bot, ServerWorld world) {
        long t = world.getTime();

        if (t % 4 == 0) pickup(bot, world);

        // 1) lava / fire / drowning
        if (bot.isInLava()) {
            plugLava(bot, world, bot.getBlockPos());
            nudge(bot, new Vec3d(0, 1, 0));
            bot.extinguish();
            return true;
        }
        if (bot.isSubmergedInWater() && bot.getAir() < 100) {
            nudge(bot, new Vec3d(0, 0.5, 0));
            return true;
        }

        // 2) eat
        boolean hurt = bot.getHealth() <= bot.getMaxHealth() - 6;
        boolean hungry = bot.getHungerManager().getFoodLevel() <= 14;
        boolean hasFood = false;
        if (hurt || hungry) hasFood = eat(bot, t);

        // 3) fight anything hostile that can see us / that we can see
        MobEntity foe = nearest(world, bot, 8, e -> e instanceof Monster);
        if (foe != null && bot.canSee(foe)) {
            fight(bot, foe);
            return true;
        }

        // 4) starving with no food: hunt an animal
        if ((hungry || hurt) && !hasFood && !hasAnyFood(bot)) {
            MobEntity prey = nearest(world, bot, 20,
                    e -> e instanceof AnimalEntity a && !a.isBaby() && FOOD_ANIMALS.contains(a.getType()));
            if (prey != null && bot.canSee(prey)) {
                fight(bot, prey);
                return true;
            }
        }
        return false;
    }

    // ---- lava ----
    /** Replaces lava in/next to the block with cobblestone (uses a block from inventory if it has one). */
    public static void plugLava(ServerPlayerEntity bot, ServerWorld world, BlockPos center) {
        plug(bot, world, center);
        for (Direction d : Direction.values()) plug(bot, world, center.offset(d));
    }

    private static void plug(ServerPlayerEntity bot, ServerWorld world, BlockPos p) {
        if (!world.getFluidState(p).isIn(FluidTags.LAVA)) return;
        takeOne(bot);
        world.setBlockState(p, Blocks.COBBLESTONE.getDefaultState());
    }

    private static void takeOne(ServerPlayerEntity bot) {
        Inventory inv = bot.getInventory();
        for (int i = 0; i < inv.size(); i++) {
            ItemStack s = inv.getStack(i);
            if (s.isIn(ItemTags.STONE_TOOL_MATERIALS) || s.isOf(Items.DIRT)) { s.decrement(1); return; }
        }
    }

    // ---- eating ----
    private static boolean hasAnyFood(ServerPlayerEntity bot) {
        for (int i = 0; i < bot.getInventory().size(); i++) {
            if (bot.getInventory().getStack(i).get(DataComponentTypes.FOOD) != null) return true;
        }
        return false;
    }

    /** @return true if the bot has (and ate, or is cooling down from) food. */
    private static boolean eat(ServerPlayerEntity bot, long now) {
        for (int i = 0; i < bot.getInventory().size(); i++) {
            ItemStack s = bot.getInventory().getStack(i);
            FoodComponent food = s.get(DataComponentTypes.FOOD);
            if (s.isEmpty() || food == null) continue;
            if (now >= NEXT_EAT.getOrDefault(bot.getUuid(), 0L)) {
                bot.getHungerManager().add(food.nutrition(), food.saturation());
                s.decrement(1);
                bot.swingHand(Hand.OFF_HAND);
                NEXT_EAT.put(bot.getUuid(), now + 32);
            }
            return true;
        }
        return false;
    }

    // ---- combat ----
    private static MobEntity nearest(ServerWorld world, ServerPlayerEntity bot, double range,
                                     java.util.function.Predicate<MobEntity> filter) {
        Box box = bot.getBoundingBox().expand(range);
        List<MobEntity> mobs = world.getEntitiesByClass(MobEntity.class, box, e -> e.isAlive() && filter.test(e));
        return mobs.stream().min(Comparator.comparingDouble(bot::squaredDistanceTo)).orElse(null);
    }

    private static void fight(ServerPlayerEntity bot, LivingEntity target) {
        equipWeapon(bot);
        bot.lookAt(EntityAnchorArgumentType.EntityAnchor.EYES, target.getEyePos());
        double dist = bot.distanceTo(target);
        if (dist > 2.8) {
            nudge(bot, target.getEntityPos().subtract(bot.getEntityPos()).normalize().multiply(0.35));
        } else if (bot.getAttackCooldownProgress(0.5f) >= 0.95f) {
            bot.attack(target);
            bot.swingHand(Hand.MAIN_HAND);
        }
    }

    private static void equipWeapon(ServerPlayerEntity bot) {
        Inventory inv = bot.getInventory();
        int bestRank = rank(bot.getMainHandStack()), bestSlot = -1;
        for (int i = 0; i < inv.size(); i++) {
            int r = rank(inv.getStack(i));
            if (r < bestRank) { bestRank = r; bestSlot = i; }
        }
        if (bestSlot >= 0) {
            ItemStack weapon = inv.getStack(bestSlot).copy();
            inv.setStack(bestSlot, bot.getMainHandStack().copy());
            bot.equipStack(EquipmentSlot.MAINHAND, weapon);
        }
    }

    private static int rank(ItemStack s) {
        for (int i = 0; i < WEAPONS.length; i++) if (s.isOf(WEAPONS[i])) return i;
        return 99;
    }

    // ---- misc ----
    private static void pickup(ServerPlayerEntity bot, ServerWorld world) {
        for (ItemEntity e : world.getEntitiesByClass(ItemEntity.class, bot.getBoundingBox().expand(2.5), i -> i.isAlive())) {
            ItemStack stack = e.getStack();
            bot.getInventory().insertStack(stack);
            if (stack.isEmpty()) e.discard();
        }
    }

    private static void nudge(ServerPlayerEntity bot, Vec3d delta) {
        Vec3d p = bot.getEntityPos().add(delta);
        bot.setVelocity(Vec3d.ZERO);
        bot.fallDistance = 0;
        bot.refreshPositionAndAngles(p.x, p.y, p.z, bot.getYaw(), bot.getPitch());
    }
}
