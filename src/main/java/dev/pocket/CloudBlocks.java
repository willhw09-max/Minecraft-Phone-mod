package dev.pocket;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;

/** Local user decisions for one Cloud device. Never populated by directory messages. */
final class CloudBlocks {
    private static final int MAX=256;
    private final Path folder,file;
    private final Set<String> entries=new TreeSet<>();

    CloudBlocks(Path folder)throws IOException{
        this.folder=folder;
        file=folder.resolve("local-blocks-v1.txt");
        checkFolder();
        if(Files.notExists(file,LinkOption.NOFOLLOW_LINKS))return;
        if(!Files.isRegularFile(file,LinkOption.NOFOLLOW_LINKS))throw new IOException("Invalid block list");
        byte[] bytes;
        try(var in=Files.newInputStream(file,LinkOption.NOFOLLOW_LINKS)){
            bytes=in.readNBytes(MAX*9+1);
        }
        if(bytes.length>MAX*9||bytes.length%9!=0)throw new IOException("Invalid block list");
        for(int i=0;i<bytes.length;i+=9){
            String n=new String(bytes,i,8,StandardCharsets.US_ASCII);
            if(bytes[i+8]!=10||!n.matches("P[1-9][0-9]{6}")||!entries.add(n))
                throw new IOException("Invalid block list");
        }
    }
    private void checkFolder()throws IOException{
        if(!Files.isDirectory(folder,LinkOption.NOFOLLOW_LINKS))throw new IOException("Invalid device folder");
    }
    Set<String> saved(){return Set.copyOf(entries);}
    void change(String number,boolean block)throws IOException{
        if(!number.matches("P[1-9][0-9]{6}"))throw new IOException("Invalid number");
        if(block==entries.contains(number))return;
        checkFolder();
        Set<String> next=new TreeSet<>(entries);
        if(block)next.add(number);else next.remove(number);
        if(next.size()>MAX)throw new IOException("Local block list full");
        Path tmp=Files.createTempFile(folder,"blocks-",".tmp");
        try{
            String body=next.isEmpty()?"":String.join("\n",next)+"\n";
            Files.writeString(tmp,body,StandardCharsets.US_ASCII,LinkOption.NOFOLLOW_LINKS);
            Files.move(tmp,file,StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);
            entries.clear();entries.addAll(next);
        }finally{Files.deleteIfExists(tmp);}
    }
}
