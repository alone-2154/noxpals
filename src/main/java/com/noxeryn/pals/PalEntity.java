package com.noxeryn.pals;

import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.entity.ai.goal.LookAtPlayerGoal;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;

import java.util.Collections;
import java.util.Set;
import java.util.WeakHashMap;

public class PalEntity extends PathfinderMob {
    static final Set<PalEntity> LOADED = Collections.newSetFromMap(new WeakHashMap<>());
    private static final byte DANCE_EVENT = 110;
    public int danceTicks;
    private boolean staying;

    public PalEntity(EntityType<? extends PalEntity> type, Level level) {
        super(type, level);
        setPersistenceRequired();
    }

    @Override
    public boolean isInvulnerableTo(net.minecraft.server.level.ServerLevel level, net.minecraft.world.damagesource.DamageSource source) {
        return !source.is(net.minecraft.world.damagesource.DamageTypes.GENERIC_KILL);
    }

    // right click: stop here, right click again: follow
    @Override
    protected InteractionResult mobInteract(Player player, InteractionHand hand) {
       if (hand != InteractionHand.MAIN_HAND || player.isShiftKeyDown()) return InteractionResult.PASS;
        if (!level().isClientSide()) {
            staying = !staying;
            getNavigation().stop();
        }
        return InteractionResult.SUCCESS;
    }

    @Override
    protected void addAdditionalSaveData(ValueOutput output) {
        super.addAdditionalSaveData(output);
        output.putBoolean("Staying", staying);
    }

    @Override
    protected void readAdditionalSaveData(ValueInput input) {
        super.readAdditionalSaveData(input);
        staying = input.getBooleanOr("Staying", false);
    }

    public static AttributeSupplier.Builder attributes() {
        return Mob.createMobAttributes().add(Attributes.MOVEMENT_SPEED, 0.3);
    }

    @Override
    protected void registerGoals() {
        goalSelector.addGoal(0, new FloatGoal(this));
        goalSelector.addGoal(2, new LookAtPlayerGoal(this, Player.class, 8.0f));
    }

    @Override
    public void tick() {
        super.tick();
        if (danceTicks > 0) danceTicks--;
        if (level().isClientSide()) return;
        LOADED.add(this);

        if (staying) {
            getNavigation().stop();
            return;
        }

        Player player = level().getNearestPlayer(this, 64.0);
        if (player == null) return;
        double distance = distanceToSqr(player);
        if (distance > 20 * 20) {
            teleportTo(player.getX(), player.getY(), player.getZ());
        } else if (distance > 3.5 * 3.5 && danceTicks == 0) {
            if (tickCount % 10 == 0) getNavigation().moveTo(player, 1.2);
        } else {
            getNavigation().stop();
        }
    }

    void startDance() {
        danceTicks = 400;
        level().broadcastEntityEvent(this, DANCE_EVENT);
    }

    @Override
    public void handleEntityEvent(byte id) {
        if (id == DANCE_EVENT) danceTicks = 400;
        else super.handleEntityEvent(id);
    }

    @Override
    public boolean removeWhenFarAway(double distance) {
        return false;
    }
}
