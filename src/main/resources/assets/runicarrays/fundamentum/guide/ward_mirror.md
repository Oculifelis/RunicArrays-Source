---
title: Ward Mirror
chapter: mirrors
icon: runicarrays:ward_mirror
items: runicarrays:ward_mirror
order: 1
---
# Ward Mirror

{{item runicarrays:ward_mirror}}

The Ward Mirror catches spell projectiles that pass through it and sends them out the way it faces. It works on spells from pylons and circles, and on spells cast by hand.

The mirror also turns Ray of Frost and Eldritch Blast. A beam that ends on the mirror is cast again along its aim, with the same lens and mana rules. Other instant rays pass by. Datapacks can add ray spells. Pack rules can disable bounce or split when a projectile carries a spell ID. An unidentified projectile follows its entity-type rule and lens mode.

{{image runicarrays:textures/guide/mirror_aim.png 192x80}}

A projectile must cross the mirror. Its exit follows the mirror's aim, so a corner needs a mirror in the incoming line of fire.

## Aiming

- Click it with an empty hand to turn it 45 degrees.
- Sneak-click it with both hands empty to tilt it up, level or down.
- Hold the [Attuning Wand](runicarrays:attuning_wand) to see where it aims.

## Mana

Link the mirror to an [Arcane Well](runicarrays:arcane_well) to pay for its lens. With the default free-bounce setting, a player’s hand-cast shot can redirect for free. An unlinked mirror can also give an eligible projectile a plain redirect. Split and Overcharge need a funded well.

A Redirect bounce costs 10 mana, a Split costs 45 and an Overcharge costs 60.

If the well cannot pay for the lens, the mirror tries Redirect. If that also needs mana and the well has less than 10, the projectile continues on its original path.

One projectile bounces at most 4 times, so two mirrors facing each other can't trap it.

Made from polished basalt, gold ingots, amethyst shards, glass and Arcane Essence.
