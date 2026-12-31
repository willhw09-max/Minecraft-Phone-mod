package dev.pocket;

import java.awt.Shape;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Local help. Reading and searching never opens a service. */
final class UserGuide {
    static final String QUERY="guide.search";
    record Topic(String section,String title,String icon,String target,String hints,String... copy){
        boolean matches(String query){
            String index=(title+" "+section+" "+hints+" "+target+" "+String.join(" ",copy)).toLowerCase(Locale.ROOT).replace("‑","-").replace("wi-fi","wifi");
            for(String word:query.replace("wi-fi","wifi").split("\\s+"))if(!index.contains(word))return false;
            return true;
        }
    }
    private static final String BASICS="GETTING STARTED",CLOUD="WI-FI & YOUR NUMBER",FRIENDS="STAY IN TOUCH",
        MEDIA="CAMERA & MEDIA",TOOLS="EVERYDAY APPS",PLAY="GAMES",OPTIONS="SETTINGS & PRIVACY",HELP="TROUBLESHOOTING";
    static final List<Topic> TOPICS=List.of(
        new Topic(BASICS,"Get around your phone","Settings","Settings","keys controls buttons close",
            "Open Pocket","The default keys are K to bring the phone closer and J to hold it or put it away. Press Esc to return to Minecraft.",
            "Find an app","Scroll on the Home Screen to turn the page, or tap Search above the dock and type an app’s name.",
            "Go back","Tap Back or right-click on most screens. If you changed a key, check Minecraft’s Controls menu for the Pocket bindings."),
        new Topic(BASICS,"Set up your keybinds","Keybinds","Keybinds","controls shortcuts keys assign unbind reset mouse keyboard",
            "Pick an action","Open Keybinds from Home or Settings. In Actions, search for Next TikTok. Tap the row and press the key you want, or pick one on the keyboard.",
            "Check before saving","If another control uses that key, you’ll see it before you confirm. Tap Assign to save a free key. Esc cancels the choice.",
            "Change it later","Tap the action again to Unbind or Reset it. Changes work both ways between Pocket and Minecraft’s Controls menu. Your old bindings carry over."),
        new Topic(BASICS,"Find a free key","Keybinds","Keybinds","conflict keyboard mouse buttons unused keys red green blue orange",
            "See what’s taken","In Keyboard, tap a key to see what uses it. Green means free, blue means Pocket, amber means another control, and red warns about a conflict.",
            "Start with an empty slot","Open Unused. Pick a key, then choose the action you want. Pocket checks Minecraft’s registered controls, including mods.",
            "Share a key carefully","Next TikTok and Next song can use one key in different apps. Use anyway keeps the other binding. A Minecraft action on the same key may still fire."),
        new Topic(BASICS,"Use the phone in hand","Keybinds","Keybinds","offhand cursor aim mouse hand switch interact raise lower held",
            "Keep playing","Press J in Minecraft to hold the phone. If you’re carrying a tool, Pocket uses a free hand. Set your preferred side in Settings or bind Switch phone hand.",
            "Tap without raising","Bind Use phone in hand. Press it for a cursor on the lowered phone. Click or scroll, then press Esc to aim again.",
            "Skip a video","Bind Next item. With TikTok playing, press Esc to lower the phone. Press your key to move to the next post. Your mouse stays on the game."),
        new Topic(BASICS,"Home Screen & widgets","Widgets","Appearance","folder move icons edit control center",
            "Put an app within reach","In Settings, open Home & appearance, then Arrange icons. Drag an app onto a slot, or onto a page arrow to move it across screens.",
            "Make a folder","In Arrange icons, tap Edit folder and tap the apps you want to keep together. Tap an app again to take it out.",
            "Quick controls","Open Widgets to change your tiles. For Control Center, drag down from the battery in the top right."),
        new Topic(BASICS,"Install and find apps","App Store","App Store","missing downloads get delete custom",
            "Add an app","Open the App Store and tap GET beside the app. If it says OPEN, it’s already installed. The minus button hides it from the Home Screen.",
            "Bring it back","Find the same app in the store and tap GET again.",
            "Your own apps","Open My Apps inside the store. Drop one .pocketapp file onto that screen, then find it in the store and tap GET."),
        new Topic(CLOUD,"Connect with Discord","Settings","Wi-Fi","setup code server verify link cloud",
            "Start on your phone","Open Settings, then Wi-Fi & calling. Read the notice. Tap Agree & continue to start, or Stay offline to use local apps.",
            "Get a code","Join Discord opens Files Pocket Phone. Already there? Tap Get a code. In #verify-pocket, run /pocket link. Enter the code only in the private form.",
            "Finish on both screens","Compare the short codes. If they match, approve in Discord. Tap Check approval on your phone. Check the account, then tap Verify & connect."),
        new Topic(CLOUD,"Find or restore your number","Phone","Phone","lost previous recover transfer new device account",
            "Copy your number","While connected, open Phone, then Keypad. Tap Copy beside My number. Share it with the friend you want to add.",
            "Changed profiles?","Connect with the Discord account you linked before. Check the account and matching code. Restore & connect moves your number and signs the old phone out.",
            "Before switching","Link an older number from the profile that already has it. Photos, notes and old chats stay on that profile."),
        new Topic(CLOUD,"Reconnect or sign out","Settings","Wi-Fi","restart remembered logout disconnect forget",
            "Same profile","Open Wi-Fi & calling and accept the notice. On Welcome back, tap Connect. You can use the saved sign-in without another Discord code.",
            "Disconnect","Tap Disconnect in Wi-Fi to go offline. Your phone remembers you.",
            "Using a shared computer?","Disconnect, reopen Wi-Fi and continue to Welcome back. Tap Sign out on this device. Your number stays linked to Discord."),
        new Topic(CLOUD,"Verify a contact","Contacts","Contacts","safety codes secure encryption update",
            "Get connected","Both phones need to be online. Add your friend by number and wait for them to accept.",
            "Check the code","Open the contact card. Compare all eight groups of the safety code with your friend somewhere you trust. Only confirm if they all match.",
            "Sharing apps","Use Pocket 1.11.1 or newer on both phones for AirDrop, Find My, Circle, Snap and voice messages."),
        new Topic(FRIENDS,"Add a friend","Contacts","Contacts","invite contacts accept request seven digit",
            "Send a request","On Pocket Cloud, open Contacts and tap +. Enter your friend’s seven digits, then tap Send contact request.",
            "Accept a request","Look at the top of Contacts. Tap Accept if you know the sender. You can also decline or block a request.",
            "Start a conversation","Tap the contact, then choose Message, Call or FaceTime. Both phones need to be online."),
        new Topic(FRIENDS,"Rename a contact","Contacts","Contacts","edit nickname names alias remove reset rename player number",
            "Give a friend a name","Open Contacts, choose a friend and tap Edit. Type up to 32 characters, then tap Save. Cancel discards your changes.",
            "Where it appears","Your phone uses the name in Messages, calls and notifications. Your friend keeps the same number. Tap their name in a chat to check their contact card.",
            "Go back to the original","Tap Edit, then Use original name and Save. Names stay in this Minecraft profile and never go to your friend."),
        new Topic(FRIENDS,"Messages & safety codes","Messages","Messages","send chat encryption compare private",
            "Check the safety code","When prompted, compare all eight groups with your friend in person or through another trusted app. If any differ, stop. If all match, both of you tap The codes match.",
            "Send a message","Open Messages and choose a contact. Type in the field at the bottom and tap Send. Scroll up to read earlier messages.",
            "Call from a chat","Tap the phone or camera at the top right. Tap the name to see the contact card."),
        new Topic(FRIENDS,"Voice and video calls","FaceTime","FaceTime","phone call answer decline mic speaker",
            "Make a call","Open Contacts, choose a friend and tap Call for audio or FaceTime for video. Cloud calls are one-to-one.",
            "Answer while playing","In Keybinds, set Answer in background and Decline incoming call. With Pocket tucked away, the answer key connects the call and leaves your hands free.",
            "Show your view","Tap Camera to share what you see in Minecraft. Flip switches to a live selfie. Tap Stop to turn video off."),
        new Topic(FRIENDS,"Play during a call","FaceTime","FaceTime","minimize lower corner controls move walk hide camera screen",
            "Keep playing","Tap Play or press Esc to lower the phone. Your own preview follows the hand holding it. Only your local selfie looks mirrored.",
            "Put the phone away","Press J while the phone is lowered. The bar at the top shows the timer, mic and camera. If you were sharing video or talking, you still are.",
            "Return to the call","Press K to open the controls. Tap Stop to turn off video or the red phone to hang up. Keys can be changed in Minecraft’s controls."),
        new Topic(FRIENDS,"FaceTime video quality","FaceTime","FaceTime","1080p quality hd camera adaptive resolution slow selfie blocked",
            "How sharp is the picture?","With Pocket 1.11.2 or newer on both ends of a Cloud call, video can reach 1080p. The game view, available memory, frame rate and connection all matter.",
            "If the picture gets softer","Pocket reduces detail when the game or connection slows down. Low power also limits video. Display controls how sharp the phone screen looks.",
            "If the selfie is blocked","Step away from the wall. The picture returns when there’s room. After you tap Stop, only you can start sharing again."),
        new Topic(FRIENDS,"Share with friends","AirDrop","AirDrop","nearby toss find my location circle snap",
            "AirDrop","Choose a verified friend and offer a photo, video or number. They can accept or decline, even in another world.",
            "Find My","Choose who can see your XYZ coordinates. Once they accept, keep Find My open on both phones. Tap Stop to end early. Sharing ends after 60 seconds.",
            "Circle and Snap","Circle sends a post to one friend. A Snap can be opened once while you’re both online. Your friend can still take a screenshot."),
        new Topic(MEDIA,"Take photos and videos","Camera","Camera","selfie shutter record microphone portrait",
            "Take a photo","Open Camera and frame the shot. Tap the shutter. For a selfie, switch cameras and choose a pose from More.",
            "Record a clip","Select video, tap record, then tap again to stop. Wait for the clip to finish saving before you leave.",
            "Include voices","In More, choose Record with mic and confirm for this clip. Ask nearby players first. Leaving Camera or switching away stops mic recording."),
        new Topic(MEDIA,"Library, albums and sharing","Library","Library","photos save hidden password wallpaper xyz",
            "Organize your photos","Open a picture in Library. Tap Albums to create an album or add the picture to one. Hidden has its own password. Pocket can’t recover it.",
            "Send a photo","Tap Share, then Send in Messages. Choose a friend and check the preview. Leave Include capture XYZ off if you want to keep the location private.",
            "Use a photo as wallpaper","Open a saved photo and tap Wallpaper. You can change it again in Settings."),
        new Topic(MEDIA,"Files and voice memos","Files","Files","drop import audio recordings microphone",
            "Import a file","Open Files and drop a photo, audio file or MJPEG AVI onto the screen. Choose Folder to see where Pocket looks for files.",
            "Record a memo","Open Voice Memos. Start recording, then tap Stop & save within 18 seconds. Back cancels the recording.",
            "Listen again","Select the memo and tap Play. Choose a verified friend to send a memo. Both phones must be online."),
        new Topic(MEDIA,"Play your music","Music","Music","songs tracks audio mp3 wav",
            "Add tracks","In Music, tap Open folder. Put your audio in pocket/music in this game profile, then tap Refresh.",
            "Listen","Pick a local track. Use the ten-second buttons to skip ahead or go back, and Volume to adjust playback.",
            "A song is missing","Try a PCM WAV file. AIFF and AU also work. MP3 playback depends on your setup."),
        new Topic(TOOLS,"Explore the world","Maps","Maps","coordinates compass weather waypoints pin",
            "Mark a destination","In Maps, tap the map to choose a destination. Pin here saves your current spot. Use Pins to find it later and Clear destination when you arrive.",
            "Find your bearings","Compass shows the direction you’re facing. Open Maps from there to see the terrain your game has loaded.",
            "Check the weather","Weather reads the current world and dimension. A day or night estimate needs a normal sky cycle."),
        new Topic(TOOLS,"Notes and reminders","Notes","Notes","calendar location xyz to do checklist",
            "Save a location","Tap + XYZ in Notes while standing at the spot. Give it a name and tap Save. For a list, use + To-do. Notes stay on this device.",
            "Set a reminder","Open Calendar, type a title and tap Remind me in to cycle through the delays. Tap Add reminder.",
            "Time a build","In Clock, Start runs the stopwatch. Stop pauses it and Reset clears it. Use Timer for a countdown."),
        new Topic(TOOLS,"Shortcuts and Health","Shortcuts","Shortcuts","actions quick tiles distance walked",
            "Change a shortcut","Open Shortcuts. Tap Edit in a tile and choose an action. Tap Run to use it.",
            "Two useful shortcuts","Set one tile to Toggle quiet for busy chats. Set another to Lock if you share your computer.",
            "Track a walk","Health shows how far you’ve travelled in blocks. Check it before and after a long trip."),
        new Topic(TOOLS,"Shortcuts while playing","Keybinds","Keybinds","media shortcuts music video tiktok youtube photos camera quick reply notification",
            "Use one key across apps","Next item changes songs in Music, advances posts in TikTok and moves through an album in Library. On YouTube, the player decides what’s next.",
            "Answer a message","Quick reply opens the current chat or the latest incoming message. Check the name, type your reply and press Send. You can also bind Open notification.",
            "Use the camera","In Keybinds, assign Take a photo or Start or stop video. Open Camera to use it. The recording shortcut makes a silent clip. To include sound, use Camera’s mic option."),
        new Topic(TOOLS,"Search and watch videos","Google","Google","web browser internet youtube tiktok",
            "Google","Type a search and tap Go. If Google asks for a check, open the full-size window. Close it when you’re done and return to the phone.",
            "YouTube","Search for a video or open YouTube. If playback fails, try your usual browser.",
            "TikTok","Enter a search, @name or video link. Scroll to move between posts. The in-game session ends when you leave."),
        new Topic(TOOLS,"Pocket Assistant","Assistant","Assistant","ai model local gguf web context",
            "Ask a question","Open Assistant and type a Minecraft question. The built-in guide works locally. You can save an answer to Notes if it’s installed.",
            "Choose what to share","Game and Web are optional. Web sends the question you type. Keep private messages and pairing codes out of your questions.",
            "Use a local model","Put a GGUF file in this profile’s pocket/models folder. Open Models in Assistant and rescan."),
        new Topic(PLAY,"Play a game","Arcade","Arcade","rail runners craftle chess checkers fence wars flappy cluck slime trail pixel paddle stone paper scissors",
            "Start a round","Browse Arcade and choose a game. Look for Pass & play to share one screen or Challenge a friend to invite an online contact.",
            "Shipwrecked","Drag ships into place. Tap one to rotate it. During your turn, tap a square on the other grid to fire.",
            "8 Block Pool","Drag back from the white ball to line up a shot. Release to shoot. If you can’t find the game, check the App Store."),
        new Topic(PLAY,"Challenges and scores","Game Center","Game Center","wallet achievements spectate trophies",
            "Pick a challenge","Tap the daily challenge in Game Center to play. You can also challenge a friend or start a four-player cup.",
            "Watch a friend","Choose Watch a friend. The other player needs to allow it. Stop watching ends your view.",
            "Keep score","Open Wallet & trophies to see your progress. To show friends a score, tap it under Recent games."),
        new Topic(OPTIONS,"Wallpaper, case and display","Settings","Wallpaper","color customise customize dark mode right hand",
            "Change the look","Open Wallpaper & case in Settings. Tap a wallpaper preview or a color under Case color. For a custom background, open a picture in Library and tap Wallpaper.",
            "Switch hands","Turn on Hold in right hand in Settings. Dark mode is in the same group.",
            "Sharpen the screen","Open Display to change resolution. If the game slows down, try Automatic."),
        new Topic(OPTIONS,"Sounds and notifications","Settings","Notifications","alerts silent ringtone volume do not disturb dnd",
            "Quiet the phone","Turn on Do Not Disturb in Settings. Incoming calls still show their controls. Sound volume and Ringtone change each time you tap them.",
            "Hide chat previews","Open Notifications and turn on Hide message previews. Lock Screen options can also hide names or show just a count.",
            "Catch up","Tap the bell on Home to open Notification Center. Clearing alerts leaves your messages unread."),
        new Topic(OPTIONS,"Lock the phone","Settings","Passcode","security pin passcode hidden photos",
            "Set a passcode","Choose Passcode in Settings and follow the prompts. Then tap Lock phone to try it.",
            "Choose what shows","Open Lock Screen to change the clock, date and shortcuts. Use Notifications to hide private previews.",
            "What the lock protects","The passcode locks the phone screen. Files still live on this PC. Hidden photos use a separate password."),
        new Topic(OPTIONS,"Block or unblock someone","Contacts","Blocked","privacy requests stop contact",
            "Unwanted request","In Contacts, tap Decline to dismiss the request or Block to stop requests from that person.",
            "Undo a block","While connected, open Settings and choose Blocked contacts. Tap a name there to unblock it.",
            "Wrong Discord account?","Cancel the pairing before you confirm. In Discord, /pocket cancel stops a pending request and keeps your existing number."),
        new Topic(HELP,"If you can’t connect","Settings","Wi-Fi","offline failed login verify expired discord missing code",
            "No command in Discord","Check that you’re in Files Pocket Phone, in #verify-pocket, using the right account. Type /pocket and choose link.",
            "A code expired","Cancel the old request and tap Get a code. Enter the new code in Discord’s private form, then tap Check approval on the phone.",
            "Discord verified but offline","Disconnect and reopen Wi-Fi. Check for a saved sign-in. Keep the same game profile and device files so your phone can find its number."),
        new Topic(HELP,"If a call won’t start","Phone","Contacts","video camera offline audio sharing",
            "Check both phones","Make sure you’re both online on the same service. In Contacts, check that the request was accepted and compare any pending safety code.",
            "No sound","Look for a muted mic in the call. Check your speaker controls and make sure another recording isn’t using your microphone.",
            "Missing features","Check safety codes and update both phones. Cloud calls are one-to-one."),
        new Topic(HELP,"If the phone feels slow","Settings","Performance","lag battery refresh fps memory quality resolution",
            "Lower the resolution","Open Settings, then Display. Choose Automatic to let Pocket adjust when it takes too long to draw the screen.",
            "Limit the refresh rate","In Performance, turn on Low power to draw the phone at 30 Hz. Turn it off again if you prefer smoother scrolling.",
            "Check what changed","Performance shows the phone’s redraw rate. FaceTime adjusts video separately. Search this guide for 1080p to learn how.")
    );

    private Topic current=TOPICS.getFirst();
    private String last="";
    private int position;
    private boolean restore;
    private static final int TOP=128,BOTTOM=613;
    private static void thumb(Phone p,int top){
        if(p.limit==0)return;
        int height=BOTTOM-top;
        int bar=Math.max(24,height*height/(height+p.limit));
        p.tint(352,top+(height-bar)*p.scroll/p.limit,3,bar,2,p.sub,90);
    }
    private void choose(Phone p,Topic topic){
        current=topic;position=p.scroll;restore=true;p.open("Guide article");
    }
    void index(Phone p){
        String query=p.get(QUERY).strip().toLowerCase(Locale.ROOT).replace("‑","-");
        if(restore){p.scroll=position;restore=false;}
        if(!query.equals(last)){last=query;p.scroll=0;}
        List<Topic> list=query.isEmpty()?TOPICS:TOPICS.stream().filter(t->t.matches(query)).toList();
        int height=8;
        for(int i=0;i<list.size();i++){
            if(i==0||!list.get(i-1).section.equals(list.get(i).section))height+=38;
            height+=48;
        }
        p.limit=Math.max(0,TOP+height+12-BOTTOM);
        p.scroll=Math.clamp(p.scroll,0,p.limit);
        Shape before=p.g.getClip();p.g.clipRect(0,TOP,360,BOTTOM-TOP);
        int y=TOP+5-p.scroll;
        for(int first=0;first<list.size();){
            String name=list.get(first).section;
            int end=first+1;
            while(end<list.size()&&list.get(end).section.equals(name))end++;
            p.text(name,28,y+13,-11,p.sub);y+=28;
            p.rect(15,y,330,(end-first)*48,13,p.tile);
            for(int i=first;i<end;i++,y+=48){
                if(y+48<=TOP||y>=BOTTOM)continue;
                Topic item=list.get(i);
                if(i>first)p.rect(65,y,280,1,0,p.line);
                p.icon(item.icon,40,y+24,28);
                int size=p.width(item.title,16)<=250?16:15;
                p.text(p.fit(item.title,250,size),65,y+24,size,p.ink);
                p.right("›",332,y+22,24,p.sub);
                int start=Math.max(y,TOP),bottom=Math.min(y+48,BOTTOM);
                if(start<bottom)p.hit(15,start,330,bottom-start,()->choose(p,item));
            }
            y+=10;first=end;
        }
        if(list.isEmpty()){
            p.mid("No topics found",180,265,-19,p.ink);
            p.mid("Try “number”, “photos” or “calls”.",180,294,15,p.sub);
        }
        p.g.setClip(before);thumb(p,TOP);
        SettingsUI.header(p,"User Guide",QUERY);
    }
    private static List<String> lines(Phone p,String body,int width,int size){
        var out=new ArrayList<String>();
        String line="";
        for(String word:body.split(" ")){
            String trial=line.isEmpty()?word:line+" "+word;
            if(!line.isEmpty()&&p.width(trial,size)>width){out.add(line);line=word;}
            else line=trial;
        }
        if(!line.isEmpty())out.add(line);
        return out;
    }
    void article(Phone p){
        Topic t=current;
        int start=83;
        int heading=p.width(t.title,-24)<=315?-24:-21;
        var title=lines(p,t.title,315,heading);
        List<List<String>> paragraphs=new ArrayList<>();
        int height=56+title.size()*29;
        for(int i=0;i<t.copy.length;i+=2){
            var paragraph=lines(p,t.copy[i+1],313,16);
            paragraphs.add(paragraph);height+=47+paragraph.size()*22;
        }
        p.limit=Math.max(0,start+height+59-BOTTOM);
        p.scroll=Math.clamp(p.scroll,0,p.limit);
        Shape before=p.g.getClip();p.g.clipRect(0,start,360,BOTTOM-start);
        int y=start+16-p.scroll;
        p.text(t.section,23,y,-11,p.sub);y+=28;
        for(String line:title){p.text(line,22,y,heading,p.ink);y+=29;}
        y+=13;
        for(int i=0;i<paragraphs.size();i++){
            p.text(t.copy[i*2],23,y,-17,p.ink);y+=25;
            for(String line:paragraphs.get(i)){p.text(line,23,y,16,p.ink);y+=22;}
            y+=22;
        }
        boolean available=p.installed(t.target);
        String label=available?switch(t.target){
            case "Wi-Fi"->"Open Wi-Fi & calling";
            case "Appearance"->"Open Home & appearance";
            case "Blocked"->"Open Blocked contacts";
            default->"Open "+t.target;
        }:"Find in App Store";
        p.rect(15,y,330,46,13,p.tile);
        p.text(label,31,y+23,-15,p.accent);
        p.right("›",330,y+21,24,p.accent);
        int hit=Math.max(y,start),bottom=Math.min(y+46,BOTTOM);
        if(hit<bottom)p.hit(15,hit,330,bottom-hit,()->p.open(available?t.target:"App Store"));
        p.g.setClip(before);thumb(p,start);
        p.title("User Guide");
    }
}
