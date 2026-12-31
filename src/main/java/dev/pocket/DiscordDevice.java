package dev.pocket;
import java.net.URI;
import java.nio.file.*;
import java.io.IOException;

final class DiscordDevice {
    private DiscordDevice(){}
    static String load(Path root,URI server,String localName)throws Exception{
        if(!server.toASCIIString().equals("https://pocket-relay.worcesterwill1-3a3.workers.dev")||
            !Files.isDirectory(root,LinkOption.NOFOLLOW_LINKS))throw new IOException("Check your phone profile");
        Path home=root.resolve("cloud-device");
        if(Files.notExists(home,LinkOption.NOFOLLOW_LINKS))Files.createDirectory(home);
        if(!Files.isDirectory(home,LinkOption.NOFOLLOW_LINKS)||!home.toRealPath().getParent().equals(root.toRealPath()))
            throw new IOException("Unsafe profile folder");
        var mc=net.minecraft.client.Minecraft.getInstance();
        if(mc==null||mc.getUser()==null||mc.getUser().getProfileId()==null||
            !mc.getUser().getName().equalsIgnoreCase(localName))throw new IOException("Profile changed");
        return Cloud.device(home,localName,mc.getUser().getProfileId().toString().replace("-",""),true);
    }
}
