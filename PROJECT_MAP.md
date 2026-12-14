# Project Map: SoulMate

## 1. Purpose & Domain
- **Description**: Fabric mod for Minecraft 26.3 introducing a persistent, customizable AI companion ("Друг") powered by a hybrid Behavior Tree + Utility AI + 3D A* cognitive brain, pluggable memory, orders/requests system, custom skins/voices, and an addon-friendly registry API.
- **Key Capabilities**:
  - Per-player persistent companion (`WorldCompanionManager` SavedData + generation anti-dupe + dismiss/summon).
  - Hybrid Brain v2.5: Priority BT (`BehaviorBranchRegistry`) + Utility AI (12 `UtilityImpulse`s) + 3 proactive reflexes + tactical advisors + custom 3D A* pathfinding with `GlobalPathingBudget`.
  - Pluggable Memory v3 (`EpisodicMemory`, dimension-aware `SpatialMemory`, `LongTermMemory`, dirty-cached `MemoryStore`, `MemoryModuleRegistry`, `MemoryConsolidatorRegistry`, `WaypointMemory` v2 + `WaypointGraphRouter`, `OwnerPreferenceMemory`, `RelationshipMemory`, `SemanticFactMemory`, `MemoryQueryFacade`, 5 `CoreReactionRules`).
  - Registry-driven Orders (`ChopWood`, `FindFood`, `MineBlocks`, `UnloadToBase`), Soft Requests (`AskForItem`, `AskForHelp`, `AskToGather`), Data-Driven Skills (`SkillRegistry` / `SkillEffectRegistry`), and Async AI Dialogue (`DialogueService`, `DialogueProviderRegistry`, `IntentBridge`, `ChatUiTab`, `@<Name>` / `/sm`).
  - Personalization: Onboarding UI, custom 64×64 PNG skins (anti-PNG-bomb `SkinValidator`, async `ServerSkinStorage`), custom mono `.ogg` voice packs, built-in female chest layer + zero-compile-dep `MethodHandle` bridge to Wildfire's Female Gender Mod 5.0.0+.

## 2. Technology Stack & Environment
- **Language & Runtime**: Java 25 (toolchain `JavaVersion.VERSION_25`, unobfuscated Minecraft 26.3 with official Mojang names).
- **Build System**: Gradle 9.8.2 (`.\gradlew.bat`), Fabric Loom `1.19.7` (`splitEnvironmentSourceSets()`, no `mappings` block).
- **Core Frameworks & Libraries**: Minecraft `26.3`, Fabric Loader `0.20.1`, Fabric API `0.169.0+26.3`, JUnit Jupiter `5.12.2`, Mojang DFU `Codec` / Gson.
- **Storage / Infrastructure**: World `SavedData` (`WorldCompanionManager`), entity NBT via DFU `Codec`, file-based skin store (`<world>/soulmate/skins/<sha256>.png`), JSON config (`config/soulmate.json`), custom voices (`config/soulmate/voices/<pack_id>/`).

## 3. Directory Layout & Architecture
```text
/
├── ARCHITECTURE.md                       # Single Source of Truth: architecture, audit, Stages 5-10 design
├── ROADMAP.md                            # Sequential stage plan (Stages 0-10)
├── STATUS.md                             # Current progress, verified tests, open audit issues
├── EXTENDING.md                          # Addon & feature extension recipes
├── build.gradle / gradle.properties      # Loom 1.19.7 + MC 26.3 + Java 25 + ClientGameTest config
├── src/main/java/com/soulmate/
│   ├── SoulMateMod.java                  # Common entrypoint, addon loading, server lifecycle hooks
│   ├── api/                              # Public addon contracts (0 imports from core/ai/feature/client)
│   ├── core/                             # Thin CompanionEntity, brain orchestrator, state, components, world/pathing services, mechanics
│   ├── ai/                               # Pure-Java BT engine, Utility AI, Memory v2, 3D A* pathfinder, reflexes, tactics, sensors
│   ├── registry/                         # 19 central namespace-ID registries + SoulMateRegistriesImpl (freeze())
│   ├── feature/                          # Isolated task & request implementations (tasks/, requests/)
│   ├── network/                          # Versioned C2S/S2C CustomPacketPayload (PROTOCOL_VERSION = 8) + CompanionUiSnapshot + PacketRateLimiter
│   ├── config/ / command/ / compat/      # SoulMateConfig, /companion + /sm commands, FGM common compat
├── src/client/java/com/soulmate/client/  # Client-only code: renderer, model, clean-room animation adapter & resource-pack loader, visual layers, skins, audio, modular UI (tabs incl. SkillsUiTab & ChatUiTab, radial, HUD, equipment), keybinds [K]/[G]/[H]
├── src/test/java/com/soulmate/           # 150 JUnit 5 unit tests (23 suites) + Stage10 SampleAddon & profiling
└── src/gametest/java/com/soulmate/gametest/ # Modular live ClientGameTest suite (MC 26.3)
```

## 4. Key Architectural Patterns & Conventions
- **Configuration Pattern**: `SoulMateConfig` JSON at `config/soulmate.json` (loaded in `SoulMateMod#onInitialize`); zero hardcoded secrets; API keys for future Stage 8 AI must come only from `SOULMATE_API_KEY` or git-ignored local config.
- **Domain Modeling**: Namespace `net.minecraft.resources.Identifier` (`soulmate:*`); immutable Java records for snapshots/DTOs (`CompanionRecord`, `CompanionItemsSnapshot`, `WorldSituation`, `ExpressionState`); DFU `Codec` serialization; `Component.translatable` for all user-facing strings (`en_us.json` + `ru_ru.json` parity tested).
- **Extensibility (Open-Closed / Registry-First)**: All built-in features are dogfooded through `SoulMateCoreAddon` via Fabric entrypoint `"soulmate_addon"` → `SoulMateRegistries`, frozen after init.
- **Data Flow**: Fabric events / C2S payloads (rate-limited & protocol-checked) → `WorldCompanionManager` / `CompanionEntity` → `CompanionBrain` (Sensors → `Blackboard` → Priority BT + Utility AI + 3D A*) → World services (permission-checked) → DFU `Codec` persistence + S2C sync.

## 5. Build, Test & Run Cheatsheet
- **Build & Unit Tests + API Isolation**: `.\gradlew.bat build` (runs `checkApiIsolation` + 150 JUnit 5 tests)
- **Live Client GameTests**: `.\gradlew.bat runClientGameTest`
- **Run Dev Client**: `.\gradlew.bat runClient`
