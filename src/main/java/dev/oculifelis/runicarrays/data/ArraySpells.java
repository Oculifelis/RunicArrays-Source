package dev.oculifelis.runicarrays.data;

import io.redspace.ironsspellbooks.api.item.IScroll;
import io.redspace.ironsspellbooks.api.spells.CastType;
import io.redspace.ironsspellbooks.item.SpellBook;
import io.redspace.ironsspellbooks.api.spells.ISpellContainer;
import dev.oculifelis.runicarrays.RunicArraysMod;
import io.redspace.ironsspellbooks.api.registry.SpellRegistry;
import io.redspace.ironsspellbooks.api.spells.AbstractSpell;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

public final class ArraySpells {
    private static TagKey<AbstractSpell> tag(String name) {
        return TagKey.create(SpellRegistry.SPELL_REGISTRY_KEY, RunicArraysMod.id(name));
    }

    private static final TagKey<AbstractSpell> ATTACK = tag("array_attacks");
    private static final TagKey<AbstractSpell> AIMED = tag("array_aimed_spells");
    private static final TagKey<AbstractSpell> UNDERFOOT = tag("array_underfoot_spells");
    private static final TagKey<AbstractSpell> ALLY = tag("array_ally_spells");
    private static final TagKey<AbstractSpell> HEALS = tag("array_heals");
    private static final TagKey<AbstractSpell> BLOCKED = tag("blacklisted_spells");

    public static boolean accepts(AbstractSpell spell, boolean ally) {
        if (spell == null || spell == SpellRegistry.none() || !spell.isEnabled() || spell.getCastType() == CastType.CONTINUOUS
                || RADataReload.getSpellBehavior(spell.getSpellResource()).disabled()) return false;
        var holder = SpellRegistry.REGISTRY.get().getHolder(spell).orElse(null);
        return holder != null && !holder.is(BLOCKED) && holder.is(ally ? ALLY : ATTACK);
    }

    public static boolean aimsAtTrigger(AbstractSpell spell) {
        return SpellRegistry.REGISTRY.get().getHolder(spell).map(holder -> holder.is(AIMED)).orElse(false);
    }

    /** Opens where its caster looks and works above that point, so arrays point it at the ground under the target. */
    public static boolean opensUnderfoot(AbstractSpell spell) {
        return SpellRegistry.REGISTRY.get().getHolder(spell).map(holder -> holder.is(UNDERFOOT)).orElse(false);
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

    /**
     * The spells a scroll or spellbook holds, or null when it holds none or its spell data is broken. Weapons, armor
     * and curios can carry a spell too, but a caster must never swallow those.
     */
    @Nullable
    public static ISpellContainer spellsOn(ItemStack stack) {
        if (!(stack.getItem() instanceof IScroll || stack.getItem() instanceof SpellBook) || !ISpellContainer.isSpellContainer(stack)) return null;
        try {
            return ISpellContainer.get(stack);
        } catch (RuntimeException broken) {   // Iron's throws on item NBT it cannot read
            return null;
        }
    }

    /** A healing spell: arrays keep it for friends who are hurt. */
    public static boolean heals(AbstractSpell spell) {
        return spell != null && SpellRegistry.REGISTRY.get().getHolder(spell).map(holder -> holder.is(HEALS)).orElse(false);
    }

    private ArraySpells() {}
}
