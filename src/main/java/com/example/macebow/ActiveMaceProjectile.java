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
    private int returnTicks = 0;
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
            entity.setGlowing(true);
            entity.setShadowRadius(0.45f);
            entity.setShadowStrength(0.75f);
            entity.setInterpolationDuration(1);
            entity.setInterpolationDelay(0);
            entity.setTransformation(new Transformation(
                    new Vector3f(0f, 0f, 0f),
                    new AxisAngle4f(0f, 0f, 0f, 1f),
                    new Vector3f(1.6f, 1.6f, 1.6f),
                    new AxisAngle4f(0f, 0f, 0f, 1f)
            ));
        });
    }

    private void startTrackingTask() {
        int maxFlightTicks = plugin.getConfig().getInt("projectile.max-flight-ticks", 30);
        double returnSpeed = Math.max(0.5, plugin.getConfig().getDouble("projectile.return-speed", 5.5));
        int maxReturnTicks = Math.max(1, plugin.getConfig().getInt("projectile.max-return-ticks", 6));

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
                    handleReturnTick(returnSpeed, maxReturnTicks);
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
        if (arrow.isInBlock()) {
            onImpact(arrow.getLocation(), null, arrow.getAttachedBlock());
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
            Particle.DustOptions purpleDust = new Particle.DustOptions(Color.fromRGB(170, 55, 255), 1.35f);
            Particle.DustOptions cyanDust = new Particle.DustOptions(Color.fromRGB(0, 235, 255), 1.2f);
            // Spiral helix trail
            double angle = ticksLived * 0.9;
            double offset = 0.42;
            Location h1 = arrowLoc.clone().add(Math.cos(angle) * offset, Math.sin(angle) * offset, 0);
            Location h2 = arrowLoc.clone().add(Math.cos(angle + Math.PI) * offset, Math.sin(angle + Math.PI) * offset, 0);
            world.spawnParticle(Particle.DUST, h1, 1, 0.03, 0.03, 0.03, 0.0, purpleDust);
            world.spawnParticle(Particle.DUST, h2, 1, 0.03, 0.03, 0.03, 0.0, cyanDust);
            world.spawnParticle(Particle.ELECTRIC_SPARK, arrowLoc, 5, 0.16, 0.16, 0.16, 0.06);
            world.spawnParticle(Particle.SOUL_FIRE_FLAME, arrowLoc, 3, 0.08, 0.08, 0.08, 0.02);
            world.spawnParticle(Particle.END_ROD, arrowLoc, 1, 0.05, 0.05, 0.05, 0.01);
            if (windBurstLevel > 0) {
                world.spawnParticle(Particle.CRIT, arrowLoc, 4, 0.14, 0.14, 0.14, 0.08);
            }
        }

        if (ticksLived >= maxFlightTicks || arrowLoc.getY() < arrowLoc.getWorld().getMinHeight() - 16) {
            beginReturn(arrowLoc);
        }
    }

    private void handleReturnTick(double returnSpeed, int maxReturnTicks) {
        Player shooter = plugin.getServer().getPlayer(shooterId);
        if (shooter == null || !shooter.isOnline() || shooter.isDead()) {
            forceReturnImmediate();
            return;
        }

        returnTicks++;

        Location targetLoc = shooter.getLocation().add(0, 1.0, 0);
        if (lastKnownLocation.getWorld() == null
                || !lastKnownLocation.getWorld().equals(targetLoc.getWorld())) {
            forceReturnImmediate();
            return;
        }

        Vector toShooter = targetLoc.toVector().subtract(lastKnownLocation.toVector());
        double distance = toShooter.length();

        if (distance <= Math.max(1.8, returnSpeed + 0.5) || returnTicks >= maxReturnTicks) {
            completeReturn(shooter);
            return;
        }

        Vector step = toShooter.normalize().multiply(returnSpeed);
        lastKnownLocation.add(step);
        updateDisplayTransform(lastKnownLocation, step, 1.1f);

        Particle.DustOptions cyanDust = new Particle.DustOptions(Color.fromRGB(0, 235, 255), 1.35f);
        Particle.DustOptions purpleDust = new Particle.DustOptions(Color.fromRGB(170, 55, 255), 1.25f);
        lastKnownLocation.getWorld().spawnParticle(
                Particle.ELECTRIC_SPARK, lastKnownLocation, 6, 0.16, 0.16, 0.16, 0.06
        );
        lastKnownLocation.getWorld().spawnParticle(
                Particle.DUST, lastKnownLocation, 2, 0.08, 0.08, 0.08, 0.0, cyanDust
        );
        lastKnownLocation.getWorld().spawnParticle(
                Particle.DUST, lastKnownLocation, 2, 0.08, 0.08, 0.08, 0.0, purpleDust
        );
        lastKnownLocation.getWorld().spawnParticle(
                Particle.END_ROD, lastKnownLocation, 2, 0.06, 0.06, 0.06, 0.02
        );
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
                new Vector3f(1.6f, 1.6f, 1.6f),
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

        double baseDamage = cfg.getDouble("damage.base", 50.0);
        double directHitBonus = cfg.getDouble("damage.direct-hit-bonus", 20.0);
        double minDirectHpDamage = cfg.getDouble("damage.min-direct-hp-damage", 18.0);
        double fallBonusPerBlock = cfg.getDouble("damage.fall-bonus-per-block", 5.0);
        double maxFallBonus = cfg.getDouble("damage.max-fall-bonus", 100.0);
        double densityPerBlock = cfg.getDouble("damage.density-bonus-per-block", 1.5);
        double breachArmorFactor = cfg.getDouble("damage.breach-armor-factor", 0.15);
        double aoeMultiplier = cfg.getDouble("damage.aoe-multiplier", 1.0);

        double aoeRadius = cfg.getDouble("aoe.radius", 6.0);
        double horizontalKnockback = cfg.getDouble("aoe.horizontal-knockback", 1.45);
        double verticalBoost = cfg.getDouble("aoe.vertical-boost", 0.6);
        double windBurstKbPerLevel = cfg.getDouble("aoe.wind-burst-knockback-per-level", 0.4);

        boolean friendlyFire = cfg.getBoolean("friendly-fire", true);

        double dropHeight = Math.max(0.0, peakY - impactLoc.getY());
        double fallBonus = Math.min(maxFallBonus, dropHeight * (fallBonusPerBlock + (densityLevel * densityPerBlock)));
        double smashPower = baseDamage + fallBonus;
        boolean heavyHit = dropHeight >= 4.0 || densityLevel >= 2 || true;

        // Direct hit damage (guaranteed minimum HP damage for reliable 2-hit kills even through armor)
        UUID directTargetId = null;
        if (hitEntity instanceof LivingEntity directTarget && canDamage(shooter, directTarget, friendlyFire)) {
            directTargetId = directTarget.getUniqueId();
            double healthBefore = directTarget.getHealth();
            double totalDirect = smashPower + directHitBonus + computeBreachBonus(directTarget, breachArmorFactor);
            applyDamage(directTarget, shooter, totalDirect);
            if (!directTarget.isDead() && minDirectHpDamage > 0.0) {
                double hpDealt = healthBefore - directTarget.getHealth();
                if (hpDealt < minDirectHpDamage) {
                    double deficit = minDirectHpDamage - hpDealt;
                    double nextHealth = Math.max(0.0, directTarget.getHealth() - deficit);
                    if (nextHealth <= 0.0 && shooter != null && shooter.isOnline()) {
                        directTarget.damage(totalDirect * 2.0, shooter);
                    } else {
                        directTarget.setHealth(nextHealth);
                    }
                }
            }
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

        if (cfg.getBoolean("projectile.damage-durability", false)) {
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

        world.spawnParticle(Particle.FLASH, impactLoc, 2, 0.1, 0.1, 0.1, 0.0);
        world.spawnParticle(Particle.GUST_EMITTER_LARGE, impactLoc, 2, 0.25, 0.15, 0.25, 0.0);
        world.spawnParticle(Particle.GUST_EMITTER_SMALL, impactLoc, 2 + windBurstLevel, 0.35, 0.15, 0.35, 0.0);
        world.spawnParticle(Particle.EXPLOSION, impactLoc, 4, 0.55, 0.35, 0.55, 0.0);
        world.spawnParticle(Particle.ELECTRIC_SPARK, impactLoc, 55, 1.35, 0.85, 1.35, 0.38);
        world.spawnParticle(Particle.SOUL_FIRE_FLAME, impactLoc, 35, 1.1, 0.5, 1.1, 0.18);
        world.spawnParticle(Particle.TOTEM_OF_UNDYING, impactLoc, 25, 0.8, 0.6, 0.8, 0.25);
        world.spawnParticle(Particle.CRIT, impactLoc, 30, 0.85, 0.55, 0.85, 0.25);

        // Vertical shockwave pillar on impact
        for (int y = 0; y < 8; y++) {
            Location pillarLoc = impactLoc.clone().add(0, y * 0.65, 0);
            world.spawnParticle(Particle.END_ROD, pillarLoc, 2, 0.15, 0.1, 0.15, 0.02);
            world.spawnParticle(Particle.ELECTRIC_SPARK, pillarLoc, 3, 0.25, 0.1, 0.25, 0.05);
        }

        // Double expanding ring (purple outer + cyan inner) + block debris
        Block debrisBlock = hitBlock;
        if (debrisBlock == null || debrisBlock.getType().isAir()) {
            debrisBlock = impactLoc.clone().subtract(0, 0.6, 0).getBlock();
        }
        Particle.DustOptions purpleRing = new Particle.DustOptions(Color.fromRGB(170, 55, 255), 1.5f);
        Particle.DustOptions cyanRing = new Particle.DustOptions(Color.fromRGB(0, 235, 255), 1.3f);
        int points = Math.max(18, (int) (radius * 5));
        for (int i = 0; i < points; i++) {
            double angle = (2.0 * Math.PI * i) / points;
            double outerDist = radius * 0.78;
            double innerDist = radius * 0.42;
            Location outerLoc = impactLoc.clone().add(Math.cos(angle) * outerDist, 0.2, Math.sin(angle) * outerDist);
            Location innerLoc = impactLoc.clone().add(Math.cos(angle) * innerDist, 0.25, Math.sin(angle) * innerDist);
            world.spawnParticle(Particle.DUST, outerLoc, 1, 0.05, 0.05, 0.05, 0.0, purpleRing);
            world.spawnParticle(Particle.DUST, innerLoc, 1, 0.04, 0.04, 0.04, 0.0, cyanRing);
            if (!debrisBlock.getType().isAir()) {
                world.spawnParticle(Particle.BLOCK, outerLoc, 3, 0.15, 0.05, 0.15, 0.08, debrisBlock.getBlockData());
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
        returnTicks = 0;
        if (startLoc != null) {
            lastKnownLocation = startLoc.clone();
        }
        if (arrow.isValid() && !arrow.isDead()) {
            arrow.remove();
        }
        // Only skip the return animation if explicitly configured true
        if (plugin.getConfig().getBoolean("projectile.instant-return", false)) {
            Player shooter = plugin.getServer().getPlayer(shooterId);
            if (shooter != null && shooter.isOnline()) {
                completeReturn(shooter);
                return;
            }
        }
    }

    private void completeReturn(Player shooter) {
        if (completed) {
            return;
        }
        completed = true;
        cleanupEntitiesAndTask();

        giveMaceBack(shooter);
        Location catchLoc = shooter.getLocation().add(0, 1.1, 0);
        shooter.getWorld().playSound(catchLoc, Sound.ITEM_TRIDENT_RETURN, 1.0f, 1.2f);
        shooter.getWorld().spawnParticle(Particle.ELECTRIC_SPARK, catchLoc, 10, 0.25, 0.25, 0.25, 0.12);
        shooter.getWorld().spawnParticle(
                Particle.DUST, catchLoc, 6, 0.2, 0.2, 0.2, 0.0,
                new Particle.DustOptions(Color.fromRGB(0, 235, 255), 1.25f)
        );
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
