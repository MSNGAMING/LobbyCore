package com.voltic.lobby.command;

import com.voltic.lobby.LobbyPlugin;
import com.voltic.lobby.gui.AdminConfigGui;
import com.voltic.lobby.gui.InventoryManagementGui;
import com.voltic.lobby.gui.LobbyManagementGui;
import com.voltic.lobby.inventory.PerWorldInventoryManager;
import com.voltic.lobby.util.TextUtil;
import io.papermc.paper.command.brigadier.BasicCommand;
import io.papermc.paper.command.brigadier.CommandSourceStack;
import org.bukkit.Bukkit;
import org.bukkit.World;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;

import java.util.*;

/**
 * Modern Paper native BasicCommand for opening the Admin GUI control panel,
 * Lobby Worlds Manager, Per-World Inventories Manager, or triggering hot-reloads.
 */
public class LobbyAdminCommand implements BasicCommand {

    private final LobbyPlugin plugin;

    public LobbyAdminCommand(@NotNull LobbyPlugin plugin) {
        this.plugin = plugin;
    }

    @Override
    public String permission() {
        return "lobby.admin.gui";
    }

    @Override
    public void execute(@NotNull CommandSourceStack stack, @NotNull String[] args) {
        CommandSender sender = stack.getSender();
        if (!sender.hasPermission("lobby.admin.gui")) {
            sender.sendMessage(TextUtil.parse("<red>You do not have permission to use admin lobby commands.</red>"));
            return;
        }

        if (args.length > 0) {
            String sub = args[0].toLowerCase(Locale.ROOT);
            switch (sub) {
                case "reload" -> {
                    plugin.reloadPlugin();
                    sender.sendMessage(TextUtil.parse("<green><bold>Lobby plugin hot-reloaded successfully!</bold></green>"));
                    return;
                }
                case "lobbies", "worlds" -> {
                    if (sender instanceof Player player) {
                        LobbyManagementGui.open(player, plugin);
                        return;
                    }
                    sender.sendMessage(TextUtil.parse("<red>Only in-game players can open the Lobby Worlds Manager GUI.</red>"));
                    return;
                }
                case "inv", "inventories", "pwi" -> {
                    handleInventorySubcommand(sender, Arrays.copyOfRange(args, 1, args.length));
                    return;
                }
                default -> {
                    // Fall through to open AdminConfigGui for players (supports /lobbyadmin gui)
                }
            }
        }

        if (sender instanceof Player player) {
            AdminConfigGui.open(player, plugin);
            return;
        }

        sender.sendMessage(TextUtil.parse("<yellow>Console usage: /lobbyadmin <reload|inv ...></yellow>"));
    }

    private void handleInventorySubcommand(@NotNull CommandSender sender, @NotNull String[] args) {
        PerWorldInventoryManager mgr = plugin.getInventoryManager();
        if (mgr == null) {
            sender.sendMessage(TextUtil.parse("<red>Per-World Inventories manager is not initialized.</red>"));
            return;
        }

        if (args.length == 0) {
            if (sender instanceof Player player) {
                InventoryManagementGui.open(player, plugin);
                return;
            }
            sendInventoryStatus(sender, mgr);
            return;
        }

        String action = args[0].toLowerCase(Locale.ROOT);
        switch (action) {
            case "on", "enable" -> mgr.setEnabled(true, sender);
            case "off", "disable" -> mgr.setEnabled(false, sender);
            case "toggle" -> mgr.toggleEnabled(sender);
            case "status" -> sendInventoryStatus(sender, mgr);
            case "gui" -> {
                if (sender instanceof Player player) {
                    InventoryManagementGui.open(player, plugin);
                } else {
                    sender.sendMessage(TextUtil.parse("<red>Only in-game players can open the Per-World Inventories GUI.</red>"));
                }
            }
            case "save" -> {
                int saved = mgr.saveAllOnlinePlayers();
                sender.sendMessage(TextUtil.parse("<green>Queued async save for <yellow>" + saved + "</yellow> online player(s).</green>"));
            }
            case "reload" -> {
                plugin.getConfigManager().getInventoriesConfig().reload();
                mgr.loadConfig();
                sender.sendMessage(TextUtil.parse("<green>Reloaded inventories.yml successfully!</green>"));
            }
            case "category" -> {
                if (args.length < 3) {
                    sender.sendMessage(TextUtil.parse("<red>Usage: /lobbyadmin inv category <inventory|ender-chest|stats|xp|potion-effects|gamemode> <on|off></red>"));
                    return;
                }
                String cat = args[1].toLowerCase(Locale.ROOT);
                String valStr = args[2].toLowerCase(Locale.ROOT);
                Boolean val = parseToggle(valStr);
                if (val == null) {
                    sender.sendMessage(TextUtil.parse("<red>Invalid state '" + args[2] + "'. Use on/off or true/false.</red>"));
                    return;
                }
                if (mgr.setIsolate(cat, val)) {
                    sender.sendMessage(TextUtil.parse("<yellow>Isolate <gold>" + cat + "</gold> is now " + (val ? "<green><bold>ENABLED</bold></green>" : "<red><bold>DISABLED</bold></red>") + "<yellow>!</yellow>"));
                } else {
                    sender.sendMessage(TextUtil.parse("<red>Unknown category '" + cat + "'. Valid: inventory, ender-chest, stats, xp, potion-effects, gamemode.</red>"));
                }
            }
            case "exclude" -> handleExcludeSubcommand(sender, mgr, Arrays.copyOfRange(args, 1, args.length));
            case "group" -> handleGroupSubcommand(sender, mgr, Arrays.copyOfRange(args, 1, args.length));
            default -> sendInventoryHelp(sender);
        }
    }

    private void handleExcludeSubcommand(@NotNull CommandSender sender, @NotNull PerWorldInventoryManager mgr, @NotNull String[] args) {
        if (args.length == 0 || args[0].equalsIgnoreCase("list")) {
            List<String> excluded = mgr.getExcludedWorlds();
            sender.sendMessage(TextUtil.parse("<gold><bold>--- Excluded Worlds ---</bold></gold>"));
            if (excluded.isEmpty()) {
                sender.sendMessage(TextUtil.parse("<gray>None.</gray>"));
            } else {
                sender.sendMessage(TextUtil.parse("<yellow>" + String.join(", ", excluded) + "</yellow>"));
            }
            return;
        }

        if (args.length < 2) {
            sender.sendMessage(TextUtil.parse("<red>Usage: /lobbyadmin inv exclude <add|remove|list> <world></red>"));
            return;
        }

        String op = args[0].toLowerCase(Locale.ROOT);
        String worldName = args[1];
        switch (op) {
            case "add" -> {
                if (mgr.addExcludedWorld(worldName)) {
                    sender.sendMessage(TextUtil.parse("<green>Excluded world '<yellow>" + worldName + "</yellow>' from per-world inventories.</green>"));
                } else {
                    sender.sendMessage(TextUtil.parse("<yellow>World '<gold>" + worldName + "</gold>' is already excluded.</yellow>"));
                }
            }
            case "remove", "rm", "del" -> {
                if (mgr.removeExcludedWorld(worldName)) {
                    sender.sendMessage(TextUtil.parse("<green>Removed '<yellow>" + worldName + "</yellow>' from excluded worlds.</green>"));
                } else {
                    sender.sendMessage(TextUtil.parse("<yellow>World '<gold>" + worldName + "</gold>' was not excluded.</yellow>"));
                }
            }
            default -> sender.sendMessage(TextUtil.parse("<red>Usage: /lobbyadmin inv exclude <add|remove|list> [world]</red>"));
        }
    }

    private void handleGroupSubcommand(@NotNull CommandSender sender, @NotNull PerWorldInventoryManager mgr, @NotNull String[] args) {
        if (args.length == 0 || args[0].equalsIgnoreCase("list")) {
            Map<String, List<String>> groups = mgr.getGroups();
            sender.sendMessage(TextUtil.parse("<gold><bold>--- Inventory World Groups ---</bold></gold>"));
            if (groups.isEmpty()) {
                sender.sendMessage(TextUtil.parse("<gray>No groups configured. Ungrouped worlds are isolated individually.</gray>"));
            } else {
                for (Map.Entry<String, List<String>> e : groups.entrySet()) {
                    String members = e.getValue().isEmpty() ? "<gray>(empty)</gray>" : "<white>" + String.join(", ", e.getValue()) + "</white>";
                    sender.sendMessage(TextUtil.parse("<aqua>• " + e.getKey() + "</aqua> <gray>-></gray> " + members));
                }
            }
            return;
        }

        String op = args[0].toLowerCase(Locale.ROOT);
        switch (op) {
            case "create" -> {
                if (args.length < 2) {
                    sender.sendMessage(TextUtil.parse("<red>Usage: /lobbyadmin inv group create <group></red>"));
                    return;
                }
                if (mgr.createGroup(args[1])) {
                    sender.sendMessage(TextUtil.parse("<green>Created group '<aqua>" + args[1].toLowerCase(Locale.ROOT) + "</aqua>'!</green>"));
                } else {
                    sender.sendMessage(TextUtil.parse("<yellow>Group already exists or name was invalid.</yellow>"));
                }
            }
            case "delete", "del" -> {
                if (args.length < 2) {
                    sender.sendMessage(TextUtil.parse("<red>Usage: /lobbyadmin inv group delete <group></red>"));
                    return;
                }
                if (mgr.deleteGroup(args[1])) {
                    sender.sendMessage(TextUtil.parse("<green>Deleted group '<yellow>" + args[1].toLowerCase(Locale.ROOT) + "</yellow>'!</green>"));
                } else {
                    sender.sendMessage(TextUtil.parse("<red>Group not found!</red>"));
                }
            }
            case "add" -> {
                if (args.length < 3) {
                    sender.sendMessage(TextUtil.parse("<red>Usage: /lobbyadmin inv group add <group> <world></red>"));
                    return;
                }
                if (mgr.assignWorldToGroup(args[2], args[1])) {
                    sender.sendMessage(TextUtil.parse("<green>Added world '<yellow>" + args[2] + "</yellow>' to group '<aqua>" + args[1].toLowerCase(Locale.ROOT) + "</aqua>'!</green>"));
                } else {
                    sender.sendMessage(TextUtil.parse("<red>Invalid group or world name.</red>"));
                }
            }
            case "remove", "rm" -> {
                if (args.length < 2) {
                    sender.sendMessage(TextUtil.parse("<red>Usage: /lobbyadmin inv group remove <world></red>"));
                    return;
                }
                if (mgr.removeWorldFromGroups(args[1])) {
                    sender.sendMessage(TextUtil.parse("<green>Removed world '<yellow>" + args[1] + "</yellow>' from its group.</green>"));
                } else {
                    sender.sendMessage(TextUtil.parse("<yellow>World '<gold>" + args[1] + "</gold>' is not in any group.</yellow>"));
                }
            }
            default -> sender.sendMessage(TextUtil.parse("<red>Usage: /lobbyadmin inv group <list|create|delete|add|remove> ...</red>"));
        }
    }

    private void sendInventoryStatus(@NotNull CommandSender sender, @NotNull PerWorldInventoryManager mgr) {
        sender.sendMessage(TextUtil.parse("<gold><bold>--- Per-World Inventories Status ---</bold></gold>"));
        sender.sendMessage(TextUtil.parse("<yellow>Enabled: " + statusTag(mgr.isEnabled())));
        sender.sendMessage(TextUtil.parse("<gray>Categories: "
                + "inv=" + boolTag(mgr.isIsolateInventory())
                + " ec=" + boolTag(mgr.isIsolateEnderChest())
                + " stats=" + boolTag(mgr.isIsolateStats())
                + " xp=" + boolTag(mgr.isIsolateXp())
                + " effects=" + boolTag(mgr.isIsolatePotionEffects())
                + " gm=" + boolTag(mgr.isIsolateGamemode())));
        sender.sendMessage(TextUtil.parse("<gray>Groups: <gold>" + mgr.getGroups().size() + "</gold> | Excluded: <gold>" + mgr.getExcludedWorlds().size() + "</gold>"));
    }

    private void sendInventoryHelp(@NotNull CommandSender sender) {
        sender.sendMessage(TextUtil.parse("<gold><bold>Per-World Inventory Commands:</bold></gold>"));
        sender.sendMessage(TextUtil.parse("<yellow>/lobbyadmin inv</yellow> <gray>- Open GUI (or show status in console)</gray>"));
        sender.sendMessage(TextUtil.parse("<yellow>/lobbyadmin inv <on|off|toggle|status></yellow> <gray>- Control master switch</gray>"));
        sender.sendMessage(TextUtil.parse("<yellow>/lobbyadmin inv category <name> <on|off></yellow> <gray>- Toggle data category</gray>"));
        sender.sendMessage(TextUtil.parse("<yellow>/lobbyadmin inv group <list|create|delete|add|remove></yellow> <gray>- Manage groups</gray>"));
        sender.sendMessage(TextUtil.parse("<yellow>/lobbyadmin inv exclude <list|add|remove> [world]</yellow> <gray>- Exclude worlds</gray>"));
        sender.sendMessage(TextUtil.parse("<yellow>/lobbyadmin inv <save|reload></yellow> <gray>- Save players or reload config</gray>"));
    }

    private static Boolean parseToggle(@NotNull String raw) {
        return switch (raw) {
            case "on", "true", "enable", "enabled" -> true;
            case "off", "false", "disable", "disabled" -> false;
            default -> null;
        };
    }

    private static String statusTag(boolean enabled) {
        return enabled ? "<green><bold>ENABLED</bold></green>" : "<red><bold>DISABLED</bold></red>";
    }

    private static String boolTag(boolean val) {
        return val ? "<green>on</green>" : "<red>off</red>";
    }

    @Override
    public Collection<String> suggest(@NotNull CommandSourceStack stack, @NotNull String[] args) {
        if (args.length <= 1) {
            String prefix = args.length == 1 ? args[0].toLowerCase(Locale.ROOT) : "";
            return List.of("reload", "gui", "lobbies", "worlds", "inv").stream()
                    .filter(s -> s.startsWith(prefix))
                    .toList();
        }

        String root = args[0].toLowerCase(Locale.ROOT);
        if (!root.equals("inv") && !root.equals("inventories") && !root.equals("pwi")) {
            return List.of();
        }

        PerWorldInventoryManager mgr = plugin.getInventoryManager();
        if (args.length == 2) {
            String prefix = args[1].toLowerCase(Locale.ROOT);
            return List.of("on", "off", "toggle", "status", "gui", "category", "group", "exclude", "save", "reload").stream()
                    .filter(s -> s.startsWith(prefix))
                    .toList();
        }

        String sub = args[1].toLowerCase(Locale.ROOT);
        if (sub.equals("category")) {
            if (args.length == 3) {
                String prefix = args[2].toLowerCase(Locale.ROOT);
                return List.of("inventory", "ender-chest", "stats", "xp", "potion-effects", "gamemode").stream()
                        .filter(s -> s.startsWith(prefix))
                        .toList();
            }
            if (args.length == 4) {
                String prefix = args[3].toLowerCase(Locale.ROOT);
                return List.of("on", "off").stream().filter(s -> s.startsWith(prefix)).toList();
            }
        } else if (sub.equals("exclude")) {
            if (args.length == 3) {
                String prefix = args[2].toLowerCase(Locale.ROOT);
                return List.of("list", "add", "remove").stream().filter(s -> s.startsWith(prefix)).toList();
            }
            if (args.length == 4) {
                String prefix = args[3].toLowerCase(Locale.ROOT);
                if (args[2].equalsIgnoreCase("remove") && mgr != null) {
                    return mgr.getExcludedWorlds().stream().filter(s -> s.startsWith(prefix)).toList();
                }
                return Bukkit.getWorlds().stream().map(World::getName)
                        .filter(w -> w.toLowerCase(Locale.ROOT).startsWith(prefix))
                        .toList();
            }
        } else if (sub.equals("group")) {
            if (args.length == 3) {
                String prefix = args[2].toLowerCase(Locale.ROOT);
                return List.of("list", "create", "delete", "add", "remove").stream()
                        .filter(s -> s.startsWith(prefix))
                        .toList();
            }
            if (args.length == 4 && mgr != null) {
                String op = args[2].toLowerCase(Locale.ROOT);
                String prefix = args[3].toLowerCase(Locale.ROOT);
                if (op.equals("delete") || op.equals("del") || op.equals("add")) {
                    return mgr.getGroups().keySet().stream().filter(g -> g.startsWith(prefix)).toList();
                }
                if (op.equals("remove") || op.equals("rm")) {
                    return Bukkit.getWorlds().stream().map(World::getName)
                            .filter(w -> w.toLowerCase(Locale.ROOT).startsWith(prefix))
                            .toList();
                }
            }
            if (args.length == 5 && args[2].equalsIgnoreCase("add")) {
                String prefix = args[4].toLowerCase(Locale.ROOT);
                return Bukkit.getWorlds().stream().map(World::getName)
                        .filter(w -> w.toLowerCase(Locale.ROOT).startsWith(prefix))
                        .toList();
            }
        }

        return List.of();
    }
}
