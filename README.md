# Pocket Phone Mod

I saw iVeggie's phone mod in Minecraft and wanted to make a phone I could hold and use while walking around my world. Pocket is my own take on it. You can make a video call while your friends are on different servers, take selfies, record clips or challenge someone to a game.

This is a **1.10.0 beta**. Start with [what changed](CHANGES.md), the [user guide](GUIDE.md) or the [relay guide](RELAY.md).

## New in 1.10.0

I did use some vibe coding assistance on this update. I also wanted the phone to support more powerful custom local LLMs, so you aren’t limited to the two models included with Pocket.

**Pair two hosts from Settings → Wi-Fi & calling.** One person creates a private code, their friend pastes it and the first person approves. Each keeps their own phone number and relay. Both PCs need a shared LAN or a configured private VPN. See the [pairing walkthrough](PAIRING.md).

## Choose one download

| File | What's included |
| --- | --- |
| Pocket-1.10.0-mc1.21.11.jar | 1.21.11 with both local models |
| Pocket-1.10.0-mc1.21.11-slim.jar | 1.21.11 without model files |
| Pocket-1.10.0.jar | 26.3 plus Qwen2.5 0.5B and 1.5B model files |
| Pocket-1.10.0-slim.jar | 26.3 without model files |

The slim JAR contains the complete phone. Both editions include the offline Minecraft guide. Conversational AI requires a local Ollama runner. See [Assistant setup](ASSISTANT.md).

## Install

1. Use [Fabric Loader](https://fabricmc.net/use/installer/) 0.20.1. For Minecraft Java **1.21.11**, use Java 21 or later and Fabric API 0.141.7+1.21.11. For **26.3**, use Java 25 and Fabric API 0.170.0+26.3.
2. Put Fabric API and **one** Pocket JAR in the profile's mods folder. Remove older Pocket builds from that folder. Keep the separate relay.jar outside it.
3. Enter a world. Press **K** to open or focus the phone and click the lock screen. Press **Esc** to put it away. **J** lowers the focused phone outside text fields and toggles the held phone while walking. For lower memory use try Settings → Display → 360p.

## What's on the phone?

- Calling and texting, group calls, voice messages, photos, and online/offline friend status.
- Front and back cameras, selfie poses, photo albums, a password-protected hidden album, and video recording and playback.
- Google and YouTube, which use a local Chrome or Edge browser in the background.
- An App Store with Maps, Notes, Weather, Music, Snap, Assistant and eleven mini-games, plus eight more in Arcade.
- An AI helper that can answer basic Minecraft questions, see the commands your server actually advertises, and use web search if you turn it on. You can choose a built-in model or import your own supported GGUF model.
- Custom phone cases, wallpapers, light and dark mode, and ringtones.

## Calling across servers

Install Pocket on each player's client. The Minecraft servers need no mod. Paired phones can call each other directly while both are online. For groups, choose **Wi-Fi & calling → Guest invites & hosting** and give each friend an invite for their exact username. They open the same menu and select **Join**. See [relay setup](RELAY.md) and [how calling works](CALLING.md).

Share codes and invitations privately. A shared host can see network addresses and read relayed messages and call media. Numbers work inside a relay or with a paired contact. A running shared relay can queue messages for offline contacts. Paired connections require both friends online. See [privacy](PRIVACY.md).

## Beta feedback

Google can ask for manual verification. Website speed depends on the browser and hardware. Normal video targets 60 fps. Mic audio is optional for a single recording. Physical webcam sharing is limited to 26.3. Actual frame rates vary. Small AI models can make mistakes.

If you find a bug, include your Minecraft and Pocket versions, other mods and the steps to reproduce it. Redact private information from any screenshots or logs. Follow [security reporting](SECURITY.md) for sensitive issues.

## Build

Use JDK 25 on PATH or set JAVA_HOME, plus Python 3.10 or newer. From the extracted source directory run the following.

```text
python dependencies.py
python build.py --test
```

Dependencies are downloaded to a sibling `deps` directory and checked against the published hashes. Minecraft and Fabric binaries are not included in the source. The build produces the slim mod and standalone relay in `build`. To produce the full single-JAR bundled-model edition, run bundle_models.py against a verified local Ollama model store (see --help). Tests use temporary data and loopback connections. To include the optional TLS pair, create the test keystore from RELAY.md and set POCKET_TEST_CERT to its absolute path before testing. For artwork regeneration only, use Pillow and NumPy and run `python -B art/gallery.py`. The generated artwork is already present.

For 1.21.11, run these commands from the same source directory. The remapper targets Java 21 and uses the local 1.21.11 vanilla recipe data. The production tests run against the remapped JAR. The 1.21.11 build stores its dependencies in the sibling mc12111 directory.

```text
python port121/deps.py
python port121/build.py --probe --test
```

## Credits

Inspired by iVeggie's Minecraft phone mod. Pocket is an independent implementation. The included Qwen2.5 models carry their own Apache 2.0 license. This license applies to those models only.

NOT AN OFFICIAL MINECRAFT PRODUCT. NOT APPROVED BY OR ASSOCIATED WITH MOJANG OR MICROSOFT.
