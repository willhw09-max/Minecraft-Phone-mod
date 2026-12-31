package dev.pocket;

import java.util.*;

/** A stable action name is shared by the Minecraft mapping, the phone and the guide.
 * Only the client owns input focus. These operations act on the current phone session. */
final class PocketActions {
    private PocketActions() {}
    record Action(String id,String title,String group) {}
    private static final Map<String,String> APPS=apps();
    static final List<Action> ALL=catalog();

    private static Map<String,String> apps(){
        var names=new TreeSet<String>(String.CASE_INSENSITIVE_ORDER);
        Collections.addAll(names,Phone.APPS);
        Collections.addAll(names,Phone.DOCK);
        names.add("Keybinds");
        var result=new LinkedHashMap<String,String>();
        for(String app:names)result.put("open_"+app.toLowerCase(Locale.ROOT).replace(' ','_'),app);
        return Collections.unmodifiableMap(result);
    }
    private static List<Action> catalog(){
        var list=new ArrayList<>(List.of(
            new Action("home","Home screen","Navigation"),
            new Action("back","Go back","Navigation"),
            new Action("recents","Recent apps","Navigation"),
            new Action("next","Next item","Media"),
            new Action("previous","Previous item","Media"),
            new Action("play_pause","Play or pause","Media"),
            new Action("volume_up","Volume up","Media"),
            new Action("volume_down","Volume down","Media"),
            new Action("tiktok_next","Next TikTok","TikTok"),
            new Action("tiktok_previous","Previous TikTok","TikTok"),
            new Action("tiktok_play_pause","Play or pause TikTok","TikTok"),
            new Action("youtube_next","Next YouTube video","YouTube"),
            new Action("youtube_previous","Previous YouTube video","YouTube"),
            new Action("youtube_play_pause","Play or pause YouTube","YouTube"),
            new Action("youtube_forward","Skip ahead 10 seconds","YouTube"),
            new Action("youtube_rewind","Go back 10 seconds","YouTube"),
            new Action("youtube_volume_up","YouTube volume up","YouTube"),
            new Action("youtube_volume_down","YouTube volume down","YouTube"),
            new Action("music_next","Next song","Music"),
            new Action("music_previous","Previous song","Music"),
            new Action("music_play_pause","Play or pause music","Music"),
            new Action("photo_next","Next photo","Photos"),
            new Action("photo_previous","Previous photo","Photos"),
            new Action("camera_shutter","Take a photo","Camera"),
            new Action("camera_flip","Flip camera","Camera"),
            new Action("camera_record","Start or stop video","Camera"),
            new Action("camera_zoom_in","Zoom in","Camera"),
            new Action("camera_zoom_out","Zoom out","Camera"),
            new Action("call_mute","Mute or unmute","Calls"),
            new Action("call_end","End call","Calls"),
            new Action("call_camera","Start or stop sharing","Calls"),
            new Action("call_flip","Flip call camera","Calls"),
            new Action("message_latest","Open latest message","Messages"),
            new Action("reply","Quick reply","Messages"),
            new Action("notification_open","Open notification","Notifications"),
            new Action("notification_dismiss","Dismiss notification","Notifications"),
            new Action("notification_next","Next notification","Notifications"),
            new Action("notification_previous","Previous notification","Notifications")
        ));
        APPS.forEach((id,name)->list.add(new Action(id,"Open "+name,"Open apps")));
        return List.copyOf(list);
    }

    static String context(String id){
        if(id.startsWith("tiktok_"))return "TikTok";
        if(id.startsWith("youtube_"))return "YouTube";
        if(id.startsWith("music_"))return "Music";
        if(id.startsWith("photo_"))return "Photo";
        if(id.startsWith("camera_"))return "Camera";
        if(id.startsWith("call_"))return "Call";
        return "";
    }
    static boolean requiresFocus(String id){return id.equals("reply");}
    static boolean opensPhone(String id){
        return APPS.containsKey(id)||switch(id){
            case "home","recents","message_latest","reply","notification_open",
                 "notification_next","notification_previous" -> true;
            default -> false;
        };
    }

    static boolean run(Phone p,String id){
        if(p==null||id==null||p.net.incoming||p.alarm)return false;
        if(id.startsWith("call_"))return call(p,id);
        if(p.shell.guarded(p)||p.page.equals("Passcode")||p.links.visible()||p.sideChat.active()
                ||p.dragging||p.net.notePending()||PhotoAlbums.privatePage(p.page)||PhotoEditor.editing(p))return false;
        if(!p.lowering&&!p.focused&&!opensPhone(id)&&!id.equals("notification_dismiss"))return false;
        String page=context(id);
        if(!page.isEmpty()&&!page.equals(p.page))return false;
        String launch=APPS.get(id);
        if(launch!=null){
            if(!p.installed(launch)){
                p.info("Get "+launch+" in the App Store first");
                return false;
            }
            p.open(launch);
            return p.page.equals(launch);
        }
        if(id.startsWith("notification_"))return p.alerts.shortcut(p,id);
        if(page.equals("Camera"))return CameraUI.shortcut(p,id);
        switch(id){
            case "home" -> p.home();
            case "back" -> p.back();
            case "recents" -> {if(p.page.equals("Recent"))p.back();else p.open("Recent");}
            case "reply","message_latest" -> {return message(p,requiresFocus(id));}
            case "volume_up","volume_down" -> {return volume(p,id.equals("volume_up")?1:-1);}
            case "next","previous","play_pause" -> {return media(p,id);}
            default -> {
                if(page.isEmpty())return false;
                return media(p,id.substring(id.indexOf('_')+1));
            }
        }
        return true;
    }

    private static boolean call(Phone p,String id){
        Comms c=p.net;
        // Snapshot and change consent under the same lock as incoming ROOM, END and reconnect.
        synchronized(c){
            if(c.incoming||!c.active&&!c.outgoing)return false;
            if(id.equals("call_end")){
                CallUI.leave(p);
                c.hangup();
                if(p.page.equals("Call"))p.back();
                return true;
            }
            if(!c.active||c.callId.isEmpty())return false;
            boolean locked=p.shell.guarded(p)||p.page.equals("Passcode");
            if(id.equals("call_mute")){
                if(!c.mic&&(locked||p.recorder.withMic()||p.tools.recording()||c.notePending()))return false;
                c.mic(!c.mic);
                return true;
            }
            if(locked||!c.video||!p.page.equals("Call")||!p.webcamCall.isEmpty())return false;
            if(id.equals("call_camera")){
                p.toggleCallCamera();
                return true;
            }
            if(id.equals("call_flip")){
                p.flipCallCamera();
                return true;
            }
            return false;
        }
    }

    private static boolean message(Phone p,boolean reply){
        var n=p.net;
        synchronized(n){
            if(!n.online)return false;
            String recipient="";
            if(reply&&p.page.equals("Thread")){
                if(!n.contacts.contains(p.peer)||n.blocked.contains(p.peer))return false;
                recipient=p.peer;
            }else{
                long latest=Long.MIN_VALUE;
                for(String who:n.contacts){
                    if(n.blocked.contains(who)||who.equals(n.me))continue;
                    for(var m:n.messages(who).reversed()){
                        if(!who.equals(m.from())||!n.me.equals(m.to()))continue;
                        if(m.time()>latest){recipient=who;latest=m.time();}
                        break;
                    }
                }
            }
            if(recipient.isEmpty())return false;
            p.thread(recipient);
            if(!p.page.equals("Thread")||!p.peer.equals(recipient))return false;
            if(p.target.equals("Thread")&&p.sender.equals(recipient))p.noteUntil=0;
            p.scroll=0;
            if(reply){p.input="chat."+recipient;p.select=false;}
            return true;
        }
    }

    private static boolean volume(Phone p,int step){
        switch(p.page){
            case "Music" -> p.music.volume(p.music.snapshot().volume()+step*5);
            case "YouTube" -> {return p.youtube.shortcut(step>0?"volume_up":"volume_down");}
            default -> {
                p.volume=Math.clamp(p.volume+step,0,4);
                p.album.set("volume",p.volume);
                p.ping(1);
            }
        }
        return true;
    }

    static boolean music(MusicUI player,String op){
        var current=player.snapshot();
        if(op.equals("play_pause")&&current.path()!=null){
            if(!current.error().isEmpty())return false;
            player.toggle();
            return true;
        }
        var tracks=player.tracks();
        if(tracks.isEmpty())return false;
        int at=-1;
        for(int i=0;i<tracks.size();i++)if(tracks.get(i).path().equals(current.path())){at=i;break;}
        int step=switch(op){case "next","play_pause" -> 1;case "previous" -> -1;default -> 0;};
        if(step==0)return false;
        int next=at<0?(step<0?tracks.size()-1:0):Math.floorMod(at+step,tracks.size());
        player.open(tracks.get(next).path());
        return true;
    }

    private static boolean media(Phone p,String op){
        switch(p.page){
            case "TikTok" -> {return p.tiktok.shortcut(op);}
            case "YouTube" -> {return p.youtube.shortcut(op);}
            case "Music" -> {return music(p.music,op);}
            case "Photo" -> {
                if(!p.photoOrigin.isEmpty()||p.photo==null||p.photoAlbums.busy||p.photoAlbums.deleting)return false;
                var route=p.stack.peek();
                var roll=route!=null&&route.name().equals("Photo Album")
                        ?p.photoAlbums.pictures(p.photoAlbums.current):List.copyOf(p.album.pics);
                int at=roll.indexOf(p.photo);
                if(at<0||roll.size()<2||!op.equals("next")&&!op.equals("previous"))return false;
                PhotoEditor.leave(p);
                p.photoShare.reset();
                p.photo=roll.get(Math.floorMod(at+(op.equals("next")?1:-1),roll.size()));
                p.ready=false;
                return true;
            }
            case "Video" -> {
                var clip=p.videoPlayer.snapshot();
                if(clip.duration()<=0||!clip.error().isEmpty())return false;
                if(op.equals("play_pause"))p.videoPlayer.toggle();
                else if(op.equals("next")||op.equals("previous"))
                    p.videoPlayer.seek((clip.position()+(op.equals("next")?5:-5))/clip.duration());
                else return false;
                return true;
            }
            default -> {return false;}
        }
    }
}
