# INPUT.1–3 — shared-right-click arbitration (initial runtime implementation)

Baseline 17a9989ee91e66e76c71d4a05432adb4bbec39c7; CI 50917083680 succeeded.

## Observed binaries

Forge CE 2.3.8.1 and NeoForge CE 2.3.8 define EXECUTION as mouse button 1.
CEKeyHandler consumes its own KeyMapping click during client tick, then
sends C2STryExecutionPacket when a target is found. The newer Forge packet
accepts an Integer target ID (-1 for a normal attempt); NeoForge has a
no-argument packet. Both server handlers attempt native CE actions and can
send S2CReleaseSKillKeyPacket which clears EF guard/innate key states.
That asynchronous release cannot prevent an action already started on the
original mouse press. Forge WoM 2.0.171 DemonMarkPassiveSkill.updateContainer
directly reads EpicFightKeyMappings.GUARD.isDown, and multiple WoM skills
use EF's CLIENT_ITEM_USE_EVENT / SERVER_ITEM_USE_EVENT. Antitheus's exact
simultaneous gameplay side effect still requires in-game reproduction.
Do not assume every WoM skill follows one event path.

## Runtime routing

Client MouseButton.Pre at highest priority, only when CE is bound to right
mouse and its supported packet/handler adapter is available. No WoM
dependency or item IDs. An active native CE executor clip suppresses the
shared press; otherwise require battle mode, idle/action-ready state and
not already using an item. Normal preflight uses EFPI's existing aim/range,
CE guard-break and native canExecute predicates. Rear preflight uses the
installed selector, range/rear predicate and a recent positive server
eligibility response for the exact client player and entity (16 ticks).
Use CE's existing HUD response; when the assassination icon is disabled,
request the same CE eligibility packet at most once per 10 ticks.
No client-side speculative invocation of canAssassinate or Type resolver.

For an eligible candidate, send the existing native CE execution request
once, then consume the physical press before Minecraft maps it to guard,
use or other item actions. Native packet preserves native action ordering
and server validation, including actual pose/placement and start events.
No synthetic skill replays, global KeyMapping state reset, camera or
animation replacement. Noneligible shared presses stay with the original
input pipeline; CE's tick handler drains only its own shared-click queue.
Separate execution key bindings, GUI clicks and absent adapter remain
native. The hook is enabled only after the actual native tick hook ran.
CE can still reject a prospective click due to server-only dynamic
state/pose/placement: that specific claimed press is not replayed, to avoid
double-triggering non-idempotent item and mod skills. A later press is
evaluated anew. Independent raw hardware readers or custom packets can
bypass this common path; no blanket compatibility promise. No native
guard release changes were made.

Server SkillContainer.requestCasting/requestHold refuses new EF skill
requests only during the exact confirmed active CE executor task and
matching native clip; requestCancel and cleanup stay untouched. No new
protocol, task ownership, cancellation, or permanent player/weapon state.
Unrecognized tasks/animations remain native. Existing server checks
continue to own placement and successful damage events.

## Verification

Shared JUnit policy tests: GUI/separate-binding passthrough,
ordinary/unknown input, ready/active priority, stale/wrong target/
negative eligibility. Both loaders must compile and run CI. CI cannot
exercise the actual mouse hook or multiplayer ordering.

Real tests (Forge WoM 2.0.171 Antitheus + EF 20.15.4/CE 2.3.8.1;
NeoForge EF 21.17.3.1/CE 2.3.8):
- Antitheus right click without target / noneligible target: normal skill.
- Guard-broken target and eligible rear target: one CE action, no WoM
  shoot/skill on that same press. Try holding right click; no repeat request.
- CE remapped to a separate key, EF guard/innate remapped, GUI, item use,
  blocking, ordinary attack, rear icon hidden, target change, server rejection.
- Test other EF right-click skill, vanilla item use, Resurrection if installed,
  death/disconnect/dimension transition and post-execution input recovery.
- Dedicated server: skill request before/after task adoption; no cancellation
  request suppressed. Network latency may expose custom raw input paths.
- Use -Defpi.inputDiagnostics=true; log [EFPI-INPUT] route.
No new mandatory dependencies or asset redistribution.
