# LobbyCore

**LobbyCore** is an ultra-high-performance, **native Paper plugin** built for **Paper, Purpur, and Folia** servers (**Minecraft 1.21.x – 26.4**). Designed from the ground up with zero NMS, modern Brigadier commands, async scheduling, and delta-cached packets, it gives you everything you need to run a fast, polished lobby/hub network in one lightweight JAR.

---

## ✨ Key Features

### 📦 Per-World Inventories *(New in v1.6.0)*
- Isolate player data per world or across configurable **world groups** (e.g., `survival` + `survival_nether` + `survival_the_end` sharing one inventory).
- **6 individually toggleable data categories**:
  - Main Inventory, Armor & Offhand
  - Ender Chest
  - Health, Hunger, Saturation & Exhaustion
  - Experience (Level, Progress & Total XP)
  - Potion Effects
  - Gamemode
- **Lossless storage**: Per-player YAML files (`plugins/LobbyCore/inventories/<uuid>.yml`) using Base64 `ItemStack` byte serialization and `Registry.EFFECT` potion keys — fully compatible across **1.21.x – 26.4**.
- **Safe & async**: Per-player locking, serialized async writes with atomic temp-file replacement, and synchronous flush on shutdown.
- **Live toggles & safe defaults**: Disabled by default (`enabled: false`), snapshots online players when toggled live, supports **excluded worlds**, and respects `lobby.inventory.bypass` (defaults to `false`, **not** granted to OP).
- **Smart lobby scoping**: Lobby hotbar items, locks, heal-on-join, and Adventure mode only apply in protected lobby worlds — non-lobby inventories are never overwritten during joins or cross-world teleports.

### 🖥️ Interactive In-Game Admin GUI (`/lobbyadmin`)
- Live configuration control panel with instant in-game sync (no restart required) for:
  - PvP, Block Break/Place, Hunger Depletion, Fall Damage, Weather Lock, and Void Fall Rescue
  - Chat Moderation (Anti-Swear, Anti-Spam, live Anvil chat format editor)
  - Server List MOTD (live Anvil Line 1 / Line 2 editors & toggle)
  - Side Scoreboard (live ON/OFF toggle, update interval cycling, Anvil title editor)
  - Tablist Header & Footer (live ON/OFF toggle)
  - Maintenance Mode
  - **Lobby Worlds Manager** & **Per-World Inventories Manager**
  - One-click Hot-Reload for all 9 YAML config files
- Built-in **Esc-key back navigation** across sub-menus.

### 🌐 Multi-Lobby Management & Auto-Balancing
- Manage multiple lobby instances, player capacities, permissions, and spawn points via GUI (`/lobbyadmin lobbies`) or commands.
- Optional **auto-balancing** automatically routes players to the least populated accessible lobby.
- **Safe spawn guard**: Players are never teleported on join or void fall until at least one lobby spawn is explicitly configured.

### 🛡️ World Protections & Total Weather Lock
- Zero-allocation world checks with configurable protected lobby worlds (or `all-worlds: true`).
- Controls PvP, block break/place, hunger, fall damage, drowning, mob spawning, item drop/pickup, crop trampling, and void fall rescue.
- **Cross-version Weather Lock**: Clears active storms, intercepts rain/thunder/lightning events, and disables the weather cycle using a version-safe lookup (`advance_weather` on 1.21.11–26.4, `doWeatherCycle` fallback on 1.21.x).

### 🔮 Modern `TextDisplay` Holograms & Presets
- Powered by native Paper `TextDisplay` entities with MiniMessage gradients, PlaceholderAPI support, and transient lifecycle handling (no duplicate entity stacking).
- Starts clean (`holograms: {}`) with built-in templates you can spawn anywhere on demand:
  - `welcome`, `rules`, `info`, and `socials`

### 🤖 Paper `Interaction` NPCs
- Lightweight visual NPCs paired with Paper `Interaction` hitboxes.
- Starts clean (`npcs: {}`) — create NPCs on demand with `COMMAND`, `TELEPORT`, `MESSAGE`, or `GUI` actions.

### 📊 Scoreboard, Tablist & Server List MOTD
- **Flicker-free Sidebar Scoreboard** using static team prefixes and `NumberFormat.blank()`, with instant live ON/OFF toggling.
- **Async Delta-Cached Tablist** that skips redundant packets when header/footer haven't changed, with instant live ON/OFF toggling.
- **Pre-Computed Server List MOTD** via `PaperServerListPingEvent` with MiniMessage support, optional max-player/version overrides, and player hover tooltips.

### 💬 Chat Formatting & Moderation
- Async chat handling via Paper's `AsyncChatEvent`.
- MiniMessage and legacy color support, customizable chat format, anti-spam cooldowns, and anti-swear filtering.

### 🚧 Maintenance Mode
- Toggle server maintenance with `/maintenance` or from the Admin GUI.
- Disconnects non-exempt players with a customizable MiniMessage screen and displays a live `[MAINTENANCE]` MOTD indicator.
- Uses `PlayerJoinEvent` (no legacy `PlayerLoginEvent` warnings on Paper 1.21.7–26.4).

### 🧭 Lobby Hotbar Items
- Ready-to-use hotbar items inside protected lobby worlds:
  - **Game / Lobby Selector** (Compass)
  - **Player Visibility Toggle** (Lime / Gray Dye)
  - **Control Panel** (Nether Star)

---

## ⚙️ Technical Architecture
- **Native Paper Plugin**: `paper-plugin.yml`, `PluginBootstrap`, `LifecycleEvents.COMMANDS`, and Brigadier `BasicCommand`.
- **Zero NMS / Zero CraftBukkit**: Clean Paper API compatibility across **1.21.x – 26.4**.
- **Folia-Ready**: Uses Paper `RegionScheduler`, entity schedulers, and `AsyncScheduler`.
- **Modular Configs (9 YAML files)**: `config.yml`, `lobbies.yml`, `holograms.yml`, `npcs.yml`, `chat.yml`, `tab.yml`, `scoreboard.yml`, `motd.yml`, and `inventories.yml`.
- **Optional Dependency**: [PlaceholderAPI](https://www.spigotmc.org/resources/placeholderapi.6245/)

---

## 📜 Commands

| Command | Aliases | Description |
| :--- | :--- | :--- |
| `/lobby [id]` | `/hub`, `/l`, `/spawn` | Teleport to a specific lobby or auto-balanced hub |
| `/setlobby [id]` | `/sethub` | Set the spawn point for a lobby world |
| `/lobbyadmin [reload\|gui\|lobbies\|worlds\|inv ...]` | `/lobbygui`, `/hubadmin` | Open Admin GUI, Lobby Manager, Per-World Inventories Manager, or hot-reload |
| `/lobbyadmin inv <on\|off\|toggle\|status\|gui\|category\|group\|exclude\|save\|reload>` | `inventories`, `pwi` | Manage per-world inventories, categories, groups, and exclusions |
| `/hologram <preset\|presets\|create\|delete\|addline\|list\|reload>` | `/holo`, `/hd` | Manage `TextDisplay` holograms and preset templates |
| `/npc <create\|delete\|action\|movehere\|list>` | — | Create and configure Paper `Interaction` NPCs |
| `/maintenance [on\|off\|toggle\|status]` | `/maintenancemode`, `/maint` | Toggle or check server maintenance mode |

---

## 🔑 Permissions

| Permission | Default | Description |
| :--- | :--- | :--- |
| `lobby.admin.*` | `op` | Grants all admin permissions (excludes `lobby.inventory.bypass`) |
| `lobby.admin.gui` | `op` | Access to `/lobbyadmin` and management GUIs |
| `lobby.admin.setlobby` | `op` | Allows setting lobby spawn locations |
| `lobby.admin.hologram` | `op` | Allows creating, loading presets, and managing holograms |
| `lobby.admin.npc` | `op` | Allows creating and managing NPCs |
| `lobby.admin.maintenance` | `op` | Allows toggling and managing maintenance mode |
| `lobby.admin.build` | `op` | Bypass block break/place, drop/pickup, and hotbar locks |
| `lobby.maintenance.bypass` | `op` | Join and remain online during maintenance mode |
| `lobby.inventory.bypass` | `false` | Bypass per-world inventory isolation (explicitly opt-in) |
| `lobby.chat.bypass` | `op` | Bypass anti-spam and anti-swear filters |
| `lobby.chat.color` | `op` | Use MiniMessage/color formatting in chat |

---

## 📦 Installation
1. Download `LobbyCore-1.6.0.jar`.
2. Drop it into your server's `plugins/` folder (Paper, Purpur, or Folia **1.21.x – 26.4**).
3. Start the server to generate the 9 modular config files in `plugins/LobbyCore/`.
4. Stand at your hub spawn and run `/setlobby`, then configure everything live with `/lobbyadmin`!

*(Note: Paper 26.x requires **Java 25** at runtime; Paper 1.21.x requires **Java 21+**.)*

---

## 📄 License & Credits
- **Author**: FrostByte (NexusDev)
- **License**: MIT License
