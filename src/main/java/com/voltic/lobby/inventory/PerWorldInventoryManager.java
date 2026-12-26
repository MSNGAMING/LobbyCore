package com.voltic.lobby.inventory;

import com.voltic.lobby.LobbyPlugin;
import com.voltic.lobby.util.TextUtil;
import lombok.Getter;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.NamespacedKey;
import org.bukkit.Registry;
import org.bukkit.World;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.*;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.locks.ReentrantLock;
import java.util.logging.Level;

/**
 * Thread-safe, Folia/Paper-ready per-world inventory manager.
 * Uses lossless Base64 byte serialization (ItemStack#serializeAsBytes) for full 1.21.x - 26.4
 * component compatibility, atomic async YAML writes, configurable world groups, and live toggles.
 */
public class PerWorldInventoryManager {

    private static final String BYPASS_PERMISSION = "lobby.inventory.bypass";

    private final LobbyPlugin plugin;
    private final File storageDir;
    private final Executor asyncExecutor;

    private final Map<UUID, PlayerStore> playerStores = new ConcurrentHashMap<>();
    private final Set<UUID> pendingLobbySetup = ConcurrentHashMap.newKeySet();

    @Getter
    private volatile boolean enabled;
    @Getter
    private volatile boolean isolateInventory;
    @Getter
    private volatile boolean isolateEnderChest;
    @Getter
    private volatile boolean isolateStats;
    @Getter
    private volatile boolean isolateXp;
    @Getter
    private volatile boolean isolatePotionEffects;
    @Getter
    private volatile boolean isolateGamemode;
    @Getter
    private volatile GameMode defaultGamemode = GameMode.SURVIVAL;

    private final Set<String> excludedWorlds = ConcurrentHashMap.newKeySet();
    private final Map<String, Set<String>> groups = new ConcurrentHashMap<>();
    private final Map<String, String> worldToGroup = new ConcurrentHashMap<>();

    private static final class PlayerStore {
        final ReentrantLock lock = new ReentrantLock();
        final File file;
        YamlConfiguration yaml;
        CompletableFuture<Void> writeChain = CompletableFuture.completedFuture(null);

        PlayerStore(@NotNull File file, @NotNull YamlConfiguration yaml) {
            this.file = file;
            this.yaml = yaml;
        }
    }

    public PerWorldInventoryManager(@NotNull LobbyPlugin plugin) {
        this.plugin = plugin;
        this.storageDir = new File(plugin.getDataFolder(), "inventories");
        this.asyncExecutor = runnable -> Bukkit.getAsyncScheduler().runNow(plugin, task -> runnable.run());
        ensureStorageDir();
        this.loadConfig();
    }

    private void ensureStorageDir() {
        if (!storageDir.exists()) {
            if (!storageDir.mkdirs() && !storageDir.exists()) {
                plugin.getLogger().warning("Could not create inventories directory: " + storageDir.getPath());
            }
        }
    }

    /**
     * Reloads configuration values from inventories.yml.
     */
    public synchronized void loadConfig() {
        ensureStorageDir();
        FileConfiguration cfg = plugin.getConfigManager().getInventories();

        this.enabled = cfg.getBoolean("enabled", false);
        this.isolateInventory = cfg.getBoolean("isolate.inventory", true);
        this.isolateEnderChest = cfg.getBoolean("isolate.ender-chest", true);
        this.isolateStats = cfg.getBoolean("isolate.stats", true);
        this.isolateXp = cfg.getBoolean("isolate.xp", true);
        this.isolatePotionEffects = cfg.getBoolean("isolate.potion-effects", true);
        this.isolateGamemode = cfg.getBoolean("isolate.gamemode", true);

        String gmStr = cfg.getString("default-gamemode", "SURVIVAL");
        try {
            this.defaultGamemode = GameMode.valueOf(gmStr.toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            this.defaultGamemode = GameMode.SURVIVAL;
        }

        this.excludedWorlds.clear();
        for (String worldName : cfg.getStringList("excluded-worlds")) {
            if (worldName != null && !worldName.isBlank()) {
                this.excludedWorlds.add(worldName.toLowerCase(Locale.ROOT));
            }
        }

        this.groups.clear();
        this.worldToGroup.clear();
        ConfigurationSection groupsSec = cfg.getConfigurationSection("groups");
        if (groupsSec != null) {
            for (String rawGroup : groupsSec.getKeys(false)) {
                String groupKey = normalizeKey(rawGroup);
                if (groupKey.isEmpty()) continue;

                Set<String> memberSet = ConcurrentHashMap.newKeySet();
                for (String member : groupsSec.getStringList(rawGroup)) {
                    if (member != null && !member.isBlank()) {
                        String worldKey = member.toLowerCase(Locale.ROOT);
                        memberSet.add(worldKey);
                        this.worldToGroup.put(worldKey, groupKey);
                    }
                }
                this.groups.put(groupKey, memberSet);
            }
        }
    }

    /**
     * Checks whether a player bypasses per-world inventory isolation.
     * Note: lobby.inventory.bypass defaults to FALSE and is NOT granted to OP / lobby.admin.*.
     */
    public boolean hasBypass(@NotNull Player player) {
        return player.hasPermission(BYPASS_PERMISSION);
    }

    /**
     * Marks a player as awaiting a cross-world lobby teleport so join hotbar/heal/gamemode
     * effects run after the world swap completes instead of overwriting their previous world.
     */
    public void markPendingLobbySetup(@NotNull UUID uuid) {
        pendingLobbySetup.add(uuid);
    }

    public boolean consumePendingLobbySetup(@NotNull UUID uuid) {
        return pendingLobbySetup.remove(uuid);
    }

    /**
     * Resolves the storage key (group name or world name) for the given world.
     * Returns null if the world is excluded.
     */
    @Nullable
    public String resolveKey(@Nullable World world) {
        if (world == null) return null;
        return resolveKey(world.getName());
    }

    @Nullable
    public String resolveKey(@NotNull String worldName) {
        String lower = worldName.toLowerCase(Locale.ROOT);
        if (excludedWorlds.contains(lower)) {
            return null;
        }
        String group = worldToGroup.get(lower);
        return group != null ? group : lower;
    }

    public boolean isExcluded(@NotNull String worldName) {
        return excludedWorlds.contains(worldName.toLowerCase(Locale.ROOT));
    }

    @NotNull
    public List<String> getExcludedWorlds() {
        List<String> list = new ArrayList<>(excludedWorlds);
        Collections.sort(list);
        return list;
    }

    @Nullable
    public String getGroupForWorld(@NotNull String worldName) {
        return worldToGroup.get(worldName.toLowerCase(Locale.ROOT));
    }

    @NotNull
    public Map<String, List<String>> getGroups() {
        Map<String, List<String>> result = new TreeMap<>();
        for (Map.Entry<String, Set<String>> entry : groups.entrySet()) {
            List<String> members = new ArrayList<>(entry.getValue());
            Collections.sort(members);
            result.put(entry.getKey(), members);
        }
        return result;
    }

    /**
     * Toggles the master enabled switch live, snapshotting all online players safely
     * so no items are lost when turning the feature on or off.
     */
    public boolean setEnabled(boolean enable, @Nullable CommandSender initiator) {
        if (enable == this.enabled) {
            return this.enabled;
        }

        // Always snapshot online players in their current world/group on transition
        saveAllOnlinePlayers();

        this.enabled = enable;
        FileConfiguration cfg = plugin.getConfigManager().getInventories();
        cfg.set("enabled", enable);
        plugin.getConfigManager().getInventoriesConfig().saveAsync();

        if (initiator != null) {
            String status = enable ? "<green><bold>ENABLED</bold></green>" : "<red><bold>DISABLED</bold></red>";
            initiator.sendMessage(TextUtil.parse("<yellow>Per-World Inventories are now " + status + "<yellow>! All online players' current states were saved safely.</yellow>"));
        }
        return this.enabled;
    }

    public boolean toggleEnabled(@Nullable CommandSender initiator) {
        return setEnabled(!this.enabled, initiator);
    }

    /**
     * Updates an individual isolation category toggle live and persists to inventories.yml.
     */
    public boolean setIsolate(@NotNull String category, boolean value) {
        String key = category.toLowerCase(Locale.ROOT);
        switch (key) {
            case "inventory" -> this.isolateInventory = value;
            case "ender-chest", "enderchest" -> {
                key = "ender-chest";
                this.isolateEnderChest = value;
            }
            case "stats" -> this.isolateStats = value;
            case "xp", "exp" -> {
                key = "xp";
                this.isolateXp = value;
            }
            case "potion-effects", "effects" -> {
                key = "potion-effects";
                this.isolatePotionEffects = value;
            }
            case "gamemode" -> this.isolateGamemode = value;
            default -> {
                return false;
            }
        }

        plugin.getConfigManager().getInventories().set("isolate." + key, value);
        plugin.getConfigManager().getInventoriesConfig().saveAsync();
        return true;
    }

    public boolean isIsolateEnabled(@NotNull String category) {
        return switch (category.toLowerCase(Locale.ROOT)) {
            case "inventory" -> isolateInventory;
            case "ender-chest", "enderchest" -> isolateEnderChest;
            case "stats" -> isolateStats;
            case "xp", "exp" -> isolateXp;
            case "potion-effects", "effects" -> isolatePotionEffects;
            case "gamemode" -> isolateGamemode;
            default -> false;
        };
    }

    public boolean addExcludedWorld(@NotNull String worldName) {
        String lower = worldName.trim().toLowerCase(Locale.ROOT);
        if (lower.isEmpty()) return false;
        boolean added = excludedWorlds.add(lower);
        persistExcludedWorlds();
        return added;
    }

    public boolean removeExcludedWorld(@NotNull String worldName) {
        String lower = worldName.trim().toLowerCase(Locale.ROOT);
        boolean removed = excludedWorlds.remove(lower);
        persistExcludedWorlds();
        return removed;
    }

    private void persistExcludedWorlds() {
        plugin.getConfigManager().getInventories().set("excluded-worlds", getExcludedWorlds());
        plugin.getConfigManager().getInventoriesConfig().saveAsync();
    }

    public boolean createGroup(@NotNull String groupName) {
        String key = normalizeKey(groupName);
        if (key.isEmpty()) return false;
        boolean isNew = groups.putIfAbsent(key, ConcurrentHashMap.newKeySet()) == null;
        if (isNew) {
            persistGroups();
        }
        return isNew;
    }

    public boolean deleteGroup(@NotNull String groupName) {
        String key = normalizeKey(groupName);
        Set<String> removed = groups.remove(key);
        if (removed == null) return false;
        for (String world : removed) {
            worldToGroup.remove(world, key);
        }
        persistGroups();
        return true;
    }

    public boolean assignWorldToGroup(@NotNull String worldName, @NotNull String groupName) {
        String worldKey = worldName.trim().toLowerCase(Locale.ROOT);
        String groupKey = normalizeKey(groupName);
        if (worldKey.isEmpty() || groupKey.isEmpty()) return false;

        // Remove from any previous group first
        String prev = worldToGroup.remove(worldKey);
        if (prev != null) {
            Set<String> prevSet = groups.get(prev);
            if (prevSet != null) {
                prevSet.remove(worldKey);
            }
        }

        groups.computeIfAbsent(groupKey, k -> ConcurrentHashMap.newKeySet()).add(worldKey);
        worldToGroup.put(worldKey, groupKey);
        persistGroups();
        return true;
    }

    public boolean removeWorldFromGroups(@NotNull String worldName) {
        String worldKey = worldName.trim().toLowerCase(Locale.ROOT);
        String prev = worldToGroup.remove(worldKey);
        if (prev == null) return false;
        Set<String> prevSet = groups.get(prev);
        if (prevSet != null) {
            prevSet.remove(worldKey);
        }
        persistGroups();
        return true;
    }

    private void persistGroups() {
        FileConfiguration cfg = plugin.getConfigManager().getInventories();
        cfg.set("groups", null);
        for (Map.Entry<String, List<String>> entry : getGroups().entrySet()) {
            cfg.set("groups." + entry.getKey(), entry.getValue());
        }
        plugin.getConfigManager().getInventoriesConfig().saveAsync();
    }

    /**
     * Handles a player moving from one world to another.
     * Must be invoked on the player's entity/region thread.
     */
    public void handleWorldChange(@NotNull Player player, @NotNull World fromWorld, @NotNull World toWorld) {
        if (!enabled || hasBypass(player)) {
            return;
        }

        String fromKey = resolveKey(fromWorld);
        String toKey = resolveKey(toWorld);

        // Skip swapping if either world is excluded or both belong to the same shared group
        if (fromKey == null || toKey == null || fromKey.equalsIgnoreCase(toKey)) {
            return;
        }

        saveSnapshotAsync(player, fromKey);
        loadSnapshot(player, toKey, toWorld);
    }

    /**
     * Saves the player's current state into the given world/group key asynchronously.
     * Snapshot extraction runs synchronously on the calling (entity/region) thread.
     */
    public void saveSnapshotAsync(@NotNull Player player, @NotNull String storageKey) {
        String key = normalizeKey(storageKey);
        if (key.isEmpty()) return;

        PlayerStore store = getOrLoadStore(player.getUniqueId());
        String yamlText;

        store.lock.lock();
        try {
            writeSnapshotToYaml(player, store.yaml, key);
            yamlText = store.yaml.saveToString();
        } finally {
            store.lock.unlock();
        }

        queueAsyncWrite(store, yamlText);
    }

    /**
     * Saves the player's current state for their current world if PWI is enabled and non-excluded.
     */
    public void saveCurrentWorldAsync(@NotNull Player player) {
        if (!enabled || hasBypass(player)) {
            return;
        }
        String key = resolveKey(player.getWorld());
        if (key != null) {
            saveSnapshotAsync(player, key);
        }
    }

    /**
     * Saves all online non-bypassing players in their current world/group.
     * Safe for Folia and Paper by scheduling extraction on each player's entity scheduler.
     *
     * @return Number of online players scheduled for saving
     */
    public int saveAllOnlinePlayers() {
        int count = 0;
        for (Player player : Bukkit.getOnlinePlayers()) {
            if (!player.isOnline() || hasBypass(player)) continue;
            String key = resolveKey(player.getWorld());
            if (key == null) continue;
            count++;
            final String finalKey = key;
            player.getScheduler().run(plugin, task -> {
                if (player.isOnline()) {
                    saveSnapshotAsync(player, finalKey);
                }
            }, null);
        }
        return count;
    }

    /**
     * Synchronously captures and flushes all online player data and awaits pending writes.
     * Intended exclusively for onDisable().
     */
    public void flushAllSync() {
        List<CompletableFuture<Void>> pending = new ArrayList<>();

        if (enabled) {
            for (Player player : Bukkit.getOnlinePlayers()) {
                if (hasBypass(player)) continue;
                String key = resolveKey(player.getWorld());
                if (key == null) continue;
                try {
                    PlayerStore store = getOrLoadStore(player.getUniqueId());
                    String yamlText;
                    store.lock.lock();
                    try {
                        writeSnapshotToYaml(player, store.yaml, normalizeKey(key));
                        yamlText = store.yaml.saveToString();
                    } finally {
                        store.lock.unlock();
                    }
                    writeFileAtomically(store.file, yamlText);
                } catch (Exception e) {
                    plugin.getLogger().log(Level.WARNING, "Failed to flush inventory for " + player.getName(), e);
                }
            }
        }

        for (PlayerStore store : playerStores.values()) {
            store.lock.lock();
            try {
                pending.add(store.writeChain);
            } finally {
                store.lock.unlock();
            }
        }

        if (!pending.isEmpty()) {
            try {
                CompletableFuture.allOf(pending.toArray(CompletableFuture[]::new)).get(5, TimeUnit.SECONDS);
            } catch (Exception e) {
                plugin.getLogger().warning("Timed out waiting for async inventory writes to finish on shutdown.");
            }
        }
    }

    /**
     * Cleans up cached player YAML once any pending async writes finish.
     */
    public void cleanupPlayer(@NotNull UUID uuid) {
        pendingLobbySetup.remove(uuid);
        PlayerStore store = playerStores.get(uuid);
        if (store == null) return;

        CompletableFuture<Void> chain;
        store.lock.lock();
        try {
            chain = store.writeChain;
        } finally {
            store.lock.unlock();
        }

        chain.whenComplete((ignored, err) -> {
            if (Bukkit.getPlayer(uuid) == null) {
                playerStores.remove(uuid, store);
            }
        });
    }

    /**
     * Applies a saved snapshot for the target world/group, or initializes a clean empty state
     * if the player has never visited this world/group before.
     */
    private void loadSnapshot(@NotNull Player player, @NotNull String storageKey, @NotNull World toWorld) {
        String key = normalizeKey(storageKey);
        if (key.isEmpty()) return;

        PlayerStore store = getOrLoadStore(player.getUniqueId());
        boolean isLobbyWorld = plugin.getWorldProtectionListener() != null
                && plugin.getWorldProtectionListener().isProtectedWorld(toWorld);

        store.lock.lock();
        try {
            ConfigurationSection sec = store.yaml.getConfigurationSection("worlds." + key);
            if (sec == null) {
                applyCleanState(player, isLobbyWorld);
                return;
            }
            applySectionToPlayer(player, sec, isLobbyWorld);
        } finally {
            store.lock.unlock();
        }
    }

    private void applyCleanState(@NotNull Player player, boolean isLobbyWorld) {
        if (isolateInventory) {
            player.getInventory().setStorageContents(new ItemStack[player.getInventory().getStorageContents().length]);
            player.getInventory().setArmorContents(new ItemStack[4]);
            player.getInventory().setItemInOffHand(null);
            player.setItemOnCursor(null);
        }

        if (isolateEnderChest) {
            player.getEnderChest().clear();
        }

        if (isolateStats) {
            if (!player.isDead()) {
                double maxHealth = getMaxHealth(player);
                player.setHealth(maxHealth);
            }
            player.setFoodLevel(20);
            player.setSaturation(5.0f);
            player.setExhaustion(0.0f);
            player.setFireTicks(0);
            player.setFallDistance(0);
        }

        if (isolateXp) {
            player.setLevel(0);
            player.setExp(0.0f);
            player.setTotalExperience(0);
        }

        if (isolatePotionEffects) {
            for (PotionEffect effect : new ArrayList<>(player.getActivePotionEffects())) {
                player.removePotionEffect(effect.getType());
            }
        }

        if (isolateGamemode) {
            boolean forceAdv = plugin.getConfigManager().getMain().getBoolean("join.force-adventure-mode", true);
            player.setGameMode(isLobbyWorld && forceAdv ? GameMode.ADVENTURE : defaultGamemode);
        }
    }

    private void applySectionToPlayer(@NotNull Player player, @NotNull ConfigurationSection sec, boolean isLobbyWorld) {
        if (isolateInventory) {
            int storageSize = player.getInventory().getStorageContents().length;
            ItemStack[] storage = new ItemStack[storageSize];
            ConfigurationSection slotsSec = sec.getConfigurationSection("inventory.slots");
            if (slotsSec != null) {
                for (String slotKey : slotsSec.getKeys(false)) {
                    try {
                        int idx = Integer.parseInt(slotKey);
                        if (idx >= 0 && idx < storageSize) {
                            storage[idx] = decodeItem(slotsSec.getString(slotKey), player, "inventory.slots." + slotKey);
                        }
                    } catch (NumberFormatException ignored) {
                    }
                }
            }
            player.getInventory().setStorageContents(storage);

            ItemStack[] armor = new ItemStack[4];
            ConfigurationSection armorSec = sec.getConfigurationSection("inventory.armor");
            if (armorSec != null) {
                for (String slotKey : armorSec.getKeys(false)) {
                    try {
                        int idx = Integer.parseInt(slotKey);
                        if (idx >= 0 && idx < 4) {
                            armor[idx] = decodeItem(armorSec.getString(slotKey), player, "inventory.armor." + slotKey);
                        }
                    } catch (NumberFormatException ignored) {
                    }
                }
            }
            player.getInventory().setArmorContents(armor);

            player.getInventory().setItemInOffHand(decodeItem(sec.getString("inventory.offhand"), player, "inventory.offhand"));
            player.setItemOnCursor(null);
        }

        if (isolateEnderChest) {
            int ecSize = player.getEnderChest().getSize();
            ItemStack[] ec = new ItemStack[ecSize];
            ConfigurationSection ecSec = sec.getConfigurationSection("ender-chest.slots");
            if (ecSec != null) {
                for (String slotKey : ecSec.getKeys(false)) {
                    try {
                        int idx = Integer.parseInt(slotKey);
                        if (idx >= 0 && idx < ecSize) {
                            ec[idx] = decodeItem(ecSec.getString(slotKey), player, "ender-chest.slots." + slotKey);
                        }
                    } catch (NumberFormatException ignored) {
                    }
                }
            }
            player.getEnderChest().setContents(ec);
        }

        if (isolateStats && sec.isConfigurationSection("stats")) {
            if (!player.isDead()) {
                double maxHealth = getMaxHealth(player);
                double savedHealth = sec.getDouble("stats.health", maxHealth);
                double clamped = Math.max(0.5, Math.min(maxHealth, savedHealth));
                player.setHealth(clamped);
            }
            player.setFoodLevel(Math.max(0, Math.min(20, sec.getInt("stats.food", 20))));
            player.setSaturation((float) Math.max(0.0, sec.getDouble("stats.saturation", 5.0)));
            player.setExhaustion((float) Math.max(0.0, sec.getDouble("stats.exhaustion", 0.0)));
        }

        if (isolateXp && sec.isConfigurationSection("xp")) {
            player.setLevel(Math.max(0, sec.getInt("xp.level", 0)));
            player.setExp((float) Math.max(0.0, Math.min(1.0, sec.getDouble("xp.exp", 0.0))));
            player.setTotalExperience(Math.max(0, sec.getInt("xp.total", 0)));
        }

        if (isolatePotionEffects) {
            for (PotionEffect effect : new ArrayList<>(player.getActivePotionEffects())) {
                player.removePotionEffect(effect.getType());
            }
            for (String raw : sec.getStringList("potion-effects")) {
                PotionEffect parsed = deserializeEffect(raw);
                if (parsed != null) {
                    player.addPotionEffect(parsed);
                }
            }
        }

        if (isolateGamemode) {
            String gmStr = sec.getString("gamemode");
            if (gmStr != null) {
                try {
                    player.setGameMode(GameMode.valueOf(gmStr.toUpperCase(Locale.ROOT)));
                } catch (IllegalArgumentException ignored) {
                }
            } else {
                boolean forceAdv = plugin.getConfigManager().getMain().getBoolean("join.force-adventure-mode", true);
                player.setGameMode(isLobbyWorld && forceAdv ? GameMode.ADVENTURE : defaultGamemode);
            }
        }
    }

    private void writeSnapshotToYaml(@NotNull Player player, @NotNull YamlConfiguration yaml, @NotNull String key) {
        String base = "worlds." + key;

        // Only overwrite categories that are currently enabled so previously saved data is preserved
        if (isolateInventory) {
            yaml.set(base + ".inventory", null);
            ItemStack[] storage = player.getInventory().getStorageContents();
            for (int i = 0; i < storage.length; i++) {
                String encoded = encodeItem(storage[i]);
                if (encoded != null) {
                    yaml.set(base + ".inventory.slots." + i, encoded);
                }
            }

            ItemStack[] armor = player.getInventory().getArmorContents();
            for (int i = 0; i < armor.length; i++) {
                String encoded = encodeItem(armor[i]);
                if (encoded != null) {
                    yaml.set(base + ".inventory.armor." + i, encoded);
                }
            }

            String offhand = encodeItem(player.getInventory().getItemInOffHand());
            if (offhand != null) {
                yaml.set(base + ".inventory.offhand", offhand);
            }
        }

        if (isolateEnderChest) {
            yaml.set(base + ".ender-chest", null);
            ItemStack[] ec = player.getEnderChest().getContents();
            for (int i = 0; i < ec.length; i++) {
                String encoded = encodeItem(ec[i]);
                if (encoded != null) {
                    yaml.set(base + ".ender-chest.slots." + i, encoded);
                }
            }
        }

        if (isolateStats) {
            yaml.set(base + ".stats.health", player.isDead() ? 0.5 : player.getHealth());
            yaml.set(base + ".stats.food", player.getFoodLevel());
            yaml.set(base + ".stats.saturation", player.getSaturation());
            yaml.set(base + ".stats.exhaustion", player.getExhaustion());
        }

        if (isolateXp) {
            yaml.set(base + ".xp.level", player.getLevel());
            yaml.set(base + ".xp.exp", player.getExp());
            yaml.set(base + ".xp.total", player.getTotalExperience());
        }

        if (isolatePotionEffects) {
            List<String> encodedEffects = new ArrayList<>();
            for (PotionEffect effect : player.getActivePotionEffects()) {
                encodedEffects.add(serializeEffect(effect));
            }
            yaml.set(base + ".potion-effects", encodedEffects);
        }

        if (isolateGamemode) {
            yaml.set(base + ".gamemode", player.getGameMode().name());
        }

        yaml.set("last-updated", System.currentTimeMillis());
    }

    private PlayerStore getOrLoadStore(@NotNull UUID uuid) {
        return playerStores.computeIfAbsent(uuid, id -> {
            ensureStorageDir();
            File file = new File(storageDir, id + ".yml");
            YamlConfiguration yaml = file.exists() ? YamlConfiguration.loadConfiguration(file) : new YamlConfiguration();
            return new PlayerStore(file, yaml);
        });
    }

    private void queueAsyncWrite(@NotNull PlayerStore store, @NotNull String yamlText) {
        store.lock.lock();
        try {
            store.writeChain = store.writeChain.thenRunAsync(() -> writeFileAtomically(store.file, yamlText), asyncExecutor);
        } finally {
            store.lock.unlock();
        }
    }

    private void writeFileAtomically(@NotNull File target, @NotNull String content) {
        ensureStorageDir();
        File temp = new File(storageDir, target.getName() + ".tmp");
        try {
            Files.writeString(temp.toPath(), content, StandardCharsets.UTF_8);
            try {
                Files.move(temp.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            } catch (AtomicMoveNotSupportedException e) {
                Files.move(temp.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING);
            }
        } catch (IOException e) {
            plugin.getLogger().log(Level.SEVERE, "Failed to save inventory file " + target.getName(), e);
            if (temp.exists()) {
                //noinspection ResultOfMethodCallIgnored
                temp.delete();
            }
        }
    }

    @Nullable
    private String encodeItem(@Nullable ItemStack item) {
        if (item == null || item.getType().isAir() || item.getAmount() <= 0) {
            return null;
        }
        return Base64.getEncoder().encodeToString(item.serializeAsBytes());
    }

    @Nullable
    private ItemStack decodeItem(@Nullable String base64, @NotNull Player player, @NotNull String slotPath) {
        if (base64 == null || base64.isEmpty()) {
            return null;
        }
        try {
            byte[] bytes = Base64.getDecoder().decode(base64);
            return ItemStack.deserializeBytes(bytes);
        } catch (Throwable e) {
            plugin.getLogger().warning("Skipping unreadable item for " + player.getName() + " at " + slotPath + ": " + e.getMessage());
            return null;
        }
    }

    @NotNull
    private String serializeEffect(@NotNull PotionEffect effect) {
        return effect.getType().getKey() + ";" +
                effect.getDuration() + ";" +
                effect.getAmplifier() + ";" +
                effect.isAmbient() + ";" +
                effect.hasParticles() + ";" +
                effect.hasIcon();
    }

    @Nullable
    private PotionEffect deserializeEffect(@NotNull String raw) {
        String[] parts = raw.split(";");
        if (parts.length < 3) return null;

        NamespacedKey key = NamespacedKey.fromString(parts[0]);
        if (key == null) return null;
        PotionEffectType type = Registry.EFFECT.get(key);
        if (type == null) return null;

        try {
            int duration = Integer.parseInt(parts[1]);
            int amplifier = Integer.parseInt(parts[2]);
            boolean ambient = parts.length >= 4 && Boolean.parseBoolean(parts[3]);
            boolean particles = parts.length < 5 || Boolean.parseBoolean(parts[4]);
            boolean icon = parts.length < 6 || Boolean.parseBoolean(parts[5]);
            return new PotionEffect(type, duration, amplifier, ambient, particles, icon);
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private double getMaxHealth(@NotNull Player player) {
        AttributeInstance attr = player.getAttribute(Attribute.MAX_HEALTH);
        return attr != null ? attr.getValue() : 20.0;
    }

    @NotNull
    private static String normalizeKey(@NotNull String input) {
        return input.trim().toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9_-]", "");
    }
}
