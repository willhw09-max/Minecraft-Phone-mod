package dev.pocket;

import java.io.*;
import java.nio.file.Path;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;

/** Small, dependency-free AVI 1.0 muxer for independent JPEG video frames with optional interleaved PCM.
 * RIFF AVI: https://learn.microsoft.com/windows/win32/directshow/avi-riff-file-reference
 * All file I/O is performed by the recording worker, never by the render thread.
 */
final class MjpegAvi implements AutoCloseable {
    static final long MAX_BYTES=1_500_000_000L;
    static final int SAMPLE_RATE=24000;
    private record Index(int offset,int size,String tag){}
    private long audioLength;
    private int frames;
    private final int packet;
    private final RandomAccessFile f;
    private final ArrayList<Index> index=new ArrayList<>();
    private final long riffSize,mainFrames,mainRate,mainBuffer,streamFrames,streamBuffer,moviSize,moviStart;
    private final int fps;
    private int largest;
    private boolean finished;

    MjpegAvi(Path path,int width,int height,int fps)throws IOException{
        this(path,width,height,fps,false);
    }
    MjpegAvi(Path path,int width,int height,int fps,boolean audio)throws IOException{
        if(audio&&(fps<=0||SAMPLE_RATE%fps!=0))throw new IllegalArgumentException();
        packet=audio?2*SAMPLE_RATE/fps:0;
        if(width<1||height<1||width>1920||height>1920||fps<1||fps>120)throw new IllegalArgumentException();
        this.fps=fps;f=new RandomAccessFile(path.toFile(),"rw");
        try{
            f.setLength(0);
            cc("RIFF");riffSize=f.getFilePointer();i(0);cc("AVI ");
            long hdrl=beginList("hdrl");
            cc("avih");i(56);i((int)Math.round(1_000_000.0/fps));
            mainRate=f.getFilePointer();i(0);i(0);i(0x10);mainFrames=f.getFilePointer();i(0);
            i(0);i(audio?2:1);mainBuffer=f.getFilePointer();i(0);i(width);i(height);
            for(int n=0;n<4;n++)i(0);
            long strl=beginList("strl");
            cc("strh");i(56);cc("vids");cc("MJPG");i(0);s(0);s(0);i(0);
            i(1);i(fps);i(0);streamFrames=f.getFilePointer();i(0);streamBuffer=f.getFilePointer();i(0);
            i(-1);i(0);s(0);s(0);s(width);s(height);
            cc("strf");i(40);i(40);i(width);i(height);s(1);s(24);cc("MJPG");
            i(width*height*3);i(0);i(0);i(0);i(0);
            endList(strl);
            if(audio){
                long a=beginList("strl");
                cc("strh");i(56);cc("auds");i(0);i(0);s(0);s(0);i(0);
                i(2);i(2*SAMPLE_RATE);i(0);audioLength=f.getFilePointer();i(0);
                i(packet);i(-1);i(2);i(0);i(0);
                cc("strf");i(16);s(1);s(1);i(SAMPLE_RATE);i(SAMPLE_RATE*2);s(2);s(16);
                endList(a);
            }
            endList(hdrl);
            cc("LIST");moviSize=f.getFilePointer();i(0);moviStart=f.getFilePointer();cc("movi");
        }catch(IOException|RuntimeException ex){f.close();throw ex;}
    }
    private void cc(String name)throws IOException{f.write(name.getBytes(StandardCharsets.US_ASCII));}
    private void i(int value)throws IOException{f.writeInt(Integer.reverseBytes(value));}
    private void s(int value)throws IOException{f.writeShort(Short.reverseBytes((short)value));}
    private void patch(long pos,int value)throws IOException{long end=f.getFilePointer();f.seek(pos);i(value);f.seek(end);}
    private long beginList(String type)throws IOException{cc("LIST");long p=f.getFilePointer();i(0);cc(type);return p;}
    private void endList(long p)throws IOException{patch(p,(int)(f.getFilePointer()-p-4));}
    int frames(){return frames;}
    boolean canWrite(byte[] jpg)throws IOException{
        return !finished&&jpg.length>0&&f.getFilePointer()+8L+jpg.length+1+8L+(index.size()+1L)*16+(packet>0?24+packet:0)<MAX_BYTES;
    }
    void frame(byte[] jpg)throws IOException{
        frame(jpg,null);
    }
    void frame(byte[] jpg,byte[] pcm)throws IOException{
        if((pcm==null?0:pcm.length)!=packet)throw new IOException("Wrong audio packet size");
        if(!canWrite(jpg))throw new IOException("AVI recording size limit");
        int offset=(int)(f.getFilePointer()-moviStart);
        cc("00dc");i(jpg.length);f.write(jpg);if((jpg.length&1)!=0)f.write(0);
        index.add(new Index(offset,jpg.length,"00dc"));frames++;
        if(packet>0){
            index.add(new Index((int)(f.getFilePointer()-moviStart),packet,"01wb"));
            cc("01wb");i(packet);f.write(pcm);
        }
        largest=Math.max(largest,jpg.length);
    }
    @Override public void close()throws IOException{
        if(finished)return;
        finished=true;
        try{
            endList(moviSize);cc("idx1");i(index.size()*16);
            for(Index e:index){cc(e.tag);i(0x10);i(e.offset);i(e.size);}
            patch(riffSize,(int)(f.length()-8));
            patch(mainFrames,frames);patch(streamFrames,frames);
            if(packet>0)patch(audioLength,frames*(packet/2));
            patch(mainRate,(int)Math.min(Integer.MAX_VALUE,(long)(largest+packet)*fps));
            patch(mainBuffer,largest);patch(streamBuffer,largest);
        }finally{f.close();}
    }
}