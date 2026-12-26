# GOLEM-ADDON.1 — narrow follow-up

Baseline: c5cb030d0980395f87fbe494bbccd7b69333d787.
Evidence: Forge CE 2.3.8.1, NeoForge CE 2.3.8, MEA 1.5, Dawn Day
20.15.1.22.0 and the supplied Forge log (20261226-000935). Both CE
resolvers obtain an item candidate first, then category (if null), then
entity/datapack overrides, then the target custom-type predicate.
The log's red placement error was VICTIM_REJECTED, not proof of unsafe ground.

| Reported weapon | Selected source pair stem | Whole native fallback |
| --- | --- | --- |
| Milady / Crescendo | DD light_greatsword | SWORD |
| Bonecutting Saw | DD rusty_axe | COLOSSALSWORD |
| Poleblade | DD twinblade | SPEAR |
| Bronze Scythe | DD scythe | GREATSWORD |
| Iron Fist / Gloria | DD iron_fist | SWORD |
| Ender Blaster | MEA fist | SWORD |

CE's native category default is SWORD; it has no native fist execution
pair. The listed families are fallback choices, not claims of equivalent
weapon-specific choreography. We retain the full native attack/victim
pair, timing and offset, not a hybrid. Actual visual fit is unverified.
These mappings apply only to native IronGolemPatch with a valid humanoid
original pair, an actual CE custom decline and identity of the returned
candidate. Existing standard category behavior remains unchanged.
Item overrides additionally require one of the three exact observed
DD item pairs. The alternative rusty_axe killed variant is not enabled.
Higher-priority entity/datapack overrides, supported victim rigs,
unknown pairs and subclasses, force, assassination and other mobs are
unchanged. No addon dependency, asset copy, new retargeting or terrain code.

Diagnostics: ITEM_CAPTURED, RESOLVER_RETURN itemCaptured, OBSERVED_PAIR_*,
FALLBACK_APPLIED, ITEM_PAIR_UNSUPPORTED (or prior CATEGORY_UNSUPPORTED).
Verify reported weapons in open flat terrain with Iron Golem, and humanoid
original clips, prior WoM weapons, explicit overrides, right-click skills,
guard-break persistence, and damage/ending behavior. Forge and NeoForge CI
and actual game checks are required; this is not a release certification.
