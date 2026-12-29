package dev.pocket;

import java.awt.image.BufferedImage;
import java.awt.image.DataBufferInt;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.IntBuffer;
import java.nio.LongBuffer;
import org.lwjgl.sdl.*;
import static org.lwjgl.sdl.SDLCamera.*;
import static org.lwjgl.sdl.SDLInit.*;
import static org.lwjgl.sdl.SDLPixels.*;

/** The only hardware video path. Access begins after the user chooses Start preview. */
final class Webcam implements AutoCloseable {
    static boolean available(){return true;}
    private static final int FPS=30, MAX_DRAIN=8;
    private static final long PERIOD=1_000_000_000L/FPS;
    private long camera,deadline,nextFrame;
    private boolean initialized,approved;
    private Phone owner;
    private String call="";
    private boolean begin(){
        initialized=SDL_InitSubSystem(SDL_INIT_CAMERA);
        if(!initialized)return false;
        IntBuffer devices=SDL_GetCameras();
        if(devices==null)return false;
        try(SDL_CameraSpec format=SDL_CameraSpec.calloc()){
            if(!devices.hasRemaining())return false;
            format.format(SDL_PIXELFORMAT_RGBA32).colorspace(SDL_COLORSPACE_SRGB)
                .width(640).height(480).framerate_numerator(FPS).framerate_denominator(1);
            camera=SDL_OpenCamera(devices.get(0),format);
            deadline=System.nanoTime()+20_000_000_000L;
            return camera!=0;
        }finally{SDLStdinc.SDL_free(devices);}
    }
    private boolean eligible(Phone p,boolean allowed){
        if(!allowed||!p.webcamValid()){
            if(!p.webcamCall.isEmpty())p.endWebcam();
            if(owner!=null)close();
            return false;
        }
        if(owner!=null&&(owner!=p||!p.webcamCall.equals(call)))close();
        return true;
    }
    /** Client tick owns opening, permission changes, timeouts and cleanup, even during a render pause. */
    void tick(Phone p,boolean allowed){
        if(!eligible(p,allowed))return;
        try{
            if(camera==0){
                owner=p;
                call=p.webcamCall;
                if(!begin()){fail(p,"No available webcam");return;}
            }
            int state=SDL_GetCameraPermissionState(camera);
            if(state==SDL_CAMERA_PERMISSION_STATE_DENIED||System.nanoTime()-deadline>=0||
                (approved&&state!=SDL_CAMERA_PERMISSION_STATE_APPROVED)){
                fail(p,"Webcam unavailable or permission denied");return;
            }
            approved=state==SDL_CAMERA_PERMISSION_STATE_APPROVED;
        }catch(LinkageError|RuntimeException ex){fail(p,"Webcam not supported on this device");}
    }
    /** Called from the render loop on the same client thread. Never wait for a frame. */
    void draw(Phone p,boolean allowed){
        if(!eligible(p,allowed)||!approved||camera==0)return;
        long now=System.nanoTime();
        if(nextFrame!=0&&now-nextFrame< -1_000_000L)return;
        try{
            if(now-deadline>=0||SDL_GetCameraPermissionState(camera)!=SDL_CAMERA_PERMISSION_STATE_APPROVED){
                fail(p,"Webcam unavailable or permission denied");return;
            }
            BufferedImage frame=latest();
            if(frame==null)return;
            // Accumulate the target cadence. Reset after a long stall instead of trying to catch up.
            nextFrame=nextFrame==0||now-nextFrame>=PERIOD?now+PERIOD:nextFrame+PERIOD;
            deadline=now+5_000_000_000L;
            if(call.equals(p.webcamCall)&&p.webcamValid())p.webcamFrame(frame);
        }catch(LinkageError|RuntimeException ex){fail(p,"Webcam not supported on this device");}
    }
    private BufferedImage latest(){
        SDL_Surface newest=null;
        try{
            for(int i=0;i<MAX_DRAIN;i++){
                SDL_Surface acquired=SDL_AcquireCameraFrame(camera,(LongBuffer)null);
                if(acquired==null)break;
                SDL_Surface stale=newest;
                newest=acquired;
                if(stale!=null)SDL_ReleaseCameraFrame(camera,stale);
            }
            if(newest==null)return null;
            int width=newest.w(),height=newest.h(),pitch=newest.pitch();
            // LWJGL sizes the native view from pitch * height, so validate before requesting it.
            if(newest.format()!=SDL_PIXELFORMAT_RGBA32||!validLayout(width,height,pitch))
                throw new IllegalArgumentException("Unsupported webcam format");
            return copy(newest.pixels(),width,height,pitch);
        }finally{
            if(newest!=null)SDL_ReleaseCameraFrame(camera,newest);
        }
    }
    private static boolean validLayout(int width,int height,int pitch){
        return width>=1&&width<=1920&&height>=1&&height<=1080&&pitch>=width*4&&(long)pitch*height<=Integer.MAX_VALUE;
    }
    static BufferedImage copy(ByteBuffer src,int width,int height,int pitch){
        if(src==null||!validLayout(width,height,pitch)||pitch*height>src.remaining())throw new IllegalArgumentException();
        // Read literal RGBA bytes in one operation. The encoder may retain this image asynchronously.
        ByteBuffer rgba=src.slice().order(ByteOrder.BIG_ENDIAN);
        BufferedImage frame=Display.canvas(width,height);
        int[] dest=((DataBufferInt)frame.getRaster().getDataBuffer()).getData();
        for(int y=0;y<height;y++)for(int x=0;x<width;x++){
            dest[y*width+x]=0xff000000|(rgba.getInt(y*pitch+4*x)>>>8);
        }
        return frame;
    }
    private void fail(Phone p,String why){p.endWebcam();close();p.info(why);}
    @Override public void close(){
        long handle=camera;
        boolean quit=initialized;
        owner=null;call="";camera=nextFrame=deadline=0;initialized=approved=false;
        try{if(handle!=0)SDL_CloseCamera(handle);}
        finally{if(quit)SDL_QuitSubSystem(SDL_INIT_CAMERA);}
    }
}
