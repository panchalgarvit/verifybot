package com.rainy.verify.command;

import com.rainy.verify.RainyVerifyPlugin;
import com.rainy.verify.config.PluginConfig;
import com.rainy.verify.data.LinkedAccount;
import com.rainy.verify.data.VerificationService;
import com.rainy.verify.discord.DiscordBot;
import com.rainy.verify.util.Messages;
import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;

import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

public class AdminCommand implements CommandExecutor, TabCompleter {

    private static final DateTimeFormatter DATE_FMT =
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm").withZone(ZoneId.systemDefault());

    private final RainyVerifyPlugin plugin;
    private final PluginConfig config;
    private final VerificationService verificationService;
    private final DiscordBot discordBot;

    public AdminCommand(RainyVerifyPlugin plugin, PluginConfig config, VerificationService verificationService, DiscordBot discordBot) {
        this.plugin = plugin;
        this.config = config;
        this.verificationService = verificationService;
        this.discordBot = discordBot;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!sender.hasPermission("rainyverify.admin")) {
            sender.sendMessage(Messages.parse(config.getPrefix() + "<red>You do not have permission to use this command.</red>"));
            return true;
        }

        if (args.length == 0) {
            sendHelp(sender, label);
            return true;
        }

        switch (args[0].toLowerCase(Locale.ROOT)) {
            case "unlink", "forceunlink" -> {
                if (args.length < 2) {
                    sender.sendMessage(Messages.parse(config.getPrefix() + "<red>Usage: /" + label + " unlink <player|uuid|discordId></red>"));
                    return true;
                }
                String target = args[1];
                Optional<LinkedAccount> removed = verificationService.forceUnlink(target);
                if (removed.isEmpty()) {
                    sender.sendMessage(Messages.parse(
                            config.getPrefix() + "<yellow>No linked account found for <white><target></white>.</yellow>",
                            "target", target
                    ));
                    return true;
                }
                LinkedAccount account = removed.get();
                discordBot.removeVerifiedRole(account.discordId());
                plugin.notifyPlayerUnlinked(account.mcUuid(), true);

                sender.sendMessage(Messages.parse(
                        config.getPrefix() + "<green>Force-unlinked <white>" + account.mcName()
                                + "</white> from Discord ID <white>" + account.discordId() + "</white>.</green>"
                ));
                plugin.getLogger().info(sender.getName() + " force-unlinked MC '" + account.mcName() + "' <-> Discord " + account.discordId() + ".");
            }

            case "info" -> {
                if (args.length < 2) {
                    sender.sendMessage(Messages.parse(config.getPrefix() + "<red>Usage: /" + label + " info <player|uuid|discordId></red>"));
                    return true;
                }
                Optional<LinkedAccount> found = verificationService.getStore().findByAny(args[1]);
                if (found.isEmpty()) {
                    sender.sendMessage(Messages.parse(
                            config.getPrefix() + "<yellow>No linked account found for <white><target></white>.</yellow>",
                            "target", args[1]
                    ));
                    return true;
                }
                LinkedAccount a = found.get();
                sender.sendMessage(Messages.parse(
                        config.getPrefix() + "<gray>Linked: <white>" + a.mcName()
                                + "</white> <dark_gray>(" + a.mcUuid() + ")</dark_gray> ↔ Discord <aqua>"
                                + a.discordId() + "</aqua> <dark_gray>[" + DATE_FMT.format(Instant.ofEpochMilli(a.linkedAtMillis())) + "]</dark_gray></gray>"
                ));
            }

            case "panel" -> {
                if (!discordBot.isOnline()) {
                    sender.sendMessage(Messages.parse(config.getPrefix() + "<red>Discord bot is not connected right now.</red>"));
                    return true;
                }
                discordBot.ensurePanel(true);
                sender.sendMessage(Messages.parse(config.getPrefix() + "<green>Posting a new verification panel in the configured Discord channel.</green>"));
            }

            case "reload" -> {
                plugin.reloadEverything();
                sender.sendMessage(Messages.parse(config.getPrefix() + "<green>Reloaded RainyVerify config and refreshed the Discord bot.</green>"));
            }

            case "status" -> sender.sendMessage(Messages.parse(
                    config.getPrefix() + "<gray>Bot: " + (discordBot.isOnline() ? "<green>Online</green>" : "<red>Offline</red>")
                            + " <dark_gray>|</dark_gray> Linked accounts: <aqua>" + verificationService.getStore().count() + "</aqua></gray>"
            ));

            default -> sendHelp(sender, label);
        }
        return true;
    }

    private void sendHelp(CommandSender sender, String label) {
        sender.sendMessage(Messages.parse(config.getPrefix() + "<white>Admin Commands:</white>"));
        sender.sendMessage(Messages.parse(" <dark_gray>•</dark_gray> <aqua>/" + label + " unlink <player|uuid|discordId></aqua> <gray>- Force-unlink an account</gray>"));
        sender.sendMessage(Messages.parse(" <dark_gray>•</dark_gray> <aqua>/" + label + " info <player|uuid|discordId></aqua> <gray>- View link info</gray>"));
        sender.sendMessage(Messages.parse(" <dark_gray>•</dark_gray> <aqua>/" + label + " panel</aqua> <gray>- Post a fresh verify panel</gray>"));
        sender.sendMessage(Messages.parse(" <dark_gray>•</dark_gray> <aqua>/" + label + " status</aqua> <gray>- Show bot & link count</gray>"));
        sender.sendMessage(Messages.parse(" <dark_gray>•</dark_gray> <aqua>/" + label + " reload</aqua> <gray>- Reload config & reconnect bot</gray>"));
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (!sender.hasPermission("rainyverify.admin")) {
            return List.of();
        }
        if (args.length == 1) {
            String prefix = args[0].toLowerCase(Locale.ROOT);
            List<String> subs = List.of("unlink", "info", "panel", "status", "reload");
            List<String> out = new ArrayList<>();
            for (String s : subs) {
                if (s.startsWith(prefix)) {
                    out.add(s);
                }
            }
            return out;
        }
        if (args.length == 2 && (args[0].equalsIgnoreCase("unlink")
                || args[0].equalsIgnoreCase("forceunlink")
                || args[0].equalsIgnoreCase("info"))) {
            String prefix = args[1].toLowerCase(Locale.ROOT);
            List<String> out = new ArrayList<>();
            for (Player p : Bukkit.getOnlinePlayers()) {
                if (p.getName().toLowerCase(Locale.ROOT).startsWith(prefix)) {
                    out.add(p.getName());
                }
            }
            return out;
        }
        return List.of();
    }
}
