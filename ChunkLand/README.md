# ChunkLand 1.2.0 (Paper 1.21.4)

- Minecraft Java Paper 1.21.4 / Java 21 target.
- This is a source project, not a compiled plugin JAR.
- Dragon kill reward: 8,670 XP points (the amount needed to reach level 60 from level 0), added to the killer.
- Dragon egg holder: Speed I and Haste I; the egg is placed directly into inventory when broken (overflow drops safely at the block).
- Reforge marker: pickaxe enchantment-table discovery path with no bookshelves; ore conversion and death preservation logic included.
- Sharpness maximum X and Protection maximum VII are handled in anvil output preparation.
- Player death: all accumulated XP is configured to drop; Reforge pickaxes are removed from death drops and returned after respawn.
- WorldEdit selection maximum is 1,000 blocks.

Build requires Gradle and access to the Paper 1.21.4 API repository. Build was not run in the current environment because Gradle is unavailable and external DNS/network access is blocked. Runtime behavior must be tested on a Paper 1.21.4 server before production use.
