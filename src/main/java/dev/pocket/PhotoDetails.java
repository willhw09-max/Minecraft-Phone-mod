package dev.pocket;

import java.io.*;
import java.nio.file.*;
import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

/** Local capture facts. Never attach server names or write position into the PNG. */
record PhotoDetails(long time,String biome,String coordinates) {
    static final DateTimeFormatter DATE=DateTimeFormatter.ofPattern("d MMM yyyy",Locale.ENGLISH);
    static final DateTimeFormatter CLOCK=DateTimeFormatter.ofPattern("h:mm a",Locale.ENGLISH);
    PhotoDetails {
        if(time<0||time>32_503_680_000_000L)time=0;
        if(biome==null||!biome.matches("[a-z0-9_./:-]{1,140}"))biome="";
        if(coordinates==null||!coordinates.matches("XYZ -?[0-9]{1,9}, -?[0-9]{1,9}, -?[0-9]{1,9}"))coordinates="";
    }
    String date(){return time==0?"Photo":DATE.format(Instant.ofEpochMilli(time).atZone(ZoneId.systemDefault()));}
    String subtitle(){
        if(time==0)return "";
        String clock=CLOCK.format(Instant.ofEpochMilli(time).atZone(ZoneId.systemDefault()));
        if(biome.isEmpty())return clock;
        String s=biome.substring(biome.indexOf(':')+1).replace('_',' ');
        if(s.isBlank())return clock;
        return clock+"  ·  "+Character.toUpperCase(s.charAt(0))+s.substring(1);
    }
    static PhotoDetails local(Phone p){
        String biome="";
        try{var value=p.weatherUI.source.get();if(value.available())biome=value.biome();}
        catch(RuntimeException ignored){} // A world transition must not prevent saving the pixels.
        String pos="";
        try{pos=p.location.get();}catch(RuntimeException ignored){}
        return new PhotoDetails(System.currentTimeMillis(),biome,pos);
    }
    private static Path sidecar(Path png)throws IOException{
        Path base=png.getParent(),dir=base.resolve(".captures");
        if(!Files.isDirectory(base,LinkOption.NOFOLLOW_LINKS))throw new IOException("Photo folder unavailable");
        if(Files.exists(dir,LinkOption.NOFOLLOW_LINKS)&&!Files.isDirectory(dir,LinkOption.NOFOLLOW_LINKS))
            throw new IOException("Photo information folder unavailable");
        return dir.resolve(png.getFileName()+".info");
    }
    static PhotoDetails read(Path png){
        try{
            Path file=sidecar(png);
            if(!Files.isRegularFile(file,LinkOption.NOFOLLOW_LINKS)||Files.size(file)>512)return null;
            try(var in=new DataInputStream(Files.newInputStream(file,LinkOption.NOFOLLOW_LINKS))){
                if(in.readInt()!=0x50494331)return null;
                return new PhotoDetails(in.readLong(),in.readUTF(),in.readUTF());
            }
        }catch(IOException ignored){return null;}
    }
    void write(Path png)throws IOException{
        Path file=sidecar(png);
        Files.createDirectories(file.getParent());
        try(var out=new DataOutputStream(Files.newOutputStream(file,StandardOpenOption.CREATE_NEW))){
            out.writeInt(0x50494331);out.writeLong(time);out.writeUTF(biome);out.writeUTF(coordinates);
        }
    }
    static void remove(Path png)throws IOException{
        Path file=sidecar(png);
        if(Files.exists(file,LinkOption.NOFOLLOW_LINKS)&&!Files.isRegularFile(file,LinkOption.NOFOLLOW_LINKS))
            throw new IOException("Cannot remove local photo information");
        Files.deleteIfExists(file);
    }
}
