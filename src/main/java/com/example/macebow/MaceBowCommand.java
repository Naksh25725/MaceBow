package com.example.macebow;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

public final class MaceBowCommand implements CommandExecutor, TabCompleter {

    private final MaceBowPlugin plugin;

    public MaceBowCommand(MaceBowPlugin plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(
            @NotNull CommandSender sender,
            @NotNull Command command,
            @NotNull String label,
            @NotNull String[] args
    ) {
        if (!sender.hasPermission("macebow.admin")) {
            sender.sendMessage(Component.text("You do not have permission to use this command.", NamedTextColor.RED));
            return true;
        }

        if (args.length == 0) {
            sender.sendMessage(Component.text("Usage: /" + label + " <give [player] | reload>", NamedTextColor.YELLOW));
            return true;
        }

        String sub = args[0].toLowerCase(Locale.ROOT);
        switch (sub) {
            case "give" -> handleGive(sender, args);
            case "reload" -> {
                plugin.reloadPluginConfig();
                sender.sendMessage(Component.text("MaceBow configuration reloaded.", NamedTextColor.GREEN));
            }
            default -> sender.sendMessage(Component.text("Usage: /" + label + " <give [player] | reload>", NamedTextColor.YELLOW));
        }
        return true;
    }

    private void handleGive(CommandSender sender, String[] args) {
        Player target;
        if (args.length >= 2) {
            target = Bukkit.getPlayerExact(args[1]);
            if (target == null) {
                sender.sendMessage(Component.text("Player not found: " + args[1], NamedTextColor.RED));
                return;
            }
        } else if (sender instanceof Player player) {
            target = player;
        } else {
            sender.sendMessage(Component.text("Console must specify a player: /macebow give <player>", NamedTextColor.RED));
            return;
        }

        ItemStack maceBow = plugin.getItems().createMaceBow();
        var leftover = target.getInventory().addItem(maceBow);
        if (!leftover.isEmpty()) {
            leftover.values().forEach(item -> target.getWorld().dropItemNaturally(target.getLocation(), item));
        }

        target.sendMessage(Component.text("You received a Mace Bow!", NamedTextColor.GOLD));
        if (!target.equals(sender)) {
            sender.sendMessage(Component.text("Gave a Mace Bow to " + target.getName() + ".", NamedTextColor.GREEN));
        }
    }

    @Override
    public @Nullable List<String> onTabComplete(
            @NotNull CommandSender sender,
            @NotNull Command command,
            @NotNull String alias,
            @NotNull String[] args
    ) {
        if (!sender.hasPermission("macebow.admin")) {
            return List.of();
        }
        if (args.length == 1) {
            String prefix = args[0].toLowerCase(Locale.ROOT);
            List<String> matches = new ArrayList<>();
            for (String option : List.of("give", "reload")) {
                if (option.startsWith(prefix)) {
                    matches.add(option);
                }
            }
            return matches;
        }
        if (args.length == 2 && args[0].equalsIgnoreCase("give")) {
            String prefix = args[1].toLowerCase(Locale.ROOT);
            List<String> players = new ArrayList<>();
            for (Player player : Bukkit.getOnlinePlayers()) {
                if (player.getName().toLowerCase(Locale.ROOT).startsWith(prefix)) {
                    players.add(player.getName());
                }
            }
            return players;
        }
        return List.of();
    }
}
