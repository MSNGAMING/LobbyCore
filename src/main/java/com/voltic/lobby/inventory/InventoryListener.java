package com.voltic.lobby.inventory;

import com.voltic.lobby.LobbyPlugin;
import com.voltic.lobby.util.TextUtil;
import org.bukkit.GameMode;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerChangedWorldEvent;
import org.jetbrains.annotations.NotNull;

import java.util.List;

/**
 * Listens for world transitions to swap per-world player inventories and apply lobby-only join setup.
 */
public class InventoryListener implements Listener {

    private final LobbyPlugin plugin;

    public InventoryListener(@NotNull LobbyPlugin plugin) {
        this.plugin = plugin;
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onPlayerChangedWorld(PlayerChangedWorldEvent event) {
        Player player = event.getPlayer();
        World fromWorld = event.getFrom();
        World toWorld = player.getWorld();

        // Swap per-world inventory/state if enabled and not excluded/bypassed
        PerWorldInventoryManager invManager = plugin.getInventoryManager();
        if (invManager != null) {
            invManager.handleWorldChange(player, fromWorld, toWorld);
        }

        // If entering a protected lobby world, run deferred join setup (when teleported on login)
        // or ensure lobby hotbar items are active in lobby worlds only.
        boolean enteringLobby = plugin.getWorldProtectionListener() != null
                && plugin.getWorldProtectionListener().isProtectedWorld(toWorld);
        if (!enteringLobby) {
            if (invManager != null) {
                invManager.consumePendingLobbySetup(player.getUniqueId());
            }
            return;
        }

        boolean deferredJoin = invManager != null && invManager.consumePendingLobbySetup(player.getUniqueId());
        FileConfiguration mainConfig = plugin.getConfigManager().getMain();

        if (deferredJoin) {
            if (mainConfig.getBoolean("join.force-adventure-mode", true)) {
                player.setGameMode(GameMode.ADVENTURE);
            }
            if (mainConfig.getBoolean("join.heal-on-join", true) && !player.isDead()) {
                player.setHealth(20.0);
                player.setFoodLevel(20);
                player.setSaturation(20.0f);
                player.setFireTicks(0);
            }
            if (mainConfig.getBoolean("join.play-sound", true)) {
                player.playSound(player.getLocation(), Sound.BLOCK_NOTE_BLOCK_PLING, 1.0f, 1.5f);
            }
            List<String> welcomeMotd = mainConfig.getStringList("join.welcome-text");
            for (String line : welcomeMotd) {
                player.sendMessage(TextUtil.parsePlayer(player, line));
            }
        }

        // Give lobby hotbar items whenever arriving in a protected lobby world from another world/group
        if (invManager != null && invManager.isEnabled() && !invManager.hasBypass(player)) {
            String fromKey = invManager.resolveKey(fromWorld);
            String toKey = invManager.resolveKey(toWorld);
            boolean switchedGroup = fromKey != null && toKey != null && !fromKey.equalsIgnoreCase(toKey);
            if (switchedGroup || deferredJoin) {
                plugin.getHotbarManager().giveHotbarItems(player);
            }
        } else if (deferredJoin) {
            plugin.getHotbarManager().giveHotbarItems(player);
        }
    }
}
