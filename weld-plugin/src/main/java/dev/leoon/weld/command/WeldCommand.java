package dev.leoon.weld.command;

import dev.leoon.weld.WeldPlugin;
import dev.leoon.weld.loader.ReloadResult;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.jetbrains.annotations.NotNull;

import java.io.File;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

public final class WeldCommand implements CommandExecutor, TabCompleter {

    private static final List<String> SUBCOMMANDS = Arrays.asList("status", "reload", "list", "version");

    private final WeldPlugin weld;

    public WeldCommand(WeldPlugin weld) {
        this.weld = weld;
    }

    @Override
    public boolean onCommand(@NotNull CommandSender sender, @NotNull Command command,
                             @NotNull String label, @NotNull String[] args) {
        if (!sender.hasPermission("weld.admin")) {
            sender.sendMessage("§cYou don't have permission to use Weld.");
            return true;
        }

        if (args.length == 0) {
            sendHelp(sender);
            return true;
        }

        switch (args[0].toLowerCase(Locale.ROOT)) {
            case "status" -> handleStatus(sender);
            case "reload" -> handleReload(sender, args);
            case "list"   -> handleList(sender);
            case "version" -> sender.sendMessage("§6[Weld] §fversion " + weld.getDescription().getVersion());
            default -> sendHelp(sender);
        }
        return true;
    }

    private void handleStatus(CommandSender sender) {
        sender.sendMessage("§6=== Weld ===");
        sender.sendMessage("§7Version: §f" + weld.getDescription().getVersion());
        sender.sendMessage("§7Incoming dir: §f" + weld.incomingDir());
        sender.sendMessage("§7Debounce: §f" + weld.weldConfig().debounceMs() + "ms");
        sender.sendMessage("§7Broadcast reloads: §f" + weld.weldConfig().broadcastReloads());
    }

    private void handleReload(CommandSender sender, String[] args) {
        if (args.length < 2) {
            sender.sendMessage("§cUsage: /weld reload <jar-filename>");
            return;
        }
        File file = weld.incomingDir().resolve(args[1]).toFile();
        if (!file.isFile()) {
            sender.sendMessage("§cFile not found in incoming: " + file.getName());
            return;
        }
        ReloadResult result = weld.reloader().reload(file);
        if (result.success()) {
            sender.sendMessage("§a[Weld] Reloaded " + result.pluginName() + " in " + result.millis() + "ms");
        } else {
            sender.sendMessage("§c[Weld] Reload failed: " + result.error());
        }
    }

    private void handleList(CommandSender sender) {
        File[] jars = weld.incomingDir().toFile().listFiles((d, n) -> n.toLowerCase().endsWith(".jar"));
        if (jars == null || jars.length == 0) {
            sender.sendMessage("§7[Weld] Incoming folder is empty.");
            return;
        }
        sender.sendMessage("§6[Weld] §fJARs in incoming:");
        for (File j : jars) {
            sender.sendMessage("§7  - §f" + j.getName() + " §8(" + j.length() + " bytes)");
        }
    }

    private void sendHelp(CommandSender sender) {
        sender.sendMessage("§6=== Weld ===");
        sender.sendMessage("§e/weld status §7— show watcher status");
        sender.sendMessage("§e/weld list §7— list JARs in the incoming folder");
        sender.sendMessage("§e/weld reload <jar> §7— manually reload a JAR");
        sender.sendMessage("§e/weld version §7— show version");
    }

    @Override
    public List<String> onTabComplete(@NotNull CommandSender sender, @NotNull Command command,
                                      @NotNull String alias, @NotNull String[] args) {
        if (!sender.hasPermission("weld.admin")) return List.of();

        if (args.length == 1) {
            List<String> out = new ArrayList<>();
            for (String s : SUBCOMMANDS) {
                if (s.startsWith(args[0].toLowerCase(Locale.ROOT))) out.add(s);
            }
            return out;
        }
        if (args.length == 2 && args[0].equalsIgnoreCase("reload")) {
            File[] jars = weld.incomingDir().toFile().listFiles((d, n) -> n.toLowerCase().endsWith(".jar"));
            if (jars == null) return List.of();
            List<String> out = new ArrayList<>();
            String prefix = args[1].toLowerCase(Locale.ROOT);
            for (File j : jars) {
                if (j.getName().toLowerCase(Locale.ROOT).startsWith(prefix)) out.add(j.getName());
            }
            return out;
        }
        return List.of();
    }
}
