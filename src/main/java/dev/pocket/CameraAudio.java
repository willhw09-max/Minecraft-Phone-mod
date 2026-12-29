package dev.pocket;

import java.io.IOException;
import javax.sound.sampled.*;

/** One approved recording. The writer owns the input line and reads only available PCM. */
final class CameraAudio implements AutoCloseable {
    static final AudioFormat FORMAT=new AudioFormat(MjpegAvi.SAMPLE_RATE,16,1,true,false);
    private final byte[] packet=new byte[2*MjpegAvi.SAMPLE_RATE/VideoRecorder.FPS];
    private volatile TargetDataLine line;
    private volatile boolean stopped;

    void open()throws IOException{
        if(stopped)throw new IOException("Cancelled");
        try{
            TargetDataLine input=AudioSystem.getTargetDataLine(FORMAT);
            line=input;
            if(stopped)return;
            input.open(FORMAT,packet.length*30);
            if(!stopped)input.start();
        }catch(LineUnavailableException|RuntimeException e){
            throw new IOException("Microphone unavailable",e);
        }finally{if(stopped)close();}
    }
    byte[] read(){
        java.util.Arrays.fill(packet,(byte)0);
        TargetDataLine input=line;
        if(!stopped&&input!=null){
            try{
                int available=Math.min(input.available(),packet.length)&~1;
                if(available>0)input.read(packet,0,available);
            }catch(RuntimeException e){if(!stopped)throw e;}
        }
        return packet;
    }
    void stop(){
        stopped=true;
        Thread.startVirtualThread(this::close);
    }
    @Override public void close(){
        stopped=true;
        TargetDataLine input=line;
        if(input!=null)try{input.close();}catch(RuntimeException ignored){}
    }
}