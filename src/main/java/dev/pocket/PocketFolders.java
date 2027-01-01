package dev.pocket;

import java.awt.Desktop;
import java.io.IOException;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicBoolean;

/** Only direct user clicks can open these local profile directories. */
final class PocketFolders {
    enum Folder {
        ROOT(""), MUSIC("music"), PHOTOS("photos"), VIDEOS("videos"), MODELS("models"), APPS("apps");
        final String leaf;
        Folder(String leaf){this.leaf=leaf;}
        String label(){return leaf.isEmpty()?"pocket":"pocket/"+leaf;}
    }
    interface Opener {boolean open(Path checked)throws Exception;}
    private final Path root;
    private final AtomicBoolean busy=new AtomicBoolean();
    private final java.util.concurrent.atomic.AtomicReference<String> reply=new java.util.concurrent.atomic.AtomicReference<>();
    Opener opener=PocketFolders::system;
    PocketFolders(Path base){root=base.toAbsolutePath().normalize();}

    Path checked(Folder f)throws IOException{
        if(root.getParent()==null||root.toString().startsWith("\\\\")||Files.isSymbolicLink(root))
            throw new IOException("Local Pocket folder required");
        Files.createDirectories(root);
        Path base=root.toRealPath();
        if(!Files.isDirectory(root,LinkOption.NOFOLLOW_LINKS)||!base.equals(root.getParent().toRealPath().resolve(root.getFileName())))
            throw new IOException("Invalid profile directory");
        if(f==Folder.ROOT)return base;
        Path p=base.resolve(f.leaf);
        if(!Files.exists(p,LinkOption.NOFOLLOW_LINKS))Files.createDirectory(p);
        if(!Files.isDirectory(p,LinkOption.NOFOLLOW_LINKS)||Files.isSymbolicLink(p)||!p.toRealPath().equals(p))
            throw new IOException("Invalid media directory");
        return p;
    }
    void request(Folder f){
        if(!busy.compareAndSet(false,true))return;
        Thread.ofPlatform().daemon().name("Pocket folder").start(()->{
            boolean ok=false;
            try{ok=opener.open(checked(f));}
            catch(Exception|LinkageError|java.awt.AWTError failed){/* report only the relative path */}
            finally{
                reply.set(ok?"Opening "+f.label():"Can't open "+f.label()+" in your game folder");
                busy.set(false);
            }
        });
    }
    void tick(Phone p){
        if(reply.get()==null||!p.focused||p.page.equals("Lock")||p.shell.guarded(p))return;
        String notice=reply.getAndSet(null);
        if(notice!=null)p.info(notice);
    }
    boolean opening(){return busy.get();}
    static List<String> nativeCommand(String os,Path path){
        String app;
        if(os.startsWith("windows")){
            String system=System.getenv("SystemRoot");
            if(system==null||!Path.of(system).isAbsolute())return List.of();
            app=Path.of(system,"explorer.exe").toString();
        }else app=os.startsWith("mac")?"/usr/bin/open":"/usr/bin/xdg-open";
        return List.of(app,path.toString());
    }
    private static boolean system(Path folder)throws Exception{
        String os=System.getProperty("os.name","").toLowerCase(Locale.ROOT);
        // Use a native path, not a file URL. Minecraft may set java.awt.headless.
        if(os.startsWith("windows"))try{
            if(BrowserLinks.openWindowsFolder(folder))return true;
        }catch(RuntimeException|LinkageError ignored){}
        List<String> cmd=nativeCommand(os,folder);
        if(!cmd.isEmpty()&&Files.isExecutable(Path.of(cmd.getFirst())))try{
            Process process=new ProcessBuilder(cmd).redirectOutput(ProcessBuilder.Redirect.DISCARD)
                    .redirectError(ProcessBuilder.Redirect.DISCARD).start();
            process.getOutputStream().close();
            if(!process.waitFor(2,TimeUnit.SECONDS)||process.exitValue()==0)return true;
        }catch(IOException unavailable){}
        if(!Desktop.isDesktopSupported()||!Desktop.getDesktop().isSupported(Desktop.Action.OPEN))return false;
        Desktop.getDesktop().open(folder.toFile());
        return true;
    }
}
