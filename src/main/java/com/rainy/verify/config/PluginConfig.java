package com.rainy.verify.config;

import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.plugin.java.JavaPlugin;

public class PluginConfig {

    private final JavaPlugin plugin;

    private String botToken;
    private String botStatus;
    private String guildId;
    private String verifyChannelId;
    private String verifiedRoleId;
    private String staffRoleId;

    private int codeExpirySeconds;
    private int verifyCommandCooldownSeconds;
    private int maxAttemptsPerWindow;
    private int attemptWindowSeconds;

    private String panelTitle;
    private String panelDescription;
    private String panelButtonLabel;
    private String panelFooter;
    private String panelColorHex;

    private String prefix;

    public PluginConfig(JavaPlugin plugin) {
        this.plugin = plugin;
        reload();
    }

    public void reload() {
        plugin.reloadConfig();
        FileConfiguration c = plugin.getConfig();

        this.botToken = c.getString("discord.token", "").trim();
        this.botStatus = c.getString("discord.status", "BY RAINY").trim();
        this.guildId = c.getString("discord.guild-id", "").trim();
        this.verifyChannelId = c.getString("discord.verify-channel-id", "").trim();
        this.verifiedRoleId = c.getString("discord.verified-role-id", "").trim();
        this.staffRoleId = c.getString("discord.staff-role-id", "").trim();

        this.codeExpirySeconds = Math.max(30, c.getInt("verification.code-expiry-seconds", 300));
        this.verifyCommandCooldownSeconds = Math.max(0, c.getInt("verification.command-cooldown-seconds", 2));
        this.maxAttemptsPerWindow = Math.max(1, c.getInt("verification.max-failed-attempts", 5));
        this.attemptWindowSeconds = Math.max(30, c.getInt("verification.attempt-window-seconds", 300));

        this.panelTitle = c.getString("panel.title", "Minecraft Verification");
        this.panelDescription = c.getString("panel.description",
                "Link your Minecraft account with Discord!\n\n"
              + "1. Join the Minecraft server and run **`/verify`**\n"
              + "2. Click the **Verify** button below\n"
              + "3. Enter your **4-digit code** (valid for 5 minutes)");
        this.panelButtonLabel = c.getString("panel.button-label", "Verify");
        this.panelFooter = c.getString("panel.footer", "RainyVerify • BY RAINY");
        this.panelColorHex = c.getString("panel.color", "#38BDF8");

        this.prefix = c.getString("messages.prefix",
                "<gradient:#00F5FF:#A855F7><bold>RAINY</bold></gradient> <dark_gray>»</dark_gray> ");
    }

    public boolean isBotConfigured() {
        return !botToken.isEmpty()
            && !botToken.equalsIgnoreCase("PUT_YOUR_BOT_TOKEN_HERE")
            && !guildId.isEmpty()
            && !guildId.equalsIgnoreCase("PUT_YOUR_GUILD_ID_HERE");
    }

    public String getBotToken() {
        return botToken;
    }

    public String getBotStatus() {
        return botStatus.isEmpty() ? "BY RAINY" : botStatus;
    }

    public String getGuildId() {
        return guildId;
    }

    public String getVerifyChannelId() {
        return verifyChannelId;
    }

    public String getVerifiedRoleId() {
        return verifiedRoleId;
    }

    public String getStaffRoleId() {
        return staffRoleId;
    }

    public int getCodeExpirySeconds() {
        return codeExpirySeconds;
    }

    public int getVerifyCommandCooldownSeconds() {
        return verifyCommandCooldownSeconds;
    }

    public int getMaxAttemptsPerWindow() {
        return maxAttemptsPerWindow;
    }

    public int getAttemptWindowSeconds() {
        return attemptWindowSeconds;
    }

    public String getPanelTitle() {
        return panelTitle;
    }

    public String getPanelDescription() {
        return panelDescription;
    }

    public String getPanelButtonLabel() {
        return panelButtonLabel;
    }

    public String getPanelFooter() {
        return panelFooter;
    }

    public String getPanelColorHex() {
        return panelColorHex;
    }

    public String getPrefix() {
        return prefix;
    }
}
