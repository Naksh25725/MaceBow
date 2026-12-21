package com.example.macebow;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.ShapedRecipe;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;

import java.util.List;

public final class MaceBowItems {

    private final MaceBowPlugin plugin;

    public MaceBowItems(MaceBowPlugin plugin) {
        this.plugin = plugin;
    }

    public ItemStack createMaceBow() {
        ItemStack bow = new ItemStack(Material.BOW);
        ItemMeta meta = bow.getItemMeta();
        if (meta != null) {
            meta.displayName(Component.text("Mace Bow", NamedTextColor.GOLD)
                    .decoration(TextDecoration.ITALIC, false)
                    .decoration(TextDecoration.BOLD, true));

            meta.lore(List.of(
                    Component.text("Launches a Mace from your inventory.", NamedTextColor.GRAY)
                            .decoration(TextDecoration.ITALIC, false),
                    Component.text("Triggers AoE smash damage on impact", NamedTextColor.GRAY)
                            .decoration(TextDecoration.ITALIC, false),
                    Component.text("and automatically returns to you.", NamedTextColor.GRAY)
                            .decoration(TextDecoration.ITALIC, false),
                    Component.empty(),
                    Component.text("No arrows needed — only a Mace!", NamedTextColor.LIGHT_PURPLE)
                            .decoration(TextDecoration.ITALIC, false),
                    Component.text("Supports Density, Breach & Wind Burst", NamedTextColor.AQUA)
                            .decoration(TextDecoration.ITALIC, false)
            ));

            meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES);
            meta.getPersistentDataContainer().set(plugin.getMaceBowKey(), PersistentDataType.BYTE, (byte) 1);
            bow.setItemMeta(meta);
        }
        return bow;
    }

    public boolean isMaceBow(ItemStack item) {
        if (item == null || item.getType() != Material.BOW || !item.hasItemMeta()) {
            return false;
        }
        ItemMeta meta = item.getItemMeta();
        if (meta == null) {
            return false;
        }
        return meta.getPersistentDataContainer().has(plugin.getMaceBowKey(), PersistentDataType.BYTE);
    }

    public void registerRecipe(NamespacedKey recipeKey) {
        ShapedRecipe recipe = new ShapedRecipe(recipeKey, createMaceBow());
        recipe.shape(" H ", "RBR", " S ");
        recipe.setIngredient('H', Material.HEAVY_CORE);
        recipe.setIngredient('R', Material.BREEZE_ROD);
        recipe.setIngredient('B', Material.BOW);
        recipe.setIngredient('S', Material.STRING);
        plugin.getServer().addRecipe(recipe);
    }
}
