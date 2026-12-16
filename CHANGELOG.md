# Changelog

Each release lists **Added**, **Changed**, **Fixed** and **Removed** items. A **Note** marks anything that requires action when updating.

## 3.3.1

**Note:** Existing PvP settings are preserved. To adopt the new balance, set `hit_coefficient = 0.5`, `impact_attacker = 2`, `impact_defender = 4`, `parry_attacker = 3`, `armor_divisor = 30` and `regen_delay = 3` under `[pvp]`. The new `guard_armor_max_reduction` option is added automatically. Forge now requires Combat Evolution 2.3.6 or later within the 2.3 series. No network protocol change.

### Added
- Native iron golem Posture, guard break, executions and rear assassination, with four original shared animation clips on Forge and NeoForge (runtime validation in progress).
- `pvp.guard_armor_max_reduction` (default `0.40`): limits Stun Armor's reduction of PvP normal Guard and Impact Guard stamina costs to 40%. Direct-hit mitigation is unaffected by the cap.

### Changed
- PvE rear assassination is easier to aim and activate: horizontal body yaw, 45° entry, up to 60° for 15 ticks after the last strict pass, and a 2.5-block base distance. Weapon reach differences are reduced to 0.85–1.30x for assassination (2.125–3.25 blocks at default settings for standard-size targets); the existing server multiplier and large-target allowance still apply.
- Forge and NeoForge share the assassination target fallback, distance calculation and target history. A slight aim miss allows 0.35 blocks of hitbox tolerance; CE versions with a dedicated assassination selector retain the same target for up to 5 ticks within 0.60 blocks of tolerance, without renewing the deadline. On legacy CE, the HUD and execution key use the server’s assassination search without target retention. The HUD checks guard-break execution separately. The fallback checks blocks and intervening entities and does not replace CE's final eligibility checks. Native target selection retains priority; older CE versions use their legacy target and packet paths.
- Normal guard-break execution distance and native PvP rear geometry retain their existing rules. Disabling weapon-based range scaling removes weapon/config/size scaling, not the new PvE base range or rear geometry.
- Assassination diagnostics are opt-in only (`-Defpi.assassinationDiagnostics=true`); no diagnostic actionbar or trace spam by default.
- Reduced default PvP hit stamina damage (0.75 → 0.50) and parried-attacker cost (6 → 3 per Impact).
- Impact Guard now defaults to the same attacker cost as normal Guard (2 per Impact); defender cost is 4 instead of 3, still lower than normal Guard's 5.
- Increased the PvP Stun Armor divisor from 20 to 30 and reduced the recovery delay from 5 to 3 seconds.
- PvE balance and native non-guard skill costs are unchanged.

### Fixed
- Iron golem executions and assassinations check the final victim clip before starting. Weapon add-ons can supply their own golem-armature clips.
- Automatic compatibility now prepares safe client patches even if initial server settings have not arrived, while keeping their combat, execution and special-rendering gates disabled until authorized. Addresses missing Posture bars on saved mobs after world reload (runtime validation pending). The login log includes one aggregate pre-policy preparation count; no individual identifiers or new network messages.
- PvP guard-break loops: a confirmed break now restores a minimum of 30% maximum stamina once when the native break ends, followed by 20 ticks of immunity to additional EFPI posture drains (HP damage and native stun/skill behavior remain unchanged). Pending hits at the wakeup boundary cannot immediately re-break a zero-stamina player. A 100-tick failsafe releases EFPI's recovery lock if the native break never ends; it does not cancel the native animation or alter execution eligibility. No recovery grant during or after a detected CE execution, or on failed neutralization. During wakeup protection, the defender pays Epic Fight’s native Guard and Impact Guard costs. This is an unreleased balance change, requiring runtime validation.

## 3.3.0

**Note:** the network protocol changed. Update the server and every client together; new config keys are added to existing files automatically. Existing `server.toml` files keep their current `guard_posture_damage_enabled` value; set it to `true` to use the new default. PvP Posture is on by default on servers that allow PvP (`pvp=true` in `server.properties`); set `[pvp] posture_enabled = false` to keep the previous PvP behavior.

### Added
- PvP Posture (`[pvp] posture_enabled`, default `true`): a player's Epic Fight stamina is their Posture against other players. Hits drain the defender's stamina; parries, guards and Impact Guard drain the attacker's. At zero stamina the player is guard broken and can be executed with Combat Evolution's normal damage. Mob attacks never drain stamina this way.
- In PvP, a successful guard or Impact Guard costs a fixed amount per Impact instead of Epic Fight's growing guard cost, and natural stamina recovery waits 5 seconds after PvP stamina loss. Parries and other skills cost the same as before. All amounts are configurable in `[pvp]`.
- `[pvp] assassination_enabled` (default `false`) allows rear assassinations between players. Guard break executions and mob assassinations are not affected.
- Other players show health and stamina bars overhead while PvP Posture is active.
- Weapon-based execution range: guard break execution and back assassination ranges now depend on the held weapon's Epic Fight reach, so addon weapons are covered automatically. A sword keeps Combat Evolution's ranges (4 and 2 blocks); shorter and longer weapons scale between 0.75x and 1.5x, and large mobs get extra range. Client prompts use the same ranges.
- `posture.execution_range_scaling_enabled` (default `true`) switches this off to restore Combat Evolution's ranges; `posture.execution_range_multiplier` (default `1.0`, 0.5–2.0) scales both ranges. To disable executions or assassinations, use Combat Evolution's own settings.
- `posture.projectile_defense_posture_multiplier` (default `0.0`) scales Posture damage from parrying or guarding projectiles.
- A chat message after login when the server's mod version differs from the client's (English and Japanese).
- A warning in the log when `parry_base_min_percent` is higher than `parry_base_max_percent`.
- Links to the CurseForge page and the issue tracker in the mod list and on version mismatch screens.

### Changed
- Executions and assassinations between players now require PvP Posture, server PvP (`pvp=true`) and permission to hurt that player (team friendly fire). Otherwise their prompts are hidden and the actions are refused. Mobs are not affected.
- `guard_posture_damage_enabled` now defaults to `true`: successful normal guards damage the attacker's Posture (25% of a parry by default).
- Normal guards and Impact Guard now damage Posture with every weapon, including weapons that can parry (for example swords, longswords and tachis).
- Parrying or guarding a projectile no longer damages the shooter's Posture by default, so ranged mobs are not guard broken from a distance. Set the new multiplier to `1.0` for the previous behavior.
- Fully recovered mobs that were never guard broken are no longer tracked by the server. Their bar stays full, and guard break resistance is unaffected.
- A mob's guard break is now confirmed with Combat Evolution's own check, which also covers weapon-specific guard break animations.
- On NeoForge, a protocol mismatch now names the required mod version (`mod 3.3.0 or later`).
- Operator chat messages begin with `[Epic Fight Posture Integration]` and are shown in the operator's client language (English or Japanese).
- Forge and NeoForge share the Posture math, constants, network fields and the whole Posture flow (damage, guard breaks, executions, recovery) in one engine. Default balance and behavior are unchanged.

### Fixed
- A failure while drawing a guard broken mob (for example a GeckoLib model or a third-party render layer error) no longer crashes the game. That mob type falls back to normal rendering until resources are reloaded, and the error is logged once.
- An error inside a third-party render layer can no longer leave the render matrix stack unbalanced ("Pose stack not empty" crash).
- Errors in the Posture HUD or in server-side Posture hooks (damage, tick, parry, guard, execution start) are logged once and skipped instead of crashing.
- NeoForge now declares the supported GeckoLib range (4.5 to below 5); an incompatible GeckoLib is refused at startup instead of crashing during rendering.
- Operators on modpacks with many entity types could be disconnected by an oversized renderer report; reports are now split into chunks.
- NeoForge: players who start watching a mob during an execution now receive its Posture state.
- A reversed parry range no longer gives weak mobs less parry damage.
- Clients ignore malformed Posture updates.
- An unreadable renderer-discovery cache is kept as `renderer-discovery.json.bak` instead of being overwritten.

### Removed
- Unused legacy fields in the settings sync.

## 3.2.2

### Added
- `posture.guard_posture_damage_enabled` (default `false`) and `guard_posture_damage_multiplier` (default `0.25`): successful normal guards with weapons that cannot parry damage the attacker's Posture.

### Changed
- Compiled against Epic Fight 20.15.2 / Combat Evolution 2.3.6 (Forge) and Epic Fight 21.17.3.1 / Combat Evolution 2.3.3.1 (NeoForge).

## 3.2.1

**Note:** move entries from the experimental `client.toml` key `local_entity_blacklist` to `entities.entity_blacklist` in `server.toml`.

### Changed
- `entities.entity_blacklist` also stops client-side model inspection and patch preparation before server settings arrive. Client and server blacklists are combined.
- `automatic_compatibility = false` fully disables automatic patches on that installation; a server cannot override a client's local `false`.

### Fixed
- Craft of the Wild's Stone Talus could fail to spawn: multipart entities and their parts no longer receive automatic patches.
- An error in one mob's automatic registration or multipart check no longer breaks other registrations.

## 3.2.0

### Added
- Support for Epic Fight 20.15.1–20.15.x on Forge (20.15.0 is excluded).
- One diagnostics report per loader (`forge-diagnostics.tsv` / `neoforge-diagnostics.tsv`).
- Rig regression fixtures shared by both loaders, with optional capture of real models.

### Changed
- Dedicated servers apply new compatibility immediately to new and already-loaded mobs, without a restart.
- An operator's client requests a new renderer scan after a resource reload (e.g. F3+T).
- Reports from multiple operators are kept separately; conflicting results disable the affected mob types.
- Only the reporting operator receives a short chat notice, and only when something changed or failed.
- Unchanged reports skip the live refresh; only newly approved mob types are refreshed.

## 3.1.0

**Note:** custom multipliers are not migrated. Back up and regenerate `server.toml`.

### Added
- NeoForge 1.21.1 edition with Posture, HUD, guard breaks, executions and automatic compatibility.
- Separate global and per-mob multipliers for attack and parry Posture damage.

### Changed
- Forge and NeoForge share Posture logic and model conversion.
- Renderer discovery starts when a connected player is made operator.
- Base attack coefficient raised from 0.54 to 0.75; minimum parry damage raised from 8% to 10% (maximum stays 22%).
- Regeneration delay restarts on any actual Posture loss.
- JAR names include the loader and Minecraft version.

### Removed
- The maximum-Posture multiplier (fixed at 1.0).

Earlier releases are available in the repository's Git tags.
