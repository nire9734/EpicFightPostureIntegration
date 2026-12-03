# EFPI Mob Scan (Forge 1.20.1)
Independent diagnostic-only mod; no dependency on EFPI, Epic Fight or Combat Evolution.
Use a disposable flat creative world. Never run in an important save.
Install the JAR in mods (server on dedicated multiplayer, local client for singleplayer).
OP: /efpi_test scan [ticks] (default 40, range 20–600), /efpi_test status, /efpi_test stop.
Resume at an entity ID: /efpi_test scan_from "modid:entity" [ticks].
The tool spawns one summonable living entity at a time 8 blocks east of your start location, using normal command spawn initialization, NoAI and invulnerability, then discards it and its passengers. Remain within 48 blocks.
Logs: config/efpi_mob_scan/scan-*.tsv. START records precede each factory call. OBSERVED means spawned and retained for the requested ticks, NOT proof of EFPI eligibility. Use the EFPI diagnostics TSV for that.
Some bosses ignore NoAI, create additional independent entities, destroy blocks, or crash during construction/ticking. Unspawnable entities and nonliving entities are skipped; no automatic combat or execution tests. A fresh disposable world is essential.
Build: ./forge-1.20.1/gradlew -p efpi-mob-scan build
