package com.example.macebow;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.entity.AbstractArrow;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityShootBowEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.entity.ProjectileHitEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.persistence.PersistentDataType;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

public final class MaceBowListener implements Listener {

    private final MaceBowPlugin plugin;

    public MaceBowListener(MaceBowPlugin plugin) {
        this.plugin = plugin;
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onShootBow(EntityShootBowEvent event) {
        if (!(event.getEntity() instanceof Player shooter)) {
            return;
        }
        if (!(event.getProjectile() instanceof AbstractArrow arrow)) {
            return;
        }

        ItemStack bow = event.getBow();
        boolean requireCustomBow = plugin.getConfig().getBoolean("require-custom-bow", true);
        if (requireCustomBow && !plugin.getItems().isMaceBow(bow)) {
            return;
        }
        if (!shooter.hasPermission("macebow.use")) {
            return;
        }

        // Check cooldown
        double cooldownSeconds = plugin.getConfig().getDouble("cooldown-seconds", 1.5);
        long now = System.currentTimeMillis();
        if (cooldownSeconds > 0.0) {
            Long expiresAt = plugin.getCooldowns().get(shooter.getUniqueId());
            if (expiresAt != null && expiresAt > now) {
                double remaining = (expiresAt - now) / 1000.0;
                event.setCancelled(true);
                shooter.sendActionBar(Component.text(
                        String.format("Mace Bow recharging (%.1fs)", remaining), NamedTextColor.RED
                ));
                shooter.playSound(shooter.getLocation(), Sound.BLOCK_DISPENSER_FAIL, 0.7f, 1.2f);
                return;
            }
        }

        // Locate a Mace in the shooter's inventory (offhand first, then main inventory)
        int maceSlot = findMaceSlot(shooter.getInventory());
        if (maceSlot == -1) {
            if (plugin.getItems().isMaceBow(bow)) {
                event.setCancelled(true);
                shooter.sendActionBar(Component.text("You need a Mace in your inventory to fire!", NamedTextColor.RED));
                shooter.playSound(shooter.getLocation(), Sound.BLOCK_DISPENSER_FAIL, 0.8f, 0.9f);
            }
            return;
        }

        ItemStack maceItem = shooter.getInventory().getItem(maceSlot);
        if (maceItem == null || maceItem.getType() != Material.MACE) {
            return;
        }

        // Borrow the exact Mace item from the shooter's inventory
        ItemStack launchedMace = maceItem.clone();
        launchedMace.setAmount(1);
        if (maceItem.getAmount() > 1) {
            maceItem.setAmount(maceItem.getAmount() - 1);
            shooter.getInventory().setItem(maceSlot, maceItem);
        } else {
            shooter.getInventory().setItem(maceSlot, null);
        }

        // Tag the carrier arrow and disable vanilla arrow damage / pickup
        arrow.getPersistentDataContainer().set(plugin.getMaceProjectileKey(), PersistentDataType.BYTE, (byte) 1);
        arrow.setPickupStatus(AbstractArrow.PickupStatus.DISALLOWED);
        arrow.setDamage(0.0);
        arrow.setSilent(true);

        double velocityMultiplier = plugin.getConfig().getDouble("projectile.velocity-multiplier", 0.95);
        if (velocityMultiplier > 0.0) {
            arrow.setVelocity(arrow.getVelocity().multiply(velocityMultiplier));
        }

        ActiveMaceProjectile active = new ActiveMaceProjectile(plugin, shooter, arrow, launchedMace, maceSlot);
        plugin.getActiveProjectiles().put(arrow.getUniqueId(), active);

        if (cooldownSeconds > 0.0) {
            plugin.getCooldowns().put(shooter.getUniqueId(), now + (long) (cooldownSeconds * 1000.0));
        }

        shooter.playSound(shooter.getLocation(), Sound.ENTITY_BREEZE_WIND_BURST, 0.7f, 1.35f);
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onProjectileHit(ProjectileHitEvent event) {
        Entity projectile = event.getEntity();
        ActiveMaceProjectile active = plugin.getActiveProjectiles().get(projectile.getUniqueId());
        if (active == null) {
            return;
        }

        Location impactLoc = projectile.getLocation();
        if (event.getHitEntity() != null) {
            impactLoc = event.getHitEntity().getLocation().add(0, event.getHitEntity().getHeight() * 0.5, 0);
        } else if (event.getHitBlock() != null) {
            impactLoc = projectile.getLocation();
        }

        active.onImpact(impactLoc, event.getHitEntity(), event.getHitBlock());
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onEntityDamageByEntity(EntityDamageByEntityEvent event) {
        // Suppress vanilla arrow damage/knockback from the carrier arrow; custom logic handles impact
        if (event.getDamager() instanceof AbstractArrow arrow
                && arrow.getPersistentDataContainer().has(plugin.getMaceProjectileKey(), PersistentDataType.BYTE)) {
            event.setCancelled(true);
        }
    }

    @EventHandler
    public void onPlayerQuit(PlayerQuitEvent event) {
        returnAllForPlayer(event.getPlayer().getUniqueId());
        plugin.getCooldowns().remove(event.getPlayer().getUniqueId());
    }

    @EventHandler
    public void onPlayerDeath(PlayerDeathEvent event) {
        returnAllForPlayer(event.getEntity().getUniqueId());
    }

    private void returnAllForPlayer(UUID playerId) {
        List<ActiveMaceProjectile> toReturn = new ArrayList<>();
        for (ActiveMaceProjectile projectile : plugin.getActiveProjectiles().values()) {
            if (projectile.getShooterId().equals(playerId)) {
                toReturn.add(projectile);
            }
        }
        for (ActiveMaceProjectile projectile : toReturn) {
            projectile.forceReturnImmediate();
        }
    }

    private int findMaceSlot(PlayerInventory inventory) {
        ItemStack offHand = inventory.getItemInOffHand();
        if (offHand.getType() == Material.MACE) {
            return 40; // Bukkit PlayerInventory offhand slot index
        }
        for (int i = 0; i < 36; i++) {
            ItemStack item = inventory.getItem(i);
            if (item != null && item.getType() == Material.MACE) {
                return i;
            }
        }
        return -1;
    }
}
