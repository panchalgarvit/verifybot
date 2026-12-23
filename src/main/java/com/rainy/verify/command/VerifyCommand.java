package com.rainy.verify.command;

import com.rainy.verify.config.PluginConfig;
import com.rainy.verify.data.VerificationService;
import com.rainy.verify.data.VerificationService.GenerateResult;
import com.rainy.verify.util.Messages;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.event.HoverEvent;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

public class VerifyCommand implements CommandExecutor {

    private final PluginConfig config;
    private final VerificationService verificationService;

    public VerifyCommand(PluginConfig config, VerificationService verificationService) {
        this.config = config;
        this.verificationService = verificationService;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player player)) {
            sender.sendMessage(Messages.parse(config.getPrefix() + "<red>Only players can use /verify.</red>"));
            return true;
        }

        GenerateResult result = verificationService.generateCode(player.getUniqueId().toString(), player.getName());

        switch (result.status()) {
            case ALREADY_LINKED -> player.sendMessage(Messages.parse(
                    config.getPrefix() + "<yellow>Your account is already linked to Discord. Use <white>/unlink</white> first if you want to re-link.</yellow>"
            ));

            case COOLDOWN -> player.sendMessage(Messages.parse(
                    config.getPrefix() + "<yellow>Please wait <white><sec>s</white> before generating another code.</yellow>",
                    "sec", String.valueOf(result.cooldownSeconds())
            ));

            case POOL_EXHAUSTED -> player.sendMessage(Messages.parse(
                    config.getPrefix() + "<red>Could not generate a unique code right now. Please try again shortly.</red>"
            ));

            case SUCCESS -> {
                String code = result.pending().code();
                int minutes = Math.max(1, config.getCodeExpirySeconds() / 60);

                Component codeBadge = Component.text(code, NamedTextColor.AQUA, TextDecoration.BOLD)
                        .clickEvent(ClickEvent.copyToClipboard(code))
                        .hoverEvent(HoverEvent.showText(Component.text("Click to copy your code!", NamedTextColor.GREEN)));

                Component message = Component.empty()
                        .append(Messages.parse(config.getPrefix() + "<gray>Your verification code is </gray>"))
                        .append(codeBadge)
                        .append(Messages.parse(" <dark_gray>(click to copy)</dark_gray>\n"))
                        .append(Messages.parse(config.getPrefix() + "<gray>Go to our Discord verify channel, click <green><bold>Verify</bold></green>, and enter this code. Valid for <white>"
                                + minutes + " minute" + (minutes == 1 ? "" : "s") + "</white>.</gray>"));

                player.sendMessage(message);
            }
        }
        return true;
    }
}
