# RainyVerify

Paper **26.3** Minecraft ↔ Discord verification plugin with an **embedded Discord bot** (runs inside your Minecraft server, just like DiscordSRV — no separate bot host required).

## Features
- **Console-only gradient watermark:** Prints a true-color RGB `RAINY` ASCII banner only in the server console on startup.
- **Bot status:** Shows **`Watching BY RAINY`** in Discord (configurable in `config.yml`).
- **4-digit codes (valid 5 minutes):** `/verify` generates a fresh cryptographically random 4-digit code every time (never repeats the player's previous code, never collides with another active code). Click-to-copy in chat.
- **Cracked / offline-mode support:** Tracks UUID, exact username, and lowercase username to prevent case-bypass duplicates.
- **Verify panel with button + popup modal:** Posts an embed panel with a **Verify** button in your configured verify channel (reuses the saved message ID across restarts so it doesn't spam duplicates).
- **Verified role only:** Assigns the configured Discord role on verify, removes it on unlink. No nickname changes, no in-game rewards.
- **Self unlink & staff force-unlink:**
  - Minecraft: `/unlink`, `/rv unlink <player|uuid|discordId>`, `/rv info <player|uuid|discordId>`, `/rv panel`, `/rv status`, `/rv reload`
  - Discord: `/unlink`, `/forceunlink` (for staff role, `Manage Server`, or `Administrator`)
- **Brute-force protection:** Rate-limits wrong code attempts per Discord user (default: 5 failed tries per 5 minutes).
- **Atomic JSON storage:** Saves linked accounts + panel message ID in `plugins/RainyVerify/data.json`.

## Build with GitHub Actions
1. Push the contents of the **`rainy-verify/`** folder to a new GitHub repository (so `.github/workflows/build.yml` and `pom.xml` are at the root of that repo).
2. GitHub Actions automatically builds with **Java 25** and **Maven** on every push (or run manually from the **Actions** tab).
3. Download the artifact **`RainyVerify-paper-26.3`** → extract **`RainyVerify.jar`**.

## Discord Bot Setup
1. Go to https://discord.com/developers/applications and create an application + bot.
2. Under **Bot**, copy your **Token** (no privileged intents are required!).
3. Under **OAuth2 → URL Generator**, select scopes `bot` and `applications.commands`, and permissions:
   - `View Channels`
   - `Send Messages`
   - `Embed Links`
   - `Read Message History`
   - `Manage Roles`
4. Invite the bot to your Discord server.
5. In Discord **Server Settings → Roles**, drag the **bot's role ABOVE your Verified role** so it can add/remove it.
6. Enable **Developer Mode** in Discord settings to copy IDs for:
   - Your **Server (Guild) ID**
   - Your **`#verify` Channel ID**
   - Your **Verified Role ID**
   - *(Optional)* Your **Staff Role ID** for `/forceunlink`

## Server Setup
1. Drop `RainyVerify.jar` into your Paper 26.3 server's `plugins/` folder.
2. Start the server once to generate `plugins/RainyVerify/config.yml`.
3. Paste your bot token and IDs into `plugins/RainyVerify/config.yml`.
4. Restart the server (or run `/rv reload`).
   - You will see the gradient **`RAINY`** banner in the console.
   - The bot will come online showing **`Watching BY RAINY`**.
   - The verification panel with the **Verify** button will appear in your verify channel.

## Permissions (Minecraft)
- `rainyverify.verify` — `/verify` *(default: true)*
- `rainyverify.unlink` — `/unlink` *(default: true)*
- `rainyverify.admin` — `/rv` / `/rainyverify` *(default: op)*
