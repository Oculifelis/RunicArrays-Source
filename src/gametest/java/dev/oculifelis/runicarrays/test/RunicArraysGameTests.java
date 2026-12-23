package dev.oculifelis.runicarrays.test;

import dev.oculifelis.runicarrays.config.RAFeatures;

import dev.oculifelis.runicarrays.RunicArraysMod;
import dev.oculifelis.runicarrays.block.SpellCircleNodeBlock;
import dev.oculifelis.runicarrays.block.entity.ArcaneWellBlockEntity;
import dev.oculifelis.runicarrays.block.entity.ChainRelayBlockEntity;
import dev.oculifelis.runicarrays.block.entity.SpellCircleNodeBlockEntity;
import dev.oculifelis.runicarrays.block.entity.SpellPylonBlockEntity;
import dev.oculifelis.runicarrays.block.entity.WardMirrorBlockEntity;
import dev.oculifelis.runicarrays.registry.RABlocks;
import io.redspace.ironsspellbooks.api.registry.SpellRegistry;
import io.redspace.ironsspellbooks.entity.spells.firebolt.FireboltProjectile;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import com.fundamentum.guide.GuidePage;
import com.fundamentum.guide.Guides;
import com.fundamentum.port.FId;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

@Mod("runicarrays_test")
@GameTestHolder("runicarrays_test")
@PrefixGameTestTemplate(false)
public class RunicArraysGameTests {

    @GameTest(template = "empty", timeoutTicks = 100)
    public static void pylonCastsFireboltViaWellMana(GameTestHelper helper) {
        if (!FeatureGate.need(helper, RAFeatures.SPELL_PYLONS, RAFeatures.ARCANE_WELLS)) return;
        BlockPos pWell = new BlockPos(2, 2, 2);
        BlockPos pPylon = new BlockPos(4, 2, 2);

        helper.setBlock(pWell, RABlocks.ARCANE_WELL.get().defaultBlockState());
        helper.setBlock(pPylon, RABlocks.SPELL_PYLON.get().defaultBlockState());

        ArcaneWellBlockEntity well = helper.getBlockEntity(pWell);
        SpellPylonBlockEntity pylon = helper.getBlockEntity(pPylon);
        well.addMana(500f);
        pylon.setLinkedWellPos(helper.absolutePos(pWell));
        pylon.setImprintedSpellDirect(SpellRegistry.FIREBOLT_SPELL.get().getSpellResource(), 1);

        ServerLevel sl = helper.getLevel();
        Vec3 aim = Vec3.atCenterOf(helper.absolutePos(new BlockPos(4, 3, 8)));
        if (!pylon.castSpellAt(sl, aim, null, 4)) {
            helper.fail("Expected Spell Pylon to cast Firebolt from Arcane Well mana");
            return;
        }
        if (well.getStoredMana() >= 500f) {
            helper.fail("Expected Arcane Well mana to decrease after cast");
            return;
        }
        List<FireboltProjectile> bolts = sl.getEntitiesOfClass(FireboltProjectile.class,
                new AABB(helper.absolutePos(pPylon)).inflate(6.0));
        if (bolts.isEmpty()) {
            helper.fail("Expected FireboltProjectile entity to spawn from Spell Pylon cast");
            return;
        }
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 100)
    public static void spellCircleCastsAlongFacingNormal(GameTestHelper helper) {
        if (!FeatureGate.need(helper, RAFeatures.SPELL_CIRCLES, RAFeatures.ARCANE_WELLS)) return;
        BlockPos pWell = new BlockPos(2, 2, 2);
        BlockPos pCircle = new BlockPos(4, 2, 2);

        helper.setBlock(pWell, RABlocks.ARCANE_WELL.get().defaultBlockState());
        helper.setBlock(pCircle, RABlocks.SPELL_CIRCLE_NODE.get().defaultBlockState()
                .setValue(SpellCircleNodeBlock.FACING, Direction.SOUTH));

        ArcaneWellBlockEntity well = helper.getBlockEntity(pWell);
        SpellCircleNodeBlockEntity circle = helper.getBlockEntity(pCircle);
        well.addMana(400f);
        circle.setLinkedWellPos(helper.absolutePos(pWell));
        circle.setSpellDirect(SpellRegistry.FIREBOLT_SPELL.get().getSpellResource(), 1);

        if (!circle.castAlongNormal(helper.getLevel(), null, 3)) {
            helper.fail("Expected Spell Circle Node to cast Firebolt along SOUTH facing normal");
            return;
        }
        if (well.getStoredMana() >= 400f) {
            helper.fail("Expected Arcane Well mana to drop after Spell Circle cast");
            return;
        }
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 100)
    public static void wardMirrorSplitsIronProjectile(GameTestHelper helper) {
        if (!FeatureGate.need(helper, RAFeatures.WARD_MIRRORS, RAFeatures.ARCANE_WELLS)) return;
        BlockPos pWell = new BlockPos(2, 2, 2);
        BlockPos pMirror = new BlockPos(5, 2, 5);
        helper.setBlock(pWell, RABlocks.ARCANE_WELL.get().defaultBlockState());
        helper.setBlock(pMirror, RABlocks.WARD_MIRROR.get().defaultBlockState());

        ArcaneWellBlockEntity well = helper.getBlockEntity(pWell);
        WardMirrorBlockEntity mirror = helper.getBlockEntity(pMirror);
        well.addMana(500f);
        mirror.setLinkedWellPos(helper.absolutePos(pWell));
        mirror.setLensMode(WardMirrorBlockEntity.LensMode.SPLIT);

        ServerLevel sl = helper.getLevel();
        Vec3 mCenter = Vec3.atCenterOf(helper.absolutePos(pMirror));
        FireboltProjectile proj = new FireboltProjectile(sl, null);
        proj.setPos(mCenter.x, mCenter.y, mCenter.z);
        proj.setDamage(10.0f);
        proj.setDeltaMovement(new Vec3(1.0, 0.0, 0.0));
        sl.addFreshEntity(proj);

        if (!mirror.interceptProjectile(sl, proj)) {
            helper.fail("Expected Ward Mirror to intercept FireboltProjectile");
            return;
        }
        List<FireboltProjectile> all = sl.getEntitiesOfClass(FireboltProjectile.class, new AABB(helper.absolutePos(pMirror)).inflate(4.0));
        if (all.size() < 3) {
            helper.fail("Expected Split Ward Mirror to produce 3 projectiles; got " + all.size());
            return;
        }
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 100)
    public static void wardMirrorOverchargeBoostsDamageAndRespectsBounceCap(GameTestHelper helper) {
        if (!FeatureGate.need(helper, RAFeatures.WARD_MIRRORS, RAFeatures.ARCANE_WELLS)) return;
        BlockPos pWell = new BlockPos(2, 2, 2);
        BlockPos pMirror = new BlockPos(5, 2, 5);
        helper.setBlock(pWell, RABlocks.ARCANE_WELL.get().defaultBlockState());
        helper.setBlock(pMirror, RABlocks.WARD_MIRROR.get().defaultBlockState());

        ArcaneWellBlockEntity well = helper.getBlockEntity(pWell);
        WardMirrorBlockEntity mirror = helper.getBlockEntity(pMirror);
        well.addMana(500f);
        mirror.setLinkedWellPos(helper.absolutePos(pWell));
        mirror.setLensMode(WardMirrorBlockEntity.LensMode.OVERCHARGE);

        ServerLevel sl = helper.getLevel();
        Vec3 mCenter = Vec3.atCenterOf(helper.absolutePos(pMirror));
        FireboltProjectile proj = new FireboltProjectile(sl, null);
        proj.setPos(mCenter.x, mCenter.y, mCenter.z);
        proj.setDamage(10.0f);
        proj.setDeltaMovement(new Vec3(1.0, 0.0, 0.0));
        sl.addFreshEntity(proj);

        if (!mirror.interceptProjectile(sl, proj)) {
            helper.fail("Expected Overcharge Ward Mirror to intercept projectile");
            return;
        }
        if (proj.getDamage() < 13.5f) {
            helper.fail("Expected Overcharge damage boost (~14.0), got " + proj.getDamage());
            return;
        }
        // Verify bounce cap prevents infinite loop
        proj.getPersistentData().putInt("runicarrays_bounces", 10);
        if (mirror.interceptProjectile(sl, proj)) {
            helper.fail("Expected Ward Mirror to refuse projectile past max bounce cap");
            return;
        }
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 100)
    public static void chainRelayDispatchesAfterDelay(GameTestHelper helper) {
        if (!FeatureGate.need(helper, RAFeatures.SPELL_PYLONS, RAFeatures.CHAIN_RELAYS, RAFeatures.ARCANE_WELLS)) return;
        BlockPos pWell = new BlockPos(2, 2, 2);
        BlockPos pRelay = new BlockPos(3, 2, 2);
        BlockPos pPylon = new BlockPos(5, 2, 2);

        helper.setBlock(pWell, RABlocks.ARCANE_WELL.get().defaultBlockState());
        helper.setBlock(pRelay, RABlocks.CHAIN_RELAY.get().defaultBlockState());
        helper.setBlock(pPylon, RABlocks.SPELL_PYLON.get().defaultBlockState());

        ArcaneWellBlockEntity well = helper.getBlockEntity(pWell);
        ChainRelayBlockEntity relay = helper.getBlockEntity(pRelay);
        SpellPylonBlockEntity pylon = helper.getBlockEntity(pPylon);

        well.addMana(500f);
        pylon.setLinkedWellPos(helper.absolutePos(pWell));
        pylon.setImprintedSpellDirect(SpellRegistry.FIREBOLT_SPELL.get().getSpellResource(), 1);
        relay.setLinkedWellPos(helper.absolutePos(pWell));
        relay.addTarget(helper.absolutePos(pPylon));
        // Chain Only, so the pylon can't fire by itself; the pulse needs a target
        var wandUser = helper.makeMockPlayer(net.minecraft.world.level.GameType.SURVIVAL);
        pylon.cycleTargetMode(wandUser);
        pylon.cycleTargetMode(wandUser);
        helper.assertTrue(pylon.getTargetMode() == SpellPylonBlockEntity.TargetMode.CHAIN_ONLY, "The pylon must be in Chain Only mode");
        helper.spawnWithNoFreeWill(net.minecraft.world.entity.EntityType.HUSK, new BlockPos(8, 2, 2));

        relay.triggerFromChain(4, null);
        helper.runAfterDelay(25, () -> {
            if (well.getStoredMana() >= 495f) {
                helper.fail("Expected Chain Relay to fire linked Spell Pylon after delay");
                return;
            }
            helper.succeed();
        });
    }

    @GameTest(template = "empty", timeoutTicks = 40)
    public static void chainRelayAtLastHopKeepsWellMana(GameTestHelper helper) {
        if (!FeatureGate.need(helper, RAFeatures.SPELL_PYLONS, RAFeatures.CHAIN_RELAYS, RAFeatures.ARCANE_WELLS)) return;
        BlockPos pWell = new BlockPos(2, 2, 2);
        BlockPos pRelay = new BlockPos(3, 2, 2);
        BlockPos pPylon = new BlockPos(5, 2, 2);

        helper.setBlock(pWell, RABlocks.ARCANE_WELL.get().defaultBlockState());
        helper.setBlock(pRelay, RABlocks.CHAIN_RELAY.get().defaultBlockState());
        helper.setBlock(pPylon, RABlocks.SPELL_PYLON.get().defaultBlockState());

        ArcaneWellBlockEntity well = helper.getBlockEntity(pWell);
        ChainRelayBlockEntity relay = helper.getBlockEntity(pRelay);

        well.addMana(100f);
        relay.setLinkedWellPos(helper.absolutePos(pWell));
        relay.addTarget(helper.absolutePos(pPylon));

        float before = well.getStoredMana();
        if (relay.triggerFromChain(1, null)) {
            helper.fail("Relay with one hop left must not queue a pulse");
            return;
        }
        if (well.getStoredMana() != before) {
            helper.fail("Relay with one hop left must not spend well mana");
            return;
        }
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 80)
    public static void allRecipesLoaded(GameTestHelper helper) {
        String[] expected = {
                "attuning_wand", "spell_pylon", "spell_circle_node", "ward_mirror",
                "arcane_well", "chain_relay", "redirect_lens", "split_lens",
                "overcharge_lens", "pocket_array"
        };
        var rm = helper.getLevel().getRecipeManager();
        for (String name : expected) {
            // a switched-off group drops its recipe on purpose (FeatureSwitchTests checks that)
            if (!FeatureGate.usable(name)) continue;
            if (rm.byKey(RunicArraysMod.id(name)).isEmpty()) {
                helper.fail("Missing or broken recipe: runicarrays:" + name);
                return;
            }
        }
        helper.succeed();
    }

    private static boolean isItem(FId id) {
        ResourceLocation rl = ResourceLocation.fromNamespaceAndPath(id.namespace(), id.path());
        return BuiltInRegistries.ITEM.containsKey(rl);
    }

    /**
     * The Fundamentum guide, as the client builds it for this run's switches, parses with no problems; the book,
     * every shown chapter and every shown page have a registered item icon; every item a shown page names exists;
     * every link lands on a page; and every registered Runic Arrays item has a shown page.
     */
    @GameTest(template = "empty", timeoutTicks = 80)
    public static void guidePagesLoad(GameTestHelper helper) throws Exception {
        Guides.Library lib = FeatureGate.guideNow();
        if (!lib.problems().isEmpty()) {
            helper.fail("Guide problems: " + lib.problems());
            return;
        }
        Guides.Book book = lib.books().get("runicarrays");
        if (book == null || book.chapters().size() != 4 || lib.pages().size() != FeatureGate.GUIDE_PAGES.size()) {
            helper.fail("Expected one Runic Arrays book with 4 chapters and " + FeatureGate.GUIDE_PAGES.size() + " pages");
            return;
        }
        if (book.icon() == null || !isItem(book.icon())) {
            helper.fail("Guide book icon is not an item: " + book.icon());
            return;
        }
        if (Guides.books(lib, FeatureGate.EVERYTHING).isEmpty()) {
            helper.fail("The Runic Arrays guide shows no pages");
            return;
        }
        boolean allOn = java.util.Arrays.stream(dev.oculifelis.runicarrays.config.RAFeatures.values()).allMatch(dev.oculifelis.runicarrays.config.RAFeatures::on);
        if (allOn && Guides.chapters(lib, "runicarrays", FeatureGate.EVERYTHING).size() != 4) {
            helper.fail("With every group on all 4 guide chapters should show");
            return;
        }
        for (Guides.Chapter c : Guides.chapters(lib, "runicarrays", FeatureGate.EVERYTHING)) {
            if (c.icon() == null || !isItem(c.icon())) {
                helper.fail("Shown chapter " + c.id() + " icon is not an item: " + c.icon());
                return;
            }
        }
        for (GuidePage page : lib.pages().values()) {
            for (GuidePage.Block block : page.blocks()) {
                for (GuidePage.Span span : GuidePage.spans(block)) {
                    if (span.link() != null && !lib.pages().containsKey(span.link())) {
                        helper.fail(page.id() + " links to a missing page: " + span.link());
                        return;
                    }
                }
            }
            if (!Guides.visible(lib, page, FeatureGate.EVERYTHING)) continue;
            if (page.icon() != null && !isItem(page.icon())) {
                helper.fail(page.id() + " icon is not an item: " + page.icon());
                return;
            }
            for (FId item : page.items()) {
                if (!isItem(item)) {
                    helper.fail(page.id() + " names an unknown item: " + item);
                    return;
                }
            }
            for (GuidePage.Block block : page.blocks()) {
                if (block instanceof GuidePage.ItemEmbed embed) {
                    for (FId item : embed.items()) {
                        if (!isItem(item)) {
                            helper.fail(page.id() + " shows an unknown item: " + item);
                            return;
                        }
                    }
                }
            }
        }
        String[] covered = {"spell_pylon", "spell_circle_node", "ward_mirror", "arcane_well", "chain_relay",
                "attuning_wand", "redirect_lens", "split_lens", "overcharge_lens", "pocket_array"};
        for (String item : covered) {
            if (!FeatureGate.usable(item)) continue;
            if (Guides.pageFor(lib, FId.of("runicarrays", item), FeatureGate.EVERYTHING) == null) {
                helper.fail("No guide page explains runicarrays:" + item);
                return;
            }
        }
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 20)
    public static void schoolStylesCarryRingAndCoreColours(GameTestHelper helper) {
        var fire = dev.oculifelis.runicarrays.data.RADataReload.getSchoolStyle(io.redspace.ironsspellbooks.api.registry.SchoolRegistry.FIRE.get());
        if (fire.coreColor() != 0xFFE680 || fire.ringColor() != 0xFFFFFF) {
            helper.fail("Fire school style should load core_color #FFE680 and ring_color #FFFFFF, got "
                    + Integer.toHexString(fire.coreColor()) + " / " + Integer.toHexString(fire.ringColor()));
            return;
        }
        if (!fire.texture().getPath().equals("textures/vfx/circle_fire.png")) {
            helper.fail("Fire school style should use its own ring texture, got " + fire.texture());
            return;
        }
        helper.succeed();
    }

    /** The Prismatic Anomaly style loads only with that mod; without it the conditioned file is skipped cleanly. */
    @GameTest(template = "empty", timeoutTicks = 20)
    public static void prismaticStyleFollowsModPresence(GameTestHelper helper) {
        ResourceLocation id = ResourceLocation.fromNamespaceAndPath("prismatic_anomaly", "prismatic");
        boolean loaded = net.neoforged.fml.ModList.get().isLoaded("prismatic_anomaly");
        boolean has = dev.oculifelis.runicarrays.data.RADataReload.hasSchoolStyle(id);
        if (has != loaded) {
            helper.fail("Prismatic school style present=" + has + " but mod loaded=" + loaded);
            return;
        }
        if (loaded) {
            var school = io.redspace.ironsspellbooks.api.registry.SchoolRegistry.getSchool(id);
            var style = dev.oculifelis.runicarrays.data.RADataReload.getSchoolStyle(school);
            if (!style.texture().getPath().equals("textures/vfx/circle_prismatic.png")
                    || !style.coreTexture().getPath().equals("textures/vfx/circle_core_prismatic.png")) {
                helper.fail("Prismatic school should use the prismatic ring and core, got " + style.texture() + " / " + style.coreTexture());
                return;
            }
        }
        helper.succeed();
    }
}
