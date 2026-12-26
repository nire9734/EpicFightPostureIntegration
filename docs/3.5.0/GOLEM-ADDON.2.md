# GOLEM-ADDON.2 — limited evidence-based fallback inference

Baseline: c5cf81db5c40e1c2890bdcbf1b7410c20683add5.
Forge log 20261226-011600: 10 victim rejections across 9 weapons, 4 new
pair families. The user confirmed the new incompatibility message.

## Selection and scope

Existing standard category behavior remains unchanged. For declined item
and noncanonical category results, retain native exact pair matching and
the existing 14 exact external pair entries. Remove the separate 3-pair
item whitelist. The actual category already computed by CE is captured
for item results on both loaders; no second category resolver call.

1. Exact native/known pair remains preferred.
2. Known victim, different attack: read CE's live registered Type keys
   and require the known source pair's victim ID, all offset coordinates,
   rotation and total ticks to match exactly. Same source directory, a
   unique mapped family and no contradiction from recognized category
   or known attack are required. No fallback on mismatch.
3. Otherwise, for a new pair, require both clip IDs to share directory
   and stem (execute/executed or execute/execute_hit) and independent
   category and clip semantic-family terms to agree. Compound conflicting,
   dual, mounted and ranged terms are not inferred. Offset/rotation must
   be finite, front placement and duration positive. No distance-only or
   duration-only guessing.

Only the same native IronGolemPatch/actual CE decline/returned candidate
identity path, valid humanoid CE-class source clips, checked executor
layout and available whole native golem pair are authorized. Entity and
datapack priority, already compatible pairs, ordinary humanoid execution,
assassination, force, input, heading and terrain unchanged. The existing
GREATSWORD category fallback remains for backwards compatibility.
Shared-victim registry read is limited to the unknown-attack/known-victim
path; no persistent cache, no reload-stale values, no per-tick animation
analysis. No new addon dependency or asset.

| Observed weapons | New inference (expected, not in-game certified) |
| --- | --- |
| Grimm, Bat, Nailbat | shared rusty_axe_executed, equal registered Type metadata -> COLOSSALSWORD |
| Wooden/Netherite Battlestaff | SPEAR capability and battlestaff paired stem -> SPEAR |
| Nightingale | poleblade paired stem and spear-family capability -> SPEAR |
| Night/Blood Ritus Dagger, Blood Knife | dagger-family capability and ritus_dagger stem -> DAGGER |

Dawn Day 20.15.1.22.0 bytecode confirms registered Grimm and Rusty Axe
types share victim and placement metadata, and the staff capability
uses SPEAR. Both supplied CE jars expose the registered Type key and
lookup API. Exact selection still depends on actual installed registry,
class/rig validation and runtime category. These are evidence-based
family substitutions; no claim of original choreography equivalence.

Diagnostics: INFERRED_SHARED_VICTIM_*, INFERRED_CATEGORY_CLIPS_*,
ITEM_CAPTURED category (now actual), plus existing FALLBACK_APPLIED and
POSITION_OK/VICTIM_REJECTED. Actual Forge/NeoForge CI and game checks
required. No release or main change.

## Retained exact external pair table (unchanged)

MEA: sword/SWORD, longsword/SWORD, katana/TACHI, tachi/TACHI,
dagger/DAGGER, spear/SPEAR, trident/GREATSWORD, greatsword/GREATSWORD,
fist/SWORD (CE default). Dawn Day: light_greatsword/SWORD,
twinblade/SPEAR, scythe/GREATSWORD, rusty_axe/COLOSSALSWORD,
iron_fist/SWORD. New exact entries: zero.

Generic semantic terms (category and pair stem must agree):
sword/longsword; tachi/katana/uchigatana; dagger/knife;
spear/poleblade/staff/battlestaff; axe/colossalsword;
greatsword/trident. These are not provider or item IDs.
