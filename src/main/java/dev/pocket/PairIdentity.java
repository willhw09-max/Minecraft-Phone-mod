package dev.pocket;

import java.io.*;
import java.nio.file.*;
import java.nio.file.attribute.PosixFilePermissions;
import java.security.*;
import java.util.*;
import javax.net.ssl.*;

/** A paired profile has its own identity, separate from the disposable guest invitation key. */
record PairIdentity(KeyManager[] keys,String pin) {
    static PairIdentity load(Path folder,String ip)throws Exception{
        Path path=folder.resolve("device.bin");
        boolean win=SavedRelay.supported();
        byte[] raw,secret=new byte[32];
        char[] pass;
        if(Files.exists(path,LinkOption.NOFOLLOW_LINKS)){
            if(!Files.isRegularFile(path,LinkOption.NOFOLLOW_LINKS)||Files.size(path)>65536)throw new IOException("Invalid identity");
            raw=Files.readAllBytes(path);
            if(win)raw=SavedRelay.protect(raw,false);
            if(raw==null||raw.length<=32)throw new IOException("Unreadable device key");
            System.arraycopy(raw,0,secret,0,32);
            pass=Base64.getUrlEncoder().withoutPadding().encodeToString(secret).toCharArray();
        }else{
            new SecureRandom().nextBytes(secret);
            pass=Base64.getUrlEncoder().withoutPadding().encodeToString(secret).toCharArray();
            byte[] key=PrivateHost.keyStore(folder,ip,pass,true);
            raw=Arrays.copyOf(secret,secret.length+key.length);
            System.arraycopy(key,0,raw,secret.length,key.length);Arrays.fill(key,(byte)0);
            Path tmp=win?Files.createTempFile(folder,"new-device-",".tmp"):
                Files.createTempFile(folder,"new-device-",".tmp",PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString("rw-------")));
            try{
                Files.write(tmp,win?SavedRelay.protect(raw,true):raw);
                Files.move(tmp,path);
            }finally{Files.deleteIfExists(tmp);}
        }
        try{
            KeyStore store=KeyStore.getInstance("PKCS12");
            try(var in=new ByteArrayInputStream(raw,32,raw.length-32)){store.load(in,pass);}
            var factory=KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm());
            factory.init(store,pass);
            return new PairIdentity(factory.getKeyManagers(),Wire.fingerprint(store.getCertificate("pocket")));
        }finally{Arrays.fill(raw,(byte)0);Arrays.fill(pass,'\0');Arrays.fill(secret,(byte)0);}
    }
}