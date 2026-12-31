package dev.pocket;

import java.awt.image.BufferedImage;
import java.net.URI;
import java.nio.file.*;
import java.util.*;

import static dev.pocket.PocketActions.run;

/** No personal data, device access or public websites. Player commands use a disposable surface. */
public final class PocketActionsTest {
    private static int checks;
    private static void check(boolean ok,String label){
        if(!ok)throw new AssertionError(label);
        checks++;
    }
    private static final class Site implements GoogleView.View {
        URI url;
        long revision;
        double wheel;
        GoogleView.PlayerKey last;
        final BufferedImage image=Display.canvas(360,450);
        public void search(URI uri){url=uri;revision++;}
        public void click(int x,int y){throw new AssertionError("unexpected click");}
        public void text(String text){throw new AssertionError("unexpected text");}
        public void scroll(double n){wheel+=n;}
        public BufferedImage frame(){return image;}
        public String status(){return "";}
        public long revision(){return revision;}
        public URI currentUrl(){return url;}
        public boolean playerKey(GoogleView.PlayerKey key){last=key;return true;}
    }
    private static void browser(Phone p){
        p.home();p.lowering=true;
        check(!run(p,"open_tiktok")&&p.page.equals("Home"),"no implicit installs");
        p.album.set("hide.TikTok",false);
        check(run(p,"open_tiktok")&&p.page.equals("TikTok"),"installed app launches");
        Site t=new Site();p.tiktok.view=t;t.search(TikTokUI.HOME);
        check(!run(p,"tiktok_next"),"no action before draw");
        p.tiktok.surface.draw(t);
        check(run(p,"tiktok_next")&&t.wheel==-3,"one swipe");
        check(run(p,"previous")&&t.wheel==0,"reverse");
        check(run(p,"play_pause")&&t.last==GoogleView.PlayerKey.SPACE,"player command, no typing");
        check(!run(p,"youtube_next")&&!run(p,"music_previous"),"wrong app");
        p.alarm=true;check(!run(p,"tiktok_next")&&t.wheel==0,"interrupt");p.alarm=false;
        t.revision++;check(!run(p,"tiktok_next"),"changed surface");
        t.search(URI.create("https://example.org/"));p.tiktok.surface.draw(t);
        check(!run(p,"next"),"foreign TikTok surface");
        p.open("YouTube");
        Site y=new Site();p.youtube.view=y;
        y.search(URI.create("https://m.youtube.com/watch?v=12345678901"));p.youtube.surface.draw(y);
        check(run(p,"next")&&y.last==GoogleView.PlayerKey.NEXT,"playlist next");
        check(run(p,"youtube_previous")&&y.last==GoogleView.PlayerKey.PREVIOUS,"playlist previous");
        check(run(p,"play_pause")&&y.last==GoogleView.PlayerKey.TOGGLE,"toggle");
        check(run(p,"youtube_rewind")&&y.last==GoogleView.PlayerKey.REWIND,"seek");
        check(run(p,"youtube_volume_up")&&y.last==GoogleView.PlayerKey.UP,"player volume");
        y.search(URI.create("https://m.youtube.com/shorts/12345678901"));p.youtube.surface.draw(y);
        check(run(p,"next")&&y.last==GoogleView.PlayerKey.DOWN,"next short");
        check(!run(p,"volume_up"),"volume never navigates shorts");
        y.search(URI.create("https://example.org/watch?v=12345678901"));p.youtube.surface.draw(y);
        check(!run(p,"play_pause"),"foreign YouTube surface");
        check(run(p,"recents")&&p.page.equals("Recent"),"recent apps");
        check(run(p,"back")&&p.page.equals("YouTube"),"back");
        check(run(p,"home")&&p.page.equals("Home"),"home");
    }
    private static void music(Path folder)throws Exception{
        Files.createDirectories(folder);
        Path a=MusicUITest.wav(folder.resolve("a.wav")),b=MusicUITest.wav(folder.resolve("b.wav"));
        try(var m=new MusicUI(folder,MusicUITest.SilentPlayer::new)){
            m.enter();
            MusicUITest.await(()->!m.scanning(),"scan");
            check(PocketActions.music(m,"play_pause")&&a.equals(m.snapshot().path()),"start first track");
            MusicUITest.await(()->!m.snapshot().loading(),"decode");
            check(PocketActions.music(m,"play_pause")&&!m.snapshot().playing(),"pause");
            check(PocketActions.music(m,"next")&&b.equals(m.snapshot().path()),"skip forward");
            check(PocketActions.music(m,"previous")&&a.equals(m.snapshot().path()),"skip back");
        }
    }
    private static void camera(Phone p){
        p.lowering=false;
        check(run(p,"open_camera")&&p.page.equals("Camera"),"app shortcut");
        check(!run(p,"camera_shutter")&&!run(p,"camera_record"),"hidden camera cannot capture");
        p.lowering=true;
        p.frame=Display.canvas(128,128);
        check(run(p,"camera_zoom_in")&&p.zoom==2&&p.frame==null,"zoom retires old frame");
        check(run(p,"camera_zoom_out")&&p.zoom==1,"zoom out");
        check(run(p,"camera_flip")&&p.selfie,"front");
        check(run(p,"camera_flip")&&!p.selfie,"rear");
        p.delay=3;
        check(run(p,"camera_shutter")&&p.shutter>0,"shutter respects timer");
        check(run(p,"camera_shutter")&&p.shutter==0,"cancel timer");
        check(run(p,"camera_record")&&p.recorder.active()&&!p.recorder.withMic(),"silent video");
        check(run(p,"camera_record")&&!p.recorder.active(),"stop video");
        p.home();p.open("Library");
        var a=Display.canvas(55,44);var b=Display.canvas(41,52);
        p.album.pics.addAll(List.of(a,b));p.photo=a;p.open("Photo");
        check(run(p,"next")&&p.photo==b,"next library photo");
        check(run(p,"photo_previous")&&p.photo==a,"previous library photo");
        p.photoOrigin="Alex";
        check(!run(p,"photo_next")&&p.photo==a,"never substitute a chat attachment");
        p.photoOrigin="";p.home();
    }
    private static void conversations(Phone p)throws Exception{
        var n=p.net;
        n.online=true;n.contacts.addAll(List.of("Alex","Robin"));
        var receive=Comms.class.getDeclaredMethod("receive",long.class,Wire.P.class);
        receive.setAccessible(true);
        receive.invoke(n,0L,new Wire.P("TEXT",n.me,"First","Alex/first",1000,Wire.NONE));
        receive.invoke(n,0L,new Wire.P("TEXT",n.me,"Latest","Robin/last",2000,Wire.NONE));
        p.noteUntil=0;p.lowering=false;
        check(run(p,"message_latest")&&p.peer.equals("Robin")&&p.unread()==2,"latest, no early receipt");
        p.inputs.put("chat.Robin","Draft");
        check(run(p,"reply")&&p.input.equals("chat.Robin")&&p.get(p.input).equals("Draft")
                &&n.messages("Robin").size()==1,"quick reply preserves draft and never sends");
        n.blocked.add("Robin");check(!run(p,"reply"),"blocked recipient");n.blocked.clear();
        p.home();
        check(!run(p,"notification_dismiss"),"no blind dismissal");
        check(run(p,"notification_next")&&p.page.equals("Notification Center"),"show selected alert");
        p.focused=p.lowering=false;
        check(!run(p,"notification_dismiss")&&p.alerts.feed.rows(p).size()==2,"a tucked Center must not clear unseen rows");
        p.lowering=true;
        check(run(p,"notification_next")&&run(p,"notification_dismiss"),"dismiss selected");
        check(p.unread()==2&&p.alerts.feed.rows(p).size()==1,"dismissal keeps unread");
        check(run(p,"notification_previous")&&run(p,"notification_open")&&p.peer.equals("Robin"),"open selection");
        p.home();p.open("Notification Center");run(p,"notification_next");
        n.accountEpoch++;
        check(!run(p,"notification_dismiss")&&p.alerts.feed.rows(p).size()==2,"reject stale selection");
        p.home();p.open("Call");n.active=n.video=true;n.callId="session";
        check(run(p,"call_camera")&&n.camera,"share");
        check(run(p,"call_flip")&&n.camera&&p.callSelfie,"live flip");
        check(run(p,"call_camera")&&!n.camera&&n.active,"stop independently");
        check(run(p,"call_flip")&&!n.camera&&!p.callSelfie,"flip never grants sharing");
        n.mic=true;check(run(p,"call_mute")&&!n.mic,"mute");
        n.incoming=true;check(!run(p,"call_end"),"ringing guard");n.incoming=false;
        check(run(p,"call_end")&&!n.active&&!run(p,"call_camera"),"ended session");
        p.album.set("screen.pass","fixture");p.lock();
        check(!run(p,"open_camera")&&!run(p,"reply")&&!run(p,"notification_open"),"lock");
    }
    public static void main(String[] args)throws Exception{
        var ids=new HashSet<String>();
        for(var a:PocketActions.ALL)
            check(ids.add(a.id())&&a.id().matches("[a-z0-9_]+")&&!a.group().isBlank()&&!a.title().isBlank(),a.id());
        check(ids.contains("open_keybinds")&&PocketActions.opensPhone("reply")
                &&PocketActions.requiresFocus("reply")&&!PocketActions.requiresFocus("tiktok_next"),"focus rules");
        var root=Files.createTempDirectory("pocket-actions-");
        music(root.resolve("music"));
        try(var p=new Phone(root.resolve("phone"),"Steve")){browser(p);camera(p);conversations(p);}
        System.out.println("Phone shortcuts PASS "+checks+" checks");
    }
}
