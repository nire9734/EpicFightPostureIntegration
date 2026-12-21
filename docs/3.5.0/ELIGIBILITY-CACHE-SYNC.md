# ELIGIBILITY.1 / CACHE.1 / SYNC.1

Baseline a56f637b345a0b8460224385e946e96f60f98122.
CI 50838653192: Forge, NeoForge, Windows all successful.

## Existing runtime and new decision contract

Forge PostureManager and NeoForgePostureServerEvents still use
PostureExecutionEligibility.evaluate after existing policy, patch, and
neutralize fallback checks. The coverage adapters rebuild RuntimeAnimationRegistry
at server load / global datapack sync and clear on stop. Existing Posture
sync remains server-owned. Do not silently switch those live gates before
the new motion/contact/event/lifecycle implementation has verified assets.

AnimationEligibility consumes MATCH's deterministic candidates, exact model
context and immutable trusted review catalogue. For each action independently
distinguish inventory candidates, verified geometry/transform and verified
playback. Only three VERIFIED actions and complete inventory are ELIGIBLE.
Direct/exact bind is not automatic authorization. A review binds exact
source and target model/patch context, executor model, provider manifest,
complete candidate identity (including type placement and native observation),
actual plain source clip digests and provider proof digest. Required review
checks include permission, geometry, support, events, lifecycle, server and
client playback, native compatibility; pairs additionally require physical
motion and pair contact. No terrain/world position or current held weapon
in model eligibility; weapon-specific native predicates and terrain remain
execution-time decisions. Model evidence absent => UNKNOWN_MODEL.

Priority: verified native > direct > retarget, independently per action.
PRESERVE_NATIVE permits only native selections; REVIEWED_COMPLEMENT and
MANAGED still require explicit reviewed native compatibility. Unregistered
observed pair can only be retained on identical source attacker/target
patch context; not a reusable type on a similar Mob. Registered reusable
cross-mod assets may be selected after exact review regardless of Mob namespace.
Do not overwrite custom patches merely because skeletons match.

AnimationEvidenceDigest hashes sorted detached plain TRS content including
duration, skeleton, joint names and key channels. It does not hash custom
event callbacks, code, mesh, extra transforms or permissions; provider
manifest/proof and model hashes must be independently verified. Exact
runtime clip content is read through existing EpicFightClipAdapter.inspect.
Unknown dynamic/custom channels remain unavailable.

RuntimeAnimationRegistry.assess is an explicit shadow API, validating actual
server patch/skeleton source identity. Caller must supply SERVER-OWNED
model and catalogue evidence, not a client's declaration. No catalogue
entries are shipped as live certifications yet. No new Mob coverage or
bar display activated; existing 3.4.1 behavior remains unchanged.

## Cache and bounded discovery

AnimationEligibilityCache (runtime capacity 512) keyed by exact model
context/source scopes, executor geometry, both model digests, provider
manifest and policy. Generation/revision changes and catalogue replacement
invalidate even if catalogue revision number is unchanged; older stamps
rejected. LRU bounds memory; unavailable evidence/stale/budget results not
cached. Model hash change uses a different key. Runtime plain clip digest
LRU (2048 successful entries) is cleared on revision/rebuild.
AnimationCandidateIndex retains role-indexed, skeleton-first exploration;
512 candidate cap per explicit search, 2048 clip metadata LRU. Truncated
search is marked incomplete and cannot certify eligibility. Large-pack
initial skeleton-feature cost and candidate caps need benchmark/possible
reviewed-choice pruning; not a measured performance certification.
No per-tick heavy work added. Resource reload and actual provider catalogue
replacement must invalidate through the appropriate runtime lifecycle.

## Sync contract

AnimationEligibilitySync carries stable string animation IDs, exact
skeleton/content/proof digests, action and mode, registered pair ID when
one exists (no fabricated IDs for native observations), model context,
generation/revision/catalogue revision and connection/epoch/sequence.
Only full eligible decisions publish three selections; other decisions
publish removal. Versioned bounded binary codec (16 KiB, at most 3 refs,
512-character fields); malformed/truncated input refuses. Mirror accepts
only current authenticated connection/epoch, contiguous ordered sequence,
and local model/provider/asset verifier. A gap clears all entries until
new handshake; mismatch removes that context; reload invalidates mirror.
No client selection or client evidence passed to server catalogue.
This is a shared protocol and receiver contract, not a registered
Forge/NeoForge network channel. RUNTIME integration must hook authenticated
transport and build local verified descriptors; existing HUD sync untouched.
ExecutionHeadingMirror remains its separate per-session contract.

## Verification

12 synthetic JUnit cases: all three mixed sources/native priority,
partial/inventory-only refusal, transform vs playback, changed contents/
unknown model/incomplete inventory/stale generation, preserve-native policy,
cache hit/invalidation and LRU/retry, wire roundtrip/mismatch/sequence gap/
removal, content digest, native observation scope, discovery budget.
Local Java 17 compile and minimal assertion runner 12/12. Loader CI and
real dedicated-server/client asset and reload tests pending.
RUNTIME integration is next. Before enabling any new target, construct
verified provider motion, event, support/pair application, cancellation
and synchronization adapters; do not substitute synthetic test evidence.
