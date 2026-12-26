# EF-DEPENDENCY.1 — 20.15.5 / 21.18.0

Baseline: 59957bd059de96dd2a95208637ec15c27c805d36.
User confirmed all nine previously rejected Dawn Day weapons work.
No CE or optional addon dependency changes.

- Forge: CurseMaven EF 405076:10509594 (20.15.5); existing runtime range retained.
- NeoForge: CurseMaven EF 405076:10567689 (21.18.0); runtime range extended
  inclusively to 21.18.0, retaining 21.17.3.1 and the previous 21.17.x range.
  Do not imply future 21.18.x compatibility. Do not mix EF versions between
  server and clients; EFPI protocol itself has not changed.

## Actual jar observations

NeoForge 21.17.3.1: successful ParryingSkill.guard sets Income.setParried(true)
but has no repel method/call. 21.18.0: guard still calls the same setter at
bytecode offset 156, then calls repel(ServerPlayer, Entity) at 199 for melee.
repel calls HurtableEntityPatch.applyStun(SHORT, parryStunTime) at 147,
discards its boolean result at 150 and continues native knockback.
Forge 20.15.5 has the same relevant repel semantics (applyStun at 153);
existing Forge 20.15.3+ protection remains intact.
Guard signatures, stamina consumption and BlockType outcome sites persist.

The existing NeoForge flag hook applies posture but lacked the exact-event
receipt and scoped native SHORT suppression. The new NeoForge adapter
reuses the Forge implementation's common receipt/scope, consumes it once,
requires the same direct melee offender and defender, exact patch identity,
and revalidates a currently confirmed EFPI mob break. Native repel executes
exactly once; other stuns, normal parries, knockback, PvP, projectiles,
unowned breaks and older EF without repel remain native. No new persistent
state. The two optional call sites are absent in older EF.

The same five scope tests now belong to common tests and are explicitly
included in NeoForge's source set. Existing Forge tests are preserved.
Static CE binary-reference comparison of supplied old/new EF jars:
NeoForge 437/445 previously resolved EF member references retained,
Forge 446/453 previously resolved references retained; zero newly missing
among resolved references (remaining references not resolved by EF-only
hierarchy walk, e.g. external inheritance; not a complete runtime check).
Removed NeoForge classes: two client inner implementation classes; no
changed parry target descriptor. Full compilation and live mixin application
remain pending CI and runtime validation, including old and new EF.

## Runtime test

- Native parry without EFPI break: SHORT and knockback remain native.
- Melee parry that drains last posture: NEUTRALIZE remains active and CE
  execution is available; no native SHORT override; knockback remains native.
- Projectile, PvP, failed/expired break, normal guard, Impact Guard,
  guard cost and posture accounting; no duplicate damage or stale receipt.
- Confirm controls release, prior golem/addon fallback and right-click
  fixes remain intact. Both integrated and dedicated servers; do not mix
  EF versions. 21.17.3.1 must start with absent optional repel hooks.
