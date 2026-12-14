# SoulMate

An autonomous, living AI companion mod for **Minecraft 26.3 (Fabric)** with 3D A* navigation, modular Behavior Tree + Utility AI, persistent memory, custom skins & 3D mono-OGG voice packs, and an extensible addon API (`soulmate_addon`).

## Features
- **Persistent Companion Lifecycle:** 1 companion per player with full NBT + `WorldCompanionManager` persistence (profile, 26-slot backpack, 6 equipment slots, mind state, vitals, stance & `STAY` anchor, spatial/long-term/pluggable memories, and task queue).
- **3D A* Navigation & Movement:** Jump/drop, doors/gates/levers, swimming with oxygen resurfacing, failure heatmap, threat-weighted routing around creepers, and a shared server-wide `GlobalPathingBudget`.
- **Orders & Requests:** Registry-driven orders (`chop_wood`, `mine_blocks`, `find_food`, `unload_to_base`) and soft requests (`ask_for_item`, `ask_for_help`, `ask_to_gather`) accessible via modular menu (`[K]`), animated Radial Wheel (`[G]`), compact HUD (`[H]`), or `/companion` commands with Tab-Complete.
- **Data-Driven Skill Tree:** 3 skill branches (`Gathering`, `Survival`, `Guard & Bond`) loaded from `data/<ns>/soulmate/skills/*.json`, leveled via co-op XP, with real gameplay modifiers and `SkillsUiTab`.
- **Natural-Language Chat & `IntentBridge`:** Async `DialogueService` with `LocalLlmProvider` (Ollama/LM Studio), `OpenAiCompatProvider` (`SOULMATE_API_KEY` / git-ignored `config/soulmate.secret`), and `OfflineFallbackProvider` (RU/EN), accessible via `@<Name>`, `/sm <text>`, and `ChatUiTab`.
- **Clean-Room Smooth Animations:** Procedural breathing, mood cadence, acceleration lean, turn banking, soft landing spring, posture & gesture clip layers (`CompanionAnimationClipRegistry` + resource-pack JSON overrides).
- **Addon API v1.0:** Frozen namespace-ID registries, read-only `SoulMateApi.registries()`, `SoulMateEvents` v2 (isolated listeners + cancellable pre-hooks), `soulmate_addon` & `soulmate_client_addon` entrypoints, and Gradle `checkApiIsolation`.
- **Anti-Griefing & Multiplayer Safety:** `WorldPermissionService` (`mobGriefing`, spawn protection, `mayInteract`, `PlayerBlockBreakEvents`, `UseBlockCallback`), `#soulmate:path_breakable` & `#soulmate:mine_denylist`, log-cabin protection, livestock enclosure BFS, neutral-mob safety, friendly line-of-fire protection, C2S rate limiting, and async skin validation/storage.
- **Appearance & Voices:** Built-in & custom PNG skins (`64x64` / legacy `64x32`), optional Wildfire Female Gender Mod compatibility, and custom mono `.ogg` voice packs in `config/soulmate/voices/`.

## Building & Testing
Requires **JDK 25** (Minecraft 26.3 / Fabric Loader 0.20.1 / Fabric API 0.169.0+26.3).

```bash
# Run unit tests and build mod JAR
./gradlew test build --no-daemon

# Run live Minecraft 26.3 ClientGameTest suite
./gradlew runClientGameTest --no-daemon
```

## Documentation
- `ARCHITECTURE.md` — architecture overview & package boundaries
- `EXTENDING.md` — guide for third-party addons (`soulmate_addon`)
- `ROADMAP.md` & `STATUS.md` — development stages and verified test status
