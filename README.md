# Runic Arrays

Source code of Runic Arrays, an Iron's Spells addon for NeoForge 1.21.1 and Forge 1.20.1. Each Minecraft version has its own branch. Spell Pylons, Inscribed Spell Circles,
Pocket Folding Arrays and Ward Mirrors cast imprinted spells on their own, paid from an Arcane Well. Fuels, trickle
blocks, beam spells, lenses and colours are datapack JSON.

Build with `./gradlew build`. The build needs Fundamentum, the shared core mod, in a local Maven folder. Run
`./gradlew publish` on the matching Minecraft branch of Fundamentum-Source, then build this project with
`-Pfundamentum_repo=<Fundamentum folder>/build/repo -Pfundamentum_version=<its mod_version>`.

Issues and bug reports go on the Issues tab of this repository.

By Oculifelis. Downloads and the changelog are on CurseForge. Licensed under the MIT License. See CREDITS.md for the
mods it builds on.
