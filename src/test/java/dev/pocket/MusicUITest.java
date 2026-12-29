package dev.pocket;

import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.nio.file.*;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.BooleanSupplier;
import javax.sound.sampled.*;

/** Real PCM file decoding and in-phone hit routing; fake output so no sound leaves the test JVM. */
public final class MusicUITest {
    static int checks;
    static void check(boolean value,String message){if(!value)throw new AssertionError(message);checks++;}
    static void await(BooleanSupplier done,String message)throws Exception{
        long stop=System.nanoTime()+5_000_000_000L;
        while(!done.getAsBoolean()&&System.nanoTime()<stop)Thread.sleep(10);
        check(done.getAsBoolean(),message);
    }
    static final class SilentPlayer implements MusicUI.Player {
        final double length;
        volatile double position;
        volatile boolean playing,closed;
        volatile int volume=-1,starts;
        SilentPlayer(MusicUI.Pcm pcm){length=pcm.duration();}
        @Override public double position(){return position;}
        @Override public double duration(){return length;}
        @Override public boolean playing(){return playing;}
        @Override public void play(){playing=true;starts++;}
        @Override public void pause(){playing=false;}
        @Override public void seek(double seconds){position=seconds;}
        @Override public boolean volumeSupported(){return true;}
        @Override public void volume(int value){volume=value;}
        @Override public void close(){closed=true;playing=false;}
    }
    static Path wav(Path path)throws Exception{
        // Two seconds of explicit silence; test never initializes Java Sound output.
        AudioFormat format=new AudioFormat(8000,16,1,true,false);
        byte[] samples=new byte[32000];
        try(var in=new AudioInputStream(new ByteArrayInputStream(samples),format,16000)){
            AudioSystem.write(in,AudioFileFormat.Type.WAVE,path.toFile());
        }
        return path;
    }
    static void draw(MusicUI ui,Phone p){
        BufferedImage b=Display.canvas(360,640);
        p.start(b,false,1);p.hits.clear();ui.draw(p);p.g.dispose();
    }
    static void tap(MusicUI ui,Phone p,int x,int y){
        draw(ui,p);
        for(int i=p.hits.size()-1;i>=0;i--){
            Display.Hit h=p.hits.get(i);
            if(h.box().contains(x,y)){h.action().run();return;}
        }
        throw new AssertionError("No control at "+x+","+y);
    }
    public static void main(String[] args)throws Exception{
        Path base=Files.createTempDirectory(Path.of("build"),"music-test-");
        Path folder=Files.createDirectories(base.resolve("music"));
        Path first=wav(folder.resolve("Alpha.wav")),second=wav(folder.resolve("Beta.WAV"));
        Path outside=wav(base.resolve("outside.wav"));
        wav(Files.createDirectories(folder.resolve("nested")).resolve("nested.wav"));
        Path bad=Files.writeString(folder.resolve("corrupt.wav"),"not audio");
        Files.writeString(folder.resolve("unsupported.mp3"),"not MP3");
        Files.writeString(folder.resolve("notes.txt"),"not audio");
        AtomicReference<SilentPlayer> last=new AtomicReference<>();
        AtomicInteger openings=new AtomicInteger();
        AtomicReference<MusicUI.Pcm> decoded=new AtomicReference<>();
        try(Phone phone=new Phone(base,"Preview");MusicUI music=new MusicUI(folder,pcm->{
            decoded.set(pcm);openings.incrementAndGet();
            SilentPlayer player=new SilentPlayer(pcm);last.set(player);return player;
        })){
            music.enter();await(()->!music.scanning(),"folder scan completed");
            check(music.tracks().stream().map(MusicUI.Track::title).toList().equals(List.of("Alpha","Beta")),
                    "only locally decodable files in the dedicated directory");
            check(music.catalogStatus().contains("2 unsupported"),"corrupt and unsupported file count");
            draw(music,phone);check(phone.limit==0,"short list does not scroll");
            tap(music,phone,80,MusicUI.TOP+20);
            await(()->music.snapshot().duration()>0,"selected WAV decoded");
            check(music.snapshot().path().equals(first.toAbsolutePath()),"first local track selected");
            check(Math.abs(music.snapshot().duration()-2.0)<.01,"duration from decoded WAV");
            MusicUI.Pcm pcm=decoded.get();
            check(pcm.data().length==32000&&pcm.format().getSampleRate()==8000&&pcm.format().getSampleSizeInBits()==16,
                    "real local PCM samples");
            check(Arrays.equals(pcm.data(),new byte[32000]),"fixture is silent");
            check(last.get().playing&&last.get().volume==65,"play and initial volume routed to fake output");
            tap(music,phone,180,235);check(!music.snapshot().playing()&&!last.get().playing,"pause control");
            tap(music,phone,250,195);check(music.snapshot().position()>1.3&&music.snapshot().position()<1.6,"seek control");
            tap(music,phone,180,235);check(music.snapshot().playing(),"resume control");
            tap(music,phone,104,275);check(music.snapshot().volume()==0&&last.get().volume==0,"mute edge");
            tap(music,phone,276,275);check(music.snapshot().volume()==100&&last.get().volume==100,"max volume edge");
            tap(music,phone,330,195);check(!music.snapshot().playing(),"seek to end stops player");
            tap(music,phone,180,235);check(last.get().position==0&&last.get().playing,"play again from end");
            music.pause();check(!last.get().playing,"focus-loss pause call");
            SilentPlayer old=last.get();
            tap(music,phone,80,MusicUI.TOP+MusicUI.ROW+20);
            await(()->music.snapshot().duration()>0&&music.snapshot().path().equals(second.toAbsolutePath()),"second track opened");
            check(old.closed,"previous track closed on selection");
            music.close();check(last.get().closed&&music.snapshot().path()==null&&!music.snapshot().playing(),"page/world exit closes local playback");

            int opened=openings.get();
            music.open(outside);await(()->!music.snapshot().error().isEmpty(),"outside path rejected");
            check(openings.get()==opened,"outside audio never reaches backend");
            music.open(bad);await(()->!music.snapshot().error().isEmpty(),"corrupt WAV safely rejected");
            check(openings.get()==opened,"invalid audio never reaches backend");
            // Windows may require Developer Mode for symlink creation. Guard remains tested by outside path above.
            try{
                Path link=Files.createSymbolicLink(folder.resolve("link.wav"),outside.toAbsolutePath());
                music.open(link);await(()->!music.snapshot().error().isEmpty(),"symlink rejected");
                check(openings.get()==opened,"symlink audio never reaches backend");
            }catch(FileSystemException|UnsupportedOperationException ignored){}
        }

        // A loading track must stay paused if the phone is hidden before the decoder finishes.
        CountDownLatch entered=new CountDownLatch(1),release=new CountDownLatch(1);
        AtomicReference<SilentPlayer> delayed=new AtomicReference<>();
        try(MusicUI music=new MusicUI(folder,pcm->{
            entered.countDown();
            if(!release.await(5,TimeUnit.SECONDS))throw new IllegalStateException("fixture timed out");
            SilentPlayer p=new SilentPlayer(pcm);delayed.set(p);return p;
        })){
            music.open(first);
            check(entered.await(5,TimeUnit.SECONDS),"asynchronous local decoder reached backend");
            music.pause();release.countDown();
            await(()->!music.snapshot().loading(),"pending load completed");
            check(delayed.get()!=null&&!delayed.get().playing&&delayed.get().starts==0,
                    "focus loss during loading cannot start audio");
        }finally{release.countDown();}
        CountDownLatch closing=new CountDownLatch(1),finish=new CountDownLatch(1);
        AtomicReference<SilentPlayer> stale=new AtomicReference<>();
        try(MusicUI music=new MusicUI(folder,pcm->{
            closing.countDown();
            if(!finish.await(5,TimeUnit.SECONDS))throw new IllegalStateException("fixture timed out");
            SilentPlayer p=new SilentPlayer(pcm);stale.set(p);return p;
        })){
            music.open(first);
            check(closing.await(5,TimeUnit.SECONDS),"second pending load reached backend");
            music.close();finish.countDown();
            await(()->stale.get()!=null&&stale.get().closed,"late sound line released after page exit");
            check(stale.get().starts==0&&music.snapshot().path()==null,"cancelled load does not play");
        }finally{finish.countDown();}
        System.out.println("Local music player PASS "+checks+" checks (silent output backend)");
    }
}

