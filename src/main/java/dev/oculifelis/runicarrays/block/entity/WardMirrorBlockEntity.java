package dev.oculifelis.runicarrays.block.entity;

import net.minecraft.resources.ResourceLocation;
import dev.oculifelis.runicarrays.data.RADataReload;
import dev.oculifelis.runicarrays.block.WardMirrorBlock;
import dev.oculifelis.runicarrays.config.RAConfig;
import dev.oculifelis.runicarrays.item.PrismFocusLensItem;
import dev.oculifelis.runicarrays.registry.RAItems;
import net.minecraft.world.item.ItemStack;
import dev.oculifelis.runicarrays.network.RANetwork;
import dev.oculifelis.runicarrays.registry.RABlockEntities;
import dev.oculifelis.runicarrays.registry.RATags;
import io.redspace.ironsspellbooks.entity.spells.AbstractMagicProjectile;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.entity.projectile.ThrownTrident;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.event.entity.ProjectileImpactEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.UUID;
import dev.oculifelis.runicarrays.entity.ArrayCasterEntity;
import dev.oculifelis.runicarrays.registry.RAEntities;
import io.redspace.ironsspellbooks.api.spells.AbstractSpell;

public class WardMirrorBlockEntity extends LinkedArrayBlockEntity {
    public enum LensMode {
        REDIRECT(0x4EE8FF, 10f),
        SPLIT(0xFFD04C, 45f),
        OVERCHARGE(0xF86BFF, 60f);

        public final int color;
        public final float manaCost;

        LensMode(int color, float manaCost) {
            this.color = color;
            this.manaCost = manaCost;
        }

        public Component displayName() {
            return Component.translatable("mode.runicarrays.lens." + name().toLowerCase(java.util.Locale.ROOT));
        }

        public static LensMode fromKey(String key) {
            return switch (key.toLowerCase()) {
                case "split" -> SPLIT;
                case "overcharge" -> OVERCHARGE;
                default -> REDIRECT;
            };
        }
    }

    private static final String TAG_BOUNCES = "runicarrays_bounces";
    private static final String TAG_LAST_TICK = "runicarrays_last_mirror_tick";
    private static final String TAG_LAST_POS = "runicarrays_last_mirror_pos";

    /** Set on shots cast by pylons, circles and pocket arrays, so a player-owned array shot never counts as a hand cast. */
    public static final String TAG_ARRAY_SHOT = "runicarrays_array_shot";

    private LensMode lensMode = LensMode.REDIRECT;
    /** The slotted lens item; given back on swap and dropped on break. Empty means the default Redirect. */
    private ItemStack lens = ItemStack.EMPTY;
    private int yawStep = 0;   // 0..7 (45 deg increments)
    private int pitchStep = 0; // -1 (down 25), 0 (level), +1 (up 25)
    @Nullable
    private BlockPos linkedWellPos;
    @Nullable
    private UUID ownerUuid;
    private long clientFlashTick = -100;
    private int clientFlashColor = 0x4EE8FF;

    public WardMirrorBlockEntity(BlockPos pos, BlockState state) {
        super(RABlockEntities.WARD_MIRROR.get(), pos, state);
    }

    public Vec3 getAimVector() {
        double yawRad = Math.toRadians(getAimYaw());
        double pitchRad = Math.toRadians(getAimPitch());
        double cosP = Math.cos(pitchRad);
        return new Vec3(-Math.sin(yawRad) * cosP, Math.sin(pitchRad), Math.cos(yawRad) * cosP).normalize();
    }

    public static void serverTick(Level level, BlockPos pos, BlockState state, WardMirrorBlockEntity be) {
        if (!(level instanceof ServerLevel sl) || !be.resolveCopiedLinks(sl)) return;
        AABB capture = new AABB(pos).inflate(0.35);
        List<Projectile> projectiles = sl.getEntitiesOfClass(Projectile.class, capture, p ->
                p.isAlive() && (p instanceof AbstractMagicProjectile || p.getType().is(RATags.PRISM_INTERCEPTABLE)));
        for (Projectile p : projectiles) {
            be.interceptProjectile(sl, p);
        }
    }

    public static void handleProjectileImpact(ProjectileImpactEvent event) {
        if (event.getRayTraceResult() instanceof BlockHitResult bhr) {
            Projectile proj = event.getProjectile();
            if (!(proj.level() instanceof ServerLevel sl)) return;
            if (!(proj instanceof AbstractMagicProjectile || proj.getType().is(RATags.PRISM_INTERCEPTABLE))) return;
            if (sl.getBlockEntity(bhr.getBlockPos()) instanceof WardMirrorBlockEntity mirror) {
                if (mirror.interceptProjectile(sl, proj)) {
                    event.setCanceled(true);
                }
            }
        }
    }

    public boolean interceptProjectile(ServerLevel sl, Projectile proj) {
        if (hasPendingLinkMove()) return false;
        CompoundTag pdata = proj.getPersistentData();
        long now = sl.getGameTime();
        long lastPosLong = pdata.getLong(TAG_LAST_POS);
        long lastTick = pdata.getLong(TAG_LAST_TICK);
        if (lastPosLong == worldPosition.asLong() && (now - lastTick) < 5) {
            return false;
        }
        int bounces = pdata.getInt(TAG_BOUNCES);
        if (bounces >= RAConfig.MAX_MIRROR_BOUNCES.get()) {
            return false;
        }

        LensMode activeMode = lensMode;
        if (pdata.contains("runicarrays_spell")) {
            ResourceLocation id = ResourceLocation.tryParse(pdata.getString("runicarrays_spell"));
            var rules = RADataReload.getSpellBehavior(id);
            if (!rules.allowMirrorBounce()) return false;
            if (activeMode == LensMode.SPLIT && !rules.allowMirrorSplit()) activeMode = LensMode.REDIRECT;
        }
        // A shot whose copies could hand back an item is turned but never split.
        if (activeMode == LensMode.SPLIT && !canSplit(proj)) activeMode = LensMode.REDIRECT;
        boolean hasMana = payManaOrFree(sl, proj, activeMode);
        if (!hasMana) {
            if (activeMode != LensMode.REDIRECT && payManaOrFree(sl, proj, LensMode.REDIRECT)) {
                activeMode = LensMode.REDIRECT;
            } else {
                return false;
            }
        }

        Vec3 aim = getAimVector();
        double speed = Math.max(0.85, proj.getDeltaMovement().length());
        Vec3 exitPos = Vec3.atCenterOf(worldPosition).add(aim.scale(0.85));

        pdata.putInt(TAG_BOUNCES, bounces + 1);
        pdata.putLong(TAG_LAST_TICK, now);
        pdata.putLong(TAG_LAST_POS, worldPosition.asLong());

        if (activeMode == LensMode.OVERCHARGE) {
            speed *= 1.35;
            if (proj instanceof AbstractMagicProjectile amp) {
                amp.setDamage(amp.getDamage() * 1.4f);
            } else if (proj instanceof AbstractArrow arrow) {
                arrow.setBaseDamage(arrow.getBaseDamage() * 1.4);
            }
        }

        proj.setPos(exitPos.x, exitPos.y, exitPos.z);
        if (proj instanceof AbstractMagicProjectile amp) {
            amp.shoot(aim.scale(speed));
            amp.setDeltaMovement(aim.scale(speed));
        } else {
            proj.setDeltaMovement(aim.scale(speed));
        }

        if (activeMode == LensMode.SPLIT) {
            float splitDmg = proj instanceof AbstractMagicProjectile amp ? amp.getDamage() * 0.6f : 0f;
            if (proj instanceof AbstractMagicProjectile amp) {
                amp.setDamage(splitDmg);
            } else if (proj instanceof AbstractArrow arrow) {
                // Arrows from a datapack tag follow the same 60% rule; the copies take the lowered value with them.
                arrow.setBaseDamage(arrow.getBaseDamage() * 0.6);
            }
            spawnSplitClone(sl, proj, rotateYaw(aim, 18.0), speed, splitDmg, bounces + 1, now);
            spawnSplitClone(sl, proj, rotateYaw(aim, -18.0), speed, splitDmg, bounces + 1, now);
        }

        sl.playSound(null, worldPosition, SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.BLOCKS, 0.7f, 1.65f);
        PacketDistributor.sendToPlayersTrackingChunk(sl, sl.getChunkAt(worldPosition).getPos(),
                new RANetwork.CastBloomPulse(worldPosition, activeMode.color));
        return true;
    }

    /**
     * Split copies the whole shot, so it only takes shots that cannot give an item back: Iron's magic projectiles that
     * carry no item, and vanilla projectiles except the trident (Loyalty returns it). Every other projectile a datapack
     * puts in prism_interceptable may be a thrown weapon with its own pickup or drop rules, so it is only turned.
     */
    static boolean canSplit(Projectile proj) {
        if (proj instanceof ThrownTrident) return false;
        if (proj instanceof AbstractMagicProjectile) return !holdsItem(proj.saveWithoutId(new CompoundTag()));
        return "minecraft".equals(BuiltInRegistries.ENTITY_TYPE.getKey(proj.getType()).getNamespace());
    }

    /** True when saved data has an item stack anywhere in it: a registered item id next to a count. */
    private static boolean holdsItem(Tag tag) {
        if (tag instanceof CompoundTag compound) {
            if ((compound.contains("count", Tag.TAG_ANY_NUMERIC) || compound.contains("Count", Tag.TAG_ANY_NUMERIC))
                    && compound.contains("id", Tag.TAG_STRING)) {
                ResourceLocation id = ResourceLocation.tryParse(compound.getString("id"));
                if (id != null && BuiltInRegistries.ITEM.containsKey(id)) return true;
            }
            for (String key : compound.getAllKeys()) {
                if (holdsItem(compound.get(key))) return true;
            }
        } else if (tag instanceof ListTag list) {
            for (Tag entry : list) {
                if (holdsItem(entry)) return true;
            }
        }
        return false;
    }

    private void spawnSplitClone(ServerLevel sl, Projectile original, Vec3 dir, double speed, float splitDmg, int nextBounce, long now) {
        Entity created = original.getType().create(sl);
        if (!(created instanceof Projectile clone)) return;
        // Copy the whole saved state (spell level, owner, effects, persistent tags), then give the copy its own id.
        CompoundTag saved = original.saveWithoutId(new CompoundTag());
        saved.remove("UUID");
        clone.load(saved);
        Vec3 exitPos = Vec3.atCenterOf(worldPosition).add(dir.scale(0.85));
        clone.setPos(exitPos.x, exitPos.y, exitPos.z);
        if (original.getOwner() != null) clone.setOwner(original.getOwner());
        if (clone instanceof AbstractMagicProjectile amp) {
            amp.setDamage(splitDmg);
            amp.shoot(dir.scale(speed));
        }
        clone.setDeltaMovement(dir.scale(speed));
        // Split copies are never items: an arrow copy that could be picked up would duplicate ammo.
        if (clone instanceof AbstractArrow arrow) {
            arrow.pickup = AbstractArrow.Pickup.CREATIVE_ONLY;
        }
        CompoundTag cdata = clone.getPersistentData();
        cdata.putInt(TAG_BOUNCES, nextBounce);
        cdata.putLong(TAG_LAST_TICK, now);
        cdata.putLong(TAG_LAST_POS, worldPosition.asLong());
        sl.addFreshEntity(clone);
    }

    private static Vec3 rotateYaw(Vec3 v, double degrees) {
        double rad = Math.toRadians(degrees);
        double cos = Math.cos(rad);
        double sin = Math.sin(rad);
        return new Vec3(v.x * cos - v.z * sin, v.y, v.x * sin + v.z * cos).normalize();
    }

    /**
     * A mirror with a reachable linked well always pays from that well, for every shot.
     * Without one, only a player's own hand-cast shot bounces, and only as a free Redirect
     * (freeUnlinkedHandBounce). Array shots never bounce for free.
     */
    private boolean payManaOrFree(ServerLevel sl, Projectile proj, LensMode mode) {
        return payManaOrFree(sl, isHandCast(proj), mode);
    }

    private boolean payManaOrFree(ServerLevel sl, boolean handCast, LensMode mode) {
        ArcaneWellBlockEntity well = reachableWell(sl);
        if (well != null) return well.consumeMana(mode.manaCost);
        return mode == LensMode.REDIRECT && RAConfig.FREE_UNLINKED_HAND_BOUNCE.get() && handCast;
    }

    /**
     * An instant ray (runicarrays/mirror_beams) that ended on this mirror: cast it again from the mirror along its
     * aim, by a proxy that belongs to the same owner. Same mana rule, lens effects and bounce cap as projectiles:
     * Split casts three rays at 60% power, Overcharge one at 140%.
     */
    public boolean interceptBeam(ServerLevel sl, AbstractSpell spell, int spellLevel, @Nullable UUID owner,
                                 boolean handCast, int depth, double power) {
        if (hasPendingLinkMove()) return false;
        if (depth >= RAConfig.MAX_MIRROR_BOUNCES.get()) return false;
        var rules = RADataReload.getSpellBehavior(spell.getSpellResource());
        if (!rules.allowMirrorBounce()) return false;
        LensMode activeMode = lensMode;
        if (activeMode == LensMode.SPLIT && !rules.allowMirrorSplit()) activeMode = LensMode.REDIRECT;
        if (!payManaOrFree(sl, handCast, activeMode)) {
            if (activeMode != LensMode.REDIRECT && payManaOrFree(sl, handCast, LensMode.REDIRECT)) activeMode = LensMode.REDIRECT;
            else return false;
        }
        Vec3 aim = getAimVector();
        double scale = switch (activeMode) {
            case SPLIT -> 0.6;
            case OVERCHARGE -> 1.4;
            case REDIRECT -> 1.0;
        };
        List<Vec3> dirs = activeMode == LensMode.SPLIT ? List.of(aim, rotateYaw(aim, 18.0), rotateYaw(aim, -18.0)) : List.of(aim);
        boolean any = false;
        for (Vec3 dir : dirs) {
            ArrayCasterEntity caster = RAEntities.ARRAY_CASTER.get().create(sl);
            if (caster == null) continue;
            caster.setOwnerUuid(owner);
            caster.setBeamState(depth + 1, handCast);
            caster.setSpellPowerScale(power * scale);
            Vec3 exitPos = Vec3.atCenterOf(worldPosition).add(dir.scale(0.85));
            any |= caster.castAt(sl, exitPos, dir, spell, spellLevel, null);
        }
        if (!any) {
            // Nothing was cast again: give the well back what the lens took (a free bounce took nothing)
            ArcaneWellBlockEntity well = reachableWell(sl);
            if (well != null) well.refundMana(activeMode.manaCost);
            return false;
        }
        sl.playSound(null, worldPosition, SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.BLOCKS, 0.7f, 1.65f);
        PacketDistributor.sendToPlayersTrackingChunk(sl, sl.getChunkAt(worldPosition).getPos(),
                new RANetwork.CastBloomPulse(worldPosition, activeMode.color));
        return any;
    }

    @Nullable
    private ArcaneWellBlockEntity reachableWell(ServerLevel sl) {
        int range = RAConfig.WELL_LINK_RANGE.get();
        if (linkedWellPos == null || linkedWellPos.distSqr(worldPosition) > (double) range * range || !sl.isLoaded(linkedWellPos)) return null;
        return sl.getBlockEntity(linkedWellPos) instanceof ArcaneWellBlockEntity well ? well : null;
    }

    private static boolean isHandCast(Projectile proj) {
        return proj.getOwner() instanceof Player && !proj.getPersistentData().getBoolean(TAG_ARRAY_SHOT);
    }

    @Nullable public UUID getOwnerUuid() { return ownerUuid; }
    public void setOwnerUuid(@Nullable UUID uuid) { ownerUuid = uuid; setChanged(); }

    public void rotateFacing(boolean changePitch, @Nullable Player player) {
        if (changePitch) {
            pitchStep = pitchStep >= 1 ? -1 : pitchStep + 1;
        } else {
            int step = getBlockState().getValue(WardMirrorBlock.FLIPPED) ? -1 : 1;
            yawStep = Math.floorMod(yawStep + step, 8);
        }
        syncToClient();
        if (player != null) {
            player.displayClientMessage(Component.translatable("message.runicarrays.mirror_angle",
                    getAimYaw(), getAimPitch()), true);
        }
    }

    /** Slots one lens and returns the lens it replaces (possibly empty), so nothing is ever lost. */
    public ItemStack swapLens(ItemStack newLens) {
        ItemStack old = lens;
        lens = newLens.isEmpty() ? ItemStack.EMPTY : newLens.copyWithCount(1);
        lensMode = modeOf(lens);
        syncToClient();
        return old;
    }

    public ItemStack getLens() { return lens; }

    /** Slots the lens item for a mode (Redirect with no lens clears it). The replaced lens is returned. */
    public ItemStack setLensMode(LensMode mode) {
        return swapLens(lensFor(mode));
    }

    private static LensMode modeOf(ItemStack stack) {
        return stack.getItem() instanceof PrismFocusLensItem item ? LensMode.fromKey(item.getModeKey()) : LensMode.REDIRECT;
    }

    private static ItemStack lensFor(LensMode mode) {
        return switch (mode) {
            case SPLIT -> new ItemStack(RAItems.SPLIT_LENS.get());
            case OVERCHARGE -> new ItemStack(RAItems.OVERCHARGE_LENS.get());
            case REDIRECT -> ItemStack.EMPTY;
        };
    }

    public LensMode getLensMode() { return lensMode; }
    public int getAimYaw() {
        BlockState state = getBlockState();
        int savedYaw = yawStep * 45;
        return Math.floorMod(state.getValue(WardMirrorBlock.TURN) * 90
                + (state.getValue(WardMirrorBlock.FLIPPED) ? -savedYaw : savedYaw), 360);
    }

    public int getAimPitch() { return pitchStep * 25; }
    public void setLinkedWellPos(@Nullable BlockPos pos) { this.linkedWellPos = pos; syncToClient(); }
    @Nullable public BlockPos getLinkedWellPos() { return linkedWellPos; }

    public void triggerClientFlash(int color) {
        if (level != null) {
            clientFlashTick = level.getGameTime();
            clientFlashColor = color;
        }
    }

    public float getClientFlashFactor(float partialTick) {
        if (level == null) return 0f;
        float age = (level.getGameTime() - clientFlashTick) + partialTick;
        if (age < 0 || age > 10f) return 0f;
        return 1.0f - (age / 10f);
    }

    public int getClientFlashColor() { return clientFlashColor; }

    @Override
    protected boolean remapLinks(MovedLinks links) {
        BlockPos well = links.target(linkedWellPos, ArcaneWellBlockEntity.class);
        if (links.waiting()) return false;
        linkedWellPos = well;
        return true;
    }

    @Override
    public void syncToClient() {
        if (level != null && !level.isClientSide) {
            setChanged();
            level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), Block.UPDATE_CLIENTS);
        }
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        tag.putString("LensMode", lensMode.name());
        if (!lens.isEmpty()) tag.put("Lens", lens.save(registries));
        tag.putInt("YawStep", yawStep);
        tag.putInt("PitchStep", pitchStep);
        if (linkedWellPos != null) tag.put("WellPos", NbtUtils.writeBlockPos(linkedWellPos));
        if (ownerUuid != null) tag.putUUID("Owner", ownerUuid);
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        ownerUuid = tag.hasUUID("Owner") ? tag.getUUID("Owner") : null;
        if (tag.contains("Lens")) {
            lens = ItemStack.parseOptional(registries, tag.getCompound("Lens"));
            lensMode = modeOf(lens);
        } else {
            // Mirrors saved before lenses were stored keep their mode and get the matching lens back.
            LensMode saved;
            try {
                saved = LensMode.valueOf(tag.getString("LensMode"));
            } catch (Exception e) {
                saved = LensMode.REDIRECT;
            }
            lens = lensFor(saved);
            lensMode = saved;
        }
        yawStep = Math.floorMod(tag.getInt("YawStep"), 8);
        pitchStep = Math.max(-1, Math.min(1, tag.getInt("PitchStep")));
        linkedWellPos = tag.contains("WellPos") ? NbtUtils.readBlockPos(tag, "WellPos").orElse(null) : null;
    }

    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
        CompoundTag tag = new CompoundTag();
        saveAdditional(tag, registries);
        return tag;
    }

    @Override
    @Nullable
    public Packet<ClientGamePacketListener> getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }
}
