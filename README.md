# Pocket Phone Mod

I recently saw iVeggie's Minecraft phone mod and decided to make my own version with more apps and features. I wanted it to feel like you're actually using a phone in Minecraft instead of just opening another GUI.

You can call and text your friends even if you're playing on completely different Minecraft servers, take selfies, record videos, play games, use Google and YouTube, and even have a local AI helper on your phone.

This is still in beta, so if something doesn't work properly please open an issue and tell me what happened. I'm working on improving it.

## Downloads

Go to [Releases](https://github.com/willhw09-max/Minecraft-Phone-mod/releases) and choose one of these:

| File | What's included |
|---|---|
| Pocket-1.6.3.jar | The full phone mod with two included Qwen2.5 AI models (0.5B and 1.5B). Around 1.29 GB. |
| Pocket-1.6.3-slim.jar | The same phone mod without the model files. Around 1.23 MB. You can add your own AI later. |

Both versions need Minecraft Java 26.3, Fabric Loader, Fabric API and Java 25. Only put one version of Pocket in your mods folder. Press K in game to open your phone and J to put it away.

The AI models in the full version still need a local Ollama runner if you want to chat with them. The basic offline Minecraft guide works without Ollama. The slim version also has the guide.

## What's on the phone?

- Calling and texting, group calls, voice messages, photos, and online/offline friend status.
- Front and back cameras, selfie poses, photo albums, a password-protected hidden album, and video recording and playback.
- Google and YouTube, which use a local Chrome or Edge browser in the background.
- An App Store with Maps, Notes, Weather, Music, Snap, Assistant and eleven mini-games.
- An AI helper that can answer basic Minecraft questions, see the commands your server actually advertises, and use web search if you turn it on. You can choose a built-in model or import your own supported GGUF model.
- Custom phone cases, wallpapers, light and dark mode, and ringtones.

## How cross-server calls and texting work

Pocket uses a private relay to connect you with your friends. You don't need to be on the same Minecraft server, and neither Minecraft server needs to install Pocket. Everyone using the phone needs the mod on their own client.

In the phone's network settings, one player can host a private relay, create an invite for a friend's Minecraft username and share that invite with them. The friend pastes it into Join. Both players need to be able to reach the host, usually over a trusted private network. That's it for a group using the same reachable relay. There is no public Pocket network or paid service that you have to sign up for.

**Only add trusted friends! Adding random people could expose your IP address.** The host can see the IP addresses of connected players and can read relayed messages and media. Connections to a remote relay are encrypted in transit, but they are not end-to-end encrypted. Keep invites private and don't host for strangers.

Messages can be queued while a friend is offline if the relay is running. Online status is based on the relay, not whether someone is online anywhere in Minecraft.

## A few things to know

The Google and YouTube apps still need some work. Performance will depend on your PC, and Google may ask you to verify that you're human. You can use Verify in browser if that happens. The camera targets 60 FPS when recording, but the actual number of unique frames depends on your game and hardware. Videos currently don't record audio. Tiny AI models can also be wrong, so don't blindly trust their answers.

If you find a bug, please include your Minecraft version, Pocket version, other mods you have installed and what you were doing when it happened. A screenshot or short clip helps a lot! Don't upload account tokens, private chats, coordinates or personal photos.

## Building the mod yourself

You'll need Python 3.10+ and JDK 25. Open a terminal in the repo and run:

```text
python dependencies.py
python build.py --test
```

This downloads the official development dependencies to a folder next to the repo, builds the slim mod and the separate relay, and runs the included tests. The full build can also be made with bundle_models.py using a verified local Ollama model store.

## Credits

Inspired by iVeggie's Minecraft phone mod. Pocket is an independent implementation, not iVeggie's official mod. The bundled Qwen2.5 model files are distributed under Apache 2.0.

NOT AN OFFICIAL MINECRAFT PRODUCT. NOT APPROVED BY OR ASSOCIATED WITH MOJANG OR MICROSOFT.
