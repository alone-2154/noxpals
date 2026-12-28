package com.noxeryn.pals;

import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.entity.ai.goal.LookAtPlayerGoal;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;

import java.util.Collections;
import java.util.Set;
import java.util.WeakHashMap;

public class PalEntity extends PathfinderMob {
    static final Set<PalEntity> LOADED = Collections.newSetFromMap(new WeakHashMap<>());
    private static final byte DANCE_EVENT = 110;
    public int danceTicks;

    public PalEntity(EntityType<? extends PalEntity> type, Level level) {
        super(type, level);
        setPersistenceRequired();
    }

    @Override
    public boolean isInvulnerableTo(net.minecraft.server.level.ServerLevel level, net.minecraft.world.damagesource.DamageSource source) {
        return !source.is(net.minecraft.world.damagesource.DamageTypes.GENERIC_KILL);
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

        // always the first player on the server, not whoever happens to be nearest
        var players = level().getServer().getPlayerList().getPlayers();
        if (players.isEmpty()) return;
        Player player = players.get(0);
        if (player.level() != level() || !player.isAlive()) return;
        double distance = distanceToSqr(player);
        if (distance > 20 * 20) {
            teleportTo(player.getX(), player.getY(), player.getZ());
        } else if (defend(player)) {
            return;
        } else if (distance > 3.5 * 3.5 && danceTicks == 0) {
            if (tickCount % 10 == 0) getNavigation().moveTo(player, 1.2);
        } else {
            getNavigation().stop();
        }
    }

    private int attackCooldown;

    // go after whoever hurt the player; the game forgets the attacker a few seconds after the last hit
    private boolean defend(Player player) {
        if (attackCooldown > 0) attackCooldown--;
        net.minecraft.world.entity.LivingEntity enemy = player.getLastHurtByMob();
        if (enemy == null || enemy == player || enemy instanceof PalEntity
                || !enemy.isAlive() || enemy.level() != level() || enemy.distanceToSqr(player) > 16 * 16) {
            return false;
        }
        getLookControl().setLookAt(enemy, 30.0f, 30.0f);
        if (distanceToSqr(enemy) > 2.0 * 2.0) {
            if (tickCount % 5 == 0) getNavigation().moveTo(enemy, 1.5);
        } else if (attackCooldown == 0) {
            enemy.hurtServer((net.minecraft.server.level.ServerLevel) level(), damageSources().mobAttack(this), 3.0f);
            attackCooldown = 20;
        }
        return true;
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

    // not written to the world save: they are summoned again on the next visit, so copies never pile up
    @Override
    public boolean shouldBeSaved() {
        return false;
    }

    @Override
    public boolean removeWhenFarAway(double distance) {
        return false;
    }
}
