package dev.pocket;

import com.sun.jna.platform.win32.Crypt32Util;
import com.sun.jna.platform.win32.WinCrypt;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.Arrays;
import java.util.Locale;

/** One explicitly saved standalone invite per game profile/player. No cleartext fallback. */
final class SavedRelay {
    private SavedRelay(){}
    private static final int MAX_BYTES=4096;
    static boolean supported(){
        return System.getProperty("os.name","").toLowerCase(Locale.ROOT).startsWith("windows");
    }
    static Path file(Path base,String player)throws IOException{
        if(!Wire.name(player))throw new IOException("Invalid player");
        // Different Java account names may share a Windows sign-in. Also check the
        // exact invite name inside the protected record when opening it.
        return base.resolve("saved-relays").resolve("player-"+player+".bin");
    }
    static boolean exists(Path base,String player){
        try{return supported()&&Files.isRegularFile(file(base,player),LinkOption.NOFOLLOW_LINKS);}
        catch(IOException|SecurityException e){return false;}
    }
    static byte[] protect(byte[] bytes,boolean seal)throws IOException{
        if(!supported())throw new IOException("Windows sign-in required");
        try{
            int flags=WinCrypt.CRYPTPROTECT_UI_FORBIDDEN;
            return seal?Crypt32Util.cryptProtectData(bytes,flags):Crypt32Util.cryptUnprotectData(bytes,flags);
        }catch(RuntimeException|LinkageError e){throw new IOException("Cannot access the saved invite");}
    }
    static void save(Path base,String player,PrivateHost.Invite invite)throws IOException{
        String code=String.join("|","pocket-tls1",invite.host(),Integer.toString(invite.port()),invite.name(),invite.token(),invite.pin());
        RelayInvite.parse(code,player);
        byte[] plain=code.getBytes(StandardCharsets.US_ASCII),sealed;
        try{sealed=protect(plain,true);}finally{Arrays.fill(plain,(byte)0);}
        if(sealed==null||sealed.length==0||sealed.length>MAX_BYTES)throw new IOException("Unable to save");
        Path target=file(base,player),dir=target.getParent();
        Files.createDirectories(dir);
        Path tmp=Files.createTempFile(dir,"saving-",".tmp");
        try{
            Files.write(tmp,sealed);
            try{Files.move(tmp,target,StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);}
            catch(AtomicMoveNotSupportedException e){Files.move(tmp,target,StandardCopyOption.REPLACE_EXISTING);}
        }finally{Files.deleteIfExists(tmp);}
    }
    static PrivateHost.Invite load(Path base,String player)throws IOException{
        Path target=file(base,player);
        if(!exists(base,player))throw new IOException("No saved invite");
        byte[] sealed;
        try(var stream=Files.newInputStream(target,LinkOption.NOFOLLOW_LINKS)){
            sealed=stream.readNBytes(MAX_BYTES+1);
        }
        if(sealed.length==0||sealed.length>MAX_BYTES)throw new IOException("Invalid record");
        byte[] plain=protect(sealed,false);
        if(plain==null)throw new IOException("Cannot read invite");
        try{
            var details=RelayInvite.parse(new String(plain,StandardCharsets.US_ASCII),player);
            return new PrivateHost.Invite(details.host(),details.port(),details.name(),details.token(),details.pin());
        }finally{Arrays.fill(plain,(byte)0);}
    }
    static void forget(Path base,String player)throws IOException{Files.deleteIfExists(file(base,player));}
}
