# 3.4.1 integration validation candidate

This is a test branch, not a release. The version label is `3.4.1-integration.2` for both loaders.

- Main baseline: `f65b88286718fb683e25f93405b7da010e277c24`
- First parent (current execution-state fix, includes golem, parry, and Ignis/More Hitboxes admission): `de801d9edfa15518684aafefbf9bffc79c82c575`
- Second parent (Forge Resurrection guard-break arbitration): `ac135063855fb98cd18953f43d16f3e5c0309039`

The historical addon-compatibility experiment is deliberately not merged: its original Merlin Ignis preview animations and commands are separate from the current Ignis admission fix. The standalone Golem and Ignis fixes are already ancestors of the first parent.

Merge resolution: keep both CI branch triggers and all regression methods. Guard-break arbitration must exclude already-running CE tasks and independent victim playback, even if the execution-state fix retains the broader BROKEN render grant. All existing native playback and configuration behavior remains under its original owner.

Validation: full Forge/NeoForge CI and Windows bootstrap on this branch; then live Golem, Ignis, parry, and execution-state regressions, plus CE + MEA + Resurrection on both loaders with the setting enabled and disabled. NeoForge's `cdmoveset-2.0-neoforge1.21.1.jar` exposes the same static `Execute.executeTarget(Player, Entity)` entry point as the inspected Forge build. Both optional Mixins delegate to one shared arbitration implementation; the local server setting is `compatibility.resurrection_execution_compatibility` (default true, fail-closed until valid config). Live validation on both loaders is still required. Do not publish or merge main until integration validation is accepted.
