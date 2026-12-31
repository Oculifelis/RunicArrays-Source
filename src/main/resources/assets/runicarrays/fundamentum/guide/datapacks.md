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

Use spell-registry tags in `data/runicarrays/tags/irons_spellbooks/spells/`. Add an entry to `array_attacks.json` for aimed, one-shot world casts, or `array_ally_spells.json` for casts that benefit an ally at a world position. Put exclusions in `blacklisted_spells.json`. The blacklist and disabled settings take priority. Unknown and caster-only spells stay player-cast by default. Pocket arrays accept eligible attacks, which fire at enemies, and eligible ally spells, which go to the owner or a teammate.

`array_aimed_spells.json` lists ray spells that a circle aims at its trigger, such as Scorch and Root.

`array_underfoot_spells.json` lists spells that arrays cast at the ground under the target, such as Black Hole. A Spell Circle only does this if the spell is also in `array_aimed_spells.json`.

`array_held_spells.json` lists the spells that keep burning, such as Fire Breath. Only spells that Iron's Spells casts by holding the button count.

`array_stride_spells.json` lists the movement and self spells a Stride circle casts on the player who steps on it. A spell on this list has to work with the player as its caster and finish in one go.

`array_ground_spells.json` lists the spells that run along the ground, such as Ice Spikes. A Grand Array casts them from the ground and all others from the air above the target.

An addon or datapack can contribute entries with `"replace": false`. For an optional dependency, a value such as `{"id":"my_addon:air_bolt","required":false}` keeps the pack usable without that mod. Addons can also contribute their own nested tags. Ally spells that heal also go in `array_heals.json`, so arrays save them for hurt players. A school's colour or name does not specify a spell's target.

Bundled add-on attacks are grouped in `compat/<modid>.json` inside the spell-tag folder. To turn off one bundled group, replace its tag with `{"replace":true,"values":[]}` in a higher-priority datapack. To block a spell from every group or role, put its ID in the blacklist. All 38 integrations are optional.

Datapacks can change:

- `runicarrays/well_fuels`: which items or potions fill an Arcane Well, by how much, and what item comes back.
- `runicarrays/well_trickle`: blocks that fill a well standing on them, in mana per second.
- `runicarrays/mirror_beams`: instant ray spells a Ward Mirror turns, and how far the ray reaches.
- `runicarrays/held_spells`: mana per second, extra mana per level and pylon range for each held spell. A held spell with no file here pays what Iron's Spells charges a player.
- `runicarrays/grand_arrays`: the Grand Array shapes. Each file sets the number of circles and their distance, where the casts land (`focus`, `row` or `rain`), casts, spread, time, spell power, mana, charge time and cooldown. A new file adds a shape, and `"disabled": true` removes one.
- `runicarrays/spell_behavior`: per spell mana and cooldown multipliers, range (Pocket Arrays reach 90% of it), mirror bounce and split, Pocket Array use, or turning a spell off for blocks. Recall and Portal are off by default.
- `runicarrays/school_styles`: the circle picture, its core picture, colours, spin and size for each spell school, including schools from other addons.
- `runicarrays/vfx_palette`: the colours and sizes of mana tethers, chain tethers, travelling beads, the well ring and well particles.
- Entity tags `runicarrays:pylon_ignored`, `runicarrays:pylon_priority` and `runicarrays:prism_interceptable`.
- The `runicarrays:pocket_array_breaks` block tag lists the plants and snow a Pocket Array marker breaks to make room. Snow breaks only while it is one layer thick.

The server config sets the mana and cooldown multipliers, chain length, mirror bounce limit, well size and link range, friendly fire, free hand-cast bounces, the Pocket Array cooldown, owner mana for pylons and circles with its range, mirror beams, held spells and how many can burn close together, Stride circles, the range and most casts of a Grand Array. The `deviceAccess` setting allows the owner and their team by default. It can also limit access to the owner or open it to everyone.
