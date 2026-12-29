# Calling across Minecraft servers

## Pocket 1.10.0 beta

Game video is available on both Minecraft builds. Physical webcam controls are available only on 26.3. Video resolution and sending rate can drop when encoding or the network falls behind. On a brief relay interruption, a caller may tap a callback banner after reconnecting. The recipient must answer again. A lost connection stops the mic and camera.

Pocket starts offline unless you enable **Start with Minecraft**. Players in different worlds or Minecraft servers can [pair their own hosts](PAIRING.md) for one-to-one calls over a reachable private network. Each host connects only to approved friends. Guests cannot use that connection to reach the other host. For a group, join one shared in-game or standalone relay. See [setup and privacy](RELAY.md).

Each relay assigns a persistent seven-digit number to each exact username. Calls require confirmed contacts. An invite authenticates a relay account. It provides no proof of Microsoft account ownership. Changing the host or the relay data folder can change your number and contact list. The relay operator can read messages and call media.

Shared 1.10.0 relays support up to five people including you. Invitations reserve a seat. The current TCP transport uses JPEG up to 432 pixels on the long edge and 16 kHz mono PCM in 20 ms packets. Video targets 30 fps. The client prioritizes voice and controls, keeps the newest waiting frame per stream and budgets 2.7 MB/s for outbound video and attachments. Two local test clients exchanged synthetic video at approximately 29 frames per second. Performance over the internet and on physical cameras will vary.

## Keeping a network

Windows users who joined a standalone TLS relay from an invitation can choose **Save network** after connecting. The next session starts offline. Select **Saved network** and verify the host and fingerprint before joining. **Forget** removes the saved invite on this PC. The operator manages the account on the relay. In-game host sessions still require fresh invites.

## Proposed managed service

A future opt-in service would let friends join from different networks without operating a relay. Keep offline and self-hosted play available. Keep each private directory separate and require consent before transferring contacts.

**Accounts and numbers.** Use [system-browser authorization with PKCE](https://www.rfc-editor.org/rfc/rfc8252.html#section-6), individually revocable devices and OS credential storage. Bind numbers to durable account IDs so they survive name changes and device replacement. Never collect Minecraft session credentials. Require accepted contacts for presence and ringing. Include blocking, reporting and invite limits.

**Media.** Use a maintained WebRTC SDK with Opus, adaptive video and regional selective forwarding units. Issue short-lived grants for accepted members. Enforce relay-only candidates using [TURN](https://www.rfc-editor.org/rfc/rfc8656.html), prefer UDP and offer TURN over TLS where UDP is blocked. Fail closed if relaying fails. This limits [address exposure to other players](https://www.rfc-editor.org/rfc/rfc8827.html#section-6.4). Operators still see connection metadata.

**Trust.** [DTLS-SRTP](https://www.rfc-editor.org/rfc/rfc8827.html#section-6.5) protects each connection to the forwarding service. Treat that service as able to read media. Require a reviewed [SFrame implementation and group key management](https://www.rfc-editor.org/rfc/rfc9605.html#section-5) before claiming end-to-end media encryption. Keep capture opt-in and exclude credentials and media from logs.

## Proposed release gates

1. Run 100 call cycles with zero stale previews, unauthorized participants or capture after hang-up. Confirm offline mode sends no service traffic.
2. Pilot two- and four-person calls across networks with blocked UDP, 3% loss and 100 ms round trips. Verify relay-only routing and continued audio under video congestion. Target first audio within two seconds at the 95th percentile.
3. Test device revocation, recovery, blocking, account deletion and regional outages. Publish retention policies and limits. Verify rollback preserves offline and self-hosted modes.

