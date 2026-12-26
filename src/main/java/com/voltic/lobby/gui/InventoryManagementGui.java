package com.voltic.lobby.gui;

import com.voltic.lobby.LobbyPlugin;
import com.voltic.lobby.inventory.PerWorldInventoryManager;
import com.voltic.lobby.util.ItemBuilder;
import com.voltic.lobby.util.TextUtil;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Interactive In-Game GUI for managing Per-World Inventories, isolated data categories,
 * world groups, and excluded worlds.
 */
public class InventoryManagementGui {

    public static final String GUI_TITLE = "<bold><gradient:#00f2fe:#4facfe>Per-World Inventories</gradient></bold>";
    public static final NamespacedKey ACTION_KEY = new NamespacedKey("lobby", "inv_mgmt_action");
    public static final NamespacedKey WORLD_NAME_KEY = new NamespacedKey("lobby", "inv_mgmt_world");
    public static final NamespacedKey CATEGORY_KEY = new NamespacedKey("lobby", "inv_mgmt_category");

    public static void open(@NotNull Player player, @NotNull LobbyPlugin plugin) {
        if (!player.hasPermission("lobby.admin.gui")) {
            player.sendMessage(TextUtil.parse("<red>You do not have permission to manage per-world inventories.</red>"));
            return;
        }

        InventoryManagementGuiHolder holder = new InventoryManagementGuiHolder();
        Inventory inv = Bukkit.createInventory(holder, 54, TextUtil.parse(GUI_TITLE));
        holder.setInventory(inv);

        refresh(inv, plugin);
        player.openInventory(inv);
        player.playSound(player.getLocation(), Sound.BLOCK_CHEST_OPEN, 0.7f, 1.2f);
    }

    public static void refresh(@NotNull Inventory inv, @NotNull LobbyPlugin plugin) {
        PerWorldInventoryManager mgr = plugin.getInventoryManager();
        inv.clear();

        ItemStack filler = ItemBuilder.from(Material.GRAY_STAINED_GLASS_PANE)
                .name(Component.text(" "))
                .build();

        // Fill top 3 rows and bottom row as clean frame
        for (int i = 0; i < 27; i++) {
            inv.setItem(i, filler);
        }
        for (int i = 45; i < 54; i++) {
            inv.setItem(i, filler);
        }

        // Slot 4: Master Enable/Disable Toggle
        boolean enabled = mgr.isEnabled();
        inv.setItem(4, ItemBuilder.from(enabled ? Material.ENDER_CHEST : Material.CHEST)
                .name("<gradient:#00f2fe:#4facfe><bold>Per-World Inventories</bold></gradient>")
                .loreStrings(
                        "<gray>Isolates player inventories and states across</gray>",
                        "<gray>individual worlds or shared world groups.</gray>",
                        "",
                        "<white>Status: " + statusTag(enabled),
                        "<white>Groups: <gold>" + mgr.getGroups().size() + "</gold>",
                        "<white>Excluded Worlds: <gold>" + mgr.getExcludedWorlds().size() + "</gold>",
                        "<white>Bypass Perm: <gray>lobby.inventory.bypass</gray>",
                        "",
                        "<yellow>▶ Click to toggle Master Switch</yellow>"
                )
                .glow(enabled)
                .tagString(ACTION_KEY, "TOGGLE_MASTER")
                .build());

        // Row 2: Individual Data Category Toggles
        inv.setItem(10, buildCategoryItem(Material.IRON_CHESTPLATE, "Inventory & Armor",
                "Main inventory, armor slots, and offhand.", "inventory", mgr.isIsolateInventory()));
        inv.setItem(11, buildCategoryItem(Material.ENDER_EYE, "Ender Chest",
                "Ender chest contents per world/group.", "ender-chest", mgr.isIsolateEnderChest()));
        inv.setItem(12, buildCategoryItem(Material.GOLDEN_APPLE, "Health & Hunger",
                "Health, food level, saturation, and exhaustion.", "stats", mgr.isIsolateStats()));
        inv.setItem(14, buildCategoryItem(Material.EXPERIENCE_BOTTLE, "Experience (XP)",
                "XP level, progress bar, and total experience.", "xp", mgr.isIsolateXp()));
        inv.setItem(15, buildCategoryItem(Material.POTION, "Potion Effects",
                "Active potion effects per world/group.", "potion-effects", mgr.isIsolatePotionEffects()));
        inv.setItem(16, buildCategoryItem(Material.GRASS_BLOCK, "Gamemode",
                "Separate player gamemode per world/group.", "gamemode", mgr.isIsolateGamemode()));

        // Rows 4-5 (Slots 27-44): Loaded Worlds
        List<World> worlds = new ArrayList<>(Bukkit.getWorlds());
        worlds.sort(Comparator.comparing(World::getName));

        int slot = 27;
        for (World world : worlds) {
            if (slot >= 45) break;

            String name = world.getName();
            boolean excluded = mgr.isExcluded(name);
            String group = mgr.getGroupForWorld(name);
            boolean isLobby = plugin.getWorldProtectionListener() != null
                    && plugin.getWorldProtectionListener().isProtectedWorld(world);

            Material icon = excluded ? Material.BARRIER : switch (world.getEnvironment()) {
                case NETHER -> Material.NETHERRACK;
                case THE_END -> Material.END_STONE;
                default -> Material.GRASS_BLOCK;
            };

            String modeLabel;
            if (excluded) {
                modeLabel = "<red><bold>EXCLUDED</bold></red>";
            } else if (group != null) {
                modeLabel = "<aqua><bold>GROUPED</bold></aqua> <gray>(" + group + ")</gray>";
            } else {
                modeLabel = "<green><bold>ISOLATED</bold></green> <gray>(individual)</gray>";
            }

            List<String> lore = new ArrayList<>();
            lore.add("<gray>Environment: <white>" + world.getEnvironment().name() + "</white></gray>");
            if (isLobby) {
                lore.add("<gray>Type: <gold>Protected Lobby World</gold></gray>");
            }
            lore.add("<gray>State: " + modeLabel);
            lore.add("");
            lore.add("<yellow>▶ Left-Click: " + (excluded ? "Include world" : "Exclude world") + "</yellow>");
            lore.add("<aqua>▶ Right-Click: Assign to Group (Anvil)</aqua>");
            if (group != null) {
                lore.add("<red>▶ Shift-Click: Remove from group</red>");
            }

            inv.setItem(slot++, ItemBuilder.from(icon)
                    .name((excluded ? "<red>" : "<green>") + "<bold>" + name + "</bold>" + (excluded ? "</red>" : "</green>"))
                    .loreStrings(lore.toArray(new String[0]))
                    .tagString(ACTION_KEY, "WORLD_CARD")
                    .tagString(WORLD_NAME_KEY, name)
                    .build());
        }

        // Row 6: Control Bar
        inv.setItem(45, ItemBuilder.from(Material.ARROW)
                .name("<yellow><bold>← Back to Control Panel</bold></yellow>")
                .loreStrings(
                        "<gray>Return to the main configuration GUI.</gray>",
                        "",
                        "<yellow>▶ Click to go back</yellow>"
                )
                .tagString(ACTION_KEY, "BACK_ADMIN")
                .build());

        inv.setItem(48, ItemBuilder.from(Material.ANVIL)
                .name("<aqua><bold>+ Create World Group</bold></aqua>")
                .loreStrings(
                        "<gray>Create a new named group so multiple</gray>",
                        "<gray>worlds can share one inventory/state.</gray>",
                        "",
                        "<yellow>▶ Click to create (Anvil)</yellow>"
                )
                .tagString(ACTION_KEY, "CREATE_GROUP")
                .build());

        inv.setItem(49, ItemBuilder.from(Material.EMERALD)
                .name("<green><bold>Save All Online Players</bold></green>")
                .loreStrings(
                        "<gray>Snapshots every online non-bypassing</gray>",
                        "<gray>player's current state to disk asynchronously.</gray>",
                        "",
                        "<green>▶ Click to save now</green>"
                )
                .tagString(ACTION_KEY, "SAVE_ALL")
                .build());

        inv.setItem(50, ItemBuilder.from(Material.NETHER_STAR)
                .name("<gradient:#00ff87:#60efff><bold>Reload inventories.yml</bold></gradient>")
                .loreStrings(
                        "<gray>Reloads group mappings, exclusions,</gray>",
                        "<gray>and category toggles from disk.</gray>",
                        "",
                        "<yellow>▶ Click to reload</yellow>"
                )
                .tagString(ACTION_KEY, "RELOAD_INV")
                .build());

        inv.setItem(53, ItemBuilder.from(Material.BARRIER)
                .name("<red><bold>Close Menu</bold></red>")
                .tagString(ACTION_KEY, "CLOSE")
                .build());
    }

    private static ItemStack buildCategoryItem(Material material, String displayName, String desc, String categoryKey, boolean enabled) {
        return ItemBuilder.from(material)
                .name("<yellow><bold>" + displayName + "</bold></yellow>")
                .loreStrings(
                        "<gray>" + desc + "</gray>",
                        "",
                        "<white>Isolate: " + statusTag(enabled),
                        "",
                        "<yellow>▶ Click to toggle</yellow>"
                )
                .glow(enabled)
                .tagString(ACTION_KEY, "TOGGLE_CATEGORY")
                .tagString(CATEGORY_KEY, categoryKey)
                .build();
    }

    private static String statusTag(boolean enabled) {
        return enabled ? "<green><bold>ENABLED</bold></green>" : "<red><bold>DISABLED</bold></red>";
    }
}
