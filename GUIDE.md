# Pocket 1.11.3 · Player guide

Press **K** in a world and click the lock screen. Scroll to find **Keybinds**, or tap Search above the dock. The 36 articles in **Settings → User Guide** work offline and link straight to the screens they describe.

![Settings and the in-game User Guide](docs/images/guide.png)

## Install or update

Match both Pocket and Fabric API to the Minecraft version in your launcher profile.

| Minecraft Java Edition | Java | Fabric Loader | Fabric API |
| --- | --- | --- | --- |
| 1.20.1 | 17+ | 0.20.1+ | 0.92.2+ |
| 1.21.11 | 21+ | 0.20.1+ | 0.141.7+ |
| 26.3 | 25+ | 0.19.5+ | 0.170.0+ |

Close Minecraft. Put Fabric API and **one** Pocket JAR in the profile’s `mods` folder. Pick **Slim** for the phone and all its apps, or **Full** to include two local Assistant models for Ollama.

If you’re updating, remove the old Pocket JAR. Keep the profile’s `pocket` folder in place. It holds your photos, saved contact names and other phone data. Start Fabric and join a world.

## Rename a contact

1. Open **Contacts** and tap a friend. Check their number, especially if you know two people with the same name.
2. Tap **Edit** at the top right. Type a name of up to 32 characters. Spaces and emoji are fine.
3. Tap **Save** or press **Enter**. To leave the old name alone, tap **Cancel** or go back.

The name appears in Contacts, Messages, calls and alerts. Your friend keeps the same number and sees no change. For a new contact, tap **Compare safety code** on their card before you send a message or call. Pocket saves your names on this computer for the current account and Minecraft profile.

To undo a rename, open the contact and choose **Edit → Use original name → Save**.

[See the editor with a sample contact](docs/images/contacts-edit.png)

## Use the phone while you play

Say you’re mining and watching TikTok. Play a video, then press **Esc**. The phone drops to your side and you can aim again. If your pickaxe is in your preferred hand, Pocket uses the other hand when it’s free. To choose a side, go to **Settings → Hold in right hand**.

| What you want to do | What to press |
| --- | --- |
| Bring the phone closer | **K** |
| Hold it or put it away during play | **J** |
| Return mouse control to Minecraft | **Esc** |
| Go back a page | Right-click or tap **Back** |
| Turn the Home Screen page | Scroll |
| Open Control Center | Drag down from the battery |
| Tap the phone at your side | Assign **Use phone in hand**. Press it to get a cursor, then press **Esc** to aim again. |
| Take a call with both hands free | Assign **Answer in background**. The call bar appears at the top when you connect. |

K and J are the defaults on a fresh profile. The other 92 bindings start empty. Minecraft can carry over keys from a previous version. Check **Keybinds → Actions** to see what’s set up in this profile.

## Pick a key

1. In **Keybinds → Actions**, search for **Next TikTok** and tap it.
2. Press a key or pick one on the keyboard. Tap **Assign** to save a free key. **Esc** cancels while Pocket is listening.
3. Go back to TikTok and press **Esc** to lower the phone. Press your new key to scroll once without changing your aim.

Open **Keyboard** to see the controls registered with Minecraft, including other mods. Tap a key to see what it does. Green means free, blue means Pocket, amber means another control, and red warns about a conflict. Use the arrows to see the keypad and mouse buttons. **Unused** lists keys with no registered assignment. System shortcuts outside Minecraft may still use them.

**Using Iris?** Some profiles use K to toggle shaders. If you see that conflict, pick a free key for **Focus / lower phone** in Minecraft’s Controls or in Keybinds. Pocket leaves your shader settings alone.

**Use anyway** keeps other assignments. Next TikTok and Next song can share one key because they work in different apps. Two equally specific Pocket actions that apply at once cancel each other out. A Minecraft or mod action can still fire. To undo a change, tap the action and choose **Unbind** or **Reset**. Changes also appear in Minecraft’s Controls menu.

## Shortcuts worth trying

| App | Try this |
| --- | --- |
| TikTok, YouTube, Music and Library | Bind **Next item** and **Previous item**. They switch songs or photos, move through posts or skip five seconds in a saved clip. Online controls depend on the site and player. |
| Home | Bind **Switch phone hand**, **Go back** or **Recent apps**. **Select under cursor** taps where you’re pointing. |
| Calls | Bind **Mute or unmute**, **Flip call camera** or **End call**. The preview and selfie angle follow the hand holding the phone. |
| Messages | **Quick reply** opens your current chat or the latest incoming message. Check the name, type, then send. |
| Notifications | Cycle through alerts and open or dismiss one. Dismissing an alert leaves its message unread. |
| Camera | Take a photo, flip, zoom or record. The recording shortcut saves a silent clip. Use the mic option in Camera to include sound. |
| Games | Bind directions for Rail Runners, Pixel Paddle, Flappy Cluck or Slime Trail. The up key also works as a shutter in Camera. |

For an app you use often, search for its name in **Actions** and set a key to open it directly. Install optional apps from the App Store first.

## Make it yours

Open **Settings → Home & appearance → Arrange icons**. Drag an app onto a slot or a page arrow. To group apps, tap **Edit folder** and tap each app you want inside. Open **Widgets** to change the tiles.

In **Settings → Wallpaper & case**, choose the case color and wallpaper. To use a screenshot, open the picture in **Library** and tap **Wallpaper**. Dark mode and the option to hold the phone in your right hand are in Settings.

## Install an app

Search the **App Store** and tap **GET**. If it says **OPEN**, it’s already installed. The minus button hides the app. To bring it back, find it in the store and tap **GET** again.

For apps you made yourself, open **App Store → My Apps** and drop one `.pocketapp` file onto the screen. Find it in the store to install it. The [app builder](src/main/resources/assets/pocket/Pocket-Builder.html) is an HTML file. Download it and open it in your browser.

## Talk to a friend

[Connect to Pocket Cloud](CLOUD.md) and tap a name in **Contacts** to send a message or [start a call](CALLING.md). Cloud calls are one-to-one. Tap **Unmute** to talk. On FaceTime, tap **Camera** to share your Minecraft view and **Flip** to show your character. Pocket Cloud never turns on your computer’s webcam.

Press **Esc** to lower the phone, then **J** to tuck it away. The call bar at the top shows the timer, mic and camera status. **Putting the phone away keeps any active mic and camera on.** Press **K** to bring the controls back. Tap **Stop** to end video sharing and keep talking.

If your selfie is blocked, step away from the wall. If you’re using an Iris shader pack, switch it off to use the selfie camera. Pocket leaves your graphics settings alone.

Tap the bell on Home to check alerts. **Find My** lets you choose whether to share coordinates. With **AirDrop**, pick a friend and offer a photo. They can accept or decline.

## Save a spot and get back to it

In **Notes**, tap **+ XYZ** at the location, name it and save. In **Maps**, tap **Pin here**. The next time you get lost, choose the spot under **Pins**. **Compass** shows which way you’re facing. The map only knows about terrain the game has loaded.

![Notes, Calendar, Maps and other apps in dark mode](docs/images/apps-dark.png)

## Take a selfie or record a clip

Switch cameras in **Camera**, choose a pose under **More** and tap the shutter. To record, select video and tap record twice, once to start and once to stop. For a clip with sound, choose **More → Record with mic** and confirm. Ask nearby players first.

Open **Library → Share → Send in Messages** to send a picture. Check the preview and **Include capture XYZ** before you send it. For an album, open the picture and tap **Albums**. Keep your Hidden album password somewhere safe. Pocket can’t recover it.

## Bring your own files

Drop a photo, audio file or MJPEG AVI onto **Files**. For music, put tracks in `pocket/music` in this profile and tap **Refresh** in Music. PCM WAV, AIFF and AU work. MP3 support varies. In **Voice Memos**, tap **Stop & save** within 18 seconds. Back cancels the recording.

## A few things to try

- Give yourself ten minutes to finish a roof with **Clock → Timer**. Use **Calendar** for a reminder.
- Choose **Shortcuts → Edit** and put **Toggle quiet** on a tile. In Notifications, hide private message previews on the lock screen.
- Ask [Assistant](ASSISTANT.md) for a recipe. To save the answer, open it in Notes and tap **Save**.
- Invite a friend to [8 Block Pool](ARCADE.md) or play a quick round of Shipwrecked on one screen.
- For Google, YouTube or TikTok, use a computer with Chrome or Edge installed. If a website asks for verification, finish it in the full browser. Sign-in and playback depend on the site.

## If Minecraft slows down

Try **Settings → Display → Automatic**. In **Performance**, turn on **Low power** to draw the phone at 30 Hz. FaceTime adjusts separately, up to 1080p when both Cloud phones run 1.11.2 or newer. Low power limits detail. The actual resolution depends on the game view, available memory, frame rate, scene and connection.

[Light mode gallery](docs/images/apps.png) · [More help](SECURITY.md) · [Back to Pocket](README.md)
