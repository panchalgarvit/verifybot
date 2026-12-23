package com.rainy.verify.discord;

import com.rainy.verify.RainyVerifyPlugin;
import com.rainy.verify.config.PluginConfig;
import com.rainy.verify.data.LinkedAccount;
import com.rainy.verify.data.VerificationService;
import com.rainy.verify.data.VerificationService.VerifyResult;
import net.dv8tion.jda.api.Permission;
import net.dv8tion.jda.api.components.label.Label;
import net.dv8tion.jda.api.components.textinput.TextInput;
import net.dv8tion.jda.api.components.textinput.TextInputStyle;
import net.dv8tion.jda.api.entities.Member;
import net.dv8tion.jda.api.entities.Role;
import net.dv8tion.jda.api.entities.User;
import net.dv8tion.jda.api.events.interaction.ModalInteractionEvent;
import net.dv8tion.jda.api.events.interaction.command.SlashCommandInteractionEvent;
import net.dv8tion.jda.api.events.interaction.component.ButtonInteractionEvent;
import net.dv8tion.jda.api.hooks.ListenerAdapter;
import net.dv8tion.jda.api.interactions.commands.OptionMapping;
import net.dv8tion.jda.api.interactions.modals.ModalMapping;
import net.dv8tion.jda.api.modals.Modal;

import java.util.Optional;

public class DiscordListener extends ListenerAdapter {

    private static final String VERIFY_MODAL_ID = "rainyverify:modal";
    private static final String CODE_INPUT_ID = "code";

    private final RainyVerifyPlugin plugin;
    private final DiscordBot bot;
    private final PluginConfig config;
    private final VerificationService verificationService;

    public DiscordListener(RainyVerifyPlugin plugin, DiscordBot bot, PluginConfig config, VerificationService verificationService) {
        this.plugin = plugin;
        this.bot = bot;
        this.config = config;
        this.verificationService = verificationService;
    }

    @Override
    public void onButtonInteraction(ButtonInteractionEvent event) {
        if (!DiscordBot.VERIFY_BUTTON_ID.equals(event.getComponentId())) {
            return;
        }

        String discordId = event.getUser().getId();
        Optional<LinkedAccount> existing = verificationService.getStore().findByDiscordId(discordId);
        if (existing.isPresent()) {
            event.reply("Your Discord account is already linked to **`" + existing.get().mcName()
                            + "`**.\nUse `/unlink` first if you want to link a different account.")
                    .setEphemeral(true)
                    .queue();
            return;
        }

        TextInput codeInput = TextInput.create(CODE_INPUT_ID, TextInputStyle.SHORT)
                .setPlaceholder("e.g. 4829")
                .setRequired(true)
                .setRequiredRange(4, 4)
                .build();

        Modal modal = Modal.create(VERIFY_MODAL_ID, "Minecraft Verification")
                .addComponents(Label.of("4-Digit Verification Code", codeInput))
                .build();

        event.replyModal(modal).queue();
    }

    @Override
    public void onModalInteraction(ModalInteractionEvent event) {
        if (!VERIFY_MODAL_ID.equals(event.getModalId())) {
            return;
        }

        event.deferReply(true).queue();

        ModalMapping mapping = event.getValue(CODE_INPUT_ID);
        String rawCode = mapping == null ? "" : mapping.getAsString();
        String discordId = event.getUser().getId();
        String discordTag = event.getUser().getName();

        VerifyResult result = verificationService.verifyCode(discordId, rawCode);

        switch (result.status()) {
            case INVALID_FORMAT -> event.getHook()
                    .editOriginal("Please enter a valid **4-digit numeric code** (e.g. `4829`).")
                    .queue();

            case INVALID_OR_EXPIRED -> event.getHook()
                    .editOriginal("That code is **invalid or expired**. Run **`/verify`** in Minecraft to get a fresh code.")
                    .queue();

            case DISCORD_ALREADY_LINKED -> event.getHook()
                    .editOriginal("Your Discord account is already linked to **`" + result.account().mcName()
                            + "`**.\nUse `/unlink` first if you want to re-link.")
                    .queue();

            case MC_ALREADY_LINKED -> event.getHook()
                    .editOriginal("That Minecraft account is already linked to another Discord account.")
                    .queue();

            case RATE_LIMITED -> event.getHook()
                    .editOriginal("Too many failed attempts. Please wait **" + result.retryAfterSeconds() + " seconds** and try again.")
                    .queue();

            case SUCCESS -> {
                LinkedAccount account = result.account();
                bot.assignVerifiedRole(discordId).thenAccept(roleResult -> {
                    String msg = roleResult.success()
                            ? "Your Discord account is now linked to **`" + account.mcName() + "`** and your Verified role has been given!"
                            : "Your Discord account is now linked to **`" + account.mcName() + "`**, **but** I could not give the Verified role ("
                              + roleResult.message() + "). Please tell staff to check bot role permissions and hierarchy.";
                    event.getHook().editOriginal(msg).queue();
                });

                plugin.notifyPlayerLinked(account.mcUuid(), discordTag);
                plugin.getLogger().info("Linked MC '" + account.mcName() + "' (" + account.mcUuid() + ") <-> Discord " + discordTag + " (" + discordId + ").");
            }
        }
    }

    @Override
    public void onSlashCommandInteraction(SlashCommandInteractionEvent event) {
        switch (event.getName()) {
            case "unlink" -> handleSelfUnlink(event);
            case "forceunlink" -> handleForceUnlink(event);
            default -> {}
        }
    }

    private void handleSelfUnlink(SlashCommandInteractionEvent event) {
        String discordId = event.getUser().getId();
        Optional<LinkedAccount> removed = verificationService.unlinkByDiscordId(discordId);
        if (removed.isEmpty()) {
            event.reply("Your Discord account is not linked to any Minecraft account.")
                    .setEphemeral(true)
                    .queue();
            return;
        }

        LinkedAccount account = removed.get();
        bot.removeVerifiedRole(discordId);
        plugin.notifyPlayerUnlinked(account.mcUuid(), false);

        event.reply("Unlinked **`" + account.mcName() + "`** from your Discord account and removed the Verified role.")
                .setEphemeral(true)
                .queue();
        plugin.getLogger().info("Discord user " + event.getUser().getName() + " (" + discordId + ") unlinked MC '" + account.mcName() + "'.");
    }

    private void handleForceUnlink(SlashCommandInteractionEvent event) {
        Member invoker = event.getMember();
        if (!isStaff(invoker)) {
            event.reply("You do not have permission to use `/forceunlink`.")
                    .setEphemeral(true)
                    .queue();
            return;
        }

        OptionMapping userOpt = event.getOption("user");
        OptionMapping playerOpt = event.getOption("player");

        if (userOpt == null && (playerOpt == null || playerOpt.getAsString().isBlank())) {
            event.reply("Please provide either a **`user`** or a **`player`** (Minecraft username, UUID, or Discord ID).")
                    .setEphemeral(true)
                    .queue();
            return;
        }

        String identifier;
        if (userOpt != null) {
            User target = userOpt.getAsUser();
            identifier = target.getId();
        } else {
            identifier = playerOpt.getAsString().trim();
        }

        Optional<LinkedAccount> removed = verificationService.forceUnlink(identifier);
        if (removed.isEmpty()) {
            event.reply("No linked account found matching **`" + identifier + "`**.")
                    .setEphemeral(true)
                    .queue();
            return;
        }

        LinkedAccount account = removed.get();
        bot.removeVerifiedRole(account.discordId());
        plugin.notifyPlayerUnlinked(account.mcUuid(), true);

        event.reply("Force-unlinked **`" + account.mcName() + "`** (`" + account.mcUuid() + "`) from <@" + account.discordId() + ">.")
                .setEphemeral(true)
                .queue();
        plugin.getLogger().info("Staff " + event.getUser().getName() + " force-unlinked MC '" + account.mcName()
                + "' <-> Discord " + account.discordId() + ".");
    }

    private boolean isStaff(Member member) {
        if (member == null) {
            return false;
        }
        if (member.hasPermission(Permission.ADMINISTRATOR) || member.hasPermission(Permission.MANAGE_SERVER)) {
            return true;
        }
        String staffRoleId = config.getStaffRoleId();
        if (staffRoleId == null || staffRoleId.isBlank() || staffRoleId.equalsIgnoreCase("PUT_YOUR_STAFF_ROLE_ID_HERE")) {
            return false;
        }
        for (Role role : member.getRoles()) {
            if (role.getId().equals(staffRoleId)) {
                return true;
            }
        }
        return false;
    }
}
