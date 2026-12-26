package com.voltic.lobby.gui;

import com.voltic.lobby.LobbyPlugin;
import com.voltic.lobby.gui.anvil.AnvilInputGui;
import com.voltic.lobby.lobby.LobbyData;
import com.voltic.lobby.util.TextUtil;
import org.bukkit.Sound;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;
import org.jetbrains.annotations.NotNull;

import java.util.Locale;

/**
 * Listens for interactions in Admin Configuration and Lobby Worlds Management GUIs.
 */
public class GuiListener implements Listener {

    private final LobbyPlugin plugin;

    public GuiListener(@NotNull LobbyPlugin plugin) {
        this.plugin = plugin;
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onInventoryClick(InventoryClickEvent event) {
        if (!(event.getWhoClicked() instanceof Player player)) {
            return;
        }

        // --- 1. Admin Configuration GUI Handler ---
        if (event.getInventory().getHolder() instanceof AdminGuiHolder) {
            event.setCancelled(true);

            ItemStack clicked = event.getCurrentItem();
            if (clicked == null || clicked.getItemMeta() == null) {
                return;
            }

            String action = clicked.getItemMeta().getPersistentDataContainer()
                    .get(AdminConfigGui.ACTION_KEY, PersistentDataType.STRING);
            if (action == null) {
                return;
            }

            Inventory topInv = event.getView().getTopInventory();
            ClickType clickType = event.getClick();
            FileConfiguration main = plugin.getConfigManager().getMain();
            FileConfiguration chat = plugin.getConfigManager().getChat();
            FileConfiguration motd = plugin.getConfigManager().getMotd();
            FileConfiguration tab = plugin.getConfigManager().getTab();
            FileConfiguration sb = plugin.getConfigManager().getScoreboard();

            player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.6f, 1.2f);

            switch (action) {
                case "OPEN_LOBBY_MANAGER" -> {
                    GuiHistory.transition(player.getUniqueId(), () -> AdminConfigGui.open(player, plugin));
                    LobbyManagementGui.open(player, plugin);
                    return;
                }
                case "OPEN_INVENTORY_MANAGER" -> {
                    GuiHistory.transition(player.getUniqueId(), () -> AdminConfigGui.open(player, plugin));
                    InventoryManagementGui.open(player, plugin);
                    return;
                }
                case "TOGGLE_PVP" -> {
                    boolean next = !main.getBoolean("protection.pvp-enabled", false);
                    main.set("protection.pvp-enabled", next);
                    plugin.getConfigManager().getMainConfig().saveAsync();
                    if (plugin.getWorldProtectionListener() != null) {
                        plugin.getWorldProtectionListener().reloadConfig();
                    }
                    player.sendMessage(TextUtil.parse("<yellow>PvP Combat is now " + (next ? "<green><bold>ENABLED</bold></green>" : "<red><bold>DISABLED</bold></red>") + "<yellow>!</yellow>"));
                }
                case "TOGGLE_BUILD" -> {
                    if (clickType.isRightClick()) {
                        boolean nextPlace = !main.getBoolean("protection.block-place", false);
                        main.set("protection.block-place", nextPlace);
                        player.sendMessage(TextUtil.parse("<yellow>Block Placing is now " + (nextPlace ? "<green><bold>ENABLED</bold></green>" : "<red><bold>DISABLED</bold></red>") + "<yellow>!</yellow>"));
                    } else {
                        boolean nextBreak = !main.getBoolean("protection.block-break", false);
                        main.set("protection.block-break", nextBreak);
                        player.sendMessage(TextUtil.parse("<yellow>Block Breaking is now " + (nextBreak ? "<green><bold>ENABLED</bold></green>" : "<red><bold>DISABLED</bold></red>") + "<yellow>!</yellow>"));
                    }
                    plugin.getConfigManager().getMainConfig().saveAsync();
                    if (plugin.getWorldProtectionListener() != null) {
                        plugin.getWorldProtectionListener().reloadConfig();
                    }
                }
                case "TOGGLE_HUNGER" -> {
                    boolean next = !main.getBoolean("protection.hunger-depletion", false);
                    main.set("protection.hunger-depletion", next);
                    plugin.getConfigManager().getMainConfig().saveAsync();
                    if (plugin.getWorldProtectionListener() != null) {
                        plugin.getWorldProtectionListener().reloadConfig();
                    }
                    player.sendMessage(TextUtil.parse("<yellow>Hunger Depletion is now " + (next ? "<green><bold>ENABLED</bold></green>" : "<red><bold>DISABLED</bold></red>") + "<yellow>!</yellow>"));
                }
                case "TOGGLE_FALL_DAMAGE" -> {
                    boolean next = !main.getBoolean("protection.fall-damage", false);
                    main.set("protection.fall-damage", next);
                    plugin.getConfigManager().getMainConfig().saveAsync();
                    if (plugin.getWorldProtectionListener() != null) {
                        plugin.getWorldProtectionListener().reloadConfig();
                    }
                    player.sendMessage(TextUtil.parse("<yellow>Fall Damage is now " + (next ? "<green><bold>ENABLED</bold></green>" : "<red><bold>DISABLED</bold></red>") + "<yellow>!</yellow>"));
                }
                case "TOGGLE_WEATHER" -> {
                    boolean next = !main.getBoolean("protection.weather-lock", true);
                    main.set("protection.weather-lock", next);
                    plugin.getConfigManager().getMainConfig().saveAsync();
                    if (plugin.getWorldProtectionListener() != null) {
                        plugin.getWorldProtectionListener().reloadConfig();
                    }
                    player.sendMessage(TextUtil.parse("<yellow>Weather Lock is now " + (next ? "<green><bold>ENABLED</bold></green>" : "<red><bold>DISABLED</bold></red>") + "<yellow>!</yellow>"));
                }
                case "TOGGLE_CHAT" -> {
                    if (clickType.isShiftClick()) {
                        String currentFormat = chat.getString("chat.format", "");
                        GuiHistory.markTransition(player.getUniqueId());
                        AnvilInputGui.open(plugin, player, "Edit Chat Format", currentFormat, newFormat -> {
                            chat.set("chat.format", newFormat);
                            plugin.getConfigManager().getChatConfig().saveAsync();
                            plugin.getChatManager().loadConfig();
                            player.sendMessage(TextUtil.parse("<green>Chat format updated successfully!</green>"));
                            AdminConfigGui.open(player, plugin);
                        }, () -> AdminConfigGui.open(player, plugin));
                        return;
                    } else if (clickType.isRightClick()) {
                        boolean spam = chat.getBoolean("anti-spam.enabled", true);
                        chat.set("anti-spam.enabled", !spam);
                    } else {
                        boolean swear = chat.getBoolean("anti-swear.enabled", true);
                        chat.set("anti-swear.enabled", !swear);
                    }
                    plugin.getConfigManager().getChatConfig().saveAsync();
                    plugin.getChatManager().loadConfig();
                }
                case "TOGGLE_MOTD" -> {
                    if (clickType.isShiftClick()) {
                        boolean m = motd.getBoolean("motd.enabled", true);
                        motd.set("motd.enabled", !m);
                        plugin.getConfigManager().getMotdConfig().saveAsync();
                        if (plugin.getServerListPingListener() != null) {
                            plugin.getServerListPingListener().reloadConfig();
                        }
                    } else if (clickType.isRightClick()) {
                        String currentLine2 = motd.getString("motd.line2", "");
                        GuiHistory.markTransition(player.getUniqueId());
                        AnvilInputGui.open(plugin, player, "Edit MOTD Line 2", currentLine2, newLine2 -> {
                            motd.set("motd.line2", newLine2);
                            plugin.getConfigManager().getMotdConfig().saveAsync();
                            if (plugin.getServerListPingListener() != null) {
                                plugin.getServerListPingListener().reloadConfig();
                            }
                            player.sendMessage(TextUtil.parse("<green>MOTD Line 2 updated successfully!</green>"));
                            AdminConfigGui.open(player, plugin);
                        }, () -> AdminConfigGui.open(player, plugin));
                        return;
                    } else {
                        String currentLine1 = motd.getString("motd.line1", "");
                        GuiHistory.markTransition(player.getUniqueId());
                        AnvilInputGui.open(plugin, player, "Edit MOTD Line 1", currentLine1, newLine1 -> {
                            motd.set("motd.line1", newLine1);
                            plugin.getConfigManager().getMotdConfig().saveAsync();
                            if (plugin.getServerListPingListener() != null) {
                                plugin.getServerListPingListener().reloadConfig();
                            }
                            player.sendMessage(TextUtil.parse("<green>MOTD Line 1 updated successfully!</green>"));
                            AdminConfigGui.open(player, plugin);
                        }, () -> AdminConfigGui.open(player, plugin));
                        return;
                    }
                }
                case "TOGGLE_SCOREBOARD" -> {
                    if (clickType.isShiftClick()) {
                        String currentTitle = sb.getString("scoreboard.title", "");
                        GuiHistory.markTransition(player.getUniqueId());
                        AnvilInputGui.open(plugin, player, "Edit Scoreboard Title", currentTitle, newTitle -> {
                            sb.set("scoreboard.title", newTitle);
                            plugin.getConfigManager().getScoreboardConfig().saveAsync();
                            plugin.getScoreboardManager().loadConfig();
                            plugin.getScoreboardManager().updateAll();
                            player.sendMessage(TextUtil.parse("<green>Scoreboard title updated successfully!</green>"));
                            AdminConfigGui.open(player, plugin);
                        }, () -> AdminConfigGui.open(player, plugin));
                        return;
                    } else if (clickType.isRightClick()) {
                        long current = sb.getLong("scoreboard.update-interval-ticks", 20L);
                        long next = (current == 10L) ? 20L : (current == 20L ? 40L : 10L);
                        sb.set("scoreboard.update-interval-ticks", next);
                        player.sendMessage(TextUtil.parse("<yellow>Scoreboard update interval set to <gold>" + next + " ticks</gold>!</yellow>"));
                    } else {
                        boolean enabled = !sb.getBoolean("scoreboard.enabled", true);
                        sb.set("scoreboard.enabled", enabled);
                        player.sendMessage(TextUtil.parse("<yellow>Scoreboard is now " + (enabled ? "<green><bold>ENABLED</bold></green>" : "<red><bold>DISABLED</bold></red>") + "<yellow>!</yellow>"));
                    }
                    plugin.getConfigManager().getScoreboardConfig().saveAsync();
                    plugin.getScoreboardManager().loadConfig();
                    plugin.getScoreboardManager().startTask();
                    plugin.getScoreboardManager().updateAll();
                }
                case "TOGGLE_TAB" -> {
                    boolean enabled = !tab.getBoolean("tab.enabled", true);
                    tab.set("tab.enabled", enabled);
                    plugin.getConfigManager().getTabConfig().saveAsync();
                    plugin.getTabManager().loadConfig();
                    plugin.getTabManager().startTask();
                    plugin.getTabManager().updateAllPlayers();
                    player.sendMessage(TextUtil.parse("<yellow>Tablist Display is now " + (enabled ? "<green><bold>ENABLED</bold></green>" : "<red><bold>DISABLED</bold></red>") + "<yellow>!</yellow>"));
                }
                case "TOGGLE_VOID" -> {
                    boolean voidFall = !main.getBoolean("protection.void-fall.enabled", true);
                    main.set("protection.void-fall.enabled", voidFall);
                    plugin.getConfigManager().getMainConfig().saveAsync();
                    if (plugin.getWorldProtectionListener() != null) {
                        plugin.getWorldProtectionListener().reloadConfig();
                    }
                    player.sendMessage(TextUtil.parse("<yellow>Void Fall Rescue is now " + (voidFall ? "<green><bold>ENABLED</bold></green>" : "<red><bold>DISABLED</bold></red>") + "<yellow>!</yellow>"));
                }
                case "TOGGLE_MAINTENANCE" -> {
                    plugin.getMaintenanceManager().toggleMaintenance(player);
                }
                case "RELOAD_ALL" -> {
                    plugin.reloadPlugin();
                    player.playSound(player.getLocation(), Sound.UI_TOAST_CHALLENGE_COMPLETE, 0.8f, 1.0f);
                    player.sendMessage(TextUtil.parse("<green><bold>All configurations and managers hot-reloaded successfully!</bold></green>"));
                }
                case "CLOSE" -> {
                    GuiHistory.markExplicitClose(player.getUniqueId());
                    GuiHistory.clear(player.getUniqueId());
                    player.closeInventory();
                }
            }

            if (!"CLOSE".equals(action)) {
                AdminConfigGui.refresh(topInv, plugin);
            }
            return;
        }

        // --- 2. Lobby Worlds Management GUI Handler ---
        if (event.getInventory().getHolder() instanceof LobbyManagementGuiHolder) {
            event.setCancelled(true);

            ItemStack clicked = event.getCurrentItem();
            if (clicked == null || clicked.getItemMeta() == null) {
                return;
            }

            String action = clicked.getItemMeta().getPersistentDataContainer()
                    .get(LobbyManagementGui.ACTION_KEY, PersistentDataType.STRING);
            if (action == null) {
                return;
            }

            Inventory topInv = event.getView().getTopInventory();
            ClickType clickType = event.getClick();
            player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.6f, 1.2f);

            switch (action) {
                case "BACK_ADMIN" -> {
                    GuiHistory.pop(player.getUniqueId());
                    GuiHistory.markTransition(player.getUniqueId());
                    AdminConfigGui.open(player, plugin);
                }
                case "CLOSE" -> {
                    GuiHistory.markExplicitClose(player.getUniqueId());
                    GuiHistory.clear(player.getUniqueId());
                    player.closeInventory();
                }
                case "TOGGLE_AUTOBALANCE" -> {
                    boolean next = !plugin.getLobbyManager().isAutoBalancing();
                    plugin.getLobbyManager().setAutoBalancing(next);
                    player.sendMessage(TextUtil.parse("<yellow>Auto-balancing is now " + (next ? "<green><bold>ENABLED</bold></green>" : "<red><bold>DISABLED</bold></red>") + "<yellow>!</yellow>"));
                    LobbyManagementGui.refresh(topInv, plugin);
                }
                case "QUICK_SET" -> {
                    String def = plugin.getLobbyManager().getDefaultLobbyId();
                    if (def == null || def.isEmpty()) {
                        def = "lobby-1";
                    }
                    plugin.getLobbyManager().setLobby(def, player.getLocation(), "<gradient:#00f2fe:#4facfe>Main Lobby</gradient>", 100);
                    player.sendMessage(TextUtil.parse("<green>Spawn point for default lobby <yellow>" + def + "</yellow> set to your current location!</green>"));
                    LobbyManagementGui.refresh(topInv, plugin);
                }
                case "CREATE_LOBBY" -> {
                    String suggestedId = "lobby-" + (plugin.getLobbyManager().getLobbies().size() + 1);
                    GuiHistory.markTransition(player.getUniqueId());
                    AnvilInputGui.open(plugin, player, "Enter New Lobby ID", suggestedId, newId -> {
                        String cleanId = newId.trim().toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9_-]", "");
                        if (cleanId.isEmpty()) {
                            player.sendMessage(TextUtil.parse("<red>Invalid lobby ID provided.</red>"));
                            LobbyManagementGui.open(player, plugin);
                            return;
                        }
                        plugin.getLobbyManager().setLobby(cleanId, player.getLocation(), "<gradient:#00f2fe:#4facfe>" + cleanId + "</gradient>", 100);
                        player.sendMessage(TextUtil.parse("<green>Created new lobby '<yellow>" + cleanId + "</yellow>' at your current position!</green>"));
                        LobbyManagementGui.open(player, plugin);
                    }, () -> LobbyManagementGui.open(player, plugin));
                }
                case "LOBBY_CARD" -> {
                    String lobbyId = clicked.getItemMeta().getPersistentDataContainer()
                            .get(LobbyManagementGui.LOBBY_ID_KEY, PersistentDataType.STRING);
                    if (lobbyId == null) return;
                    LobbyData lobby = plugin.getLobbyManager().getLobby(lobbyId);
                    if (lobby == null) return;

                    if (clickType == ClickType.DROP || clickType == ClickType.CONTROL_DROP || clickType == ClickType.MIDDLE) {
                        plugin.getLobbyManager().deleteLobby(lobbyId);
                        player.sendMessage(TextUtil.parse("<red>Deleted lobby '<yellow>" + lobbyId + "</yellow>' successfully!</red>"));
                        LobbyManagementGui.refresh(topInv, plugin);
                    } else if (clickType.isShiftClick() && clickType.isLeftClick()) {
                        lobby.setSpawnLocation(player.getLocation());
                        plugin.getLobbyManager().saveLobby(lobby);
                        player.sendMessage(TextUtil.parse("<green>Updated spawn for lobby <yellow>" + lobbyId + "</yellow> to your current location!</green>"));
                        LobbyManagementGui.refresh(topInv, plugin);
                    } else if (clickType.isShiftClick() && clickType.isRightClick()) {
                        plugin.getLobbyManager().setDefaultLobbyId(lobbyId);
                        player.sendMessage(TextUtil.parse("<green>Set <yellow>" + lobbyId + "</yellow> as the active default lobby!</green>"));
                        LobbyManagementGui.refresh(topInv, plugin);
                    } else if (clickType.isRightClick()) {
                        lobby.setEnabled(!lobby.isEnabled());
                        plugin.getLobbyManager().saveLobby(lobby);
                        player.sendMessage(TextUtil.parse("<yellow>Lobby <gold>" + lobbyId + "</gold> is now " + (lobby.isEnabled() ? "<green><bold>ENABLED</bold></green>" : "<red><bold>DISABLED</bold></red>") + "<yellow>!</yellow>"));
                        LobbyManagementGui.refresh(topInv, plugin);
                    } else if (clickType.isLeftClick()) {
                        GuiHistory.markExplicitClose(player.getUniqueId());
                        GuiHistory.clear(player.getUniqueId());
                        player.closeInventory();
                        plugin.getLobbyManager().teleportToLobby(player, lobbyId);
                    }
                }
            }
            return;
        }

        // --- 3. Per-World Inventories Management GUI Handler ---
        if (event.getInventory().getHolder() instanceof InventoryManagementGuiHolder) {
            event.setCancelled(true);

            ItemStack clicked = event.getCurrentItem();
            if (clicked == null || clicked.getItemMeta() == null) {
                return;
            }

            String action = clicked.getItemMeta().getPersistentDataContainer()
                    .get(InventoryManagementGui.ACTION_KEY, PersistentDataType.STRING);
            if (action == null) {
                return;
            }

            Inventory topInv = event.getView().getTopInventory();
            ClickType clickType = event.getClick();
            com.voltic.lobby.inventory.PerWorldInventoryManager mgr = plugin.getInventoryManager();
            if (mgr == null) return;

            player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.6f, 1.2f);

            switch (action) {
                case "BACK_ADMIN" -> {
                    GuiHistory.pop(player.getUniqueId());
                    GuiHistory.markTransition(player.getUniqueId());
                    AdminConfigGui.open(player, plugin);
                }
                case "CLOSE" -> {
                    GuiHistory.markExplicitClose(player.getUniqueId());
                    GuiHistory.clear(player.getUniqueId());
                    player.closeInventory();
                }
                case "TOGGLE_MASTER" -> {
                    mgr.toggleEnabled(player);
                    InventoryManagementGui.refresh(topInv, plugin);
                }
                case "TOGGLE_CATEGORY" -> {
                    String cat = clicked.getItemMeta().getPersistentDataContainer()
                            .get(InventoryManagementGui.CATEGORY_KEY, PersistentDataType.STRING);
                    if (cat == null) return;
                    boolean next = !mgr.isIsolateEnabled(cat);
                    mgr.setIsolate(cat, next);
                    player.sendMessage(TextUtil.parse("<yellow>Isolate <gold>" + cat + "</gold> is now " + (next ? "<green><bold>ENABLED</bold></green>" : "<red><bold>DISABLED</bold></red>") + "<yellow>!</yellow>"));
                    InventoryManagementGui.refresh(topInv, plugin);
                }
                case "CREATE_GROUP" -> {
                    GuiHistory.markTransition(player.getUniqueId());
                    AnvilInputGui.open(plugin, player, "Enter New Group Name", "survival", groupName -> {
                        if (mgr.createGroup(groupName)) {
                            player.sendMessage(TextUtil.parse("<green>Created inventory group '<yellow>" + groupName.trim().toLowerCase(Locale.ROOT) + "</yellow>'!</green>"));
                        } else {
                            player.sendMessage(TextUtil.parse("<yellow>Group already exists or name was invalid.</yellow>"));
                        }
                        InventoryManagementGui.open(player, plugin);
                    }, () -> InventoryManagementGui.open(player, plugin));
                }
                case "SAVE_ALL" -> {
                    int saved = mgr.saveAllOnlinePlayers();
                    player.playSound(player.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.8f, 1.2f);
                    player.sendMessage(TextUtil.parse("<green>Queued async save for <yellow>" + saved + "</yellow> online player(s).</green>"));
                }
                case "RELOAD_INV" -> {
                    plugin.getConfigManager().getInventoriesConfig().reload();
                    mgr.loadConfig();
                    player.sendMessage(TextUtil.parse("<green>Reloaded inventories.yml successfully!</green>"));
                    InventoryManagementGui.refresh(topInv, plugin);
                }
                case "WORLD_CARD" -> {
                    String worldName = clicked.getItemMeta().getPersistentDataContainer()
                            .get(InventoryManagementGui.WORLD_NAME_KEY, PersistentDataType.STRING);
                    if (worldName == null) return;

                    if (clickType.isShiftClick()) {
                        if (mgr.removeWorldFromGroups(worldName)) {
                            player.sendMessage(TextUtil.parse("<yellow>Removed <gold>" + worldName + "</gold> from its group (now isolated individually).</yellow>"));
                        } else {
                            player.sendMessage(TextUtil.parse("<gray>" + worldName + " is not currently in a group.</gray>"));
                        }
                        InventoryManagementGui.refresh(topInv, plugin);
                    } else if (clickType.isRightClick()) {
                        String currentGroup = mgr.getGroupForWorld(worldName);
                        String initial = currentGroup != null ? currentGroup : "survival";
                        GuiHistory.markTransition(player.getUniqueId());
                        AnvilInputGui.open(plugin, player, "Group for " + worldName, initial, groupName -> {
                            if (mgr.assignWorldToGroup(worldName, groupName)) {
                                player.sendMessage(TextUtil.parse("<green>Assigned world <yellow>" + worldName + "</yellow> to group '<aqua>" + groupName.trim().toLowerCase(Locale.ROOT) + "</aqua>'!</green>"));
                            } else {
                                player.sendMessage(TextUtil.parse("<red>Invalid group name provided.</red>"));
                            }
                            InventoryManagementGui.open(player, plugin);
                        }, () -> InventoryManagementGui.open(player, plugin));
                    } else if (clickType.isLeftClick()) {
                        if (mgr.isExcluded(worldName)) {
                            mgr.removeExcludedWorld(worldName);
                            player.sendMessage(TextUtil.parse("<green>World <yellow>" + worldName + "</yellow> is now <bold>INCLUDED</bold> in per-world inventories.</green>"));
                        } else {
                            mgr.addExcludedWorld(worldName);
                            player.sendMessage(TextUtil.parse("<red>World <yellow>" + worldName + "</yellow> is now <bold>EXCLUDED</bold> from per-world inventories.</red>"));
                        }
                        InventoryManagementGui.refresh(topInv, plugin);
                    }
                }
            }
        }
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onInventoryDrag(InventoryDragEvent event) {
        if (event.getInventory().getHolder() instanceof AdminGuiHolder ||
                event.getInventory().getHolder() instanceof LobbyManagementGuiHolder ||
                event.getInventory().getHolder() instanceof InventoryManagementGuiHolder) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onInventoryClose(InventoryCloseEvent event) {
        if (!(event.getPlayer() instanceof Player player)) {
            return;
        }

        // Only handle LobbyCore managed inventory holders
        if (!(event.getInventory().getHolder() instanceof AdminGuiHolder) &&
                !(event.getInventory().getHolder() instanceof LobbyManagementGuiHolder) &&
                !(event.getInventory().getHolder() instanceof InventoryManagementGuiHolder)) {
            return;
        }

        // If player is transitioning between menus (e.g. parent -> child or opening anvil), ignore
        if (GuiHistory.checkAndConsumeTransition(player.getUniqueId())) {
            return;
        }

        // If player explicitly closed the GUI (clicking Close button or teleporting), do not redirect
        if (GuiHistory.checkAndConsumeExplicitClose(player.getUniqueId())) {
            GuiHistory.clear(player.getUniqueId());
            return;
        }

        // Player pressed 'Esc' to exit - redirect to the previous GUI if one exists in the navigation stack
        Runnable previous = GuiHistory.pop(player.getUniqueId());
        if (previous != null) {
            player.getScheduler().run(plugin, task -> {
                if (player.isOnline()) {
                    player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.5f, 1.3f);
                    previous.run();
                }
            }, null);
        } else {
            GuiHistory.clear(player.getUniqueId());
        }
    }
}
