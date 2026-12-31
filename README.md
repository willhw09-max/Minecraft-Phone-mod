# Pocket

Your friend can be on a different Minecraft server and still see what you’re building. Press **K** to pull out your phone, start a video call or challenge them to a game of pool.

[Download 1.11.0](#downloads) · [Set up a call](CLOUD.md) · [User guide](GUIDE.md) · [Discord](https://discord.gg/QwmKujGrPa)

![Pocket’s Home Screen, Contacts, Messages and App Store](docs/images/home.png)

## Downloads

[Check your download](VERIFY.md) · [Signed build record for all six JARs](https://github.com/willhw09-max/Minecraft-Phone-mod/attestations/89322139)

**Pick Slim if you just want the phone.** It has the same calls, camera, games and offline guide as Full. Full adds two Qwen2.5 models for [Pocket Assistant](ASSISTANT.md). Chatting with a model also needs Ollama running on your computer.

| Minecraft Java | Java | Fabric Loader | Fabric API | Slim · 2.6 MiB | Full · 1.29 GiB |
| --- | --- | --- | --- | --- | --- |
| **1.20.1** | 17+ | 0.20.1+ | 0.92.2+ | [Slim for 1.20.1](https://github.com/willhw09-max/Minecraft-Phone-mod/releases/download/v1.11.0/Pocket-1.11.0-mc1.20.1-slim.jar) | [Full for 1.20.1](https://github.com/willhw09-max/Minecraft-Phone-mod/releases/download/v1.11.0/Pocket-1.11.0-mc1.20.1.jar) |
| **1.21.11** | 21+ | 0.20.1+ | 0.141.7+ | [Slim for 1.21.11](https://github.com/willhw09-max/Minecraft-Phone-mod/releases/download/v1.11.0/Pocket-1.11.0-mc1.21.11-slim.jar) | [Full for 1.21.11](https://github.com/willhw09-max/Minecraft-Phone-mod/releases/download/v1.11.0/Pocket-1.11.0-mc1.21.11.jar) |
| **26.3** | 25+ | 0.19.5+ | 0.170.0+ | [Slim for 26.3](https://github.com/willhw09-max/Minecraft-Phone-mod/releases/download/v1.11.0/Pocket-1.11.0-mc26.3-slim.jar) | [Full for 26.3](https://github.com/willhw09-max/Minecraft-Phone-mod/releases/download/v1.11.0/Pocket-1.11.0-mc26.3.jar) |

1. Install [Fabric Loader](https://fabricmc.net/use/installer/) for your version of Minecraft Java Edition. Download the matching [Fabric API](https://modrinth.com/mod/fabric-api/versions).
2. Close Minecraft. Put Fabric API and **one** Pocket JAR in your profile’s `mods` folder. Remove the previous Pocket JAR. Keep the `pocket` folder with your photos, chats and device information.
3. Start Fabric, enter a world and press **K**. Click the lock screen. **J** shows or hides the phone in your hand. **Esc** returns to the game.

Pocket runs on each player’s computer. The Minecraft server doesn’t need the mod.

## Your first call

Open **Settings → Wi-Fi & calling** and choose **Pocket Cloud** if the notice isn’t already open. Read the notice, choose **Agree & continue** and get a code. In [Files Pocket Phone](https://discord.gg/QwmKujGrPa), use `/pocket link` in **#verify-pocket**. Enter the code in the private form. Check both screens before approving.

Once you’re connected, go to **Phone → Keypad** and copy your number. One of you adds the other in **Contacts → +**. Accept the request and compare the safety codes together. Tap your friend’s name to call.

If you can’t see the command, ask a server moderator to check your access. Keep your code out of chat.

Already linked a number? [Get it back on a new profile](CLOUD.md#moving-to-another-profile). For a local network, [pair two phones](PAIRING.md) or [host a group](RELAY.md). Both private options work without Discord.

## Finding your way around

Open **Settings → User Guide** and search for a word like *photos*, *number* or *wallpaper*. Each article has a shortcut to the screen it describes.

![Settings and the searchable User Guide in dark mode](docs/images/guide-dark.png)

[What changed](CHANGES.md) · [Calls and video](CALLING.md) · [Games](ARCADE.md) · [Building from source](BUILDING.md)

[Privacy](PRIVACY.md) · [Cloud terms](TERMS.md) · [Report a problem](SECURITY.md) · [Release files and checksums](https://github.com/willhw09-max/Minecraft-Phone-mod/releases/tag/v1.11.0)

Thanks to iVeggie for the original phone mod that inspired me to build my own. I used coding assistance while developing Pocket. The bundled Qwen2.5 models have their own Apache 2.0 license. It covers the model files only.

NOT AN OFFICIAL MINECRAFT PRODUCT. NOT APPROVED BY OR ASSOCIATED WITH MOJANG OR MICROSOFT.
