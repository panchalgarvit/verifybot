package com.rainy.verify;

import com.rainy.verify.command.AdminCommand;
import com.rainy.verify.command.UnlinkCommand;
import com.rainy.verify.command.VerifyCommand;
import com.rainy.verify.config.PluginConfig;
import com.rainy.verify.data.LinkStore;
import com.rainy.verify.data.VerificationService;
import com.rainy.verify.discord.DiscordBot;
import com.rainy.verify.util.ConsoleBanner;
import com.rainy.verify.util.Messages;
import org.bukkit.Bukkit;
import org.bukkit.command.PluginCommand;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.UUID;

public final class RainyVerifyPlugin extends JavaPlugin {

    private PluginConfig pluginConfig;
    private LinkStore linkStore;
    private VerificationService verificationService;
    private DiscordBot discordBot;

    @Override
    public void onEnable() {
        // Console-only gradient RGB "RAINY" watermark
        ConsoleBanner.print(getPluginMeta().getVersion());

        saveDefaultConfig();
        this.pluginConfig = new PluginConfig(this);
        this.linkStore = new LinkStore(getDataFolder().toPath(), getLogger());
        this.linkStore.load();

        this.verificationService = new VerificationService(linkStore, pluginConfig);
        this.discordBot = new DiscordBot(this, pluginConfig, verificationService);

        registerCommands();
        this.discordBot.startAsync();

        getLogger().info("RainyVerify enabled (Paper 26.3, cracked/offline-mode compatible).");
    }

    @Override
    public void onDisable() {
        if (this.discordBot != null) {
            this.discordBot.shutdown();
        }
        if (this.linkStore != null) {
            this.linkStore.save();
        }
        getLogger().info("RainyVerify disabled.");
    }

    public void reloadEverything() {
        String oldToken = pluginConfig.getBotToken();
        String oldGuild = pluginConfig.getGuildId();

        pluginConfig.reload();

        boolean needsRestart = !discordBot.isOnline()
                || !oldToken.equals(pluginConfig.getBotToken())
                || !oldGuild.equals(pluginConfig.getGuildId());

        if (needsRestart) {
            discordBot.shutdown();
            discordBot.startAsync();
        } else {
            discordBot.updatePresence();
            discordBot.ensurePanel(false);
        }
    }

    public void notifyPlayerLinked(String mcUuid, String discordUsername) {
        UUID uuid;
        try {
            uuid = UUID.fromString(mcUuid);
        } catch (IllegalArgumentException ignored) {
            return;
        }
        Bukkit.getScheduler().runTask(this, () -> {
            Player player = Bukkit.getPlayer(uuid);
            if (player != null && player.isOnline()) {
                player.sendMessage(Messages.parse(
                        pluginConfig.getPrefix() + "<green>Your account is now linked with Discord user <white><user></white>!</green>",
                        "user", discordUsername
                ));
            }
        });
    }

    public void notifyPlayerUnlinked(String mcUuid, boolean byStaff) {
        UUID uuid;
        try {
            uuid = UUID.fromString(mcUuid);
        } catch (IllegalArgumentException ignored) {
            return;
        }
        Bukkit.getScheduler().runTask(this, () -> {
            Player player = Bukkit.getPlayer(uuid);
            if (player != null && player.isOnline()) {
                String text = byStaff
                        ? "<yellow>Your account was unlinked from Discord by staff.</yellow>"
                        : "<yellow>Your account has been unlinked from Discord.</yellow>";
                player.sendMessage(Messages.parse(pluginConfig.getPrefix() + text));
            }
        });
    }

    private void registerCommands() {
        PluginCommand verifyCmd = getCommand("verify");
        if (verifyCmd != null) {
            verifyCmd.setExecutor(new VerifyCommand(pluginConfig, verificationService));
        }

        PluginCommand unlinkCmd = getCommand("unlink");
        if (unlinkCmd != null) {
            unlinkCmd.setExecutor(new UnlinkCommand(pluginConfig, verificationService, discordBot));
        }

        PluginCommand adminCmd = getCommand("rainyverify");
        if (adminCmd != null) {
            AdminCommand handler = new AdminCommand(this, pluginConfig, verificationService, discordBot);
            adminCmd.setExecutor(handler);
            adminCmd.setTabCompleter(handler);
        }
    }
}
