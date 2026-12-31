package dev.pocket;
import java.nio.file.*;
import java.util.*;
import java.nio.charset.StandardCharsets;

public final class CommunityAppsTest {
    static void check(boolean ok,String m){if(!ok)throw new AssertionError(m);}
    static void scan(Phone p)throws Exception{
        for(int i=0;i<2;i++){
            p.community.refresh();p.community.tick(p);
            p.album.io.submit(()->{}).get();p.community.tick(p);
        }
    }
    static void tap(Phone p,int x,int y){
        p.transition=p.wake=p.noteUntil=0;p.render();p.click(x,y,0);p.release(x,y);
    }
    static void bad(String s){
        try{CommunityApps.parse(s.getBytes(StandardCharsets.UTF_8));throw new AssertionError("Invalid app accepted");}
        catch(RuntimeException ok){}
    }
    public static void main(String[] args)throws Exception{
        Path root=Files.createTempDirectory("studio"),mods=Files.createDirectories(root.resolve("mods")),dir=root.resolve("pocket");
        byte[] data;
        try(var in=CommunityAppsTest.class.getResourceAsStream("/assets/pocket/mining-kit.pocketapp")){data=in.readAllBytes();}
        String raw=new String(data,StandardCharsets.UTF_8);
        bad(raw.replace("mining-kit","../outside"));bad(raw.replace("goal","command"));bad(raw.replace("32","0").replace("\"value\":\"32\"","\"value\":\"0\""));
        bad(raw+" ".repeat(33000));bad(raw.replace("\"format\":1","\"format\":2"));
        var a=CommunityApps.parse(data);String app=a.key();
        String goal="custom.mining-kit.goal."+a.blocks().getFirst().id();
        Path source=mods.resolve("mining-kit.pocketapp");
        try(Phone p=new Phone(dir,"Alex")){
            p.home();p.open("App Store");scan(p);check(p.community.keys().isEmpty(),"empty");
            Files.write(source,data);Files.writeString(mods.resolve("broken.pocketapp"),"not JSON");
            scan(p);check(p.community.keys().size()==1&&!p.installed(app),"live discovery");
            tap(p,270,66);check(p.page.equals("My Apps"),"store entry");
            tap(p,275,232);check(p.installed(app)&&p.shell.apps(p).contains(app),"GET");
            tap(p,275,232);check(p.page.equals(app),"OPEN");
            tap(p,261,168);check(p.number(goal,0)==1,"goal increment");
            tap(p,310,233);check(p.album.yes("custom.mining-kit.check."+a.blocks().get(1).id()),"checklist");
            tap(p,100,395);p.type("12 48 72");tap(p,296,395);
            check(p.album.get("custom.mining-kit.note."+a.blocks().get(3).id(),"").equals("12 48 72"),"saved note");
            Files.writeString(source,raw.replace("Mining kit","Mine diary"));scan(p);
            check(p.community.label(app).equals("Mine diary")&&p.number(goal,0)==1,"updated");
            p.home();p.homePage=p.shell.apps(p).indexOf(app)/20;p.render();
            int slot=p.shell.apps(p).indexOf(app)%20;
            tap(p,55+slot%4*83,97+slot/4*85);check(p.page.equals(app),"launcher");
        }
        try(Phone p=new Phone(dir,"Alex")){
            scan(p);check(p.installed(app)&&p.number(goal,0)==1,"persistent");
            p.home();p.open(app);Files.delete(source);scan(p);
            check(p.page.equals("Home")&&!p.installed(app),"removal");
            Path download=Files.write(root.resolve("download.pocketapp"),data);
            p.community.drop(p,List.of(download));scan(p);
            check(p.installed(app)&&Files.exists(dir.resolve("apps/mining-kit.pocketapp")),"drag and drop");
            p.open("My Apps");tap(p,330,226);check(!p.installed(app),"uninstall");
        }
        System.out.println("Pocket Studio PASS discovery, import, install, launch, progress, updates and removal");
    }
}
