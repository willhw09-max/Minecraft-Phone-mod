package dev.pocket;

import java.awt.image.BufferedImage;
import java.io.*;
import java.nio.file.*;
import java.util.*;
import javax.imageio.ImageIO;

/** Read standard PNG strikes of an existing local OpenType sbix font. Never exports the font. */
final class LocalEmoji {
    static Map<Integer,BufferedImage> load(Path dir){
        Map<Integer,BufferedImage> result=new HashMap<>();
        for(Path path:List.of(dir.resolve("Apple Color Emoji.ttc"),dir.resolve("Apple Color Emoji.ttf"),
                Path.of("/System/Library/Fonts/Apple Color Emoji.ttc"))){
            if(!Files.isRegularFile(path,LinkOption.NOFOLLOW_LINKS))continue;
            try(var f=new RandomAccessFile(path.toFile(),"r")){
                long face=0;
                if(f.readInt()==0x74746366){f.seek(12);face=f.readInt();}
                f.seek(face+4);int tables=f.readUnsignedShort();if(tables>256)continue;
                long cmap=0,sbix=0;
                for(int i=0;i<tables;i++){
                    f.seek(face+12+i*16L);int tag=f.readInt();f.skipBytes(4);long at=f.readInt();
                    if(tag==0x636d6170)cmap=at;
                    if(tag==0x73626978)sbix=at;
                }
                if(cmap<=0||sbix<=0)continue;
                f.seek(cmap+2);int maps=f.readUnsignedShort();long groups=0;
                for(int i=0;i<Math.min(maps,128);i++){
                    f.seek(cmap+8+i*8L);long table=cmap+f.readInt();f.seek(table);
                    if(f.readUnsignedShort()==12){groups=table+12;break;}
                }
                if(groups==0)continue;
                f.seek(sbix+4);int strikes=f.readInt(),best=0;long strike=0;
                for(int i=0;i<Math.min(strikes,32);i++){
                    f.seek(sbix+8+i*4L);long at=sbix+f.readInt();f.seek(at);int size=f.readUnsignedShort();
                    if(size<=256&&size>best){strike=at;best=size;}
                }
                if(strike==0)continue;
                f.seek(groups);int count=f.readInt();
                if(count<=0||count>100000)continue;
                for(int cp:EmojiArt.CODES){
                    int lo=0,hi=count-1;
                    while(lo<=hi){
                        int mid=(lo+hi)>>>1;f.seek(groups+4+mid*12L);
                        int first=f.readInt(),last=f.readInt(),base=f.readInt();
                        if(cp<first){hi=mid-1;continue;}
                        if(cp>last){lo=mid+1;continue;}
                        long glyph=(long)base+cp-first;if(glyph<=0||glyph>=65536)break;
                        f.seek(strike+4+4*glyph);long start=f.readInt(),length=f.readInt()-start-8;
                        if(start<0||length<24||length>1048576)break;
                        f.seek(strike+start+4);if(f.readInt()!=0x706e6720)break;
                        byte[] png=new byte[(int)length];f.readFully(png);
                        put(result,cp,png);break;
                    }
                }
                if(!result.isEmpty())break;
            }catch(IOException|RuntimeException ignored){}
        }
        if(Files.isDirectory(dir,LinkOption.NOFOLLOW_LINKS))
            for(int cp:EmojiArt.CODES){
                Path path=dir.resolve(Integer.toHexString(cp)+".png");
                if(!Files.isRegularFile(path,LinkOption.NOFOLLOW_LINKS))continue;
                try(var in=Files.newInputStream(path,LinkOption.NOFOLLOW_LINKS)){put(result,cp,in.readNBytes(1048577));}
                catch(IOException|RuntimeException ignored){}
            }
        return Map.copyOf(result);
    }
    private static void put(Map<Integer,BufferedImage> out,int cp,byte[] png)throws IOException{
        if(png.length<24||png.length>1048576)return;
        var buf=java.nio.ByteBuffer.wrap(png);
        if(buf.getLong()!=0x89504e470d0a1a0aL||buf.getInt(12)!=0x49484452)return;
        int w=buf.getInt(16),h=buf.getInt(20);
        if(w<1||w>512||h<1||h>512)return;
        BufferedImage image=ImageIO.read(new ByteArrayInputStream(png));
        if(image!=null)out.put(cp,Display.resized(image,128,128));
    }
}
