package dev.pocket;

import java.awt.*;
import java.awt.geom.Path2D;
import java.awt.image.BufferedImage;
import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.List;
import java.util.concurrent.*;
import java.util.function.BooleanSupplier;
import java.util.function.DoubleConsumer;
import javax.sound.sampled.*;

/** Local-only music player. Decoding and directory scans run off the Minecraft thread. */
final class MusicUI implements AutoCloseable {
    static final long MAX_AUDIO_BYTES=96L*1024*1024;
    static final int MAX_TRACKS=256;
    private static final Set<String> EXT=Set.of("wav","wave","aif","aiff","au","snd","mp3");
    private static final int PINK=0xe34468;
    record Track(Path path,String title,String extension) {}
    record Pcm(AudioFormat format,byte[] data) {
        double duration(){return data.length/(double)format.getFrameSize()/format.getFrameRate();}
    }
    record Snapshot(Path path,double position,double duration,boolean playing,boolean loading,
                    int volume,boolean volumeSupported,String error) {}
    /** Backend is injectable so tests decode real files but never use a hardware sound device. */
    interface Player extends AutoCloseable {
        double position();
        double duration();
        boolean playing();
        void play();
        void pause();
        void seek(double seconds);
        boolean volumeSupported();
        void volume(int value);
        @Override void close();
    }
    interface PlayerFactory {Player open(Pcm pcm)throws Exception;}
    private static final class JavaSoundPlayer implements Player {
        private final Clip clip;
        JavaSoundPlayer(Pcm pcm)throws LineUnavailableException {
            Clip line=AudioSystem.getClip();
            try{line.open(pcm.format(),pcm.data(),0,pcm.data().length);}
            catch(LineUnavailableException|RuntimeException ex){line.close();throw ex;}
            clip=line;
        }
        @Override public double position(){return clip.getMicrosecondPosition()/1_000_000.0;}
        @Override public double duration(){return clip.getMicrosecondLength()/1_000_000.0;}
        @Override public boolean playing(){return clip.isRunning();}
        @Override public void play(){clip.start();}
        @Override public void pause(){clip.stop();}
        @Override public void seek(double seconds){
            clip.setMicrosecondPosition(Math.round(Math.clamp(seconds,0,duration())*1_000_000.0));
        }
        @Override public boolean volumeSupported(){
            return clip.isControlSupported(FloatControl.Type.MASTER_GAIN)||
                    clip.isControlSupported(FloatControl.Type.VOLUME);
        }
        @Override public void volume(int value){
            double ratio=Math.clamp(value,0,100)/100.0;
            if(clip.isControlSupported(FloatControl.Type.MASTER_GAIN)){
                FloatControl c=(FloatControl)clip.getControl(FloatControl.Type.MASTER_GAIN);
                float db=ratio<=0?c.getMinimum():(float)(20*Math.log10(ratio));
                c.setValue(Math.clamp(db,c.getMinimum(),c.getMaximum()));
            }else if(clip.isControlSupported(FloatControl.Type.VOLUME)){
                FloatControl c=(FloatControl)clip.getControl(FloatControl.Type.VOLUME);
                c.setValue(Math.clamp((float)ratio,c.getMinimum(),c.getMaximum()));
            }
            if(clip.isControlSupported(BooleanControl.Type.MUTE))
                ((BooleanControl)clip.getControl(BooleanControl.Type.MUTE)).setValue(value==0);
        }
        @Override public void close(){clip.stop();clip.close();}
    }
    private static final class Session {
        final Path path;
        volatile boolean cancelled;
        boolean loading=true,wantsPlay=true;
        Player player;
        String error="";
        Session(Path path){this.path=path;}
        synchronized void release(){
            cancelled=true;wantsPlay=false;loading=false;
            if(player!=null){try{player.close();}finally{player=null;}}
        }
    }
    final Path folder;
    private final PlayerFactory factory;
    // A daemon worker unpins itself when idle; every page exit can be reopened without leaking a thread.
    private final ExecutorService worker=new ThreadPoolExecutor(0,1,10,TimeUnit.SECONDS,
            new LinkedBlockingQueue<>(),r->Thread.ofPlatform().daemon().name("Pocket local music").unstarted(r));
    private volatile Session session;
    private volatile List<Track> tracks=List.of();
    private volatile boolean scanning;
    private volatile String catalogStatus="";
    private volatile int volume=65;

    MusicUI(Path folder){this(folder,JavaSoundPlayer::new);}
    MusicUI(Path folder,PlayerFactory factory){
        this.folder=folder.toAbsolutePath().normalize();
        this.factory=Objects.requireNonNull(factory);
    }
    List<Track> tracks(){return tracks;}
    boolean scanning(){return scanning;}
    String catalogStatus(){return catalogStatus;}
    void enter(){refresh();}
    synchronized void refresh(){
        if(scanning)return;
        scanning=true;catalogStatus="";
        worker.execute(()->{
            try{
                Scan scan=scan();
                tracks=scan.tracks();
                catalogStatus=scan.skipped()>0?scan.skipped()+" unsupported, damaged or oversized file(s) skipped.":"";
                if(scan.truncated())catalogStatus="Showing up to "+MAX_TRACKS+" audio files.";
            }catch(IOException|RuntimeException ex){
                tracks=List.of();catalogStatus="Could not read the pocket/music folder.";
            }finally{scanning=false;}
        });
    }
    private record Scan(List<Track> tracks,int skipped,boolean truncated) {}
    private Scan scan()throws IOException{
        ensureFolder();
        ArrayList<Path> candidates=new ArrayList<>();
        boolean truncated=false;int skipped=0;
        try(DirectoryStream<Path> stream=Files.newDirectoryStream(folder)){
            for(Path file:stream){
                if(!Files.isRegularFile(file,LinkOption.NOFOLLOW_LINKS)||!extension(file))continue;
                if(candidates.size()>=MAX_TRACKS){truncated=true;break;}
                candidates.add(file);
            }
        }
        candidates.sort(Comparator.comparing(file->file.getFileName().toString(),String.CASE_INSENSITIVE_ORDER));
        ArrayList<Track> result=new ArrayList<>();
        for(Path file:candidates){
            try{
                validate(file);
                try(InputStream in=source(file)){
                    AudioFileFormat header=AudioSystem.getAudioFileFormat(in);
                    AudioFormat target=targetFormat(header.getFormat());
                    checkSize(header.getFrameLength(),target);
                }
                result.add(new Track(file,title(file),suffix(file)));
            }catch(IOException|UnsupportedAudioFileException|RuntimeException ex){skipped++;}
        }
        return new Scan(List.copyOf(result),skipped,truncated);
    }
    private void ensureFolder()throws IOException{
        if(Files.exists(folder,LinkOption.NOFOLLOW_LINKS)&&!Files.isDirectory(folder,LinkOption.NOFOLLOW_LINKS))
            throw new IOException("Music folder must be a local directory.");
        Files.createDirectories(folder);
        if(!Files.isDirectory(folder,LinkOption.NOFOLLOW_LINKS))throw new IOException("Not a music folder.");
    }
    private void validate(Path file)throws IOException{
        if(file==null||!folder.equals(file.toAbsolutePath().normalize().getParent())||
                !Files.isDirectory(folder,LinkOption.NOFOLLOW_LINKS)||
                !Files.isRegularFile(file,LinkOption.NOFOLLOW_LINKS)||!extension(file))
            throw new IOException("Only files directly inside pocket/music are allowed.");
        long size=Files.size(file);
        if(size<=0||size>MAX_AUDIO_BYTES)throw new IOException("Empty or oversized file.");
    }
    private static InputStream source(Path file)throws IOException{
        return new BufferedInputStream(Files.newInputStream(file,LinkOption.NOFOLLOW_LINKS));
    }
    private static String suffix(Path path){
        String file=path.getFileName().toString();
        int dot=file.lastIndexOf('.');
        return dot<0?"":file.substring(dot+1).toLowerCase(Locale.ROOT);
    }
    static boolean extension(Path path){return EXT.contains(suffix(path));}
    private static String title(Path path){
        if(path==null||path.getFileName()==null)return "";
        String name=path.getFileName().toString();
        int dot=name.lastIndexOf('.');
        return (dot>0?name.substring(0,dot):name).replaceAll("\\p{Cntrl}"," ");
    }
    private static AudioFormat targetFormat(AudioFormat input)throws UnsupportedAudioFileException{
        float rate=input.getSampleRate();int channels=input.getChannels();
        if(!Float.isFinite(rate)||rate<1000||rate>192000||channels<1||channels>2)
            throw new UnsupportedAudioFileException("Unsupported sample rate or channels.");
        AudioFormat target=new AudioFormat(AudioFormat.Encoding.PCM_SIGNED,rate,16,channels,channels*2,rate,false);
        if(!samePcm(input,target)&&!AudioSystem.isConversionSupported(target,input))
            throw new UnsupportedAudioFileException("A local Java Sound decoder is unavailable.");
        return target;
    }
    private static boolean samePcm(AudioFormat input,AudioFormat target){
        return input.getEncoding().equals(target.getEncoding())&&input.getSampleRate()==target.getSampleRate()&&
                input.getSampleSizeInBits()==16&&input.getChannels()==target.getChannels()&&
                input.getFrameSize()==target.getFrameSize()&&input.getFrameRate()==target.getFrameRate()&&!input.isBigEndian();
    }
    private static void checkSize(long frames,AudioFormat format)throws IOException{
        if(frames>MAX_AUDIO_BYTES/format.getFrameSize())throw new IOException("Decoded audio exceeds the 96 MiB limit.");
    }
    private Pcm decode(Path file,BooleanSupplier cancelled)throws IOException,UnsupportedAudioFileException {
        validate(file);
        try(InputStream in=source(file);AudioInputStream input=AudioSystem.getAudioInputStream(in)){
            AudioFormat target=targetFormat(input.getFormat());
            AudioInputStream pcm=samePcm(input.getFormat(),target)?input:AudioSystem.getAudioInputStream(target,input);
            try(pcm){
                long frames=pcm.getFrameLength();
                checkSize(frames,target);
                int initial=(int)(frames>0?Math.min(1024*1024,frames*target.getFrameSize()):32768);
                ByteArrayOutputStream bytes=new ByteArrayOutputStream(initial);
                byte[] buffer=new byte[32768];int stalls=0;
                for(;;){
                    if(cancelled.getAsBoolean())throw new InterruptedIOException("Playback cancelled.");
                    int size=pcm.read(buffer);
                    if(size<0)break;
                    if(size==0){if(++stalls>10)throw new IOException("Decoder made no progress.");continue;}
                    stalls=0;
                    if(bytes.size()+size>MAX_AUDIO_BYTES)throw new IOException("Decoded audio exceeds the 96 MiB limit.");
                    bytes.write(buffer,0,size);
                }
                byte[] data=bytes.toByteArray();
                if(data.length==0||data.length%target.getFrameSize()!=0)throw new IOException("Empty or damaged audio.");
                return new Pcm(target,data);
            }
        }
    }
    void select(Track track){
        Snapshot current=snapshot();
        if(track.path().equals(current.path())&&current.error().isEmpty()){toggle();return;}
        open(track.path());
    }
    synchronized void open(Path path){
        close();
        Session s=new Session(path==null?folder:path.toAbsolutePath().normalize());
        session=s;
        worker.execute(()->load(s));
    }
    private void load(Session s){
        Player player=null;
        try{
            if(s.cancelled)return;
            Pcm pcm=decode(s.path,()->s.cancelled);
            if(s.cancelled)return;
            player=factory.open(pcm);
            synchronized(s){
                if(s.cancelled)return;
                if(!player.volumeSupported()){
                    // Never unexpectedly start unattenuated sound on a device without a volume control.
                    s.error="This sound device does not support volume control.";
                    s.loading=false;s.wantsPlay=false;return;
                }
                player.volume(volume);
                s.player=player;player=null;s.loading=false;
                if(s.wantsPlay)s.player.play();
            }
        }catch(IOException|UnsupportedAudioFileException|IllegalArgumentException ex){
            fail(s,"Cannot play this file. Try a smaller PCM WAV.");
        }catch(LineUnavailableException ex){
            fail(s,"No compatible local sound output is available.");
        }catch(Exception ex){
            fail(s,"Could not open the local sound output.");
        }finally{
            if(player!=null)try{player.close();}catch(RuntimeException ignored){}
        }
    }
    private void fail(Session s,String error){
        synchronized(s){
            if(s.cancelled)return;
            s.error=error;s.loading=false;s.wantsPlay=false;
            if(s.player!=null){try{s.player.close();}finally{s.player=null;}}
        }
    }
    Snapshot snapshot(){
        Session s=session;
        if(s==null)return new Snapshot(null,0,0,false,false,volume,true,"");
        synchronized(s){
            if(s.cancelled||s.player==null)return new Snapshot(s.path,0,0,s.loading&&s.wantsPlay,s.loading,volume,true,s.error);
            try{
                double position=s.player.position(),duration=s.player.duration();
                if(position>=duration&&duration>0)s.wantsPlay=false;
                return new Snapshot(s.path,Math.clamp(position,0,duration),duration,
                        s.wantsPlay&&(s.player.playing()||position<duration),false,volume,s.player.volumeSupported(),s.error);
            }catch(RuntimeException ex){
                fail(s,"Local audio playback ended unexpectedly.");
                return new Snapshot(s.path,0,0,false,false,volume,true,s.error);
            }
        }
    }
    void pause(){
        Session s=session;
        if(s==null)return;
        synchronized(s){
            if(!s.wantsPlay)return;s.wantsPlay=false;
            if(s.player!=null)try{s.player.pause();}catch(RuntimeException ex){fail(s,"Local audio could not pause.");}
        }
    }
    void toggle(){
        Session s=session;
        if(s==null)return;
        synchronized(s){
            if(s.cancelled||!s.error.isEmpty())return;
            if(s.loading){s.wantsPlay=!s.wantsPlay;return;}
            if(s.player==null)return;
            try{
                boolean ended=s.player.position()>=s.player.duration();
                if(s.wantsPlay&&!ended){pause();return;}
                if(ended)s.player.seek(0);
                s.player.play();s.wantsPlay=true;
            }catch(RuntimeException ex){fail(s,"Local audio could not resume.");}
        }
    }
    void seek(double ratio){
        Session s=session;
        if(s==null||!Double.isFinite(ratio))return;
        synchronized(s){
            if(s.player==null||s.cancelled)return;
            try{
                double to=Math.clamp(ratio,0,1)*s.player.duration();
                s.player.seek(to);
                if(to>=s.player.duration()){s.player.pause();s.wantsPlay=false;}
            }catch(RuntimeException ex){fail(s,"Local audio could not seek.");}
        }
    }
    void skip(double seconds){
        Snapshot a=snapshot();
        if(a.duration()>0)seek((a.position()+seconds)/a.duration());
    }
    void volume(double value){
        if(!Double.isFinite(value))return;
        volume=(int)Math.round(Math.clamp(value,0,100));
        Session s=session;
        if(s==null)return;
        synchronized(s){
            if(s.player!=null)try{s.player.volume(volume);}catch(RuntimeException ex){fail(s,"Local audio volume could not be adjusted.");}
        }
    }
    void openFolder(){
        worker.execute(()->{
            try{
                ensureFolder();
                if(!Desktop.isDesktopSupported()||!Desktop.getDesktop().isSupported(Desktop.Action.OPEN))
                    throw new IOException("Desktop unavailable.");
                Desktop.getDesktop().open(folder.toFile());
            }catch(IOException|RuntimeException ex){catalogStatus="Open the pocket/music folder in your game directory.";}
        });
    }

    private static String time(double seconds){
        long t=(long)Math.max(0,seconds);return "%d:%02d".formatted(t/60,t%60);
    }
    private static void slider(Phone p,int x,int y,int width,double ratio,int color,DoubleConsumer action){
        p.rect(x,y,width,5,3,p.line);
        int filled=(int)Math.round(width*Math.clamp(ratio,0,1));
        if(filled>0)p.rect(x,y,filled,5,3,color);
        p.dot(x+filled,y+2,6,color);
        if(action!=null)for(int i=0;i<width;i+=4){
            int part=Math.min(4,width-i);double at=i==0?0:i+part>=width?1:(i+part/2.0)/width;
            p.hit(x+i,y-10,part,24,()->action.accept(at));
        }
    }
    void draw(Phone p){
        AppPanel.title(p,"Music");
        Snapshot a=snapshot();
        List<Track> list=tracks;
        int tint=p.dark?0xff708c:0xc7294d;
        String message=scanning?"Checking your music…":catalogStatus;
        if(list.isEmpty()&&a.path()==null){
            p.limit=p.scroll=0;
            AppPanel.empty(p,"Music",211,scanning?"Looking for songs…":"Your music library",
                "Add songs to the pocket/music folder,","then tap Refresh to see them here.");
            p.button("Open folder",54,365,252,45,0xcd3052,this::openFolder);
            AppPanel.action(p,"Refresh",54,421,252,tint,this::refresh);
            p.mid("WAV, AIFF and AU files up to 96 MiB.",180,511,14,p.sub);
            p.mid("MP3 playback depends on your device.",180,535,14,p.sub);
            if(!scanning&&!message.isEmpty())p.mid(p.fit(message,328,13),180,582,13,p.sub);
            return;
        }
        AppPanel.link(p,"Open folder",339,90,tint,this::openFolder);
        boolean loaded=a.path()!=null;
        int top=loaded?384:231;
        if(loaded){
            p.rect(16,117,328,208,18,p.tile);
            p.icon("Music",54,155,48);
            p.text(p.fit(title(a.path()),237,-18),90,144,-18,p.ink);
            String caption=a.loading()?"Loading…":!a.error().isEmpty()?"Playback unavailable":
                suffix(a.path()).toUpperCase(Locale.ROOT)+(a.playing()?"  ·  Now playing":"  ·  On this device");
            p.text(caption,90,167,14,p.sub);
            if(!a.error().isEmpty()){
                int y=213;for(String line:NotesUI.wrap(p,a.error(),290,15)){p.mid(line,180,y,15,p.sub);y+=22;}
                AppPanel.action(p,"Try again",62,264,236,tint,()->open(a.path()));
            }else{
                slider(p,34,195,292,a.duration()>0?a.position()/a.duration():0,p.ink,a.duration()>0?this::seek:null);
                p.text(time(a.position()),31,216,13,p.sub);p.right(time(a.duration()),329,216,13,p.sub);
                if(a.duration()>0){
                    p.mid("−10s",72,251,-17,p.ink);p.hit(29,229,86,45,()->skip(-10));
                    p.mid("+10s",288,251,-17,p.ink);p.hit(245,229,86,45,()->skip(10));
                }
                p.button(a.playing()?"Pause":a.duration()>0&&a.position()>=a.duration()?"Replay":"Play",
                    126,227,108,46,0xcd3052,this::toggle);
                p.text("Volume",31,299,14,p.sub);p.right(a.volume()+"%",329,299,14,p.sub);
                slider(p,104,297,164,a.volume()/100.0,PINK,a.volumeSupported()?r->volume(r*100):null);
            }
        }
        if(!loaded){
            p.rect(16,119,328,52,15,p.tile);
            p.text("Volume",31,145,14,p.sub);p.right(a.volume()+"%",329,145,14,p.sub);
            slider(p,104,143,164,a.volume()/100.0,PINK,r->volume(r*100));
        }
        p.text("Songs",19,top-28,-21,p.ink);
        AppPanel.link(p,scanning?"Checking…":"Refresh",339,top-27,tint,()->{p.scroll=0;refresh();});
        int bottom=message.isEmpty()?608:572;
        AppPanel.group(p,top,bottom,list.size(),54,(i,y)->{
            Track t=list.get(i);boolean active=t.path().equals(a.path());
            if(i>0)p.rect(62,y,282,1,0,p.line);
            if(active)p.tint(16,y,328,54,0,PINK,p.dark?38:22);
            if(active&&a.playing()){
                for(int k=0;k<4;k++){
                    int h=6+(int)(12*Math.abs(Math.sin(p.now/240.0+1.2*k)));
                    p.rect(30+k*5,y+27-h/2,3,h,2,tint);
                }
            }else p.mid(Integer.toString(i+1),39,y+27,-14,active?tint:p.sub);
            p.text(p.fit(t.title(),213,active?-16:16),62,y+27,active?-16:16,active?tint:p.ink);
            p.right(t.extension().toUpperCase(Locale.ROOT),330,y+27,12,p.sub);
            AppPanel.tap(p,16,y,328,54,top,bottom,()->select(t));
        });
        if(list.isEmpty())p.mid("No songs in the music folder",180,top+63,16,p.sub);
        if(!message.isEmpty())p.mid(p.fit(message,326,13),180,591,13,p.sub);
    }
    static BufferedImage icon(){
        BufferedImage image=Display.canvas(96,96);Graphics2D q=image.createGraphics();
        q.setRenderingHint(RenderingHints.KEY_ANTIALIASING,RenderingHints.VALUE_ANTIALIAS_ON);
        q.setPaint(new GradientPaint(0,0,new Color(0xff5679),96,96,new Color(0xd82c55)));
        q.fillRoundRect(0,0,96,96,25,25);q.setColor(Color.WHITE);
        Path2D note=new Path2D.Double();note.moveTo(42,25);note.lineTo(74,18);note.lineTo(74,64);
        note.lineTo(66,64);note.lineTo(66,34);note.lineTo(50,38);note.lineTo(50,72);note.lineTo(42,72);note.closePath();
        q.fill(note);q.fillOval(24,60,26,19);q.fillOval(48,52,26,19);q.dispose();return image;
    }
    @Override public synchronized void close(){
        Session s=session;session=null;
        if(s!=null)try{s.release();}catch(RuntimeException ignored){}
    }
}

