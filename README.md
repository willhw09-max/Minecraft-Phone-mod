# Pocket

Pocket is a phone for Minecraft Java Edition. Send a picture of your build to a friend on another server, give them a call, or play a round of 8 Block Pool together.

[Player guide](GUIDE.md) · [What changed](CHANGES.md) · [Check a download](VERIFY.md) · [Discord](https://discord.gg/QwmKujGrPa)

![Pocket’s Home Screen, Contacts, Messages and App Store](docs/images/home.png)

## Downloads

**[Download the monthly credits preview](https://github.com/willhw09-max/Minecraft-Phone-mod/releases/tag/v1.11.4-allowance.2)** for Minecraft Java 1.20.1, 1.21.11 or 26.3. Open **Settings → Monthly credits** on your phone to see your balance. [How credits work](CHANGES.md#monthly-credits)

Pocket Cloud gives each account 400 free credits per month. If you run out, calls and messages pause until the first of the next month at midnight UTC. Offline apps keep working.

### Signed downloads for 1.11.3

This older version uses the same allowance but doesn't show your balance or low-credit warnings.

**Slim** has the phone, all 31 games and the offline guide. Pick **Full** if you want both local models for [Pocket Assistant](ASSISTANT.md). Model chat also needs Ollama.

| Minecraft Java | Java | Fabric Loader | Fabric API | Slim · 2.7 MiB | Full · 1.29 GiB |
| --- | --- | --- | --- | --- | --- |
| **1.20.1** | 17+ | 0.20.1+ | 0.92.2+ | [Slim for 1.20.1](https://github.com/willhw09-max/Minecraft-Phone-mod/releases/download/v1.11.3/Pocket-1.11.3-mc1.20.1-slim.jar) | [Full for 1.20.1](https://github.com/willhw09-max/Minecraft-Phone-mod/releases/download/v1.11.3/Pocket-1.11.3-mc1.20.1.jar) |
| **1.21.11** | 21+ | 0.20.1+ | 0.141.7+ | [Slim for 1.21.11](https://github.com/willhw09-max/Minecraft-Phone-mod/releases/download/v1.11.3/Pocket-1.11.3-mc1.21.11-slim.jar) | [Full for 1.21.11](https://github.com/willhw09-max/Minecraft-Phone-mod/releases/download/v1.11.3/Pocket-1.11.3-mc1.21.11.jar) |
| **26.3** | 25+ | 0.19.5+ | 0.170.0+ | [Slim for 26.3](https://github.com/willhw09-max/Minecraft-Phone-mod/releases/download/v1.11.3/Pocket-1.11.3-mc26.3-slim.jar) | [Full for 26.3](https://github.com/willhw09-max/Minecraft-Phone-mod/releases/download/v1.11.3/Pocket-1.11.3-mc26.3.jar) |

[Release notes](https://github.com/willhw09-max/Minecraft-Phone-mod/releases/tag/v1.11.3) · [SHA-256 checksums](https://github.com/willhw09-max/Minecraft-Phone-mod/releases/download/v1.11.3/SHA256SUMS.txt) · [Signed build record](https://github.com/willhw09-max/Minecraft-Phone-mod/attestations/89539098) · [How to verify a file](VERIFY.md) · [Source ZIP](https://github.com/willhw09-max/Minecraft-Phone-mod/releases/download/v1.11.3/Pocket-1.11.3-source.zip)

## Using the phone

**Give a number a name.** Open **Contacts**, pick a friend and tap **Edit**. The name you save appears in your chats, calls and notifications. Only you see it. [See the contact editor](docs/images/contacts-edit.png)

**Keep playing while you talk.** Press **Esc** to lower the phone into your hand. Press **J** to put it away. The call bar stays at the top of the screen. Putting the phone away leaves your microphone and camera on if you’ve enabled them.

**Pick your own keys.** Open **Keybinds** to see what’s free. Try **Use phone in hand**, **Answer in background** or **Next TikTok**. Pocket saves your choices in Minecraft’s Controls menu. On a fresh profile only **K** and **J** have keys assigned.

[FaceTime](CALLING.md) follows the hand holding the phone. It can send video up to 1080p when both players’ game views, computers and connections allow it.

## Install or update

If you use direct pairing or private hosting in 1.11.0, [read this before upgrading](RELAY.md). The 1.11.3 phone uses Pocket Cloud for calls and messages.

1. Install [Fabric Loader](https://fabricmc.net/use/installer/) for your version of Minecraft Java Edition. Download the matching [Fabric API](https://modrinth.com/mod/fabric-api/versions).
2. Close Minecraft. Put Fabric API and **one** Pocket JAR in your profile’s `mods` folder. Remove the previous Pocket JAR. Keep the `pocket` folder with your photos, chats and device information.
3. Start Fabric, enter a world and press **K**. Click the lock screen. **J** shows or hides the phone in your hand. **Esc** returns to the game.

Pocket runs on each player’s computer. The Minecraft server doesn’t need the mod.

## Your first call

Open **Settings → Wi-Fi & calling**. Read the notice, choose **Agree & continue** and get a code. In [Files Pocket Phone](https://discord.gg/QwmKujGrPa), use `/pocket link` in **#verify-pocket**. Enter the code in the private form. Check both screens before approving.

Once you’re connected, go to **Phone → Keypad** and copy your number. One of you adds the other in **Contacts → +**. Accept the request and compare the safety codes together. Tap your friend’s name to call.

If you can’t see the command, ask a server moderator to check your access. Keep your code out of chat.

Already linked a number? [Get it back on a new profile](CLOUD.md#moving-to-another-profile). Cloud calls are one-to-one.

## Finding your way around

Open **Settings → User Guide** and search for a word like *photos*, *number* or *wallpaper*. Each article has a shortcut to the screen it describes.

![Home, Notes and Maps in dark mode](docs/images/apps-dark.png)

[What changed](CHANGES.md) · [Calls and video](CALLING.md) · [Games](ARCADE.md) · [Building from source](BUILDING.md)

[Privacy](PRIVACY.md) · [Cloud terms](TERMS.md) · [Report a problem](SECURITY.md) · [Release files and checksums](https://github.com/willhw09-max/Minecraft-Phone-mod/releases/tag/v1.11.3)

Thanks to iVeggie for the original phone mod that inspired me to build my own. I used coding assistance while developing Pocket. The bundled Qwen2.5 models have their own Apache 2.0 license. It covers the model files only.

NOT AN OFFICIAL MINECRAFT PRODUCT. NOT APPROVED BY OR ASSOCIATED WITH MOJANG OR MICROSOFT.
