# Pair two phones

> These steps describe older private connections. Pocket 1.11.3 uses [Pocket Cloud](CLOUD.md) in Wi-Fi & calling.

For two friends on the same home network or a private VPN, a pairing code lets the phones reach each other directly. Each of you can keep hosting your own phone. You can play in different worlds. Joining the same Minecraft server by itself doesn’t connect your computers.

If you’re in different places with no shared private network, use [Pocket Cloud](CLOUD.md) instead.

## The first time

Both players need Pocket 1.11.0. Open **Settings → Wi-Fi & calling**. If the Cloud notice appears, tap **Stay offline** to reach private pairing. Leave any guest connection first.

1. **On the first phone**, tap **Create code**. Choose the address on the network you share. Tap **Create & copy**. If you’re already hosting, the code copies straight away.
2. Send the whole code privately to your friend. Keep the phone online. The code works once and expires after five minutes.
3. **On the second phone**, copy the code and choose **Paste code**. Check the name, number and network. Compare the fingerprint with the first phone’s **My device** screen. Tap **Request pairing**.
4. **Back on the first phone**, compare the fingerprint with your friend’s waiting screen. If it matches, choose **Approve** within 90 seconds.

Both phones add the new contact. Open **Messages** or call from **Contacts**. Pair separately with each friend. A phone can remember up to 64 pairings. Your friend’s guests and other pairings stay separate.

## Coming back

Choose **Paired phones → Reconnect** and check the network. Allow up to a minute. For automatic hosting, enable **Start with Minecraft**. **Stop hosting** turns it off, disconnects guests and keeps your saved pairings.

To remove someone, choose **Paired phones → friend → Forget phone**. This also removes that paired chat from your local profile. It can’t erase what the other person saved.

## If your friend stays offline

- Make sure both players are online. If you use a private VPN, connect it first. Guest Wi-Fi may isolate devices.
- The person pasting the code connects to the person who made it. Check the address and port in **My device** on the first phone. The usual pairing port is TCP 24752. Keep access private.
- If a device key, address or port changed, check both profiles before forgetting a pairing. Back up any local messages you want to keep. If you pair again, use a fresh code.
- If a name or number is already registered as a guest, use the existing guest invitation. Both computers need a Java installation with `keytool`.

A code includes your private network address, port, player name, Pocket number, fingerprint and a temporary secret. Clipboard history can retain it. Compare fingerprints with someone you know. A fingerprint identifies a device key. It doesn’t verify a Minecraft account.

[Group calls and private hosting](RELAY.md) · [Privacy](PRIVACY.md)
