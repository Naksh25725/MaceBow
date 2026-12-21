package com.example.macebow;

import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.block.Block;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.AbstractArrow;
import org.bukkit.entity.Display;
import org.bukkit.entity.Entity;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.inventory.meta.Damageable;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.util.Transformation;
import org.bukkit.util.Vector;
import org.joml.AxisAngle4f;
import org.joml.Vector3f;

import java.util.Collection;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

public final class ActiveMaceProjectile {

    private final MaceBowPlugin plugin;
    private final UUID shooterId;
    private final UUID arrowId;
    private final AbstractArrow arrow;
    private final ItemStack maceItem;
    private final int originalSlot;
    private final ItemDisplay display;

    private final int densityLevel;
    private final int breachLevel;
    private final int windBurstLevel;

    private BukkitRunnable task;
    private int ticksLived = 0;
    private double peakY;
    private float spinAngle = 0f;
    private boolean impacted = false;
    private boolean returning = false;
    private boolean completed = false;
    private Location lastKnownLocation;

    public ActiveMaceProjectile(
            MaceBowPlugin plugin,
            Player shooter,
            AbstractArrow arrow,
            ItemStack maceItem,
            int originalSlot
    ) {
        this.plugin = plugin;
        this.shooterId = shooter.getUniqueId();
        this.arrowId = arrow.getUniqueId();
        this.arrow = arrow;
        this.maceItem = maceItem.clone();
        this.originalSlot = originalSlot;
        this.peakY = arrow.getLocation().getY();
        this.lastKnownLocation = arrow.getLocation().clone();

        this.densityLevel = maceItem.getEnchantmentLevel(Enchantment.DENSITY);
        this.breachLevel = maceItem.getEnchantmentLevel(Enchantment.BREACH);
        this.windBurstLevel = maceItem.getEnchantmentLevel(Enchantment.WIND_BURST);

        this.display = spawnVisualDisplay(arrow.getLocation(), this.maceItem);
        startTrackingTask();
    }

    private ItemDisplay spawnVisualDisplay(Location location, ItemStack item) {
        World world = location.getWorld();
        if (world == null) {
            return null;
        }
        return world.spawn(location, ItemDisplay.class, entity -> {
            entity.setItemStack(item.clone());
            entity.setBillboard(Display.Billboard.FIXED);
            entity.setPersistent(false);
            entity.setShadowRadius(0.35f);
            entity.setShadowStrength(0.6f);
            entity.setInterpolationDuration(1);
            entity.setInterpolationDelay(0);
            entity.setTransformation(new Transformation(
                    new Vector3f(0f, 0f, 0f),
                    new AxisAngle4f(0f, 0f, 0f, 1f),
                    new Vector3f(1.25f, 1.25f, 1.25f),
                    new AxisAngle4f(0f, 0f, 0f, 1f)
            ));
        });
    }

    private void startTrackingTask() {
        int maxFlightTicks = plugin.getConfig().getInt("projectile.max-flight-ticks", 100);
        double returnSpeed = Math.max(0.25, plugin.getConfig().getDouble("projectile.return-speed", 1.4));

        this.task = new BukkitRunnable() {
            @Override
            public void run() {
                if (completed) {
                    cancel();
                    return;
                }

                ticksLived++;

                if (!returning) {
                    handleFlightTick(maxFlightTicks);
                } else {
                    handleReturnTick(returnSpeed);
                }
            }
        };
        this.task.runTaskTimer(plugin, 1L, 1L);
    }

    private void handleFlightTick(int maxFlightTicks) {
        if (arrow.isDead() || !arrow.isValid()) {
            beginReturn(lastKnownLocation);
            return;
        }

        Location arrowLoc = arrow.getLocation();
        lastKnownLocation = arrowLoc.clone();
        if (arrowLoc.getY() > peakY) {
            peakY = arrowLoc.getY();
        }

        updateDisplayTransform(arrowLoc, arrow.getVelocity(), 0.45f);

        World world = arrowLoc.getWorld();
        if (world != null) {
            Particle.DustOptions purpleDust = new Particle.DustOptions(Color.fromRGB(170, 55, 255), 1.15f);
            Particle.DustOptions cyanDust = new Particle.DustOptions(Color.fromRGB(0, 235, 255), 1.0f);
            world.spawnParticle(Particle.ELECTRIC_SPARK, arrowLoc, 3, 0.12, 0.12, 0.12, 0.04);
            world.spawnParticle(Particle.DUST, arrowLoc, 2, 0.08, 0.08, 0.08, 0.0, purpleDust);
            if (ticksLived % 2 == 0) {
                world.spawnParticle(Particle.SOUL_FIRE_FLAME, arrowLoc, 2, 0.06, 0.06, 0.06, 0.01);
                world.spawnParticle(Particle.DUST, arrowLoc, 1, 0.06, 0.06, 0.06, 0.0, cyanDust);
                world.spawnParticle(Particle.CLOUD, arrowLoc, 1, 0.06, 0.06, 0.06, 0.01);
            }
            if (windBurstLevel > 0) {
                world.spawnParticle(Particle.CRIT, arrowLoc, 3, 0.12, 0.12, 0.12, 0.06);
            }
        }

        if (ticksLived >= maxFlightTicks || arrowLoc.getY() < arrowLoc.getWorld().getMinHeight() - 16) {
            beginReturn(arrowLoc);
        }
    }

    private void handleReturnTick(double returnSpeed) {
        Player shooter = plugin.getServer().getPlayer(shooterId);
        if (shooter == null || !shooter.isOnline() || shooter.isDead()) {
            forceReturnImmediate();
            return;
        }

        Location targetLoc = shooter.getLocation().add(0, 1.0, 0);
        if (lastKnownLocation.getWorld() == null
                || !lastKnownLocation.getWorld().equals(targetLoc.getWorld())) {
            forceReturnImmediate();
            return;
        }

        Vector toShooter = targetLoc.toVector().subtract(lastKnownLocation.toVector());
        double distance = toShooter.length();

        if (distance <= Math.max(1.25, returnSpeed + 0.35) || ticksLived > 400) {
            completeReturn(shooter);
            return;
        }

        Vector step = toShooter.normalize().multiply(returnSpeed);
        lastKnownLocation.add(step);
        updateDisplayTransform(lastKnownLocation, step, 0.65f);

        if (ticksLived % 2 == 0) {
            Particle.DustOptions cyanDust = new Particle.DustOptions(Color.fromRGB(0, 235, 255), 0.95f);
            lastKnownLocation.getWorld().spawnParticle(
                    Particle.ELECTRIC_SPARK, lastKnownLocation, 2, 0.08, 0.08, 0.08, 0.03
            );
            lastKnownLocation.getWorld().spawnParticle(
                    Particle.DUST, lastKnownLocation, 1, 0.05, 0.05, 0.05, 0.0, cyanDust
            );
        }
    }

    private void updateDisplayTransform(Location location, Vector direction, float spinStep) {
        if (display == null || display.isDead() || !display.isValid()) {
            return;
        }

        spinAngle += spinStep;
        Location displayLoc = location.clone();
        if (direction.lengthSquared() > 1.0e-4) {
            displayLoc.setDirection(direction);
        }
        display.teleport(displayLoc);
        display.setInterpolationDelay(0);
        display.setInterpolationDuration(1);
        display.setTransformation(new Transformation(
                new Vector3f(0f, 0f, 0f),
                new AxisAngle4f(spinAngle, 1f, 0f, 0f),
                new Vector3f(1.25f, 1.25f, 1.25f),
                new AxisAngle4f(0f, 0f, 0f, 1f)
        ));
    }

    public void onImpact(Location impactLoc, Entity hitEntity, Block hitBlock) {
        if (impacted || completed) {
            return;
        }
        impacted = true;
        lastKnownLocation = impactLoc.clone();

        FileConfiguration cfg = plugin.getConfig();
        World world = impactLoc.getWorld();
        Player shooter = plugin.getServer().getPlayer(shooterId);

        double baseDamage = cfg.getDouble("damage.base", 6.0);
        double directHitBonus = cfg.getDouble("damage.direct-hit-bonus", 4.0);
        double fallBonusPerBlock = cfg.getDouble("damage.fall-bonus-per-block", 1.5);
        double maxFallBonus = cfg.getDouble("damage.max-fall-bonus", 24.0);
        double densityPerBlock = cfg.getDouble("damage.density-bonus-per-block", 0.5);
        double breachArmorFactor = cfg.getDouble("damage.breach-armor-factor", 0.08);
        double aoeMultiplier = cfg.getDouble("damage.aoe-multiplier", 0.75);

        double aoeRadius = cfg.getDouble("aoe.radius", 4.5);
        double horizontalKnockback = cfg.getDouble("aoe.horizontal-knockback", 1.15);
        double verticalBoost = cfg.getDouble("aoe.vertical-boost", 0.45);
        double windBurstKbPerLevel = cfg.getDouble("aoe.wind-burst-knockback-per-level", 0.35);

        boolean friendlyFire = cfg.getBoolean("friendly-fire", true);

        double dropHeight = Math.max(0.0, peakY - impactLoc.getY());
        double fallBonus = Math.min(maxFallBonus, dropHeight * (fallBonusPerBlock + (densityLevel * densityPerBlock)));
        double smashPower = baseDamage + fallBonus;
        boolean heavyHit = dropHeight >= 5.0 || densityLevel >= 3;

        // Direct hit damage
        UUID directTargetId = null;
        if (hitEntity instanceof LivingEntity directTarget && canDamage(shooter, directTarget, friendlyFire)) {
            directTargetId = directTarget.getUniqueId();
            double totalDirect = smashPower + directHitBonus + computeBreachBonus(directTarget, breachArmorFactor);
            applyDamage(directTarget, shooter, totalDirect);
            applyKnockback(directTarget, impactLoc, 1.0, horizontalKnockback, verticalBoost, windBurstKbPerLevel);
        }

        // AoE shockwave damage & knockback
        if (world != null && aoeRadius > 0.0) {
            Collection<Entity> nearby = world.getNearbyEntities(impactLoc, aoeRadius, aoeRadius, aoeRadius);
            for (Entity entity : nearby) {
                if (!(entity instanceof LivingEntity target)) {
                    continue;
                }
                if (directTargetId != null && directTargetId.equals(target.getUniqueId())) {
                    continue;
                }
                if (!canDamage(shooter, target, friendlyFire)) {
                    continue;
                }

                double dist = target.getLocation().add(0, 0.5, 0).distance(impactLoc);
                if (dist > aoeRadius) {
                    continue;
                }

                double falloff = Math.max(0.25, 1.0 - (dist / aoeRadius));
                double aoeDamage = (smashPower * aoeMultiplier * falloff)
                        + computeBreachBonus(target, breachArmorFactor) * falloff;

                applyDamage(target, shooter, aoeDamage);
                applyKnockback(target, impactLoc, falloff, horizontalKnockback, verticalBoost, windBurstKbPerLevel);
            }

            playImpactEffects(world, impactLoc, hitBlock, heavyHit, aoeRadius);
        }

        if (cfg.getBoolean("projectile.damage-durability", true)) {
            applyDurabilityDamage();
        }

        beginReturn(impactLoc);
    }

    private boolean canDamage(Player shooter, LivingEntity target, boolean friendlyFire) {
        if (target.isDead() || !target.isValid()) {
            return false;
        }
        if (target.getUniqueId().equals(shooterId)) {
            return false;
        }
        if (!friendlyFire && shooter != null && target instanceof Player) {
            return false;
        }
        return true;
    }

    private double computeBreachBonus(LivingEntity target, double breachArmorFactor) {
        if (breachLevel <= 0 || breachArmorFactor <= 0.0) {
            return 0.0;
        }
        AttributeInstance armorAttr = target.getAttribute(Attribute.ARMOR);
        if (armorAttr == null) {
            return 0.0;
        }
        return armorAttr.getValue() * breachLevel * breachArmorFactor;
    }

    private void applyDamage(LivingEntity target, Player shooter, double amount) {
        if (amount <= 0.0) {
            return;
        }
        if (shooter != null && shooter.isOnline()) {
            target.damage(amount, shooter);
        } else {
            target.damage(amount);
        }
    }

    private void applyKnockback(
            LivingEntity target,
            Location impactLoc,
            double falloff,
            double horizontalKb,
            double verticalBoost,
            double windBurstKbPerLevel
    ) {
        double kbMultiplier = 1.0 + (windBurstLevel * windBurstKbPerLevel);
        Vector push = target.getLocation().toVector().subtract(impactLoc.toVector());
        push.setY(0);
        if (push.lengthSquared() < 1.0e-4) {
            push = new Vector(
                    ThreadLocalRandom.current().nextDouble(-0.5, 0.5),
                    0,
                    ThreadLocalRandom.current().nextDouble(-0.5, 0.5)
            );
        }
        push.normalize().multiply(horizontalKb * falloff * kbMultiplier);
        push.setY(Math.max(0.15, verticalBoost * falloff * kbMultiplier));
        target.setVelocity(target.getVelocity().add(push));
    }

    private void playImpactEffects(World world, Location impactLoc, Block hitBlock, boolean heavyHit, double radius) {
        Sound smashSound = heavyHit ? Sound.ITEM_MACE_SMASH_GROUND_HEAVY : Sound.ITEM_MACE_SMASH_GROUND;
        world.playSound(impactLoc, smashSound, heavyHit ? 1.4f : 1.0f, heavyHit ? 0.9f : 1.05f);

        if (windBurstLevel > 0) {
            world.playSound(impactLoc, Sound.ENTITY_BREEZE_WIND_BURST, 1.0f, 1.1f);
        }

        world.spawnParticle(Particle.FLASH, impactLoc, 1, 0.0, 0.0, 0.0, 0.0);
        world.spawnParticle(Particle.GUST_EMITTER_LARGE, impactLoc, 1, 0.1, 0.1, 0.1, 0.0);
        world.spawnParticle(Particle.GUST_EMITTER_SMALL, impactLoc, 1 + windBurstLevel, 0.3, 0.1, 0.3, 0.0);
        world.spawnParticle(Particle.EXPLOSION, impactLoc, heavyHit ? 3 : 2, 0.4, 0.25, 0.4, 0.0);
        world.spawnParticle(Particle.ELECTRIC_SPARK, impactLoc, heavyHit ? 40 : 28, 1.1, 0.7, 1.1, 0.32);
        world.spawnParticle(Particle.SOUL_FIRE_FLAME, impactLoc, heavyHit ? 26 : 18, 0.9, 0.4, 0.9, 0.14);
        world.spawnParticle(Particle.CRIT, impactLoc, 22, 0.7, 0.45, 0.7, 0.2);

        // Ring of block debris matching the surface hit
        Block debrisBlock = hitBlock;
        if (debrisBlock == null || debrisBlock.getType().isAir()) {
            debrisBlock = impactLoc.clone().subtract(0, 0.6, 0).getBlock();
        }
        Particle.DustOptions purpleRing = new Particle.DustOptions(Color.fromRGB(170, 55, 255), 1.35f);
        int points = Math.max(14, (int) (radius * 5));
        for (int i = 0; i < points; i++) {
            double angle = (2.0 * Math.PI * i) / points;
            double ringDist = radius * 0.7;
            Location ringLoc = impactLoc.clone().add(Math.cos(angle) * ringDist, 0.18, Math.sin(angle) * ringDist);
            world.spawnParticle(Particle.DUST, ringLoc, 1, 0.05, 0.05, 0.05, 0.0, purpleRing);
            if (!debrisBlock.getType().isAir()) {
                world.spawnParticle(Particle.BLOCK, ringLoc, 3, 0.15, 0.05, 0.15, 0.08, debrisBlock.getBlockData());
            }
        }
    }

    private void applyDurabilityDamage() {
        ItemMeta meta = maceItem.getItemMeta();
        if (!(meta instanceof Damageable damageable)) {
            return;
        }
        int unbreaking = maceItem.getEnchantmentLevel(Enchantment.UNBREAKING);
        if (unbreaking > 0 && ThreadLocalRandom.current().nextInt(unbreaking + 1) != 0) {
            return;
        }
        int nextDamage = damageable.getDamage() + 1;
        int maxDurability = maceItem.getType().getMaxDurability();
        if (nextDamage < maxDurability) {
            damageable.setDamage(nextDamage);
            maceItem.setItemMeta(meta);
        }
    }

    private void beginReturn(Location startLoc) {
        if (returning || completed) {
            return;
        }
        returning = true;
        if (startLoc != null) {
            lastKnownLocation = startLoc.clone();
        }
        if (arrow.isValid() && !arrow.isDead()) {
            arrow.remove();
        }
    }

    private void completeReturn(Player shooter) {
        if (completed) {
            return;
        }
        completed = true;
        cleanupEntitiesAndTask();

        giveMaceBack(shooter);
        shooter.getWorld().playSound(shooter.getLocation(), Sound.ITEM_TRIDENT_RETURN, 0.9f, 1.2f);
        plugin.getActiveProjectiles().remove(arrowId);
    }

    public void forceReturnImmediate() {
        if (completed) {
            return;
        }
        completed = true;
        cleanupEntitiesAndTask();

        Player shooter = plugin.getServer().getPlayer(shooterId);
        if (shooter != null) {
            giveMaceBack(shooter);
        } else if (lastKnownLocation != null && lastKnownLocation.getWorld() != null) {
            lastKnownLocation.getWorld().dropItemNaturally(lastKnownLocation, maceItem.clone());
        }
        plugin.getActiveProjectiles().remove(arrowId);
    }

    private void giveMaceBack(Player shooter) {
        PlayerInventory inv = shooter.getInventory();
        ItemStack toReturn = maceItem.clone();

        if (originalSlot >= 0 && originalSlot < inv.getSize()) {
            ItemStack current = inv.getItem(originalSlot);
            if (current == null || current.getType().isAir()) {
                inv.setItem(originalSlot, toReturn);
                return;
            }
        }

        var leftover = inv.addItem(toReturn);
        if (!leftover.isEmpty()) {
            World world = shooter.getWorld();
            Location dropLoc = shooter.getLocation();
            for (ItemStack item : leftover.values()) {
                world.dropItemNaturally(dropLoc, item);
            }
        }
    }

    private void cleanupEntitiesAndTask() {
        if (task != null && !task.isCancelled()) {
            task.cancel();
        }
        if (arrow.isValid() && !arrow.isDead()) {
            arrow.remove();
        }
        if (display != null && display.isValid() && !display.isDead()) {
            display.remove();
        }
    }

    public UUID getShooterId() {
        return shooterId;
    }

    public UUID getArrowId() {
        return arrowId;
    }
}
