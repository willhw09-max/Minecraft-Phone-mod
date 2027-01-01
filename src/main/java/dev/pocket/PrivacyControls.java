package dev.pocket;

import static dev.pocket.Display.*;

/** Local decisions only. The relay never supplies prompts, destinations or permission state. */
final class PrivacyControls {
    static final String PAGE="Privacy & Security";
    private static final String PAUSE="security.cloudPaused";
    private boolean paused;
    private long revision;

    void load(Phone p){
        paused=p.album.yes(PAUSE);
        p.net.setCloudPaused(paused);
    }
    boolean paused(){return paused;}

    private boolean local(Phone p,long displayed,long account){
        return p.page.equals(PAGE)&&p.focused&&!p.shell.guarded(p)&&!p.alarm&&!p.net.incoming
            &&!p.links.visible()&&displayed==revision&&account==p.net.accountEpoch;
    }

    private void stop(Phone p){
        p.stopSharedCapture();
        p.recorder.stop();
        p.tools.suspend(p);
        p.center.stop(p);
        p.circle.stop(p);
        p.drop.cancel();
        p.photoShare.reset();
        p.sharePosition=false;
        p.shutter=0;
        revision++;
    }
    private void toggle(Phone p,long displayed,long account){
        if(!local(p,displayed,account))return;
        paused=!paused;
        revision++;
        p.net.setCloudPaused(paused);
        p.album.set(PAUSE,paused);
        if(paused){
            p.networkUI.exit();
            stop(p);
            p.info("Cloud paused on this profile");
        }else p.info("Connect manually in Wi-Fi");
    }
    private void line(Phone p,int y,String label,String status,boolean active){
        p.text(label,30,y,15,p.ink);
        if(active)p.dot(316-p.width(status,-14),y,4,0xf39726);
        p.right(status,329,y,-14,active?p.ink:p.sub);
    }
    void draw(Phone p){
        p.title(PAGE);
        long displayed=revision,account=p.net.accountEpoch;
        boolean mic=p.net.mic||p.net.recording||p.tools.recording()||p.recorder.withMic();
        boolean cam=p.net.camera||!p.webcamCall.isEmpty()||p.recorder.active();
        boolean location=!p.circle.share.isEmpty();
        boolean live=!p.center.viewer().isEmpty();
        p.text("ON THIS PHONE",24,104,-12,p.sub);
        p.rect(15,122,330,162,16,p.tile);
        line(p,143,"Microphone",mic?"Active":"Off",mic);
        line(p,183,"Video capture",cam?"Active":"Off",cam);
        line(p,223,"Location sharing",location?"Active":"Off",location);
        line(p,263,"Game broadcast",live?"Live":"Off",live);
        for(int y:new int[]{163,203,243})p.rect(30,y,299,1,0,p.line);
        p.button("Stop capture & sharing",15,297,330,45,0xba3144,()->{
            if(!local(p,displayed,account))return;
            stop(p);p.info("Capture and sharing stopped");
        });
        p.text("POCKET CLOUD",24,373,-12,p.sub);
        p.rect(15,391,330,161,16,p.tile);
        String state=paused?"Paused":p.net.cloudMode?(p.net.online?"Connected":"Connecting"):"Offline";
        p.text(state,30,414,-17,p.ink);
        p.text(paused?"Resume to allow manual sign-in.":"Pause to disconnect and stop retries.",30,439,14,p.sub);
        p.text("Web apps have separate connections.",30,459,14,p.sub);
        p.button(paused?"Resume Pocket Cloud":"Pause Pocket Cloud",30,485,300,46,0x1563c8,()->toggle(p,displayed,account));
        p.row(563,"Blocked contacts",p.net.online?Integer.toString(p.net.blocked.size()):"Offline",()->{
            if(local(p,displayed,account))p.open("Blocked");
        });
    }
}
