package dev.pocket;

import java.awt.image.BufferedImage;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import javax.imageio.ImageIO;
import dev.pocket.KeybindsUI.Binding;
import dev.pocket.KeybindsUI.Key;

/** Exercise the native screen from its painted hit regions. Never accesses a player's options. */
public final class KeybindsTest {
    private static final String PREFIX="key.keyboard.";
    private static int checks;
    private static void check(boolean value,String message){
        if(!value)throw new AssertionError(message);
        checks++;
    }
    private static final class FakeControls implements KeybindsUI.Backend {
        private final List<Key> keys=new ArrayList<>();
        private final List<Binding> controls=new ArrayList<>();
        int changes;
        boolean fail;
        FakeControls(){
            for(char c:"abcdefghijklmnopqrstuvwxyz0123456789".toCharArray())
                keys.add(new Key(PREFIX+c,Character.toString(Character.toUpperCase(c))));
            for(String id:List.of("space","tab","enter","escape","unknown","left.shift","right.shift","left.control","right.control"))
                keys.add(new Key(PREFIX+id,Character.toUpperCase(id.charAt(0))+id.substring(1).replace('.',' ')));
            for(int i=1;i<=24;i++)keys.add(new Key(PREFIX+"f"+i,"F"+i));
            for(int i=0;i<=9;i++)keys.add(new Key(PREFIX+"keypad."+i,"Keypad "+i));
            for(int i=1;i<=8;i++)keys.add(new Key("key.mouse."+i,"Mouse "+i));
            controls.add(new Binding("open","Phone","Focus / lower phone",PREFIX+"k",PREFIX+"k",true));
            controls.add(new Binding("hold","Phone","Hold / put away phone",PREFIX+"j",PREFIX+"j",true));
            controls.add(new Binding("interact","Phone","Use phone in hand","","",true));
            controls.add(new Binding("side","Phone","Switch phone hand","","",true));
            controls.add(new Binding("answer","Calls","Answer in background","","",true));
            controls.add(new Binding("decline","Calls","Decline incoming call","","",true));
            controls.add(new Binding("next","TikTok","Next TikTok","","",true));
            controls.add(new Binding("f","Gameplay","Swap Item With Off Hand",PREFIX+"f",PREFIX+"f",false));
            controls.add(new Binding("w","Movement","Walk Forwards",PREFIX+"w",PREFIX+"w",false));
            controls.add(new Binding("camera","Camera","Flip camera",PREFIX+"h","",true));
            controls.add(new Binding("other","Other mod","Open map",PREFIX+"h","",false));
            for(int i=0;i<30;i++)controls.add(new Binding("demo"+i,"Other actions","Shortcut "+i,"","",true));
        }
        public List<Key> keys(){return List.copyOf(keys);}
        public List<Binding> bindings(){return List.copyOf(controls);}
        public boolean assign(String id,String key){
            changes++;
            if(fail)return false;
            for(int i=0;i<controls.size();i++){
                Binding b=controls.get(i);
                if(b.pocket()&&b.id().equals(id)){
                    controls.set(i,new Binding(id,b.group(),b.title(),key,b.defaultKey(),true));return true;
                }
            }
            throw new AssertionError("Attempted to edit an external control");
        }
        String value(String id){return controls.stream().filter(b->b.id().equals(id)).findFirst().orElseThrow().key();}
    }
    private static BufferedImage draw(Phone p,KeybindsUI app,boolean dark,String name)throws Exception{
        BufferedImage image=Display.canvas(360,640);
        p.start(image,dark,1);p.rect(0,0,360,640,0,p.paper);p.hits.clear();p.ready=true;
        try{app.draw(p);}
        finally{p.g.dispose();}
        String folder=System.getProperty("pocket.test.keybinds.previews","");
        if(!folder.isEmpty()&&!name.isEmpty())ImageIO.write(image,"png",Path.of(folder,name+".png").toFile());
        return image;
    }
    private static Runnable at(Phone p,int x,int y){
        for(int i=p.hits.size()-1;i>=0;i--){
            var h=p.hits.get(i);
            if(h.box().contains(x,y))return h.action();
        }
        throw new AssertionError("Missing target at "+x+", "+y);
    }
    private static void hit(Phone p,KeybindsUI app,int x,int y)throws Exception{
        draw(p,app,false,"");at(p,x,y).run();
    }
    private static void tap(Phone p,int x,int y){
        p.transition=p.wake=p.noticeStart=p.noteUntil=0;
        p.render();p.click(x,y,0);p.release(x,y);
    }
    private static void integrated(Phone p)throws Exception{
        FakeControls controls=new FakeControls();
        p.keybinds.attach(controls);p.density(2);p.home();p.open("Keybinds");
        check(p.shell.all(p).contains("Keybinds"),"native launcher entry");
        check(Display.art("Keybinds").getWidth()==192,"native launcher icon");
        tap(p,87,145);p.type("TikTok");tap(p,62,225);
        check(p.keybinds.listening(),"real phone search opens the selected binding");
        check(p.keybinds.capture(p,PREFIX+"j"),"phone's own hotkey is captured");
        tap(p,58,572);check(p.keybinds.listening(),"cancel confirmation and return to picker");
        p.back();check(p.page.equals("Keybinds")&&!p.keybinds.listening(),"system back stays in the app");
        tap(p,78,225);p.keybinds.capture(p,PREFIX+"g");tap(p,264,569);
        check(controls.value("next").equals(PREFIX+"g"),"actual phone taps update the selected action");
        tap(p,62,225);p.home();
        check(!p.keybinds.listening()&&p.input.isEmpty(),"home cancels capture");
        p.open("Keybinds");tap(p,178,97);tap(p,35,341);
        check(p.page.equals("Keybinds"),"keyboard opens without leaving the phone");
        p.back();p.back();check(p.page.equals("Home"),"back exits details, then returns home");
    }
    public static void main(String[] args)throws Exception{
        try(Phone p=new Phone(Files.createTempDirectory("pocket-keys"),"Alex")){
            p.home();p.open("Keybinds");p.density(1);
            var app=new KeybindsUI();var controls=new FakeControls();app.attach(controls);
            draw(p,app,false,"actions");draw(p,app,true,"actions-dark");
            check(p.limit>0,"scrolls through all actions");
            check(!app.capture(p,PREFIX+"k"),"idle key ignored");
            hit(p,app,65,145);p.type("tiktok");
            check(!p.input.isEmpty()&&!app.listening(),"search accepts K and J normally");
            draw(p,app,false,"search");
            check(p.limit==0,"filtered results fit");
            hit(p,app,45,225);
            check(app.listening()&&p.input.isEmpty(),"editor listens without a text cursor");
            draw(p,app,false,"editor");
            check(app.capture(p,PREFIX+"unknown")&&app.listening(),"unknown physical input cannot create a binding");
            check(app.capture(p,PREFIX+"f")&&!app.listening(),"physical key opens review");
            check(app.capture(p,PREFIX+"k")&&!app.listening(),"key repeat cannot replace the proposed key");
            check(controls.changes==0,"no write before conflict confirmation");
            draw(p,app,false,"conflict");draw(p,app,true,"conflict-dark");
            Runnable stale=at(p,250,568);
            controls.controls.add(new Binding("new","Another mod","Show waypoint",PREFIX+"f","",false));
            stale.run();
            check(controls.changes==0,"new external binding invalidates an old confirmation");
            hit(p,app,250,569);
            check(controls.value("next").equals(PREFIX+"f")&&controls.changes==1,"approved key assigned");
            check(controls.value("f").equals(PREFIX+"f")&&controls.value("new").equals(PREFIX+"f"),"external actions unchanged");
            hit(p,app,65,227);
            hit(p,app,90,567);hit(p,app,240,568);
            check(controls.value("next").isEmpty(),"unbind individual shortcut");
            hit(p,app,60,225);
            check(app.back(p)&&!app.listening(),"back cancels editor");
            hit(p,app,323,145);
            hit(p,app,60,225);
            check(app.capture(p,"")&&!app.listening(),"Escape cancels assignment");
            hit(p,app,60,225);
            p.net.incoming=true;
            check(!app.capture(p,PREFIX+"u"),"incoming call blocks capture");
            p.net.incoming=false;
            app.capture(p,PREFIX+"u");
            draw(p,app,false,"");
            Runnable oldLayout=at(p,245,568);
            controls.keys.set(20,new Key(PREFIX+"u","Ü"));
            int oldCount=controls.changes;oldLayout.run();
            check(controls.changes==oldCount,"physical keyboard layout changes require a fresh review");
            hit(p,app,245,568);
            check(controls.value("open").equals(PREFIX+"u"),"key changed from its default");
            hit(p,app,60,225);hit(p,app,265,570);hit(p,app,250,570);
            check(controls.value("open").equals(PREFIX+"k"),"reset restores default");
            hit(p,app,178,97);
            BufferedImage old=draw(p,app,false,"keyboard");draw(p,app,true,"keyboard-dark");
            controls.controls.add(new Binding("external","New mod","Map",PREFIX+"a","",false));
            BufferedImage changed=draw(p,app,false,"");
            check(old.getRGB(21,331)!=changed.getRGB(21,331),"live keyboard reflects external updates");
            hit(p,app,35,341);
            draw(p,app,false,"key-detail");
            check(app.back(p),"leave key details");
            hit(p,app,285,97);
            draw(p,app,false,"unused");
            hit(p,app,288,208);
            draw(p,app,false,"choose-action");hit(p,app,30,321);hit(p,app,263,569);
            check(controls.value("interact").equals(PREFIX+"b"),"first free key assigned to selected action");
            hit(p,app,45,97);hit(p,app,50,321);
            hit(p,app,320,204);hit(p,app,320,204);hit(p,app,320,204);hit(p,app,320,204);
            draw(p,app,false,"mouse");
            hit(p,app,243,254);hit(p,app,251,568);
            check(controls.value("interact").equals("key.mouse.2"),"mouse button selection rebinds selected action");
            hit(p,app,45,321);app.capture(p,PREFIX+"keypad.9");
            int count=controls.changes;controls.fail=true;
            hit(p,app,256,568);
            check(controls.changes==count+1&&controls.value("interact").equals("key.mouse.2"),"failed save retains setting");
            controls.fail=false;hit(p,app,256,568);
            check(controls.value("interact").equals(PREFIX+"keypad.9"),"retry saves keypad key");
            hit(p,app,40,322);app.capture(p,PREFIX+"f12");
            check(app.capture(p,"")&&app.listening(),"Escape returns to editing from review");
            check(app.capture(p,"")&&!app.listening(),"Escape cancels editing");
            hit(p,app,40,322);app.capture(p,PREFIX+"f12");draw(p,app,false,"");
            Runnable late=at(p,242,575);
            app.leave(p);p.home();late.run();
            check(controls.value("interact").equals(PREFIX+"keypad.9")&&!app.listening(),"leaving cancels pending change");
            integrated(p);
        }
        System.out.println("Pocket keybinds: "+checks+" checks passed");
    }
}
