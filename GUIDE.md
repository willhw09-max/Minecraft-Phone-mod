# Pocket user guide

To connect with a friend, open **Settings → Wi-Fi & calling**. One of you chooses **Create code** and the other chooses **Paste code**. Verify the device, approve the request and open Contacts. Both computers need the same LAN or an existing private VPN. See [pairing and reconnecting](PAIRING.md).

See [what changed in 1.10.0](CHANGES.md) for the new controls and [setup](README.md) for installation.

## Try the new controls

The bell on Home or Lock opens Notification Center when the status area is free. You can always use Settings → Notification Center. Switch between All, Messages and Activity. Clear one item with × or use Clear all for the current filter. Tap Undo within five seconds to restore cleared items. Clearing leaves messages unread and keeps requests pending. Opening the conversation can send a read receipt. Dismissals last for this relay session.

Under Settings → Notifications, hide names and previews together or hide only previews. Count-only and hidden-alert choices apply to the lock screen. Incoming calls keep their controls. If the passcode lock is active, caller names are hidden. Choose a clock color and two shortcuts in Settings → Lock Screen. Set an optional six-digit screen lock under Settings → Passcode. The Hidden album uses a separate password.

For multiplayer games, choose Contacts → a friend → Play together. Both players need 1.10.0 to replay. At the result screen, choose Rematch or press Enter. The next match starts once both players agree. Leave cancels a pending request.

In Google, use page back to return to the previous site. Both Google and YouTube offer reload and retry. If motion is choppy, try Fast mode. Keeping a Google session is independent of saving a relay invite.

## Controls

| Action | Control |
| --- | --- |
| Open or focus | K |
| Lower the phone and resume walking | Click outside the case. K or J also works outside text fields. |
| Hold or put away during gameplay | J |
| Put away from the focused screen | Esc |
| Go back | Back button or right-click outside games |
| Return home | Click the white or black bottom bar |
| Recent apps | Tab, or click the bottom bar on Home |
| Scroll contacts, messages, games and photos | Mouse wheel |
| Text | Click a field, type, use Ctrl+A or Ctrl+V, and press Enter to submit |
| Photo | Click the shutter or press Space. Use the circular arrow for selfie view. |
| Playing while walking | Lower with J or click outside. Use arrows to steer and Up to jump in Rail Runners. Also works in Flappy Cluck, Pixel Paddle and Slime Trail. Hiding the phone suspends the game. |
| Held camera | Up arrow triggers the shutter while you aim with your mouse. |
| Incoming calls | Numpad 1 accepts and Numpad 2 declines. You can also press K and use the green and red buttons. |
| Arcade | Click or drag. Movement games also support arrow keys, WASD or Space as applicable. P pauses. |

Minecraft’s Controls menu lets you rebind the Pocket keys. The focused phone leaves the world running. A Minecraft menu or loading screen may interrupt the phone UI.

## Apps and controls

* The lock screen blends to Home. Apps open from their icons, menus slide, and the handset turns between portrait and landscape. Search, notifications and recent apps animate into view.
* The Frog Pond artwork and launcher icons follow the reference composition. The launcher uses shadowed labels for readability. No base-game texture is distributed.
* Rail Runners has projected trains, coin pickups, jumps and a timed five-coin revive. Chess animates moves and captures. In solo Shipwrecked, move your ships before firing. Completed high scores are stored in phone settings.
* FaceTime shows one large video with a self-preview or a group arrangement with round controls. **Game** shares your game view. **Stop** ends sharing. Tapping Message opens the conversation. Leaving the call screen always stops a webcam feed.
* Library supports three, four or five columns. The Messages picker uses four. Voice notes have a waveform.

## Make it yours

* **Settings → Wallpaper & case** includes Frog Pond, Night Watch and Creeper, plus six case colors. Select a saved image in Library and press Wallpaper. You can also put a PNG called `wallpaper.png` in the game profile’s `pocket` directory and select Load wallpaper.png. A 720 × 1280 portrait image fits best.
* Settings → Display offers Automatic, 360p, 720p, 1080p and 4K. The 720p portrait canvas measures 720 × 1280. Higher settings use more memory. The icon files are 192 × 192. The physical area on the monitor still depends on the window size and phone pose.
* Use **App Store → GET** for 8 Block Pool and Stone Paper Scissors. All eleven of these games ship locally. Eight more are in Arcade. The minus button hides a game from the launcher. The other games are Shipwrecked, Rail Runners, Craftle, Flappy Cluck, Checkers, Slime Trail, Pixel Paddle, Chess and Fence Wars.
* **Contacts → player → Play together** opens Chess, Checkers, Fence Wars, Shipwrecked, 8 Block Pool or Stone Paper Scissors. Tap Invite in the game. The other player can open the banner or the invitation in Messages. Games are casual, client-simulated matches. Both players need a live paired connection or the same relay. Rounds stay in memory during this game session.
* **Clock** uses the computer’s time and includes a stopwatch and timer. Settings also controls dark mode, hand position, sound level, ringtone, Do Not Disturb and blocked players.

## Photo albums and iOS-style Settings
Open Library > Albums. Create a named album with + New. Tap any Library photo > Albums to add/remove it from named albums without duplicating the file, or choose Hide photo. The first visit to Hidden (or Hide photo) asks you to choose and confirm a password of at least six characters. Hidden photos are stored locally using AES-256-GCM with a random data key wrapped by a PBKDF2-HMAC-SHA-256 password key. They are removed from the normal Library, named albums, Snap picker, and message attachment picker; Unhide restores the original PNG. Leaving Hidden, putting the phone away, loss of focus or moving worlds re-locks it. Change the password while unlocked. There is no password recovery, and this feature cannot remove previously shared images, wallpaper copies, screenshots or external backups. Back up the encrypted vault and its key file together if you want to preserve hidden photos. Open a photo and tap Delete, then confirm permanent removal. Deleting a normal photo also removes its named-album references; deleting an unlocked Hidden photo removes its encrypted file without restoring plaintext. Settings uses grouped cards, search, switches and theme-aware appearance.

## Pocket Assistant

Install Assistant from the App Store. The full single JAR includes verified Qwen2.5 0.5B and 1.5B model weights and Apache-2.0 license, with local registration via Models > Built-in AI. Ollama runtime remains a separate user-installed program. See [ASSISTANT.md](ASSISTANT.md) for model setup, GGUF import, conversation, game context, web search and command permissions.

## Additional apps
Tap App Store > GET and then OPEN. Installed apps appear on Home. Use the arrows or scroll on Home when there is a second page.
* Maps shows loaded Minecraft terrain, visible client-known player markers, four zoom levels, and saved local world/dimension-specific pins with distance and straight-line compass direction. It does not discover unseen chunks or provide obstacle-aware routes.
* Snap sends an explicitly selected, non-hidden photo to an accepted online friend. It expires after 60 seconds if unopened. Recipient may view once for up to 10 seconds. Nothing is added to message history or the recipient Library. The relay uses in-memory temporary delivery. Screenshots or external screen recordings cannot be prevented. Both phones and the host relay must be running the new version. No public feed, video posting, external photo imports or webcam sending.
* Notes keeps text, to-do and coordinate notes locally. No note data is transmitted or automatically shared.
* Weather shows actual local biome, dimension, rain/snow/thunder, shelter state, and estimated day/night changes where a standard time cycle is available. The client cannot know the server's future weather, and the ETA assumes time advances normally.
* Music plays supported locally supplied WAV/PCM and other formats recognised by Java Sound from the profile's pocket/music folder. No music is included, streamed, or downloaded. Audio may depend on the OS and available codecs.
* YouTube opens the official mobile site in an isolated, temporary browser view with search, page back, page text input, zoom, HD/Fast capture and browser fallback. Refresh depends on the page, connection and computer. Reload refreshes the page and Retry starts a new attempt after an error. Actual site video/audio may depend on network, browser policies, verification and codecs. No download feature is included. Open in browser uses the normal browser for playback when necessary.

## Google app
In App Store, tap GET beside Google, then OPEN (or use its new Home icon). Type a query into the search field and press Enter or Go. Google uses a dedicated, background Edge or Chrome browser with a temporary profile by default. Results appear as a live web view inside Pocket. Opt in to Remember to retain cookies in a separate Pocket-only profile. If Google requests verification, use Verify in browser to complete it manually and then close that dedicated browser window. Do not sign in with private accounts if you do not want their data stored in the dedicated profile. Turning Remember off preserves existing profile data until you explicitly use Clear. Google may still request verification, and neither the phone nor the assistant attempts to bypass it. The default HD mode captures at 720 × 900 actual pixels (lossless PNG for Google). Select Fast for the lower-resolution live stream. Tap page fields and type normally, zoom, scroll and tap results. If a verification challenge appears, the Verify in browser button opens a full-size manual verification window with Pocket’s dedicated profile when Remember is enabled. Close it after verification to resume the search. If the browser is missing, Google requests human verification (which must be completed by the player), or a site does not work in the private session, use Open in browser to complete the search in the normal browser. No browser downloads are allowed inside the phone, and no queries, results or browsing data are sent through the Pocket relay. The browser session closes when leaving Google or putting the phone away. Internet access and locally installed Edge or Chrome are required for web browsing.
## Video recording

See [1.9 camera options, edits and motion photos](CHANGES.md). Physical webcam sharing is available only on 26.3. Game video works on both builds.

Tap REC in Camera to record the rear or selfie camera, and tap it again to save. The recording and live camera preview share the phone's 60 FPS target and the same clean video frames. The video duplicates frames if the GPU or encoder cannot keep up, preserving real elapsed time. Setting changes, lower game FPS, and encoder load can reduce unique frames. The camera capture hook now runs after world shader/post effects and before the HUD, using the resolved RGBA8 render target. Iris 1.11.7 bytecode confirms this is after its final color-space conversion. Live shader-pack validation remains outstanding. Motion JPEG AVI is self-contained (no FFmpeg or extra mod required). Recording excludes the phone overlay and desktop. The default recording is silent. Choose Options → Record with mic and confirm for a single recording with microphone audio. The clip is finalized on leaving Camera, hiding the phone, losing focus or leaving the world. Recordings stop after 10 minutes or before the AVI file size limit. Open Library > Videos and tap a clip to play it directly on the phone. Use Play/Pause, the scrub bar, or the +/-5 second controls. Playback uses a local decoder and does not require a desktop player. The Open folder button is optional for exporting files.

## Camera, messages and calls

FaceTime has a flip control for front/selfie and rear Minecraft views once the game camera is shared. It never turns on the physical webcam automatically. Choose Webcam and then Share explicitly. Minecraft camera sharing restores the previous game view when stopped or hidden.

* Choose Photo, Selfie, Portrait, Photo Strip, Moments or Panorama. Tap the preview to check light and contrast. The top controls adjust fill, shadows, grain, timer, aspect ratio and grid. The sparkle cycles the color filter. The shutter uses the latest received game frame.
* Photo Strip takes three shots. For Panorama, move right between three shots using the overlap guide. It combines frames without automatic alignment. Moments collects recent frames into one image. Portrait softens edges. Tap Photo Hunt to view three goals for this session. The rear, selfie and zoomed rear goals are original interpretations of the counter in the footage.
* Camera captures the Minecraft view before the phone overlay. Selfie mode uses a close, wide front camera instead of the default distant F5 view. The local avatar extends its spare arm toward the lens. The virtual phone is omitted from its own image. Flip back or leave capture to restore the earlier view and arm animation. The 0.5× lens temporarily widens the world view. Higher zoom crops the game image. Photo detail depends on the game window.
* PNGs stay in `pocket/photos`. Library shows a recent set limited by decoded memory. Older files stay on disk. Sharing compresses a picture. **Include current XYZ** is off by default and resets after each share. Enabling it sends your current in-game coordinates as a separate text. The XYZ button in a conversation inserts coordinates in your draft.
* Paired friends appear in Contacts automatically. Use Contacts to request another account on the same shared relay. Messages supports text, replies by clicking a bubble, typing indicators, receipts, photos and voice notes. **Voice** starts recording. **Stop & send** sends the note. Leaving the conversation cancels an unfinished recording. A note sends automatically at its 20-second limit.
* Phone and FaceTime support two paired phones, or groups of up to five on one shared relay. Mic and video start off. Click **Mic off** to unmute. **Game** shares the Minecraft view. **Webcam → Start preview** opens the first available computer camera locally. Only **Share webcam** sends that feed. Camera availability and device permissions depend on the operating system. Everyone in the call, including a player added later, receives enabled media.
* The green timer returns to the call. Leaving the call screen ends physical webcam sharing. Leaving the call screen also stops game video. Putting the phone away stops video. **Audio can stay live with the phone hidden**. End the call or mute before leaving it. Losing window focus mutes the mic. Leaving a world stops transmission and allows up to a minute for a world transfer before the client hangs up. Unmute after rejoining.
* Speaker changes local playback volume. Proximity broadcast and nearby-player participation are outside this build. Other Pocket users on the same relay can see a generic handset in the offhand, with no live screen content.
* **Only add trusted friends. Adding strangers could expose your IP address.** Hosts can see connecting clients’ network addresses, and guests need the host endpoint. Online/offline contacts reflect availability on the connected Pocket relay, not general Minecraft presence.
* Use a trusted relay. The host can read messages and see or hear relayed media. Calls have transport encryption on remote connections, with no end-to-end encryption. Manual tokens and in-game invitations stay in memory. Saving a standalone TLS invite requires a separate Windows confirmation. Read the [relay privacy and storage notes](RELAY.md) before inviting people.
