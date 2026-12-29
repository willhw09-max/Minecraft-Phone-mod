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
    static final int TOP=386, BOTTOM=608, ROW=43;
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
    private static boolean extension(Path path){return EXT.contains(suffix(path));}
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
        p.title("Music");
        Snapshot a=snapshot();
        p.rect(14,90,332,219,17,p.tile);
        p.rect(26,104,45,45,10,PINK);p.mid("♪",48,126,-28,Display.WHITE);
        p.text(p.fit(a.path()==null?"Choose a local track":title(a.path()),250,-17),82,116,-17,p.ink);
        String caption=a.loading()?"Loading local audio...":a.error().isEmpty()?
                (a.path()==null?"No streaming or uploads":suffix(a.path()).toUpperCase(Locale.ROOT)+" · Local file"):a.error();
        p.text(p.fit(caption,246,12),82,140,12,p.sub);
        p.text(time(a.position()),27,178,13,p.sub);
        p.right(time(a.duration()),333,178,13,p.sub);
        slider(p,29,195,302,a.duration()>0?a.position()/a.duration():0,PINK,a.duration()>0?this::seek:null);
        int inactive=p.dark?0x3b3b41:0xb7b7c0;
        p.button("-10s",27,217,72,36,a.duration()>0?0x6b7384:inactive,()->skip(-10));
        p.button(a.playing()?"Pause":a.duration()>0&&a.position()>=a.duration()?"Replay":"Play",110,212,140,46,
                a.path()!=null&&a.error().isEmpty()?PINK:inactive,()->{if(a.path()!=null)toggle();});
        p.button("+10s",261,217,72,36,a.duration()>0?0x6b7384:inactive,()->skip(10));
        p.text("Volume",27,276,13,p.sub);
        p.right(a.volume()+"%",333,276,13,p.sub);
        slider(p,104,273,174,a.volume()/100.0,PINK,a.volumeSupported()?r->volume(r*100):null);
        p.text("On this computer",18,331,-21,p.ink);
        p.button("Open folder",18,346,155,32,Display.BLUE,this::openFolder);
        p.button("Refresh",184,346,158,32,p.dark?0x3d4351:0x6b7384,()->{p.scroll=0;refresh();});
        List<Track> list=tracks;
        int content=list.size()*ROW; p.limit=Math.max(0,content-(BOTTOM-TOP));
        p.scroll=Math.clamp(p.scroll,0,p.limit);
        if(list.isEmpty()){
            p.mid(scanning?"Scanning local files...":"No playable tracks yet",180,426,-17,p.ink);
            p.mid("Add your audio to pocket/music.",180,454,14,p.sub);
            p.mid("PCM WAV, AIFF, AU; MP3 if supported.",180,479,13,p.sub);
            p.mid("96 MiB input/decoded limit per file.",180,503,13,p.sub);
        }else{
            Shape previous=p.g.getClip();p.g.clipRect(15,TOP,330,BOTTOM-TOP);
            for(int i=0;i<list.size();i++){
                int y=TOP+i*ROW-p.scroll;
                if(y+ROW<=TOP||y>=BOTTOM)continue;
                Track t=list.get(i);boolean active=a.path()!=null&&a.path().equals(t.path());
                p.rect(15,y+2,330,39,9,active?(p.dark?0x422334:0xffe4ed):p.tile);
                p.dot(36,y+21,14,active?PINK:0x878b9d);p.mid(active&&a.playing()?"Ⅱ":"♪",36,y+21,-15,Display.WHITE);
                p.text(p.fit(t.title(),238,15),57,y+20,15,p.ink);
                p.right(t.extension().toUpperCase(Locale.ROOT),334,y+20,11,p.sub);
                int y0=Math.max(TOP,y+2),y1=Math.min(BOTTOM,y+41);
                if(y1>y0)p.hit(15,y0,330,y1-y0,()->select(t));
            }
            p.g.setClip(previous);
        }
        String message=scanning?"Scanning local files...":catalogStatus;
        if(!message.isEmpty())p.mid(p.fit(message,332,11),180,618,11,p.sub);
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

