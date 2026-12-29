# Pair two Pocket phones

Install Pocket 1.10.0 on both computers, choosing the JAR for each Minecraft version. You can play in different worlds or on different Minecraft servers. Neither server needs the mod.

**Both PCs must already be able to reach each other.** Use the same trusted home network or a private VPN such as Tailscale that connects the two PCs. Joining the same Minecraft server alone won't connect your phones. Pocket doesn't create the VPN, use a public directory, configure your router or ask for a Wi-Fi password.

## First time

1. Press **K**, unlock the phone and open **Settings → Wi-Fi & calling** on both PCs. If you're signed in as a guest, leave that connection first. Existing hosts can keep their guests.
2. On one phone tap **Create code**. Check the network address. Tap the address to switch networks if needed. Choose **Create & copy**. If you're already in paired mode, Create code copies it immediately.
3. Send the **whole code** privately to that friend. It works once and expires in five minutes. Keep your phone online. You can cancel an unused code from this screen.
4. Your friend copies it and taps **Paste code** in Wi-Fi. Check the name, number and network. Compare the fingerprint shown on their screen with yours under **My device**. They tap **Request pairing**.
5. Compare the fingerprint on your request with the one on their waiting screen. If it matches your friend, tap **Approve** within 90 seconds. Both phones add each other as contacts. Open Messages or tap the contact to call.

Repeat for each friend. Each phone can keep up to 64 pairings. You only see the friends you paired with. Their guests and other friends stay separate. A seven-digit number works for a saved contact. A name or number alone can't find someone on an unrelated relay.

## Next time

Turn on **Start with Minecraft** if you want the phone to start hosting on that address when Pocket loads. This is optional on each computer. Otherwise, use **Wi-Fi → Paired phones → Reconnect** and confirm the network. Both phones have to be online to send messages or call. Reconnecting can take up to a minute.

**Stop hosting** disconnects guests and paired friends and turns off automatic startup. Saved pairings stay on that computer. **Paired phones → friend → Forget phone** removes the local pairing and its local paired chat history. It can't erase copies on the other phone.

## If a friend stays offline

- Turn on the private VPN first if you use one. Check each PC selected the intended network. A guest Wi-Fi network may isolate devices.
- The player who pasted the code connects to the one who created it. The creator can check the listening address and port under **My device**. The usual pairing port is TCP 24752. Keep access private.
- If the creator's address, port, profile or key changed, forget the old pairing on both sides and exchange a new code. The same applies if only one person forgot the other.
- A name, number or device already in use can prevent pairing. This includes old guest accounts on either relay. If a friend already has a guest account, they can still use that guest invite.
- Both clients need a Minecraft Java runtime that includes keytool. If the saved network is unavailable, open Wi-Fi and select a reachable address again.

Paired phones support text, read receipts, photos, voice notes, game invites and one-to-one voice or video calls. For group calls, Snap or offline delivery through a running shared host, use **Guest invites & hosting** and have everyone join that host.

## Privacy

Only pair with trusted friends. The code includes a private network address, port, player name, number, device fingerprint and temporary secret. Clipboard history can retain it. A fingerprint identifies a device key and doesn't verify a Minecraft account. Both peers can see the connection address and save content. The mod stores pairings and a limited, unencrypted chat history in the local profile. Keep the profile folder private.