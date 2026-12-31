# Pocket privacy

**Pocket 1.11.0 · Minecraft Java Edition**

You can use the phone offline. Calls, websites, Pocket Cloud and private hosting each use a different connection. This page explains what goes where and how to ask for a change.

## Pocket Cloud and Pocket Verification

When you ask for a code, Pocket checks the device associated with your Minecraft profile. The Minecraft account ID selects a local device file. Pocket Cloud uses Discord for sign-in. It doesn’t ask for a Minecraft password or access token.

Discord sends the app your account ID, username, command details and information identifying the interaction, server and channel. The phone shows your Discord username or the last digits of your account ID so you can check the request. The code expires after five minutes. Discord processes the command under its [privacy policy](https://discord.com/privacy).

Pocket uses an identifier derived from your Discord ID to find your number when you sign in again. The service keeps this link, a device identifier, the number, the notice version and when you linked. It also keeps contact requests, contacts, blocks and restrictions. Those records let the service reconnect your phone, restore a number and enforce blocks.

The relay runs on Cloudflare. Cloudflare processes network addresses. Pocket uses a rotating identifier based on part of the address to limit abuse. The relay can see which phones communicate, when they connect and how much data passes between them.

In 1.11.0, verified phones encrypt Cloud messages, photos and calls before they pass through the relay. Compare all eight groups of your safety code with the other person through a separate trusted channel. Older beta.11 Cloud clients allowed the relay to read and hear content. A recipient can still copy or record what you send. Linking doesn’t send your phone conversations to Discord.

## Disconnecting, switching devices and deletion

- **Disconnect** ends the connection. A session lasts up to 24 hours. The same profile can reconnect using saved access for up to 30 days after a successful sign-in or reconnect.
- **Sign out on this device** removes saved access. Your number stays linked. Restoring it elsewhere signs out the previous phone. Contacts and blocks move with the number.
- Your local profile can keep up to 280 recent Cloud texts. Old chats, notes and photos stay on the device where you saved them. Deleting Cloud records can’t erase someone else’s copies.

To ask about your data, correct it, or request deletion of a Discord link or Cloud records, open [#legal-requests](https://discord.com/channels/1587566354083487817/1587919675722043465) in [Files Pocket Phone](https://discord.gg/QwmKujGrPa). Use **Threads → Create Thread → Private Thread**. Choose the Legal role inside the thread. If that option is missing, ask the server owner privately for a way to submit your request. We may need to check ownership. Never send a password, code, token or device file.

For misconduct or an appeal, use [#report-a-user](https://discord.com/channels/1587566354083487817/1587919609447587962). For an intimate image shared without consent, go directly to **#legal-requests**. Describe where it appeared. Don’t forward the image. Discord processes the information you submit. Invited people, administrators and people with Manage Threads can read private threads. Closing a thread leaves its messages in place.

## Private connections

**Pairing two phones** shares a private network address, port, player name, number, device fingerprint and a temporary secret. Both computers can see each other’s network address. Pairings and a limited chat history are saved on the computer. Paired chat history is unencrypted on disk. Forgetting a phone removes its local pairing and paired history. Clipboard history and backups may still contain copies.

**Joining a shared relay** lets the host see your address, messages, attachments and call media. Remote connections use TLS to reach that host. A running relay can keep messages and attachments for delivery. On Windows, **Save network** saves a standalone invitation using protection tied to your Windows login. Forget it on shared computers.

## On your computer

- A passcode locks the phone interface. Anyone who can read the profile folder may still be able to read its files. Hidden photos have a separate password.
- A photo can show where you are. Check **Include capture XYZ** before sharing. **Find My** shares coordinates while both friends have it open, for up to 60 seconds.
- You choose when to use a microphone, share game video or record a clip with sound. Putting the phone away can leave a call running.
- Google, YouTube and TikTok use their websites through a browser on your PC. Sites can see your connection. Use **Clear** to remove remembered browser data. Turning off **Remember** alone leaves existing cookies.
- The offline guide runs locally. Optional [Assistant](ASSISTANT.md) features can send a game snapshot to a local model or a typed search query to Google. Check those switches before asking a question.

[Cloud terms](TERMS.md) · [Reporting and safety](SECURITY.md) · [Back to Pocket](README.md)
