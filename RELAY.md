# Pocket private relay

**Only add trusted friends. Adding strangers could expose your IP address.** A private relay does not anonymize connections: the host can see client network addresses and guests need the host endpoint. Do not host for strangers.
Each player runs the mod. For two friends who both host, use [phone pairing](PAIRING.md) on a shared LAN or private VPN. For group calls, Snap or guest access, choose one shared relay as described below. You can host inside Minecraft or run the standalone relay separately under Java 25. Local apps work offline.

## Paired hosts

Both players use **Settings → Wi-Fi & calling**. The creator shares a one-use code and approves the other device. The second phone reconnects to the address in the code. Hosts bind the guest service to one private IPv4 address on TCP 24751 and peer connections to TCP 24752, with alternate ports if occupied. Verify actual ports in Wi-Fi. No public directory or routing through other friends is provided. The standalone relay below handles shared accounts only.

## Shared relay compatibility

The same relay serves both Minecraft builds. Use this 1.10.0 relay for nearby video transfers. Older relays lack video transfer support. Both people must be contacts, accept the transfer and stay nearby. A matching visible username within 16 blocks does not prove identity. The host can see all relayed packets, including clips, shared coordinates, game frames and posts.

## Private invitations in 1.10.0

On a trusted private network use Settings → Wi-Fi & calling → Guest invites & hosting → Host. Pick an address and start hosting. Enter a friend's exact username, review and send the generated invite privately. They open Guest invites & hosting → Join → Paste invite and verify the host before joining. The host must keep Minecraft open. A new hosting session invalidates prior invites. Tap Copy next to your seven-digit number to share just the number. For unpaired players a number only works inside that relay. Friends still need to accept contact requests.

An operator with an already reachable standalone TLS relay can issue a pinned invite for a **new** account. Stop the relay first, use its existing working directory and substitute the real hostname, port, certificate fingerprint and account. The host name must be a fully qualified DNS name up to 48 characters. Do not include an HTTP prefix.

```text
java -cp relay.jar dev.pocket.RelayInvite Alex relay.example.org 24751 CERTIFICATE_SHA256
```

The command prints a private credential. Send it only to the named person and restart the relay with its existing TLS configuration. Verify the host and fingerprint with them independently. Guests paste the code into the same Join screen. The code does not set up DNS, issue certificates or make a private network reachable. Anyone with the code can use that account. For existing users and other addresses, keep using Advanced.

## Optional saved relay on Windows

Join a reachable standalone relay with a `pocket-tls1` invitation. From Wi-Fi → Manage guest connection choose **Save network** and confirm. Each player has one slot per profile. To switch networks, join with another invite and explicitly confirm replacement. Open **Guest invites & hosting → Saved network** and review the player, address and all eight groups of the certificate fingerprint before joining. Save only on a private Windows account. Use **Forget** to remove the local record, or **Disconnect** to leave the relay.

Manual tokens and temporary in-game host invites are ineligible for saving. The stored file uses Windows data protection for the current login. If Windows cannot open it, paste a fresh invite. The phone never automatically joins a saved guest invitation on startup. Start with Minecraft applies to paired hosting only.

## In-game hosting on a private network

Both players need access to the same LAN or an already configured private VPN. The Host screen lists local private IPv4 addresses. It can also list addresses from 100.64.0.0 through 100.127.255.255 on adapters identified by name as Tailscale, ZeroTier or WireGuard. Choose the correct adapter and only use it with a group you trust. These shared-range invites require Pocket 1.10.0 on both clients. Actual reachability depends on your network. Pocket does not configure a VPN, change a firewall or open router ports.

The host can use **Host fingerprint** to compare the full certificate fingerprint with a guest. Compare it through a trusted separate channel before joining. Stopping an in-game relay now asks for confirmation, then drops all guest sessions. New host sessions need new invitations.

## Using a number

On Phone → Keypad, tap your number to copy it or tap Paste to fill in a friend's number. Paste accepts seven digits with an optional space or hyphen after digit three. A pasted number only fills the keypad. You must send a contact request separately and wait for acceptance before calling. All numbers are specific to one relay.

## First run on one computer

1. Put `relay.jar` in a dedicated folder, open a terminal there and run these commands. Replace Alice and Bob with exact in-game usernames. Use the same working directory every time.

   ```text
   java -jar relay.jar add Alice
   java -jar relay.jar add Bob
   java -jar relay.jar serve
   ```

2. Each `add` command prints one personal token. Save each token privately and give it only to the matching player. Names are case-sensitive and accept 1–16 ASCII letters, numbers and underscores. A token proves the player has access to that relay account. The relay does not verify ownership through Microsoft.
3. On each local game client open **Settings → Wi-Fi & calling → Advanced**. Use host `127.0.0.1`, port `24751`, the player's personal token and an empty fingerprint. Select **Connect**. One account can have one session at a time.
4. On Alice's phone open **Contacts → +**, enter Bob's exact name and select **Send request**. Bob accepts in Contacts. Test a message, then a call. Each participant must explicitly enable their own microphone and choose whether to share the game view or a webcam. Start with headphones to avoid echo.

The default listener only allows connections on the relay's own machine. Stop it with Ctrl+C. Add accounts while stopped and restart. To replace a lost token, stop the relay, remove just that person's line from `pocket-relay/users.properties`, then run `add` with the same name. Reusing a name can grant access to that person's previous history. Never reassign an existing name to someone else.

## Friends on separate computers

All non-loopback connections require TLS. For a small group on a trusted LAN or private VPN, use the JDK's `keytool` once to make a private certificate. Choose your own keystore password. Use your host machine's LAN or VPN address in place of `192.168.1.40`.

```text
keytool -genkeypair -alias pocket -keyalg EC -groupname secp256r1 -storetype PKCS12 -keystore pocket.p12 -validity 365 -dname "CN=Pocket"
java -jar relay.jar serve 24751 192.168.1.40 pocket.p12
```

* The host enters the keystore password when prompted. For unattended hosting the relay also reads `POCKET_STOREPASS` from its process environment. Keep this password and the `.p12` file private.
* Share the exact host, TCP port and **SHA-256 certificate fingerprint** printed at startup through a trusted channel. Give each person their own token separately. Allow inbound TCP on that port only from the intended network.
* In **Settings → Wi-Fi & calling → Advanced**, set the host without a URL scheme, port and the 64-digit hexadecimal fingerprint. Paste your personal token last. Editing the address or fingerprint clears the token. The host player uses the same settings too. A fingerprint enables TLS even on loopback. A certificate change requires everyone to verify and enter the new fingerprint.
* With a publicly trusted certificate and matching remote DNS name, leave the fingerprint empty to use Java's standard certificate and hostname checks. Never leave it empty for a self-signed certificate.

## What other players and the host can see

* Unblocked users on the relay can see each other's name, connection status, held phone and case colour. Contacts can exchange text, photos, voice notes, typing indicators, read receipts, game invitations and calls. Blocking removes the contact in both directions and hides presence. Unblocking requires a new contact request.
* A call has up to five people including pending invitations. An active participant can invite a contact. Joining a group shares enabled audio and video with all accepted participants, including future joiners. Turning off the camera clears its preview for recipients. The Game control uses the Minecraft view. Webcam uses a separate local preview and a Share webcam button. Leaving the call screen ends webcam sharing. Speaker mode increases local playback volume. It does not transmit to nearby players.
* The host can read messages, attachments and live traffic. TLS protects traffic between each device and the relay. There is no end-to-end encryption. The relay saves account token hashes in `users.properties` and unencrypted contacts, requests, blocks, message history, attachments, receipts and recent calls in `history.bin` under `pocket-relay/`. Restrict access to this folder and its backups. Live call audio and video are forwarded without recording.
* The relay retains up to 280 messages and 18 MB of attachments **across the whole group**, plus up to 32 call records per account. Older entries are evicted. Contacts can receive retained messages when they reconnect. This is a rolling history, so save important photos separately. State is saved about once per second and during clean shutdown.
* Text is limited to 2,000 characters. Photos are compressed to JPEG, up to 1,024 pixels on the longest edge. Notes use 16 kHz mono PCM, up to 20 seconds. Live video uses JPEG up to 432 pixels on its longest edge. Congested clients can drop live packets to avoid a growing delay. The relay accepts up to 64 concurrent sockets.

## Connection problems

* **Invalid account or token** — Check spelling and case, confirm the host added the player and restarted the relay, then paste that player's token again. Manual tokens stay in memory. For a saved standalone network, use Forget and paste a fresh invitation.
* **Account already connected** — Disconnect the other client. After connection loss the phone retries with increasing delays of up to 30 seconds. **Disconnect** stops retries and ends capture.
* **TLS failed** — Verify the host, port, device clock, certificate expiry and fingerprint with the host. A pin mismatch stops retries. Connect again after correcting it.
* **Relay unavailable** — Verify that the host is running `serve` from the right folder, listening on the address players use and reachable on the specified TCP port. A remote player using `127.0.0.1` is connecting to their own machine.
* **Microphone unavailable** — Check the default input device and OS microphone permissions for Java. Voice notes and live mic capture use the same device and cannot record simultaneously.

## Developer checks

From the extracted source folder, first follow the build instructions in [README.md](README.md). Tests use disposable accounts, generated images and synthetic audio on loopback. To include the TLS test, run the following in PowerShell with JDK 25 on PATH. Use a fresh test folder. Never use this certificate for hosting.

```powershell
New-Item -ItemType Directory -Path build/nettest -Force
keytool -genkeypair -alias test -keyalg EC -keystore build/nettest/loopback.p12 -storetype PKCS12 -storepass test-only -dname CN=localhost -validity 2 -ext SAN=IP:127.0.0.1
$env:POCKET_TEST_CERT = (Resolve-Path build/nettest/loopback.p12).Path
python build.py --test
```
