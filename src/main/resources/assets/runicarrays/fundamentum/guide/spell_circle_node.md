---
title: Inscribed Spell Circle
chapter: casters
icon: runicarrays:spell_circle_node
items: runicarrays:spell_circle_node
order: 2
---
# Inscribed Spell Circle

{{item runicarrays:spell_circle_node}}

The Spell Circle sits flat on any block face and casts its spell straight out from that face, with mana from a linked [Arcane Well](runicarrays:arcane_well).

Click it with a spell scroll to slot it. Sneak-click it with both hands empty to take the scroll back. Click it with a spellbook to copy the book's spell without using up the book. Each click moves to the book's next spell.

{{image runicarrays:textures/guide/circle_aim.png 192x80}}

Most spells follow the engraved face. Aimed spells such as Scorch and Root are cast at the target that set off the circle. Mount the circle on a wall beside a doorway and face it across the opening for a horizontal shot.

## Trigger modes

Click it with the [Attuning Wand](runicarrays:attuning_wand) to change mode.

- In Step mode it fires when a hostile mob or another player stands on it. The owner, teammates and their summons don't set it off. Neither do other players while the server has PvP off.
- Proximity reaches about 3 blocks out. Cycle to Proximity Hostile or Proximity Player to select which group triggers the circle.
- In Redstone mode it fires once each time it gets a redstone signal.
- Chain Only, for circles fired only by a relay or another caster
- Stride, for movement and self spells such as Ascension, Burning Dash, Teleport and Oakskin

## Held spells

Fire Breath, Cone of Cold, Poison Breath, Electrocute, Dragon Breath, Blaze Storm and Starfall keep burning. In Redstone mode the flame lasts as long as the signal. In Step and Proximity modes it lasts while someone is in reach. A pulse from a relay gives two seconds. The flame costs mana every half second. When the well is empty the owner pays while they are within 24 blocks. With neither, the flame goes out.

Fire Breath can set blocks on fire when Iron's Spells allows spell griefing.

## Stride mode

A Stride circle is a pad. The player who steps on it casts its spell on themselves, in the direction they are looking. The linked Arcane Well pays all the mana. A movement or self spell switches the circle to Stride when it is slotted.

- A pad works once per visit. Step off and wait for the spell's own cooldown to use it again. By default that is 15 seconds for Ascension and 45 seconds for Greater Heal.
- Every player waits separately. A pad that refused to cast works again after two seconds.
- Sneak across a pad to skip it. It also ignores flying players, riders and mobs.
- A pad does nothing when a wall, a low ceiling or unloaded ground is in the way, or when a teleport would end in lava, and the mana stays in the well.
- A server that limits blocks to their owners limits pads the same way. Only the owner, their team and operators can use one there.

Portal, Recall and spells that need a second press do not work on a pad.

## Cost

Each cast costs 1.25 times the spell's normal mana.

Two circles come from polished deepslate slabs, Arcane Essence, gold nuggets and common ink.
