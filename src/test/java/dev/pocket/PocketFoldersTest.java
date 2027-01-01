package dev.pocket;
import java.nio.file.*;
import java.util.concurrent.*;
import java.util.Locale;

public final class PocketFoldersTest {
    private static void check(boolean ok,String text){if(!ok)throw new AssertionError(text);}
    private static void tap(Phone p,String page,int x,int y){
        p.home();p.open(page);p.transition=p.wake=p.noteUntil=0;p.render();p.click(x,y,0);p.release(x,y);
    }
    public static void main(String[] args)throws Exception{
        var dir=Files.createTempDirectory(Path.of("build"),"Profile & music # ").resolve("pocket");
        var calls=new LinkedBlockingQueue<Path>();
        try(var p=new Phone(dir,"FolderTest")){
            p.folders.opener=path->{calls.add(path);return true;};
            Path root=dir.toRealPath();
            tap(p,"Music",180,387);expect(p,calls,root.resolve("music"));
            tap(p,"Videos",269,80);expect(p,calls,root.resolve("videos"));
            tap(p,"Library",315,80);expect(p,calls,root.resolve("photos"));
            tap(p,"Files",320,89);expect(p,calls,root);
            p.assistant.openFolder(p);expect(p,calls,root.resolve("models"));
            p.community.local(p,false);expect(p,calls,root.resolve("apps"));
            p.openFolder.run();expect(p,calls,root);
            var os=System.getProperty("os.name","").toLowerCase(Locale.ROOT);
            var command=PocketFolders.nativeCommand(os,root);
            check(command.size()==2&&command.get(1).equals(root.toString()),"path split into arguments");
            if(os.startsWith("windows"))check(command.get(0).endsWith("explorer.exe")&&Files.isExecutable(Path.of(command.get(0))),"No Explorer");
            var other=Files.createTempDirectory(Path.of("build"),"folder-test");
            Files.writeString(other.resolve("music"),"fixture");
            try{new PocketFolders(other).checked(PocketFolders.Folder.MUSIC);throw new AssertionError("regular file accepted");}
            catch(java.io.IOException expected){}
            check(Files.readString(other.resolve("music")).equals("fixture"),"file modified");
            System.out.println("PASS folder buttons and profile isolation under headless Java (stub file manager)");
        }
    }
    private static void expect(Phone phone,LinkedBlockingQueue<Path> calls,Path expected)throws Exception{
        Path p=calls.poll(3,TimeUnit.SECONDS);
        long end=System.nanoTime()+TimeUnit.SECONDS.toNanos(3);
        while(phone.folders.opening()&&System.nanoTime()<end)Thread.sleep(2);
        check(expected.equals(p)&&Files.isDirectory(p),"Wrong folder: "+p+" expected "+expected);
    }
}
