package com.rainy.verify.data;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;

import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Thread-safe JSON storage for linked accounts and the persistent Discord panel message ID.
 * Uses atomic temp-file replacement so crashes cannot corrupt saved links.
 */
public class LinkStore {

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

    private final Path filePath;
    private final Logger logger;

    private final Map<String, LinkedAccount> byUuid = new ConcurrentHashMap<>();
    private final Map<String, LinkedAccount> byNameLower = new ConcurrentHashMap<>();
    private final Map<String, LinkedAccount> byDiscordId = new ConcurrentHashMap<>();

    private volatile String panelMessageId;

    private final Object ioLock = new Object();

    public LinkStore(Path dataFolder, Logger logger) {
        this.filePath = dataFolder.resolve("data.json");
        this.logger = logger;
    }

    public void load() {
        synchronized (ioLock) {
            byUuid.clear();
            byNameLower.clear();
            byDiscordId.clear();
            panelMessageId = null;

            if (!Files.exists(filePath)) {
                return;
            }

            try (Reader reader = Files.newBufferedReader(filePath, StandardCharsets.UTF_8)) {
                StoredData data = GSON.fromJson(reader, StoredData.class);
                if (data == null) {
                    return;
                }
                this.panelMessageId = data.panelMessageId;
                if (data.accounts != null) {
                    for (LinkedAccount account : data.accounts) {
                        if (account == null || account.mcUuid() == null || account.discordId() == null) {
                            continue;
                        }
                        String lower = account.mcNameLower() != null
                                ? account.mcNameLower()
                                : (account.mcName() != null ? account.mcName().toLowerCase(Locale.ROOT) : "");
                        LinkedAccount normalized = new LinkedAccount(
                                account.mcUuid(),
                                account.mcName() == null ? "" : account.mcName(),
                                lower,
                                account.discordId(),
                                account.linkedAtMillis()
                        );
                        index(normalized);
                    }
                }
                logger.info("Loaded " + byUuid.size() + " linked account(s) from data.json.");
            } catch (Exception ex) {
                logger.log(Level.SEVERE, "Failed to read data.json", ex);
            }
        }
    }

    public void save() {
        synchronized (ioLock) {
            try {
                Files.createDirectories(filePath.getParent());
                StoredData data = new StoredData();
                data.panelMessageId = this.panelMessageId;
                data.accounts = new ArrayList<>(byUuid.values());

                Path temp = filePath.resolveSibling("data.json.tmp");
                try (Writer writer = Files.newBufferedWriter(temp, StandardCharsets.UTF_8)) {
                    GSON.toJson(data, writer);
                }
                Files.move(temp, filePath, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            } catch (IOException ex) {
                // Fallback if filesystem doesn't support ATOMIC_MOVE
                try {
                    Path temp = filePath.resolveSibling("data.json.tmp");
                    if (Files.exists(temp)) {
                        Files.move(temp, filePath, StandardCopyOption.REPLACE_EXISTING);
                    }
                } catch (IOException fallbackEx) {
                    logger.log(Level.SEVERE, "Failed to save data.json", fallbackEx);
                }
            }
        }
    }

    private void index(LinkedAccount account) {
        byUuid.put(account.mcUuid(), account);
        if (!account.mcNameLower().isEmpty()) {
            byNameLower.put(account.mcNameLower(), account);
        }
        byDiscordId.put(account.discordId(), account);
    }

    private void unindex(LinkedAccount account) {
        byUuid.remove(account.mcUuid());
        if (!account.mcNameLower().isEmpty()) {
            byNameLower.remove(account.mcNameLower());
        }
        byDiscordId.remove(account.discordId());
    }

    public Optional<LinkedAccount> findByUuid(String uuid) {
        if (uuid == null) return Optional.empty();
        return Optional.ofNullable(byUuid.get(uuid));
    }

    public Optional<LinkedAccount> findByName(String mcName) {
        if (mcName == null || mcName.isBlank()) return Optional.empty();
        return Optional.ofNullable(byNameLower.get(mcName.toLowerCase(Locale.ROOT)));
    }

    public Optional<LinkedAccount> findByDiscordId(String discordId) {
        if (discordId == null || discordId.isBlank()) return Optional.empty();
        return Optional.ofNullable(byDiscordId.get(discordId));
    }

    /**
     * Resolves an account by Discord ID, Minecraft UUID, or Minecraft username (case-insensitive).
     */
    public Optional<LinkedAccount> findByAny(String identifier) {
        if (identifier == null || identifier.isBlank()) return Optional.empty();
        String trimmed = identifier.trim();

        LinkedAccount byD = byDiscordId.get(trimmed);
        if (byD != null) return Optional.of(byD);

        LinkedAccount byU = byUuid.get(trimmed);
        if (byU != null) return Optional.of(byU);

        return Optional.ofNullable(byNameLower.get(trimmed.toLowerCase(Locale.ROOT)));
    }

    public boolean put(LinkedAccount account) {
        synchronized (ioLock) {
            if (byUuid.containsKey(account.mcUuid())
                    || byNameLower.containsKey(account.mcNameLower())
                    || byDiscordId.containsKey(account.discordId())) {
                return false;
            }
            index(account);
            save();
            return true;
        }
    }

    public Optional<LinkedAccount> removeByUuid(String uuid) {
        synchronized (ioLock) {
            LinkedAccount existing = byUuid.get(uuid);
            if (existing == null) return Optional.empty();
            unindex(existing);
            save();
            return Optional.of(existing);
        }
    }

    public Optional<LinkedAccount> removeByDiscordId(String discordId) {
        synchronized (ioLock) {
            LinkedAccount existing = byDiscordId.get(discordId);
            if (existing == null) return Optional.empty();
            unindex(existing);
            save();
            return Optional.of(existing);
        }
    }

    public Optional<LinkedAccount> removeByAny(String identifier) {
        synchronized (ioLock) {
            Optional<LinkedAccount> existing = findByAny(identifier);
            if (existing.isEmpty()) return Optional.empty();
            unindex(existing.get());
            save();
            return existing;
        }
    }

    public String getPanelMessageId() {
        return panelMessageId;
    }

    public void setPanelMessageId(String panelMessageId) {
        synchronized (ioLock) {
            this.panelMessageId = panelMessageId;
            save();
        }
    }

    public int count() {
        return byUuid.size();
    }

    private static final class StoredData {
        String panelMessageId;
        List<LinkedAccount> accounts;
    }
}
