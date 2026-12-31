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
    private static final int LEGACY=0x50494331,BOUND=0x50494332;
    static final long MAX_PNG_BYTES=64L*1024*1024;
    record Binding(PhotoDetails facts,String fingerprint){}
    /** Digest the exact local PNG bytes without trusting dimensions or allocating file size. */
    static String fingerprint(Path png)throws IOException{
        if(!Files.isRegularFile(png,LinkOption.NOFOLLOW_LINKS))throw new IOException("Photo unavailable");
        var before=Files.readAttributes(png,java.nio.file.attribute.BasicFileAttributes.class,LinkOption.NOFOLLOW_LINKS);
        if(!before.isRegularFile()||before.size()<=0||before.size()>MAX_PNG_BYTES)throw new IOException("Photo unavailable");
        java.security.MessageDigest hash;
        try{hash=java.security.MessageDigest.getInstance("SHA-256");}
        catch(java.security.NoSuchAlgorithmException impossible){throw new IOException(impossible);}
        long count=0;
        try(var in=Files.newInputStream(png,LinkOption.NOFOLLOW_LINKS)){
            byte[] buffer=new byte[65536];
            for(int n;(n=in.read(buffer))!=-1;){
                count+=n;if(count>MAX_PNG_BYTES)throw new IOException("Photo is too large");
                hash.update(buffer,0,n);
            }
        }
        var after=Files.readAttributes(png,java.nio.file.attribute.BasicFileAttributes.class,LinkOption.NOFOLLOW_LINKS);
        if(!after.isRegularFile()||count!=before.size()||count!=after.size()||
                !before.lastModifiedTime().equals(after.lastModifiedTime())||
                !java.util.Objects.equals(before.fileKey(),after.fileKey()))throw new IOException("Photo changed");
        return java.util.HexFormat.of().formatHex(hash.digest());
    }
    static boolean matches(Path png,String expected){
        try{return expected!=null&&expected.equals(fingerprint(png));}
        catch(IOException|RuntimeException unavailable){return false;}
    }
    static PhotoDetails read(Path png){
        Binding b=readBinding(png,true);return b==null?null:b.facts();
    }
    static Binding readBinding(Path png,boolean legacyAllowed){
        try{
            Path file=sidecar(png);
            if(!Files.isRegularFile(file,LinkOption.NOFOLLOW_LINKS)||Files.size(file)>512)return null;
            try(var in=new DataInputStream(Files.newInputStream(file,LinkOption.NOFOLLOW_LINKS))){
                int magic=in.readInt();
                if(magic!=BOUND&&(magic!=LEGACY||!legacyAllowed))return null;
                if(magic==LEGACY&&Files.getLastModifiedTime(png,LinkOption.NOFOLLOW_LINKS)
                        .compareTo(Files.getLastModifiedTime(file,LinkOption.NOFOLLOW_LINKS))>0)return null;
                var facts=new PhotoDetails(in.readLong(),in.readUTF(),in.readUTF());
                String actual=fingerprint(png);
                if(magic==LEGACY&&Files.getLastModifiedTime(png,LinkOption.NOFOLLOW_LINKS)
                        .compareTo(Files.getLastModifiedTime(file,LinkOption.NOFOLLOW_LINKS))>0)return null;
                if(magic==BOUND&&!actual.equals(in.readUTF()))return null;
                if(in.read()!=-1)return null;
                return new Binding(facts,actual);
            }
        }catch(IOException|RuntimeException ignored){return null;}
    }
    void write(Path png,String expected)throws IOException{
        if(!matches(png,expected))throw new IOException("Photo changed before saving capture details");
        Path file=sidecar(png);
        Files.createDirectories(file.getParent());
        if(!Files.isDirectory(file.getParent(),LinkOption.NOFOLLOW_LINKS))throw new IOException("Photo information folder unavailable");
        try(var out=new DataOutputStream(Files.newOutputStream(file,StandardOpenOption.CREATE_NEW,StandardOpenOption.WRITE,LinkOption.NOFOLLOW_LINKS))){
            out.writeInt(BOUND);out.writeLong(time);out.writeUTF(biome);out.writeUTF(coordinates);out.writeUTF(expected);
        }
    }
    static void remove(Path png)throws IOException{
        Path file=sidecar(png);
        if(Files.exists(file,LinkOption.NOFOLLOW_LINKS)&&!Files.isRegularFile(file,LinkOption.NOFOLLOW_LINKS))
            throw new IOException("Cannot remove local photo information");
        Files.deleteIfExists(file);
    }
}
