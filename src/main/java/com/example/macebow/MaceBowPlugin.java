package com.example.macebow;

import org.bukkit.NamespacedKey;
import org.bukkit.command.PluginCommand;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public final class MaceBowPlugin extends JavaPlugin {

    private NamespacedKey maceBowKey;
    private NamespacedKey maceProjectileKey;
    private NamespacedKey recipeKey;
    private MaceBowItems items;
    private final Map<UUID, ActiveMaceProjectile> activeProjectiles = new ConcurrentHashMap<>();
    private final Map<UUID, Long> cooldowns = new ConcurrentHashMap<>();

    @Override
    public void onEnable() {
        saveDefaultConfig();

        this.maceBowKey = new NamespacedKey(this, "mace_bow");
        this.maceProjectileKey = new NamespacedKey(this, "mace_projectile");
        this.recipeKey = new NamespacedKey(this, "mace_bow_recipe");
        this.items = new MaceBowItems(this);

        registerRecipeIfEnabled();

        getServer().getPluginManager().registerEvents(new MaceBowListener(this), this);

        PluginCommand command = getCommand("macebow");
        if (command != null) {
            MaceBowCommand executor = new MaceBowCommand(this);
            command.setExecutor(executor);
            command.setTabCompleter(executor);
        }

        getLogger().info("MaceBow v" + getDescription().getVersion() + " enabled!");
    }

    @Override
    public void onDisable() {
        // Safely return every in-flight mace so no player ever loses their item on shutdown/reload
        for (ActiveMaceProjectile projectile : activeProjectiles.values()) {
            projectile.forceReturnImmediate();
        }
        activeProjectiles.clear();
        cooldowns.clear();

        if (recipeKey != null) {
            getServer().removeRecipe(recipeKey);
        }

        getLogger().info("MaceBow disabled; all in-flight maces returned.");
    }

    public void reloadPluginConfig() {
        reloadConfig();
        getServer().removeRecipe(recipeKey);
        registerRecipeIfEnabled();
    }

    private void registerRecipeIfEnabled() {
        if (getConfig().getBoolean("crafting.enabled", true)) {
            items.registerRecipe(recipeKey);
        }
    }

    public NamespacedKey getMaceBowKey() {
        return maceBowKey;
    }

    public NamespacedKey getMaceProjectileKey() {
        return maceProjectileKey;
    }

    public MaceBowItems getItems() {
        return items;
    }

    public Map<UUID, ActiveMaceProjectile> getActiveProjectiles() {
        return activeProjectiles;
    }

    public Map<UUID, Long> getCooldowns() {
        return cooldowns;
    }
}
