package dev.oculifelis.runicarrays.data;

import io.redspace.ironsspellbooks.api.item.IScroll;
import io.redspace.ironsspellbooks.api.spells.CastType;
import io.redspace.ironsspellbooks.api.spells.ISpellContainer;
import io.redspace.ironsspellbooks.item.SpellBook;
import net.minecraft.world.item.ItemStack;
import dev.oculifelis.runicarrays.RunicArraysMod;
import io.redspace.ironsspellbooks.api.registry.SpellRegistry;
import io.redspace.ironsspellbooks.api.spells.AbstractSpell;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;

public final class ArraySpells {
    private static TagKey<AbstractSpell> tag(String name) {
        return TagKey.create(SpellRegistry.SPELL_REGISTRY_KEY, RunicArraysMod.id(name));
    }

    private static final TagKey<AbstractSpell> ATTACK = tag("array_attacks");
    private static final TagKey<AbstractSpell> ALLY = tag("array_ally_spells");
    private static final TagKey<AbstractSpell> HEALS = tag("array_heals");
    private static final TagKey<AbstractSpell> BLOCKED = tag("blacklisted_spells");

    public static boolean accepts(AbstractSpell spell, boolean ally) {
        if (spell == null || spell == SpellRegistry.none() || !spell.isEnabled() || spell.getCastType() == CastType.CONTINUOUS
                || RADataReload.getSpellBehavior(spell.getSpellResource()).disabled()) return false;
        var holder = SpellRegistry.REGISTRY.wrapAsHolder(spell);
        return !holder.is(BLOCKED) && holder.is(ally ? ALLY : ATTACK);
    }

    public static boolean canLoad(AbstractSpell spell) {
        return accepts(spell, false) || accepts(spell, true);
    }

    /** Pocket arrays take attack spells, which fire at enemies, and ally spells, which go to the owner or a teammate. */
    public static boolean pocket(ResourceLocation id) {
        return id != null && canLoad(SpellRegistry.getSpell(id))
                && RADataReload.getSpellBehavior(id).allowPocketArray();
    }

    /** An ally spell with no attack use: arrays cast it on friends only. */
    public static boolean allyOnly(AbstractSpell spell) {
        return accepts(spell, true) && !accepts(spell, false);
    }

    /** A healing spell: arrays keep it for friends who are hurt. */
    public static boolean heals(AbstractSpell spell) {
        return spell != null && SpellRegistry.REGISTRY.wrapAsHolder(spell).is(HEALS);
    }

    /** A spell scroll. Weapons, armor and curios can carry a spell too, but a caster must never swallow those. */
    public static boolean isScroll(ItemStack held) {
        return held.getItem() instanceof IScroll && ISpellContainer.isSpellContainer(held);
    }

    /** What a pylon or circle answers to: a scroll, a spellbook, or a sneak-click with an empty hand. */
    public static boolean actsOnCaster(ItemStack held, boolean sneaking) {
        if (held.isEmpty()) return sneaking;
        return isScroll(held) || (held.getItem() instanceof SpellBook && ISpellContainer.isSpellContainer(held));
    }

    private ArraySpells() {}
}
