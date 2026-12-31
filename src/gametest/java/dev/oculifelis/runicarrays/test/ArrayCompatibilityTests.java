package dev.oculifelis.runicarrays.test;

import dev.oculifelis.runicarrays.config.RAFeatures;

import com.mojang.authlib.GameProfile;
import dev.oculifelis.runicarrays.RunicArraysMod;
import dev.oculifelis.runicarrays.block.entity.*;
import dev.oculifelis.runicarrays.registry.*;
import io.redspace.ironsspellbooks.api.magic.MagicData;
import io.redspace.ironsspellbooks.api.registry.SpellRegistry;
import io.redspace.ironsspellbooks.entity.spells.firebolt.FireboltProjectile;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import java.util.UUID;

@GameTestHolder("runicarrays_test")
@PrefixGameTestTemplate(false)
public class ArrayCompatibilityTests {
    private static final BlockPos A = new BlockPos(2, 2, 2);
    private static final BlockPos B = new BlockPos(4, 2, 2);
    private static ServerPlayer player(GameTestHelper h) {
        var p = new FakePlayer(h.getLevel(), new GameProfile(UUID.randomUUID(), "AuditPlayer"));
        p.moveTo(Vec3.atCenterOf(h.absolutePos(A)).x, h.absolutePos(A).getY()+1, h.absolutePos(A).getZ());
        return p;
    }
    private static void click(GameTestHelper h, ServerPlayer p, BlockPos pos, boolean sneak) {
        p.setShiftKeyDown(sneak);
        var abs = h.absolutePos(pos);
        var hit = new BlockHitResult(Vec3.atCenterOf(abs), Direction.UP, abs, false);
        p.gameMode.useItemOn(p, h.getLevel(), p.getMainHandItem(), InteractionHand.MAIN_HAND, hit);
    }
    @GameTest(template="empty")
    public static void wellOnlyConsumesFuelOrPersonalMana(GameTestHelper h) {
        if (!FeatureGate.need(h, RAFeatures.ARCANE_WELLS)) return;
        h.setBlock(A, RABlocks.ARCANE_WELL.get());
        ArcaneWellBlockEntity well = h.getBlockEntity(A);
        var p = player(h);
        var essence = new ItemStack(net.minecraft.core.registries.BuiltInRegistries.ITEM.get(
                ResourceLocation.parse("irons_spellbooks:arcane_essence")), 2);
        p.setItemInHand(InteractionHand.MAIN_HAND, essence);
        click(h, p, A, false);
        h.assertTrue(essence.getCount() == 1 && well.getStoredMana() == 150, "Fuel must add mana once");
        p.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
        click(h, p, A, false);
        h.assertTrue(well.getStoredMana() == 150, "Inspection must leave the balance alone");
        MagicData.getPlayerMagicData(p).setMana(80);
        click(h, p, A, true);
        h.assertTrue(well.getStoredMana() == 200 && MagicData.getPlayerMagicData(p).getMana() == 30,
                "Sneak-use must transfer personal mana once");
        well.addMana(well.getMaxMana());
        p.setItemInHand(InteractionHand.MAIN_HAND, essence);
        click(h, p, A, false);
        h.assertTrue(essence.getCount() == 1, "Full well must keep the fuel");
        p.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Blocks.STONE));
        click(h, p, A, false);
        h.assertTrue(h.getBlockState(A.above()).is(Blocks.STONE), "Allow normal item placement on the well");
        h.succeed();
    }
    @GameTest(template="empty")
    public static void binding(GameTestHelper h) {
        if (!FeatureGate.need(h, RAFeatures.WARD_MIRRORS, RAFeatures.SPELL_PYLONS, RAFeatures.CHAIN_RELAYS, RAFeatures.ARCANE_WELLS)) return;
        var p = player(h);
        p.setItemInHand(InteractionHand.MAIN_HAND,new ItemStack(RAItems.ATTUNING_WAND.get()));
        h.setBlock(A,RABlocks.ARCANE_WELL.get());
        h.setBlock(B,RABlocks.WARD_MIRROR.get());
        click(h,p,A,true);
        if (!h.absolutePos(A).equals(p.getMainHandItem().get(RADataComponents.BOUND_POS))) {h.fail("Binding setup failed");return;}
        click(h,p,B,false);
        WardMirrorBlockEntity m = h.getBlockEntity(B);
        h.assertTrue(h.absolutePos(A).equals(m.getLinkedWellPos()) && m.getAimYaw() == 0, "Bound wand must link the mirror without rotating it");
        h.setBlock(A,RABlocks.SPELL_PYLON.get());
        h.setBlock(B,RABlocks.CHAIN_RELAY.get());
        click(h,p,A,true);
        click(h,p,B,false);
        SpellPylonBlockEntity py = h.getBlockEntity(A);
        ChainRelayBlockEntity relay = h.getBlockEntity(B);
        h.assertTrue(h.absolutePos(B).equals(py.getChainTargetPos()) && relay.getDelayTicks() == 10, "Bound wand must link the relay without changing delay");
        h.succeed();
    }
    @GameTest(template="empty")
    public static void blockedPocket(GameTestHelper h) {
        if (!FeatureGate.need(h, RAFeatures.POCKET_ARRAYS, RAFeatures.SPELL_PYLONS)) return;
        var p = player(h);
        var pocket = new ItemStack(RAItems.POCKET_ARRAY.get());
        p.setItemInHand(InteractionHand.MAIN_HAND,pocket);
        h.setBlock(A,RABlocks.SPELL_PYLON.get());
        SpellPylonBlockEntity py=h.getBlockEntity(A);
        py.setImprintedSpellDirect(SpellRegistry.FIREBOLT_SPELL.get().getSpellResource(),1);
        click(h,p,A,true);
        if (!pocket.has(RADataComponents.POCKET_BLUEPRINT)) {h.fail("Pocket setup failed");return;}
        h.setBlock(B,Blocks.STONE);
        h.setBlock(B.above(),Blocks.STONE);
        var magic=MagicData.getPlayerMagicData(p);
        magic.setMana(100);
        click(h,p,B,false);
        h.assertTrue(magic.getMana() == 100 && !p.getCooldowns().isOnCooldown(pocket.getItem()), "Blocked deployment must be free");
        h.setBlock(B.above(), Blocks.AIR);
        click(h,p,B,false);
        h.assertTrue(h.getLevel().getBlockState(h.absolutePos(B.above())).is(RABlocks.POCKET_ARRAY_MARKER.get()), "Clear deployment must place its marker");
        h.assertTrue(magic.getMana() == 85 && p.getCooldowns().isOnCooldown(pocket.getItem()), "Placed Firebolt must cost 15 mana and start cooldown");
        h.succeed();
    }
    @GameTest(template="empty")
    public static void allyHeal(GameTestHelper h) {
        if (!FeatureGate.need(h, RAFeatures.SPELL_PYLONS, RAFeatures.ARCANE_WELLS)) return;
        var p=player(h);
        h.setBlock(A,RABlocks.ARCANE_WELL.get());
        h.setBlock(B,RABlocks.SPELL_PYLON.get());
        ArcaneWellBlockEntity well=h.getBlockEntity(A);
        SpellPylonBlockEntity py=h.getBlockEntity(B);
        well.addMana(1900); py.setLinkedWellPos(h.absolutePos(A)); py.setOwnerUuid(p.getUUID());
        py.cycleTargetMode(p);py.cycleTargetMode(p);
        p.teleportTo(h.absolutePos(A).getX()+0.5,h.absolutePos(A).getY()+1.0,h.absolutePos(A).getZ()+0.5); p.setHealth(5);
        for (String id: new String[]{"heal","fortify","oakskin","haste"}) {
            py.setImprintedSpellDirect(ResourceLocation.fromNamespaceAndPath("irons_spellbooks",id),1);
            float before=well.getStoredMana();
            boolean ok=py.castSpellAt(h.getLevel(),p.getEyePosition(),p,0);
            h.assertTrue(!ok && well.getStoredMana() == before, "Personal spell must stay player-only: " + id);
        }
        h.succeed();
    }
    @GameTest(template="empty", timeoutTicks=140)
    public static void healingCircleBenefitsOwner(GameTestHelper h) {
        if (!FeatureGate.need(h, RAFeatures.SPELL_PYLONS, RAFeatures.ARCANE_WELLS)) return;
        var owner = player(h);
        h.getLevel().addNewPlayer(owner);
        h.setBlock(A, RABlocks.ARCANE_WELL.get());
        h.setBlock(B, RABlocks.SPELL_PYLON.get());
        ArcaneWellBlockEntity well = h.getBlockEntity(A);
        SpellPylonBlockEntity pylon = h.getBlockEntity(B);
        well.addMana(1000);
        pylon.setLinkedWellPos(h.absolutePos(A));
        pylon.setOwnerUuid(owner.getUUID());
        pylon.cycleTargetMode(owner);
        pylon.cycleTargetMode(owner);
        var boost = ResourceLocation.parse("monsterspellbooks:enchanters_boost");
        if (SpellRegistry.REGISTRY.containsKey(boost)) {
            pylon.setImprintedSpellDirect(boost, 1);
            h.assertTrue(pylon.castSpellAt(h.getLevel(), owner.getEyePosition(), owner, 0), "Enchanter's Boost must cast");
            h.assertTrue(owner.hasEffect(net.minecraft.world.effect.MobEffects.DAMAGE_BOOST),
                    "Enchanter's Boost must grant Strength to the selected player");
        }
        pylon.setImprintedSpellDirect(ResourceLocation.parse("irons_spellbooks:blessing_of_life"), 1);
        owner.setHealth(5);
        h.assertTrue(pylon.castSpellAt(h.getLevel(), owner.getEyePosition(), owner, 0), "Blessing of Life should cast");
        h.assertTrue(owner.getHealth() > 5, "Blessing of Life must heal the selected owner");
        pylon.setImprintedSpellDirect(ResourceLocation.parse("irons_spellbooks:healing_circle"), 1);
        owner.setHealth(5);
        h.assertTrue(pylon.castSpellAt(h.getLevel(), owner.getEyePosition(), owner, 0), "Healing Circle should cast for its owner");
        h.runAfterDelay(35, () -> {
            h.assertTrue(owner.getHealth() > 5, "The intended recipient must actually gain health");
            h.succeed();
        });
    }

    @GameTest(template="empty")
    public static void freeRedirect(GameTestHelper h) {
        if (!FeatureGate.need(h, RAFeatures.WARD_MIRRORS)) return;
        h.setBlock(A,RABlocks.WARD_MIRROR.get());
        WardMirrorBlockEntity mirror=h.getBlockEntity(A);
        // DESIGN: an unlinked Redirect is free only for a player's hand-cast trickshot.
        var bolt=new FireboltProjectile(h.getLevel(), h.makeMockPlayer(net.minecraft.world.level.GameType.SURVIVAL));
        boolean ok=mirror.interceptProjectile(h.getLevel(),bolt);
        h.assertTrue(ok, "Unlinked redirect should still work for a hand cast");
        h.succeed();
    }
    @GameTest(template = "empty")
    public static void relayRetainsPendingPulse(GameTestHelper helper) {
        if (!FeatureGate.need(helper, RAFeatures.SPELL_PYLONS, RAFeatures.CHAIN_RELAYS, RAFeatures.ARCANE_WELLS)) return;
        var level = helper.getLevel();
        var relayPos = new BlockPos(3, 2, 3);
        helper.setBlock(A, RABlocks.ARCANE_WELL.get());
        helper.setBlock(relayPos, RABlocks.CHAIN_RELAY.get());
        helper.setBlock(B, RABlocks.SPELL_PYLON.get());
        ArcaneWellBlockEntity well = helper.getBlockEntity(A);
        ChainRelayBlockEntity relay = helper.getBlockEntity(relayPos);
        SpellPylonBlockEntity pylon = helper.getBlockEntity(B);
        well.addMana(100);
        pylon.setLinkedWellPos(helper.absolutePos(A));
        pylon.setImprintedSpellDirect(SpellRegistry.FIREBOLT_SPELL.get().getSpellResource(), 1);
        relay.setLinkedWellPos(helper.absolutePos(A));
        relay.addTarget(helper.absolutePos(B));
        // Chain Only, so only the pulse can fire it; the pulse needs a target
        var wandUser = helper.makeMockPlayer(net.minecraft.world.level.GameType.SURVIVAL);
        pylon.cycleTargetMode(wandUser);
        pylon.cycleTargetMode(wandUser);
        helper.assertTrue(pylon.getTargetMode() == SpellPylonBlockEntity.TargetMode.CHAIN_ONLY, "The pylon must be in Chain Only mode");
        var husk = helper.spawnWithNoFreeWill(net.minecraft.world.entity.EntityType.HUSK, new BlockPos(7, 2, 3));
        helper.assertTrue(relay.triggerFromChain(3, null), "Funded relay should queue a pulse");
        helper.assertTrue(well.getStoredMana() == 95, "Relay charges once when queued");
        var saved = relay.saveWithoutMetadata(level.registryAccess());
        helper.setBlock(relayPos, Blocks.AIR);
        helper.setBlock(relayPos, RABlocks.CHAIN_RELAY.get());
        ChainRelayBlockEntity restored = helper.getBlockEntity(relayPos);
        restored.loadWithComponents(saved, level.registryAccess());
        helper.runAfterDelay(15, () -> {
            helper.assertTrue(well.getStoredMana() == 82.5f, "Restored pulse must fire exactly once");
            husk.discard();
            helper.succeed();
        });
    }

    @GameTest(template = "empty")
    public static void windBladeSpawnsItsProjectile(GameTestHelper helper) {
        if (!FeatureGate.need(helper, RAFeatures.SPELL_PYLONS, RAFeatures.ARCANE_WELLS)) return;
        var windId = ResourceLocation.parse("wind_spellbooks:wind_blade");
        if (!SpellRegistry.REGISTRY.containsKey(windId)) {
            helper.succeed();
            return;
        }
        helper.setBlock(A, RABlocks.ARCANE_WELL.get());
        helper.setBlock(B, RABlocks.SPELL_PYLON.get());
        ArcaneWellBlockEntity well = helper.getBlockEntity(A);
        SpellPylonBlockEntity pylon = helper.getBlockEntity(B);
        well.addMana(100);
        pylon.setLinkedWellPos(helper.absolutePos(A));
        pylon.setImprintedSpellDirect(windId, 1);
        var aim = Vec3.atCenterOf(helper.absolutePos(B.south(4)));
        var level = helper.getLevel();
        helper.assertTrue(pylon.castSpellAt(level, aim, null, 0), "Wind Blade must cast");
        var shots = level.getEntitiesOfClass(net.minecraft.world.entity.projectile.Projectile.class,
                new net.minecraft.world.phys.AABB(helper.absolutePos(B)).inflate(3),
                shot -> windId.toString().equals(shot.getPersistentData().getString("runicarrays_spell")));
        helper.assertTrue(!shots.isEmpty(), "Wind Blade must spawn a projectile carrying its spell ID");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void unsuccessfulCastKeepsMana(GameTestHelper helper) {
        if (!FeatureGate.need(helper, RAFeatures.SPELL_PYLONS, RAFeatures.ARCANE_WELLS)) return;
        helper.setBlock(A, RABlocks.ARCANE_WELL.get());
        helper.setBlock(B, RABlocks.SPELL_PYLON.get());
        ArcaneWellBlockEntity well = helper.getBlockEntity(A);
        SpellPylonBlockEntity pylon = helper.getBlockEntity(B);
        well.addMana(1000);
        pylon.setLinkedWellPos(helper.absolutePos(A));
        pylon.setImprintedSpellDirect(ResourceLocation.parse("irons_spellbooks:wololo"), 1);
        var aim = Vec3.atCenterOf(helper.absolutePos(B.south(4)));
        helper.assertTrue(!pylon.castSpellAt(helper.getLevel(), aim, null, 0), "Wololo needs an eligible sheep");
        helper.assertTrue(well.getStoredMana() == 1000, "Declined cast must keep its mana");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void mirrorReadsOriginatingSpell(GameTestHelper helper) {
        if (!FeatureGate.need(helper, RAFeatures.WARD_MIRRORS, RAFeatures.ARCANE_WELLS)) return;
        helper.setBlock(A, RABlocks.ARCANE_WELL.get());
        helper.setBlock(B, RABlocks.WARD_MIRROR.get());
        var level = helper.getLevel();
        ArcaneWellBlockEntity well = helper.getBlockEntity(A);
        WardMirrorBlockEntity mirror = helper.getBlockEntity(B);
        well.addMana(200);
        mirror.setLinkedWellPos(helper.absolutePos(A));
        mirror.setLensMode(WardMirrorBlockEntity.LensMode.SPLIT);
        var projectile = new FireboltProjectile(level, null);
        projectile.getPersistentData().putString("runicarrays_spell", "irons_spellbooks:portal");
        helper.assertTrue(!mirror.interceptProjectile(level, projectile), "Portal's mirror veto must be honored");
        helper.assertTrue(well.getStoredMana() == 200, "Vetoed interception must be free");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void recipeBookUnlocks(GameTestHelper helper) {
        var manager = helper.getLevel().getServer().getAdvancements();
        for (String name : new String[]{"arcane_well","attuning_wand","chain_relay","overcharge_lens","pocket_array",
                "redirect_lens","spell_circle_node","spell_pylon","split_lens","ward_mirror","array_keystone"}) {
            if (!FeatureGate.usable(name)) continue; // a switched-off group drops its unlock on purpose
            var advancement = manager.get(RunicArraysMod.id("recipes/" + name));
            helper.assertTrue(advancement != null && advancement.value().rewards().recipes().contains(RunicArraysMod.id(name)),
                    "Missing recipe-book unlock for " + name);
        }
        helper.succeed();
    }

    @GameTest(template="empty")
    public static void serverSettingsRoundTrip(GameTestHelper h) {
        var buf = new net.minecraft.network.RegistryFriendlyByteBuf(io.netty.buffer.Unpooled.buffer(), h.getLevel().registryAccess());
        try {
            var original = dev.oculifelis.runicarrays.data.RADataReload.serverVisuals();
            var codec = dev.oculifelis.runicarrays.network.VisualSettings.CODEC;
            codec.encode(buf, original);
            var decoded = codec.decode(buf);
            h.assertTrue(original.equals(decoded), "Visual packet must preserve all school styles and palette fields");
            dev.oculifelis.runicarrays.data.RADataReload.setClientVisuals(decoded);
            for (var spell : SpellRegistry.REGISTRY) {
                if (spell == SpellRegistry.none()) continue;
                var school = dev.oculifelis.runicarrays.data.RADataReload.schoolOf(spell);
                if (spell.getSpellResource().toString().equals("wind_spellbooks:wind_blade")) {
                    h.assertTrue(school.getId().toString().equals("wind_spellbooks:wind"), "Wind Blade must resolve its declared Wind school");
                    var fallback = dev.oculifelis.runicarrays.data.RADataReload.clientStyle(school);
                    h.assertTrue(fallback.texture().getPath().endsWith("circle_universal.png"), "Unmapped schools must use the tintable ring");
                }
                var style = dev.oculifelis.runicarrays.data.RADataReload.clientStyle(school);
                h.assertTrue(style.equals(dev.oculifelis.runicarrays.data.RADataReload.getSchoolStyle(school)), "Client must match server for " + school.getId());
            }
        } finally { buf.release(); }
        h.succeed();
    }
}
