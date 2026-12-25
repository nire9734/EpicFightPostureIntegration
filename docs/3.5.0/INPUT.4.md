# INPUT.4 — recovery clicks and golem failure isolation

Baseline 689162d31913b7ac48e57c2961fb275e9dfee8f7. CI 51862508660:
Forge and Windows successful, NeoForge compilation failed because its explicit
common source allowlist omitted the two input runtime classes and shared policy.
Add those classes and policy test to NeoForge's build.

## Recovery clicks

Both provided CE server versions require canUseSkill OR canBasicAttack for
normal and rear attempts, not a separate !inaction / !isUsingItem gate.
EFPI's earlier client gate was unnecessarily strict. Align immediate
dispatch with the actual native action gate; leave the native server,
target and eligibility checks in place. An ordinary click stays native.

If both action flags are false, a NEW physical shared-button press aimed
at a currently valid, playing guard-break normal target during inaction
(and not already using an item) owns a single pending normal intent for
at most 12 ticks. No rear intent is buffered. Revalidate exact player,
target, main-hand stack identity, aim, range, guard-break playback,
native checks, battle mode and action readiness before sending once.
Cancel on invalidation, expiry, active execution, GUI, separate binding,
item use or a new click; never retry after dispatch. The original
physical press is consumed, not replayed as an ordinary skill later.
This intentionally prioritizes a valid guard-broken target in that
limited recovery window. No pending request if target is absent,
unconfirmed, or not valid at the time of pressing. No speculative
server execution and no new network protocol.

## Golem red text

Reported Forge WoM weapons Torment, Solar, Napoleon. Confirmed player
message "Location is not standing or have not enough space". CE's
tryExecute sends it when calculateExecutionPosition returns null.
EFPI also returns null at that boundary for a rejected golem victim or
travel check. WoM weapon capabilities have distinct presets; Torment
and Napoleon define external categories, while CE has a native sword
default for unregistered categories. There is no evidence that all
three failures share a category mismatch; the exact resolved runtime
type and position are needed. Do not bypass collision checks or assume
a custom category can be replaced.

Existing -Defpi.golemExecutionDiagnostics=true reports category capture,
custom hook decline, final type, VICTIM_REJECTED, CE_POSITION_NULL,
TRAVEL_REJECTED or POSITION_OK. Include weapon and both positions;
rate-limit by weapon as well as reason. Test on open flat full blocks
with a known-good EF weapon as control and each reported weapon. Capture
latest.log and -Defpi.inputDiagnostics=true for the recovery case.
No behavior changes to golem placement/type selection until the actual
rejection branch is identified.

## Verification

Policy tests cover CE action gate and pending identity/expiry.
Real Forge and NeoForge input/packet timing still require verification:
single click during recovery, no simultaneous WoM skill, change target,
swap weapon, move away, open GUI, expire, normal non-execution right
click, remapping and normal release. Re-test Antitheus, Satsujin,
Herrscher and the reported golem weapons. Do not claim the terrain
candidate planner is live for all native pairs.
