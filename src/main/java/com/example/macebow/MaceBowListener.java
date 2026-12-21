package com.example.macebow;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.entity.AbstractArrow;
import org.bukkit.entity.Arrow;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityShootBowEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.entity.ProjectileHitEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.util.Vector;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

public final class MaceBowListener implements Listener {

    private final MaceBowPlugin plugin;

    public MaceBowListener(MaceBowPlugin plugin) {
        this.plugin = plugin;
    }

    /**
     * Allows firing the Mace Bow with ZERO arrows in inventory (only a Mace is required).
     * When the player has arrows or is in Creative, vanilla bow drawing still works via EntityShootBowEvent.
     */
    @EventHandler(priority = EventPriority.HIGH)
    public void onPlayerInteract(PlayerInteractEvent event) {
        if (event.getAction() != Action.RIGHT_CLICK_AIR && event.getAction() != Action.RIGHT_CLICK_BLOCK) {
            return;
        }
        if (event.getHand() != EquipmentSlot.HAND && event.getHand() != EquipmentSlot.OFF_HAND) {
            return;
        }
        if (!plugin.getConfig().getBoolean("projectile.allow-no-arrow", true)) {
            return;
        }

        Player shooter = event.getPlayer();
        ItemStack bow = event.getItem();
        if (!isValidBowForPlugin(bow, shooter)) {
            return;
        }

        // If player is in Creative or already has an arrow, let vanilla bow draw handle it cleanly
        if (shooter.getGameMode() == GameMode.CREATIVE || hasAnyArrow(shooter.getInventory())) {
            return;
        }

        // Cancel empty right-click and fire immediately using a carrier arrow (no arrow item needed!)
        event.setCancelled(true);

        if (isOnCooldown(shooter, true)) {
            return;
        }

        int maceSlot = findMaceSlot(shooter.getInventory());
        if (maceSlot == -1) {
            if (plugin.getItems().isMaceBow(bow)) {
                shooter.sendActionBar(Component.text("You need a Mace in your inventory to fire!", NamedTextColor.RED));
                shooter.playSound(shooter.getLocation(), Sound.BLOCK_DISPENSER_FAIL, 0.8f, 0.9f);
            }
            return;
        }

        double launchSpeed = plugin.getConfig().getDouble("projectile.no-arrow-launch-speed", 4.2);
        Vector direction = shooter.getEyeLocation().getDirection().normalize().multiply(launchSpeed);
        Arrow arrow = shooter.launchProjectile(Arrow.class, direction);
        launchMaceWithArrow(shooter, arrow, maceSlot, 1.0);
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
        if (!isValidBowForPlugin(bow, shooter)) {
            return;
        }

        if (isOnCooldown(shooter, true)) {
            event.setCancelled(true);
            return;
        }

        int maceSlot = findMaceSlot(shooter.getInventory());
        if (maceSlot == -1) {
            if (plugin.getItems().isMaceBow(bow)) {
                event.setCancelled(true);
                shooter.sendActionBar(Component.text("You need a Mace in your inventory to fire!", NamedTextColor.RED));
                shooter.playSound(shooter.getLocation(), Sound.BLOCK_DISPENSER_FAIL, 0.8f, 0.9f);
            }
            return;
        }

        // Never consume arrows when firing a Mace Bow
        if (plugin.getConfig().getBoolean("projectile.allow-no-arrow", true)) {
            event.setConsumeItem(false);
        }

        double velocityMultiplier = plugin.getConfig().getDouble("projectile.velocity-multiplier", 1.35);
        launchMaceWithArrow(shooter, arrow, maceSlot, velocityMultiplier);
    }

    private boolean isValidBowForPlugin(ItemStack bow, Player shooter) {
        if (bow == null || bow.getType() != Material.BOW) {
            return false;
        }
        boolean requireCustomBow = plugin.getConfig().getBoolean("require-custom-bow", true);
        if (requireCustomBow && !plugin.getItems().isMaceBow(bow)) {
            return false;
        }
        return shooter.hasPermission("macebow.use");
    }

    private boolean isOnCooldown(Player shooter, boolean notify) {
        double cooldownSeconds = plugin.getConfig().getDouble("cooldown-seconds", 0.5);
        if (cooldownSeconds <= 0.0) {
            return false;
        }
        long now = System.currentTimeMillis();
        Long expiresAt = plugin.getCooldowns().get(shooter.getUniqueId());
        if (expiresAt != null && expiresAt > now) {
            if (notify) {
                double remaining = (expiresAt - now) / 1000.0;
                shooter.sendActionBar(Component.text(
                        String.format("Mace Bow recharging (%.1fs)", remaining), NamedTextColor.RED
                ));
                shooter.playSound(shooter.getLocation(), Sound.BLOCK_DISPENSER_FAIL, 0.7f, 1.2f);
            }
            return true;
        }
        return false;
    }

    private void launchMaceWithArrow(Player shooter, AbstractArrow arrow, int maceSlot, double velocityMultiplier) {
        ItemStack maceItem = shooter.getInventory().getItem(maceSlot);
        if (maceItem == null || maceItem.getType() != Material.MACE) {
            arrow.remove();
            return;
        }

        // Borrow the exact Mace from inventory so it physically shoots out, then snaps straight back on impact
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

        if (velocityMultiplier > 0.0 && velocityMultiplier != 1.0) {
            arrow.setVelocity(arrow.getVelocity().multiply(velocityMultiplier));
        }

        ActiveMaceProjectile active = new ActiveMaceProjectile(plugin, shooter, arrow, launchedMace, maceSlot);
        plugin.getActiveProjectiles().put(arrow.getUniqueId(), active);

        double cooldownSeconds = plugin.getConfig().getDouble("cooldown-seconds", 0.5);
        if (cooldownSeconds > 0.0) {
            plugin.getCooldowns().put(shooter.getUniqueId(), System.currentTimeMillis() + (long) (cooldownSeconds * 1000.0));
        }

        shooter.playSound(shooter.getLocation(), Sound.ENTITY_BREEZE_WIND_BURST, 0.8f, 1.3f);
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
        }

        active.onImpact(impactLoc, event.getHitEntity(), event.getHitBlock());
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onEntityDamageByEntity(EntityDamageByEntityEvent event) {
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

    private boolean hasAnyArrow(PlayerInventory inventory) {
        return inventory.contains(Material.ARROW)
                || inventory.contains(Material.TIPPED_ARROW)
                || inventory.contains(Material.SPECTRAL_ARROW);
    }

    private int findMaceSlot(PlayerInventory inventory) {
        ItemStack offHand = inventory.getItemInOffHand();
        if (offHand.getType() == Material.MACE) {
            return 40;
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
