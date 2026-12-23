package com.rainy.verify.command;

import com.rainy.verify.config.PluginConfig;
import com.rainy.verify.data.LinkedAccount;
import com.rainy.verify.data.VerificationService;
import com.rainy.verify.discord.DiscordBot;
import com.rainy.verify.util.Messages;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

import java.util.Optional;

public class UnlinkCommand implements CommandExecutor {

    private final PluginConfig config;
    private final VerificationService verificationService;
    private final DiscordBot discordBot;

    public UnlinkCommand(PluginConfig config, VerificationService verificationService, DiscordBot discordBot) {
        this.config = config;
        this.verificationService = verificationService;
        this.discordBot = discordBot;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player player)) {
            sender.sendMessage(Messages.parse(config.getPrefix() + "<red>Only players can use /unlink. Staff can use /rv unlink <player|discordId>.</red>"));
            return true;
        }

        Optional<LinkedAccount> removed = verificationService.unlinkByUuid(player.getUniqueId().toString());
        if (removed.isEmpty()) {
            player.sendMessage(Messages.parse(config.getPrefix() + "<yellow>Your account is not currently linked to Discord.</yellow>"));
            return true;
        }

        LinkedAccount account = removed.get();
        discordBot.removeVerifiedRole(account.discordId());

        player.sendMessage(Messages.parse(
                config.getPrefix() + "<green>Successfully unlinked your Minecraft account from Discord.</green>"
        ));
        return true;
    }
}
