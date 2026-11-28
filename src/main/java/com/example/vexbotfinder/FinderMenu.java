package com.example.vexbotfinder;

import net.minecraft.block.Block;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.entity.player.PlayerInventory;
import net.minecraft.inventory.Inventory;
import net.minecraft.inventory.SimpleInventory;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.registry.Registries;
import net.minecraft.screen.GenericContainerScreenHandler;
import net.minecraft.screen.ScreenHandlerType;
import net.minecraft.screen.SimpleNamedScreenHandlerFactory;
import net.minecraft.screen.slot.SlotActionType;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;

import java.util.ArrayList;
import java.util.List;

/**
 * Paged 6-row chest menu (server-side only, no client mod needed).
 * Slots 0-44: blocks. Bottom row: 45 prev | 46 mode | 47 ores | 48 all blocks | 49 stop | 53 next.
 */
public class FinderMenu extends GenericContainerScreenHandler {
    private static final int PAGE_SIZE = 45;
    private static final List<Block> ALL = new ArrayList<>();
    private static final List<Block> ORES = new ArrayList<>();

    static {
        for (Block b : Registries.BLOCK) {
            if (b.asItem() == Items.AIR) continue; // fluids, fire, etc. have no item to show
            ALL.add(b);
            String path = Registries.BLOCK.getId(b).getPath();
            if (path.endsWith("_ore") || path.equals("ancient_debris") || path.equals("gilded_blackstone")) ORES.add(b);
        }
    }

    private final ServerPlayerEntity viewer;
    private final String team;
    private final SimpleInventory inv;
    private boolean oresOnly = true;
    private int page = 0;
    private FinderManager.Mode mode = FinderManager.Mode.MINE;
    private List<Block> shown = ORES;

    private FinderMenu(int syncId, PlayerInventory playerInv, SimpleInventory inv, ServerPlayerEntity viewer, String team) {
        super(ScreenHandlerType.GENERIC_9X6, syncId, playerInv, inv, 6);
        this.viewer = viewer;
        this.team = team;
        this.inv = inv;
        render();
    }

    public static void open(ServerPlayerEntity player, String team) {
        player.openHandledScreen(new SimpleNamedScreenHandlerFactory(
                (syncId, pInv, p) -> new FinderMenu(syncId, pInv, new SimpleInventory(54), (ServerPlayerEntity) p, team),
                Text.literal("Finder - team " + team)));
    }

    private int pages() { return Math.max(1, (shown.size() + PAGE_SIZE - 1) / PAGE_SIZE); }

    private void render() {
        shown = oresOnly ? ORES : ALL;
        page = Math.min(page, pages() - 1);
        for (int i = 0; i < PAGE_SIZE; i++) {
            int idx = page * PAGE_SIZE + i;
            if (idx < shown.size()) {
                Block b = shown.get(idx);
                ItemStack s = new ItemStack(b.asItem());
                s.set(net.minecraft.component.DataComponentTypes.CUSTOM_NAME,
                        Text.literal("").append(b.getName()).formatted(Formatting.WHITE));
                inv.setStack(i, s);
            } else {
                inv.setStack(i, ItemStack.EMPTY);
            }
        }
        inv.setStack(45, button(Items.ARROW, "Previous page", Formatting.YELLOW));
        inv.setStack(46, button(mode == FinderManager.Mode.MINE ? Items.DIAMOND_PICKAXE : Items.GRINDSTONE,
                "Mode: " + mode + " (click to toggle)", Formatting.AQUA));
        inv.setStack(47, button(Items.DIAMOND_ORE, "Ores" + (oresOnly ? " (selected)" : ""), Formatting.GREEN));
        inv.setStack(48, button(Items.GRASS_BLOCK, "All blocks" + (!oresOnly ? " (selected)" : ""), Formatting.GREEN));
        inv.setStack(49, button(Items.BARRIER, "Stop team '" + team + "'", Formatting.RED));
        inv.setStack(50, button(Items.PAPER, "Page " + (page + 1) + "/" + pages(), Formatting.GRAY));
        inv.setStack(53, button(Items.ARROW, "Next page", Formatting.YELLOW));
        inv.setStack(51, button(Items.IRON_CHESTPLATE, "Auto Gear: bots get their own gear", Formatting.GOLD));
        inv.setStack(52, button(Items.GRAY_STAINED_GLASS_PANE, " ", Formatting.GRAY));
    }

    private static ItemStack button(Item item, String name, Formatting color) {
        ItemStack s = new ItemStack(item);
        s.set(net.minecraft.component.DataComponentTypes.CUSTOM_NAME, Text.literal(name).formatted(color));
        return s;
    }

    @Override
    public void onSlotClick(int slot, int button, SlotActionType type, PlayerEntity player) {
        if (slot < 0 || slot >= 54) { return; } // ignore clicks in player inventory; nothing can be taken
        if (slot < PAGE_SIZE) {
            int idx = page * PAGE_SIZE + slot;
            if (idx < shown.size()) {
                Block b = shown.get(idx);
                FinderManager.start(viewer.getEntityWorld().getServer(), team, b, mode);
                viewer.sendMessage(Text.literal("Team " + team + " is now " +
                        (mode == FinderManager.Mode.MINE ? "mining " : "grinding ") + b.getName().getString()), false);
                viewer.closeHandledScreen();
            }
            return;
        }
        switch (slot) {
            case 45 -> page = Math.max(0, page - 1);
            case 53 -> page = Math.min(pages() - 1, page + 1);
            case 46 -> mode = mode == FinderManager.Mode.MINE ? FinderManager.Mode.GRIND : FinderManager.Mode.MINE;
            case 47 -> { oresOnly = true; page = 0; }
            case 48 -> { oresOnly = false; page = 0; }
            case 51 -> {
                GearBrain.start(viewer.getEntityWorld().getServer(), team);
                viewer.sendMessage(Text.literal("Team " + team + " is now gearing up on its own (wood > stone > iron > diamond)."), false);
                viewer.closeHandledScreen();
                return;
            }
            case 49 -> {
                FinderManager.stop(viewer.getEntityWorld().getServer(), team);
                viewer.sendMessage(Text.literal("Stopped team " + team), false);
                viewer.closeHandledScreen();
                return;
            }
            default -> { return; }
        }
        render();
        sendContentUpdates();
    }

    @Override
    public ItemStack quickMove(PlayerEntity player, int slot) { return ItemStack.EMPTY; }

    @Override
    public boolean canUse(PlayerEntity player) { return true; }
}
