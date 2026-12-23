package com.rainy.verify.data;

import com.rainy.verify.config.PluginConfig;

import java.security.SecureRandom;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Manages 4-digit pending verification codes, expiry, brute-force rate limiting,
 * and thread-safe linking/unlinking tailored for offline-mode (cracked) servers.
 */
public class VerificationService {

    private static final int CODE_SPACE = 10_000; // 0000 - 9999

    private final SecureRandom random = new SecureRandom();
    private final LinkStore store;
    private final PluginConfig config;

    private final Object codeLock = new Object();
    private final Map<String, PendingCode> pendingByCode = new ConcurrentHashMap<>();
    private final Map<String, String> activeCodeByUuid = new ConcurrentHashMap<>();
    private final Map<String, String> lastIssuedCodeByUuid = new ConcurrentHashMap<>();
    private final Map<String, Long> commandCooldownByUuid = new ConcurrentHashMap<>();
    private final Map<String, Deque<Long>> failedAttemptsByDiscord = new ConcurrentHashMap<>();

    public VerificationService(LinkStore store, PluginConfig config) {
        this.store = store;
        this.config = config;
    }

    public LinkStore getStore() {
        return store;
    }

    /**
     * Generates a fresh 4-digit numeric code guaranteed to differ from this player's
     * previous code and not collide with any currently active code.
     */
    public GenerateResult generateCode(String mcUuid, String mcName) {
        long now = System.currentTimeMillis();
        String nameLower = mcName.toLowerCase(Locale.ROOT);

        if (store.findByUuid(mcUuid).isPresent() || store.findByName(nameLower).isPresent()) {
            return GenerateResult.alreadyLinked();
        }

        long cooldownMs = config.getVerifyCommandCooldownSeconds() * 1000L;
        if (cooldownMs > 0) {
            Long lastUse = commandCooldownByUuid.get(mcUuid);
            if (lastUse != null && (now - lastUse) < cooldownMs) {
                long remainSec = Math.max(1L, (cooldownMs - (now - lastUse) + 999L) / 1000L);
                return GenerateResult.cooldown(remainSec);
            }
        }

        synchronized (codeLock) {
            purgeExpiredLocked(now);

            // Invalidate any previous active code belonging to this player
            String previousCode = activeCodeByUuid.remove(mcUuid);
            if (previousCode != null) {
                pendingByCode.remove(previousCode);
            }
            String lastCode = lastIssuedCodeByUuid.get(mcUuid);

            // Pick a unique 4-digit code different from the player's previous code
            String code = null;
            for (int attempt = 0; attempt < 200; attempt++) {
                String candidate = String.format(Locale.ROOT, "%04d", random.nextInt(CODE_SPACE));
                if (!pendingByCode.containsKey(candidate) && !candidate.equals(lastCode)) {
                    code = candidate;
                    break;
                }
            }
            if (code == null) {
                return GenerateResult.poolExhausted();
            }

            long expiresAt = now + (config.getCodeExpirySeconds() * 1000L);
            PendingCode pending = new PendingCode(code, mcUuid, mcName, nameLower, expiresAt);
            pendingByCode.put(code, pending);
            activeCodeByUuid.put(mcUuid, code);
            lastIssuedCodeByUuid.put(mcUuid, code);
            commandCooldownByUuid.put(mcUuid, now);

            return GenerateResult.success(pending);
        }
    }

    /**
     * Attempts to redeem a 4-digit code and bind it to the given Discord user ID.
     */
    public VerifyResult verifyCode(String discordId, String rawInput) {
        long now = System.currentTimeMillis();

        // Already linked check before consuming attempts
        Optional<LinkedAccount> existingDiscord = store.findByDiscordId(discordId);
        if (existingDiscord.isPresent()) {
            return VerifyResult.fail(VerifyStatus.DISCORD_ALREADY_LINKED, existingDiscord.get(), 0);
        }

        // Brute-force guard (crucial for 4-digit codes)
        long retryAfterSec = checkRateLimit(discordId, now);
        if (retryAfterSec > 0) {
            return VerifyResult.fail(VerifyStatus.RATE_LIMITED, null, retryAfterSec);
        }

        String code = rawInput == null ? "" : rawInput.trim();
        if (!code.matches("^\\d{4}$")) {
            recordFailure(discordId, now);
            return VerifyResult.fail(VerifyStatus.INVALID_FORMAT, null, 0);
        }

        synchronized (codeLock) {
            purgeExpiredLocked(now);

            PendingCode pending = pendingByCode.get(code);
            if (pending == null) {
                recordFailure(discordId, now);
                return VerifyResult.fail(VerifyStatus.INVALID_OR_EXPIRED, null, 0);
            }

            if (store.findByUuid(pending.mcUuid()).isPresent() || store.findByName(pending.mcNameLower()).isPresent()) {
                pendingByCode.remove(code);
                activeCodeByUuid.remove(pending.mcUuid());
                return VerifyResult.fail(VerifyStatus.MC_ALREADY_LINKED, null, 0);
            }

            LinkedAccount account = new LinkedAccount(
                    pending.mcUuid(),
                    pending.mcName(),
                    pending.mcNameLower(),
                    discordId,
                    now
            );

            if (!store.put(account)) {
                return VerifyResult.fail(VerifyStatus.MC_ALREADY_LINKED, null, 0);
            }

            // Consume code & clear failed attempts
            pendingByCode.remove(code);
            activeCodeByUuid.remove(pending.mcUuid());
            failedAttemptsByDiscord.remove(discordId);

            return VerifyResult.ok(account);
        }
    }

    public Optional<LinkedAccount> unlinkByUuid(String mcUuid) {
        synchronized (codeLock) {
            String code = activeCodeByUuid.remove(mcUuid);
            if (code != null) {
                pendingByCode.remove(code);
            }
        }
        return store.removeByUuid(mcUuid);
    }

    public Optional<LinkedAccount> unlinkByDiscordId(String discordId) {
        return store.removeByDiscordId(discordId);
    }

    public Optional<LinkedAccount> forceUnlink(String identifier) {
        Optional<LinkedAccount> removed = store.removeByAny(identifier);
        removed.ifPresent(acc -> {
            synchronized (codeLock) {
                String code = activeCodeByUuid.remove(acc.mcUuid());
                if (code != null) {
                    pendingByCode.remove(code);
                }
            }
        });
        return removed;
    }

    private void purgeExpiredLocked(long now) {
        pendingByCode.entrySet().removeIf(entry -> {
            PendingCode p = entry.getValue();
            if (p.isExpired(now)) {
                activeCodeByUuid.remove(p.mcUuid(), entry.getKey());
                return true;
            }
            return false;
        });
    }

    private long checkRateLimit(String discordId, long now) {
        long windowMs = config.getAttemptWindowSeconds() * 1000L;
        int max = config.getMaxAttemptsPerWindow();
        Deque<Long> deque = failedAttemptsByDiscord.get(discordId);
        if (deque == null) return 0;

        synchronized (deque) {
            while (!deque.isEmpty() && (now - deque.peekFirst()) >= windowMs) {
                deque.pollFirst();
            }
            if (deque.size() < max) {
                return 0;
            }
            long oldest = deque.peekFirst();
            return Math.max(1L, (windowMs - (now - oldest) + 999L) / 1000L);
        }
    }

    private void recordFailure(String discordId, long now) {
        long windowMs = config.getAttemptWindowSeconds() * 1000L;
        Deque<Long> deque = failedAttemptsByDiscord.computeIfAbsent(discordId, k -> new ArrayDeque<>());
        synchronized (deque) {
            while (!deque.isEmpty() && (now - deque.peekFirst()) >= windowMs) {
                deque.pollFirst();
            }
            deque.addLast(now);
        }
    }

    public enum GenerateStatus {
        SUCCESS,
        ALREADY_LINKED,
        COOLDOWN,
        POOL_EXHAUSTED
    }

    public record GenerateResult(GenerateStatus status, PendingCode pending, long cooldownSeconds) {
        public static GenerateResult success(PendingCode pending) {
            return new GenerateResult(GenerateStatus.SUCCESS, pending, 0);
        }

        public static GenerateResult alreadyLinked() {
            return new GenerateResult(GenerateStatus.ALREADY_LINKED, null, 0);
        }

        public static GenerateResult cooldown(long seconds) {
            return new GenerateResult(GenerateStatus.COOLDOWN, null, seconds);
        }

        public static GenerateResult poolExhausted() {
            return new GenerateResult(GenerateStatus.POOL_EXHAUSTED, null, 0);
        }
    }

    public enum VerifyStatus {
        SUCCESS,
        INVALID_FORMAT,
        INVALID_OR_EXPIRED,
        DISCORD_ALREADY_LINKED,
        MC_ALREADY_LINKED,
        RATE_LIMITED
    }

    public record VerifyResult(VerifyStatus status, LinkedAccount account, long retryAfterSeconds) {
        public static VerifyResult ok(LinkedAccount account) {
            return new VerifyResult(VerifyStatus.SUCCESS, account, 0);
        }

        public static VerifyResult fail(VerifyStatus status, LinkedAccount existing, long retryAfterSeconds) {
            return new VerifyResult(status, existing, retryAfterSeconds);
        }
    }
}
