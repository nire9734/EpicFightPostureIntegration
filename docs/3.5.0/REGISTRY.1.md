# EFPI 3.5.0 / REGISTRY.1 — inventory boundary

This stage is read-only and does not change animation assignment, execution selection,
Posture eligibility, AI, network packets, or existing EF/CE patches.
The required runtime mods remain EF and CE; no optional add-on is linked.

## Model
- A skeleton is a validated rooted joint hierarchy with joint IDs, names, parent edges
  and all 16 local bind-transform components. Its SHA-256 identity is independent
  of traversal order, entity ID, mesh renderer, and loader registration order.
  Skeletons with arbitrary topology are allowed, including wings, tails, multi-leg
  rigs. A matching hash is not a complete safe-playback certificate.
- A registered animation ID maps to its original skeleton fingerprint and runtime class.
  Its namespace is registry provenance, not proof of the author or license.
  Inventory alone does not establish an action role or permission.
- Role evidence is separate from inventory: EF-declared guard breaks, EFPI-owned
  golem guard break, actual distinct neutralize from an observed initialized patch,
  or a CE registered execution/assassination pair. The patch evidence records the
  source entity and patch class separately. No source entity filter applies to
  skeleton candidate queries. Unknown roles remain raw inventory only.
- CE pair metadata retains the registry ID, attacker and victim animation IDs,
  offset, yaw and ticks; attacker clips are not victim candidates. The original CE
  Type must be resolved again by ID before any future use, preserving death mapping
  and other runtime conditions. CE's combined key list includes assassination IDs;
  overlap is not treated as a normal execution.
- An observed patch's distinct neutralize is accepted as role evidence only if
  its bind skeleton exactly matches the original animation skeleton. Non-identical
  observations are rejected instead of silently assuming native retargeting.
  No observed role proves that CE accepts the animation or that playback is safe.

## Lifecycle and scope
- Rebuild at server start and full datapack sync (not every joining player).
  Clear on server stop. A generation identifies each replacement. Raw IDs are used
  instead of numeric animation registration indices. The snapshot is immutable.
- Enumerate EF registered accessors and CE keyed types without invoking dynamic
  execution callbacks, loading all clip keyframes, or starting animations.
  Reject unavailable or malformed entries individually; inventoryComplete denotes
  successful enumeration, not absence of rejected entries.
- Observe existing patches through the existing server eligibility/neutralize
  paths before EFPI's fallback, at most once per initialized patch per generation.
  EFPI-generated patch classes are not external sources. Observations are weakly
  tracked, skeleton profiles weakly cached by armature object; the inventory
  stores plain data and fingerprints rather than entity/patch objects.
  Start/reload log reports counts. Patch observations are opportunistic, not a
  claim that all installed entity types have been instantiated or observed.
- Snapshot candidate query currently uses exact source skeleton fingerprint and
  role; approximate topology search and a scalable role/skeleton index belong to
  MATCH.1/2. No query implies that a target is eligible.

## Cross-mod example
Mod A registers mob1, Mod B adds an EF patch for it, and Mod C adds mob2.
The registry can discover Mod B's animation ID and its original skeleton;
when mob1's patch is inspected, it can attach distinct neutralize role evidence
with mod_a:mob1 and the Mod B patch class. A later matcher can retrieve role
candidates using the original skeleton even when the target is mod_c:mob2.
No assets are copied, no external mod is a required dependency, and no entity ID
is used as a cross-mod selection rule. Matching, independent action certification,
retargeting and safe playback are still required before actually applying clips.

## Follow-up
MATCH.1/2: structural and metric signatures, indexed role selection, external
dynamic CE type observation/adapter boundary, explicit optional-provider contracts.
RETARGET.1/2: required/semantic joints, clip track analysis, transform and axis
validation, per-segment scaling and missing/extra joint policy.
CONTACT/PAIR: contact intervals, support roles, root motion, attacker-victim contact,
death variant and timing preservation.
CACHE/SYNC: bounded candidate cache, reload revisions, dedicated-server authority,
client-only models and mismatch handling. Client renderer data is not consumed by
this inventory. Release qualification requires game tests on both loaders.
