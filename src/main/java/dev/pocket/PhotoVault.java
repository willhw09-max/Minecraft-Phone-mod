package dev.pocket;

import java.awt.image.BufferedImage;
import java.io.*;
import java.nio.file.*;
import java.security.*;
import java.util.*;
import javax.crypto.*;
import javax.crypto.spec.*;
import javax.imageio.stream.MemoryCacheImageInputStream;

/** Locally encrypted hidden photographs. Password wraps a random per-phone data key. */
final class PhotoVault {
    private static final SecureRandom RANDOM=new SecureRandom();
    private static final byte[] CHECK="Pocket Hidden Album v1".getBytes(java.nio.charset.StandardCharsets.UTF_8);
    private static final int ITER=240_000,MAX_BYTES=64*1024*1024;
    final Path dir,secret;
    PhotoVault(Path root){dir=root.resolve("hidden");secret=dir.resolve("vault.key");}
    boolean configured(){return Files.isRegularFile(secret,LinkOption.NOFOLLOW_LINKS);}
    private static byte[] random(int n){byte[] b=new byte[n];RANDOM.nextBytes(b);return b;}
    private static byte[] derive(char[] password,byte[] salt)throws GeneralSecurityException{
        PBEKeySpec spec=new PBEKeySpec(password,salt,ITER,256);
        try{return SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).getEncoded();}finally{spec.clearPassword();}
    }
    private static byte[] crypt(int mode,byte[] key,byte[] nonce,byte[] data,byte[] aad)throws GeneralSecurityException{
        Cipher c=Cipher.getInstance("AES/GCM/NoPadding");
        c.init(mode,new SecretKeySpec(key,"AES"),new GCMParameterSpec(128,nonce));c.updateAAD(aad);return c.doFinal(data);
    }
    static boolean validPassword(char[] p){return p.length>=6&&p.length<=100;}
    byte[] create(char[] password)throws Exception{
        if(configured())throw new IOException("Already configured");if(!validPassword(password))throw new IOException("Use at least 6 characters");
        byte[] key=random(32);wrap(key,password);return key;
    }
    byte[] unlock(char[] password)throws Exception{
        if(!configured())throw new IOException("Set a password first");
        byte[] data=Files.readAllBytes(secret);if(data.length!=76)throw new IOException("Invalid vault key file");
        byte[] salt=Arrays.copyOfRange(data,0,16),nonce=Arrays.copyOfRange(data,16,28),k=derive(password,salt);
        try{return crypt(Cipher.DECRYPT_MODE,k,nonce,Arrays.copyOfRange(data,28,data.length),CHECK);}
        finally{Arrays.fill(k,(byte)0);}
    }
    void wrap(byte[] key,char[] password)throws Exception{
        if(!validPassword(password))throw new IOException("Use at least 6 characters");
        Files.createDirectories(dir);byte[] salt=random(16),nonce=random(12),k=derive(password,salt);
        try{byte[] encrypted=crypt(Cipher.ENCRYPT_MODE,k,nonce,key,CHECK);
            byte[] data=new byte[28+encrypted.length];System.arraycopy(salt,0,data,0,16);System.arraycopy(nonce,0,data,16,12);System.arraycopy(encrypted,0,data,28,encrypted.length);write(secret,data);
        }finally{Arrays.fill(k,(byte)0);}
    }
    private static void write(Path path,byte[] data)throws IOException{
        Path temp=Files.createTempFile(path.getParent(),"vault-",".tmp");
        try{Files.write(temp,data);try{Files.move(temp,path,StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);}
        catch(AtomicMoveNotSupportedException e){Files.move(temp,path,StandardCopyOption.REPLACE_EXISTING);}}
        finally{Files.deleteIfExists(temp);}
    }
    static String id(Path p){String n=p.getFileName().toString();return n;}
    private Path sealed(String id)throws IOException{
        if(!id.matches("[A-Za-z0-9_.-]{1,180}\\.png")||id.contains(".."))throw new IOException("Invalid photo identifier");
        return dir.resolve(id+".vault");
    }
    private static byte[] readBounded(Path p,int limit)throws IOException{
        if(!Files.isRegularFile(p,LinkOption.NOFOLLOW_LINKS)||Files.size(p)>limit)throw new IOException("Photo is unavailable or too large");return Files.readAllBytes(p);
    }
    void hide(Path source,byte[] key)throws Exception{
        Files.createDirectories(dir);String id=id(source);Path target=sealed(id);
        if(Files.exists(target))throw new IOException("Photo already hidden");
        byte[] data=readBounded(source,MAX_BYTES),nonce=random(12);
        try{
            byte[] encrypted=crypt(Cipher.ENCRYPT_MODE,key,nonce,data,id.getBytes(java.nio.charset.StandardCharsets.UTF_8));
            byte[] output=new byte[nonce.length+encrypted.length];System.arraycopy(nonce,0,output,0,12);System.arraycopy(encrypted,0,output,12,encrypted.length);
            write(target,output);
            try{Files.delete(source);}catch(IOException e){Files.deleteIfExists(target);throw e;}
        }finally{Arrays.fill(data,(byte)0);}
    }
    private byte[] decode(String id,byte[] key)throws Exception{
        // Encrypted originals include a 12-byte nonce and 16-byte authentication tag.
        byte[] data=readBounded(sealed(id),MAX_BYTES+28);if(data.length<29)throw new IOException("Invalid hidden photo");
        return crypt(Cipher.DECRYPT_MODE,key,Arrays.copyOfRange(data,0,12),Arrays.copyOfRange(data,12,data.length),id.getBytes(java.nio.charset.StandardCharsets.UTF_8));
    }
    void restore(String id,Path photos,byte[] key)throws Exception{
        Path path=photos.resolve(id);
        if(Files.exists(path))throw new IOException("Original photo already exists");
        byte[] bytes=decode(id,key);
        try{write(path,bytes);try{Files.delete(sealed(id));}catch(IOException e){Files.deleteIfExists(path);throw e;}}
        finally{Arrays.fill(bytes,(byte)0);}
    }
    void delete(String id,byte[] key)throws Exception{
        Path file=Album.checkedMedia(dir.getParent(),"hidden",sealed(id),".png.vault");
        // Authenticate the selected item before removing it, without making a plaintext file.
        byte[] bytes=decode(id,key);
        try{Files.delete(file);}finally{Arrays.fill(bytes,(byte)0);}
    }
    record Item(String id,BufferedImage image){}
    // Twelve 1280 x 1280 previews fit below the decoded 24 MP budget.
    static final int PAGE_SIZE=12;
    record Page(int index,int count,List<Item> items){}
    List<Item> load(byte[] key)throws IOException{return page(key,0).items();}
    Page page(byte[] key,int requested)throws IOException{
        if(!Files.isDirectory(dir))return new Page(0,1,List.of());
        List<Path> all;
        try(var files=Files.list(dir)){
            all=files.filter(p->id(p).endsWith(".png.vault")).sorted(Comparator.reverseOrder()).toList();
        }
        int count=Math.max(1,(all.size()+PAGE_SIZE-1)/PAGE_SIZE),index=Math.clamp(requested,0,count-1);
        List<Item> pics=new ArrayList<>();
        for(int i=index*PAGE_SIZE;i<Math.min(all.size(),(index+1)*PAGE_SIZE);i++){
            String id=id(all.get(i)).replaceFirst("\\.vault$","");byte[] bytes=null;
            try{
                bytes=decode(id,key);
                // Never spill unencrypted bytes to ImageIO's default disk cache.
                try(var stream=new MemoryCacheImageInputStream(new ByteArrayInputStream(bytes))){
                    BufferedImage b=Album.preview(stream);
                    if(b!=null)pics.add(new Item(id,b));
                }
            }catch(Exception ignored){
                // A damaged file must not prevent opening other photos or pages.
            }finally{
                if(bytes!=null)Arrays.fill(bytes,(byte)0);
            }
        }
        return new Page(index,count,List.copyOf(pics));
    }
}
