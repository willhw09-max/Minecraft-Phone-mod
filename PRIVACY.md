# Privacy

I want people to be able to use the phone without giving me their personal information. Pocket doesn't connect to a central Pocket account or an official public Pocket relay.
- Your photos, videos, albums, notes, settings and map pins are saved on your computer. They're not automatically sent to other players. Hidden photos are encrypted locally and require the password you set. If you lose the password, I can't recover them for you.
- Ordinary camera photos can store the date, biome and coordinates beside the image in pocket/photos/.captures. Hiding a photo removes this information permanently. Capture XYZ is optional when sharing in Messages. Nearby Toss omits these details. The image itself may show your location. Nearby suggestions match player names. Check who will receive the photo.
- If you connect to a private relay, the host can see your network address and read messages, attachments and relayed calls. The relay keeps a limited message and attachment history on the host's computer. Remote connections use TLS. They are not end-to-end encrypted.
- The microphone and camera are off when a call starts. You need to turn them on yourself. The webcam has a local preview before you share it. Audio can stay active when you put the phone away, so mute or end the call if you don't want anyone to hear you.
- Google and YouTube connect to their real websites through a locally installed browser. They see your normal network connection. The Remember option saves cookies in a separate Pocket browser profile. You can clear them in the phone. Turning Remember off leaves existing cookies in place until you use Clear.
- Assistant uses a local model runner. Game context and web search are off by default. The Game option shares a read-only snapshot with your local model, and Web sends only the query you type to Google, not your game context or conversation. Use a trusted local AI runner with its cloud features turned off.
- Pocket doesn't have a public Snap feed. Snaps are sent to accepted online contacts, but there is no way to stop a recipient from taking a screenshot or recording their screen.

The notification center can display senders, invitations and message previews on your phone. Settings → Notifications → Hide names and previews masks these details. Incoming calls still show the caller. Clearing an alert leaves the underlying message or invitation intact.

When you explicitly choose **Save network** on Windows, Pocket stores one standalone TLS invitation per game folder and player in `pocket/saved-relays` using Windows user-scoped data protection. The invitation includes the relay login token. Anyone using your Windows sign-in could reconnect as you. Saving is off by default. Forget removes the local record and leaves active connections and the relay account in place. Clipboard history or backups may contain other copies. If an invite has been shared accidentally, ask the operator to replace it.

## Paired phones

- Creating a code shares your chosen private address, listening port, Minecraft name, number, device fingerprint and a temporary secret. The two hosts can see each other's network addresses. A friend can copy the code and your clipboard history can retain it. Approval requires a matching, unexpired secret and a separate decision by the host. Check the fingerprint with your friend before approving.
- Paired connections use TLS with device certificates. The identity belongs to the local profile. The key in `paired/device.bin` uses the current user's Windows data protection on Windows or owner-only file permissions on supported POSIX systems. The certificate can be reused across restarts. A peer can read and save content you send.
- `pocket/private-host/owner-<player>/paired/friends.bin` contains names, numbers, device fingerprints, block status, the creator's address and port on the joining phone, and up to 240 recent messages across paired chats with a 12 MB attachment limit in total. This history is unencrypted on disk. Forgetting a phone removes that pairing and chat history locally. The other person's history, backups and separately saved content remain.
- The selected address is kept in settings for reconnecting. Automatic hosting is opt-in. Stop hosting turns off startup and leaves pairings saved. The phone never requests a Wi-Fi password.

## Sharing safely

Only add people you trust. Never share your relay invite or token publicly, and remember that photos and messages sent to someone else may be copied or saved.

An optional six-digit passcode locks the interface. It does not encrypt files, protect the Minecraft account or stop all call controls. Use the Hidden album for private photos. It cannot retract existing copies such as wallpapers, screenshots, backups or shared attachments.

## Sharing in 1.9

Circle posts and game replays live in memory. The other player can still record them. A friend can watch only the game view after you allow it. Stop sharing from the game, or leave the round.

Nearby sharing checks the visible Minecraft username against a contact on the relay. Verify identities yourself. Find My shares exact in-game coordinates while both friends keep the page open. AirDrop saves approved clips locally and uses Messages for photos. Canceling a transfer does not retract a saved file.

Calendar reminders, game progress and movement totals are saved locally. Health reads the Minecraft player’s movement, food and health. Voice Memos uses the real microphone when you record. Camera uses the mic only after a separate confirmation for one clip. Shared clips can contain that audio.
