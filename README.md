# MaceBow

A **Paper 1.21.4+** Minecraft plugin that adds a custom **Mace Bow**. Shooting it launches a real **Mace** from your inventory with a spinning 3D `ItemDisplay` model, deals fall-scaled **AoE smash damage & knockback** on impact, supports **Density**, **Breach**, and **Wind Burst**, and **homing-returns** the exact same mace back to your inventory.

## Features

- **Custom Mace Bow** tagged via `PersistentDataContainer` (or configurable to work with any bow)
- **Preserves your exact Mace** (name, lore, durability, enchantments) while launching it
- **Spinning 3D visual** using `ItemDisplay` tracking the carrier arrow
- **Custom AoE impact**:
  - Fall-height bonus damage (tracks the projectile's peak `Y` to impact `Y`)
  - Direct-hit bonus damage + AoE shockwave with distance falloff
  - Supports **Density** (extra fall damage per block), **Breach** (armor-scaling bonus damage), and **Wind Burst** (amplified knockback + wind effects)
  - Mace smash sounds (`ITEM_MACE_SMASH_GROUND` / `ITEM_MACE_SMASH_GROUND_HEAVY`), gust/explosion/crit particles, and a block-debris ring
- **Guaranteed Mace return**:
  - Smooth homing return animation back to the shooter
  - Prefers restoring to the original slot (offhand or main inventory), otherwise adds to inventory or drops safely at the player's feet
  - Automatically returns in-flight maces on player quit, player death, or server shutdown/reload
- **Optional crafting recipe** (enabled in `config.yml`):
  ```
  [   ] [Heavy Core] [   ]
  [Breeze Rod] [Bow] [Breeze Rod]
  [   ] [String]     [   ]
  ```

## Commands & Permissions

| Command | Description | Permission |
| --- | --- | --- |
| `/macebow give [player]` | Gives a Mace Bow | `macebow.admin` (default: `op`) |
| `/macebow reload` | Reloads `config.yml` and recipe | `macebow.admin` (default: `op`) |
| *(shooting)* | Allows firing maces with the Mace Bow | `macebow.use` (default: `true`) |

## Build

Requires **Java 21** and **Maven 3.8+**:

```bash
cd MaceBow
mvn clean package
```

The compiled JAR will be written to:

```text
target/MaceBow-1.0.0.jar
```

Drop it into your Paper 1.21.4+ server's `plugins/` folder and restart.
