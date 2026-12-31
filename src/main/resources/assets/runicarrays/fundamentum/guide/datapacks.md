---
title: Datapacks and Config
chapter: packs
icon: minecraft:writable_book
order: 1
---
# Datapacks and Config

Runic Arrays discovers schools from the Iron's Spells registry. A new school uses the universal ring in that school's targeting colour. A school style supplies optional custom artwork. Server styles and palette settings sync when players join and on reload.

{{image runicarrays:textures/guide/school_rings.png 192x80}}

Fire, Ice and Prismatic use separate ring artwork. The spell tags below decide what a caster can actually load.

## Material finishes

Spellforge Stone is the default. The Resource Packs screen in Options lists Wizard's Tower, Arcane Anvil, Gilded Basalt, Inscriber's Workshop, Ember Forge, Druid's Grove and Stormspire. One finish is active at a time. It can be switched while playing or before opening a world.

## Which spells can cast

Use spell-registry tags in `data/runicarrays/tags/irons_spellbooks/spells/`. Add an entry to `array_attacks.json` for aimed, one-shot world casts, or `array_ally_spells.json` for casts that benefit an ally at a world position. Put exclusions in `blacklisted_spells.json`. The blacklist and disabled settings take priority. Unknown, caster-only and sustained spells stay player-cast by default. Pocket arrays accept eligible attacks, which fire at enemies, and eligible ally spells, which go to the owner or a teammate.

An addon or datapack can contribute entries with `"replace": false`. For an optional dependency, a value such as `{"id":"my_addon:air_bolt","required":false}` keeps the pack usable without that mod. Addons can also contribute their own nested tags. Ally spells that heal also go in `array_heals.json`, so arrays save them for hurt players. Attacks that have to be pointed at a target also go in `array_aimed_spells.json`, so a Spell Circle casts them at the target that set it off. `array_underfoot_spells.json` lists spells that arrays cast at the ground under the target, such as Black Hole. A school's colour or name does not specify a spell's target.

Bundled add-on attacks are grouped in `compat/<modid>.json` inside the spell-tag folder. To turn off one bundled group, replace its tag with `{"replace":true,"values":[]}` in a higher-priority datapack. To block a spell from every group or role, put its ID in the blacklist. All 38 integrations are optional.

Datapacks can change:

- `runicarrays/well_fuels`: which items or potions fill an Arcane Well, by how much, and what item comes back.
- `runicarrays/well_trickle`: blocks that fill a well standing on them, in mana per second.
- `runicarrays/mirror_beams`: instant ray spells a Ward Mirror turns, and how far the ray reaches.
- `runicarrays/spell_behavior`: per spell mana and cooldown multipliers, range (Pocket Arrays reach 90% of it), mirror bounce and split, Pocket Array use, or turning a spell off for blocks. Recall and Portal are off by default.
- `runicarrays/school_styles`: the circle picture, its core picture, colours, spin and size for each spell school, including schools from other addons.
- `runicarrays/vfx_palette`: the colours and sizes of mana tethers, chain tethers, travelling beads, the well ring and well particles.
- Entity tags `runicarrays:pylon_ignored`, `runicarrays:pylon_priority` and `runicarrays:prism_interceptable`.
- The `runicarrays:pocket_array_breaks` block tag lists the plants and snow a Pocket Array marker breaks to make room. Snow breaks only while it is one layer thick.

The server config sets the mana and cooldown multipliers, chain length, mirror bounce limit, well size and link range, friendly fire, free hand-cast bounces, the Pocket Array cooldown, owner mana for pylons and circles with its range, mirror beams, and whether only owners and their teammates can change pylons, circles, mirrors and relays or link their wells (the default is the owner and their team).
