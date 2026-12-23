package com.rainy.verify.discord;

import com.rainy.verify.RainyVerifyPlugin;
import com.rainy.verify.config.PluginConfig;
import com.rainy.verify.data.VerificationService;
import net.dv8tion.jda.api.EmbedBuilder;
import net.dv8tion.jda.api.JDA;
import net.dv8tion.jda.api.JDABuilder;
import net.dv8tion.jda.api.components.actionrow.ActionRow;
import net.dv8tion.jda.api.components.buttons.Button;
import net.dv8tion.jda.api.entities.Activity;
import net.dv8tion.jda.api.entities.Guild;
import net.dv8tion.jda.api.entities.MessageEmbed;
import net.dv8tion.jda.api.entities.Role;
import net.dv8tion.jda.api.entities.UserSnowflake;
import net.dv8tion.jda.api.entities.channel.concrete.TextChannel;
import net.dv8tion.jda.api.events.session.ReadyEvent;
import net.dv8tion.jda.api.hooks.ListenerAdapter;
import net.dv8tion.jda.api.interactions.commands.OptionType;
import net.dv8tion.jda.api.interactions.commands.build.Commands;
import net.dv8tion.jda.api.requests.GatewayIntent;

import java.awt.Color;
import java.time.Duration;
import java.util.EnumSet;
import java.util.concurrent.CompletableFuture;
import java.util.logging.Level;

/**
 * Embedded JDA 6 Discord bot that runs inside the Paper server (similar to DiscordSRV).
 */
public class DiscordBot {

    public static final String VERIFY_BUTTON_ID = "rainyverify:open";

    private final RainyVerifyPlugin plugin;
    private final PluginConfig config;
    private final VerificationService verificationService;

    private volatile JDA jda;

    public DiscordBot(RainyVerifyPlugin plugin, PluginConfig config, VerificationService verificationService) {
        this.plugin = plugin;
        this.config = config;
        this.verificationService = verificationService;
    }

    public void startAsync() {
        if (!config.isBotConfigured()) {
            plugin.getLogger().warning("Discord bot is not configured yet. Set discord.token and discord.guild-id in plugins/RainyVerify/config.yml, then restart or run /rv reload.");
            return;
        }

        CompletableFuture.runAsync(() -> {
            try {
                JDA instance = JDABuilder.createLight(config.getBotToken(), EnumSet.noneOf(GatewayIntent.class))
                        .setActivity(Activity.watching(config.getBotStatus()))
                        .addEventListeners(
                                new ReadyHook(),
                                new DiscordListener(plugin, this, config, verificationService)
                        )
                        .build();
                instance.awaitReady();
                this.jda = instance;
                plugin.getLogger().info("Discord bot connected as " + instance.getSelfUser().getAsTag()
                        + " (Watching " + config.getBotStatus() + ").");
            } catch (Exception ex) {
                plugin.getLogger().log(Level.SEVERE, "Failed to start embedded Discord bot. Check discord.token in config.yml.", ex);
            }
        });
    }

    public void shutdown() {
        JDA current = this.jda;
        this.jda = null;
        if (current != null) {
            try {
                current.shutdown();
                if (!current.awaitShutdown(Duration.ofSeconds(5))) {
                    current.shutdownNow();
                }
            } catch (InterruptedException ex) {
                current.shutdownNow();
                Thread.currentThread().interrupt();
            }
        }
    }

    public boolean isOnline() {
        JDA current = this.jda;
        return current != null && current.getStatus() == JDA.Status.CONNECTED;
    }

    public void updatePresence() {
        JDA current = this.jda;
        if (current != null) {
            current.getPresence().setActivity(Activity.watching(config.getBotStatus()));
        }
    }

    private Guild getGuild() {
        JDA current = this.jda;
        if (current == null || config.getGuildId().isEmpty()) {
            return null;
        }
        return current.getGuildById(config.getGuildId());
    }

    private void registerSlashCommands(Guild guild) {
        guild.updateCommands()
                .addCommands(
                        Commands.slash("unlink", "Unlink your Discord account from your Minecraft account."),
                        Commands.slash("forceunlink", "Staff: Force-unlink a linked player or Discord user.")
                                .addOption(OptionType.USER, "user", "Discord member to unlink", false)
                                .addOption(OptionType.STRING, "player", "Minecraft username, UUID, or Discord ID", false)
                )
                .queue(
                        ok -> plugin.getLogger().info("Registered Discord slash commands (/unlink, /forceunlink)."),
                        err -> plugin.getLogger().warning("Failed to register slash commands: " + err.getMessage())
                );
    }

    /**
     * Ensures the verification panel exists in the configured channel.
     * Reuses and updates the previously saved panel message instead of spamming duplicates.
     */
    public void ensurePanel(boolean forceNew) {
        Guild guild = getGuild();
        if (guild == null) {
            plugin.getLogger().warning("Cannot send verify panel: Discord guild not found (" + config.getGuildId() + ").");
            return;
        }

        String channelId = config.getVerifyChannelId();
        if (channelId.isEmpty() || channelId.equalsIgnoreCase("PUT_YOUR_VERIFY_CHANNEL_ID_HERE")) {
            plugin.getLogger().warning("discord.verify-channel-id is not configured; skipping verify panel.");
            return;
        }

        TextChannel channel = guild.getTextChannelById(channelId);
        if (channel == null) {
            plugin.getLogger().warning("Verify channel not found for ID: " + channelId);
            return;
        }

        MessageEmbed embed = buildPanelEmbed();
        ActionRow row = ActionRow.of(Button.success(VERIFY_BUTTON_ID, config.getPanelButtonLabel()));

        String existingId = verificationService.getStore().getPanelMessageId();
        if (!forceNew && existingId != null && !existingId.isBlank()) {
            channel.retrieveMessageById(existingId).queue(
                    msg -> msg.editMessageEmbeds(embed).setComponents(row).queue(
                            edited -> plugin.getLogger().info("Updated existing verification panel in #" + channel.getName() + "."),
                            err -> sendNewPanel(channel, embed, row)
                    ),
                    err -> sendNewPanel(channel, embed, row)
            );
        } else {
            sendNewPanel(channel, embed, row);
        }
    }

    private void sendNewPanel(TextChannel channel, MessageEmbed embed, ActionRow row) {
        channel.sendMessageEmbeds(embed)
                .setComponents(row)
                .queue(
                        sent -> {
                            verificationService.getStore().setPanelMessageId(sent.getId());
                            plugin.getLogger().info("Posted verification panel in #" + channel.getName() + " (message ID: " + sent.getId() + ").");
                        },
                        err -> plugin.getLogger().warning("Failed to send verify panel in #" + channel.getName() + ": " + err.getMessage())
                );
    }

    private MessageEmbed buildPanelEmbed() {
        Color color = parseColor(config.getPanelColorHex(), new Color(56, 189, 248));
        EmbedBuilder builder = new EmbedBuilder()
                .setTitle(config.getPanelTitle())
                .setDescription(config.getPanelDescription())
                .setColor(color);
        if (config.getPanelFooter() != null && !config.getPanelFooter().isBlank()) {
            builder.setFooter(config.getPanelFooter());
        }
        return builder.build();
    }

    private static Color parseColor(String hex, Color fallback) {
        if (hex == null || hex.isBlank()) return fallback;
        try {
            String cleaned = hex.trim();
            if (!cleaned.startsWith("#")) {
                cleaned = "#" + cleaned;
            }
            return Color.decode(cleaned);
        } catch (NumberFormatException ignored) {
            return fallback;
        }
    }

    public CompletableFuture<RoleResult> assignVerifiedRole(String discordId) {
        CompletableFuture<RoleResult> future = new CompletableFuture<>();
        Guild guild = getGuild();
        if (guild == null) {
            future.complete(RoleResult.missingConfig("Discord server is not available."));
            return future;
        }

        String roleId = config.getVerifiedRoleId();
        if (roleId.isEmpty() || roleId.equalsIgnoreCase("PUT_YOUR_VERIFIED_ROLE_ID_HERE")) {
            future.complete(RoleResult.missingConfig("Verified role is not configured yet."));
            return future;
        }

        Role role = guild.getRoleById(roleId);
        if (role == null) {
            plugin.getLogger().warning("Verified role not found for ID: " + roleId);
            future.complete(RoleResult.missingConfig("Configured verified role was not found."));
            return future;
        }

        guild.addRoleToMember(UserSnowflake.fromId(discordId), role).queue(
                ok -> future.complete(RoleResult.ok()),
                err -> {
                    plugin.getLogger().warning("Failed to add verified role to " + discordId + ": " + err.getMessage());
                    future.complete(RoleResult.error(err.getMessage()));
                }
        );
        return future;
    }

    public void removeVerifiedRole(String discordId) {
        Guild guild = getGuild();
        if (guild == null || discordId == null || discordId.isBlank()) {
            return;
        }

        String roleId = config.getVerifiedRoleId();
        if (roleId.isEmpty() || roleId.equalsIgnoreCase("PUT_YOUR_VERIFIED_ROLE_ID_HERE")) {
            return;
        }

        Role role = guild.getRoleById(roleId);
        if (role == null) {
            return;
        }

        guild.removeRoleFromMember(UserSnowflake.fromId(discordId), role).queue(
                ok -> {},
                err -> plugin.getLogger().warning("Failed to remove verified role from " + discordId + ": " + err.getMessage())
        );
    }

    public record RoleResult(boolean success, String message) {
        public static RoleResult ok() {
            return new RoleResult(true, null);
        }

        public static RoleResult missingConfig(String msg) {
            return new RoleResult(false, msg);
        }

        public static RoleResult error(String msg) {
            return new RoleResult(false, msg);
        }
    }

    private final class ReadyHook extends ListenerAdapter {
        @Override
        public void onReady(ReadyEvent event) {
            Guild guild = event.getJDA().getGuildById(config.getGuildId());
            if (guild == null) {
                plugin.getLogger().warning("Bot is NOT in guild ID '" + config.getGuildId()
                        + "'. Invite the bot to your Discord server and check config.yml.");
                return;
            }
            jda = event.getJDA();
            registerSlashCommands(guild);
            ensurePanel(false);
        }
    }
}
