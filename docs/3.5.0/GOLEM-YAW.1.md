# GOLEM-YAW.1 — category-independent pair fallback and CE executor semantics

Baseline adba558c5f8fe974349ed96e0db0ebf59e24eb43; push CI 51864689536
successful. Forge real-world input recovery improved per tester.

## Observed evidence

User log latest(20261225-234025).log: three logged Torment attempts,
two Solar attempts. Both selected MEA's registered greatsword pair,
then native golem custom hook declined it and EFPI returned
CATEGORY_UNSUPPORTED followed by VICTIM_REJECTED. The CE red text is
not evidence of a terrain failure. Satsujin (three) and Herrscher (one)
used existing canonical fallback and POSITION_OK. No Napoleon golem
resolution line in that log; do not claim its live result is captured.

Supplied CombatEvolution-MoreExecutionAnimations 1.5 declares modId
combat_evolution_resurrection (distinct from the cdmoveset arbitration
mod ID). Its Forge WeaponsOfMiracles registration binds foreign
TORMENT to GREATSWORD and NAPOLEON to SPEAR; Solar uses EF GREATSWORD,
which MEA also binds to GREATSWORD. The Type constructors specify
complete attack/victim pairs. Their attack instances are CE's exact
ExecutionAttackAnimation and victim instances ExecutionHitAnimation,
on the biped armature. The greatsword/spear data JSONs have trail
effects, not explicit camera-sync overrides. No addon assets copied.

## Golem behavior

Retain existing resolver priority: only the exact category candidate
that the native custom golem hook declined and CE returned can be
replaced. Item/entity/datapack/explicit force/assassination overrides
are untouched. Only native IronGolemPatch with valid golem assets,
player executor and humanoid source victim qualifies. Existing standard
categories retain current fallback behavior. For foreign or ambiguous
categories require available exact CE attacker/victim animation
classes and humanoid attacker/victim source rigs.

First look for a unique equivalent actual CE native pair by both clip
identities. If multiple native types share clips (e.g. spear/colossal),
require unique matching offset, rotation and duration to disambiguate.
Then consult audited MEA pair-family table (sword/longsword, tachi/katana,
dagger, spear, trident, greatsword). No weapon ID dispatch or substring
heuristics. For the standard EF GREATSWORD category, if not otherwise
identified, choose a deterministic native greatsword pair rather than
calling CE's random category resolver again. Unrecognized foreign
pairs, dual-wield/unarmed families with no reviewed counterpart,
unavailable assets or incompatible rigs are not guessed. Existing
standard-category handling is unchanged.

Use the entire CE native pair, checked canonical executor rig, dedicated
golem victim, adjusted native offset, rotation and timing. Never mix
external attacker with a mismatched golem victim. Native placement
and travel checks stay intact. Any weapon/mod using these same actual
registered pairs may benefit; no dependency added. This is a general
pair-family fallback, not an automatic semantic classifier for arbitrary
new weapon motion or a new live retargeting solution.

## Heading and input

User reports camera-directed playback on ordinary humanoid victims
as well. EF 20.15.5 retains the same PlayerPatch.tick automatic model
heading release call as 20.15.4. MEA creates the exact native CE executor
class outside CE's namespace; the previous native heading guard and
client active-execution input guard wrongly excluded it by namespace.
Both now share exact CE executor class identity, not namespace.
Heading retains the native model yaw only if alive, non-riding,
non-ended, inaction, finite yaw and no explicit SYNC_CAMERA. Server
still requires actual confirmed adopted task and matching executor
clip; client uses actual synchronized playback, no new client task
assertion. This is a narrow release-call veto, not constant yaw
writes; authored turns and camera sync properties stay untouched.
Subclasses with independent semantics are excluded. Client may see
an external standalone exact CE executor class as an execution;
server still requires the authoritative task. Real-world verification
of the actual yaw path remains necessary; other camera/rotation
providers are not overridden.

## Verification

Local Java 21 source launcher: 11 pure pair-selection checks passed.
The environment cannot compile with --source 17; both actual loader
CI jobs required. Tests cover exact full pair matching, no guessed
unarmed/dual pair, native alias ambiguity and exact CE class.
On Forge test MEA present/absent, both native and MEA clips on ordinary
humanoids, and all listed weapons on golems; compare original view and
large view changes during successful playback, first/third-person,
remote observer, exit/recovery and ordinary right-click skill use.
Enable -Defpi.golemExecutionDiagnostics=true -Defpi.inputDiagnostics=true
-Defpi.executionMotionDiagnostics=true for the next reproduction. Test
Napoleon actual resolution particularly; inspect OBSERVED_PAIR_SPEAR
and POSITION_OK rather than assuming success. CI cannot prove gameplay.
No main/3.4.1/release change.
