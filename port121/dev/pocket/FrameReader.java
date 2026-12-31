package dev.pocket;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.textures.TextureFormat;
import com.mojang.blaze3d.textures.GpuTexture;
import com.mojang.blaze3d.buffers.GpuBuffer;
import com.mojang.blaze3d.systems.GpuDevice;
import java.awt.image.BufferedImage;
import java.awt.image.DataBufferInt;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.function.Consumer;
import java.util.function.BiConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;

/** Two asynchronous transfers from the world target. All slot state lives on the render thread. */
final class FrameReader implements AutoCloseable {
    private final Slot[] slots={new Slot(),new Slot()};
    private boolean useVanilla;
    private GpuTexture lastSource;
    private long sourceGeneration;

    private static final class Slot {
        GpuDevice device;
        GpuBuffer buffer;
        Request active;
        boolean retire;

        void allocate(GpuDevice current,long bytes){
            if(buffer!=null&&(current!=device||buffer.isClosed()||buffer.size()<bytes))dispose();
            if(buffer==null){
                buffer=current.createBuffer(()->"Pocket camera",GpuBuffer.USAGE_MAP_READ|GpuBuffer.USAGE_COPY_DST,bytes);
                device=current;
            }
        }
        void dispose(){
            GpuBuffer old=buffer;
            buffer=null;
            device=null;
            if(old!=null&&!old.isClosed())old.close();
        }
        void retireSubmission(){
            // GL can report an error after recording a transfer. Keep this buffer out of circulation.
            GpuBuffer old=buffer;
            if(old==null)return;
            try{
                RenderSystem.queueFencedTask(old::close);
                buffer=null;
                device=null;
            }catch(RuntimeException|LinkageError ex){dispose();}
        }
    }

    // Retain the last immutable sampling plan, never pixel data. In-flight requests retain
    // their own plan when a lens, window or density change replaces the cached entry.
    private Region plan;
    private CallCapture.Target callPlan;
    private int width,height,lens,density;
    Region samplingPlan(int w,int h,int zoom,int scale){
        return samplingPlan(w,h,zoom,scale,null);
    }
    Region samplingPlan(int w,int h,int zoom,int scale,CallCapture.Target call){
        if(plan==null||w!=width||h!=height||lens!=zoom||density!=scale||!java.util.Objects.equals(call,callPlan)){
            if(call==null)plan=Region.plan(w,h,zoom,scale);
            else{
                var size=call.size(w,h);
                plan=Region.sample(w,h,1,size.width(),size.height());
            }
            callPlan=call;
            width=w;height=h;lens=zoom;density=scale;
        }
        return plan;
    }

    /** The view covers the exact crop rounded out to texels. Input rows start at the bottom. */
    record Region(int x,int y,int width,int height,int[] columns,int[] rows){
        static Region plan(int w,int h,int zoom,int scale){
            if(w<=0||h<=0||zoom<1||zoom>3||scale<1||scale>2)throw new IllegalArgumentException();
            return sample(w,h,zoom,360*scale,480*scale);
        }
        static Region sample(int w,int h,int zoom,int outW,int outH){
            double step=Math.min((double)w/outW,(double)h/outH)/zoom;
            int x0=(int)((w-step*outW)*.5),y0=(int)((h-step*outH)*.5);
            int cropW=w-2*x0,cropH=h-2*y0;
            if((long)cropW*cropH>Integer.MAX_VALUE/4)throw new IllegalArgumentException("Texture too large");
            int[] columns=new int[outW],rows=new int[outH];
            for(int x=0;x<outW;x++)
                columns[x]=(int)(w*.5+(x+.5-outW*.5)*step)-x0;
            for(int y=0;y<outH;y++){
                int top=(int)(h*.5+(y+.5-outH*.5)*step);
                rows[y]=(h-1-top-y0)*cropW;
            }
            return new Region(x0,y0,cropW,cropH,columns,rows);
        }
        int bytes(){return width*height*4;}
        BufferedImage decode(ByteBuffer src,int filter){return decode(src,filter,false);}
        BufferedImage decode(ByteBuffer src,int filter,boolean call){
            if(src.remaining()<bytes())throw new IllegalArgumentException("Short camera transfer");
            var rgba=src.slice().order(ByteOrder.BIG_ENDIAN).asIntBuffer();
            // Call frames are opaque, so the worker can feed the RGB buffer straight to JPEG.
            BufferedImage result=call?new BufferedImage(columns.length,rows.length,BufferedImage.TYPE_INT_RGB)
                    :Display.canvas(columns.length,rows.length);
            int[] pixels=((DataBufferInt)result.getRaster().getDataBuffer()).getData();
            int dst=0;
            for(int row:rows)for(int x:columns){
                int rgb=rgba.get(row+x)>>>8;
                if(filter==1){
                    int gray=((rgb>>>16)*3+((rgb>>>8)&255)*6+(rgb&255))/10;
                    rgb=gray*0x010101;
                }else if(filter==2){
                    rgb=(Math.min(255,(rgb>>>16)+22)<<16)|(rgb&0xff00)|(rgb&255)*4/5;
                }
                pixels[dst++]=0xff000000|rgb;
            }
            return result;
        }
    }

    /** Called once after world post-processing, before any GUI draw. A busy reader returns false. */
    boolean read(Minecraft mc,int zoom,int filter,int scale,CallCapture.Target call,BiConsumer<BufferedImage,Boolean> receiver){
        RenderTarget target;
        GpuTexture source;
        try{
            target=mc.getMainRenderTarget();
            source=target==null?null:target.getColorTexture();
        }catch(RuntimeException|LinkageError ex){receiver.accept(null,false);return true;}
        if(source!=lastSource){lastSource=source;useVanilla=false;sourceGeneration++;}
        // The Minecraft screenshot fallback also assumes a readable RGBA8 resolved target.
        if(source==null||source.isClosed()||source.getFormat()!=TextureFormat.RGBA8||
            (source.usage()&GpuTexture.USAGE_COPY_SRC)==0){
            receiver.accept(null,false);return true;
        }
        Request job=reserveResult(receiver);
        if(job==null)return false;
        try{
            if(!useVanilla&&job.submit(mc,target,zoom,filter,scale,call))return true;
            Screenshot.takeScreenshot(target,img->onRender(mc,()->job.vanilla(img,zoom,filter,scale,call)));
        }catch(RuntimeException|LinkageError ex){
            job.finish(null);
        }
        return true;
    }
    private static void onRender(Minecraft mc,Runnable action){
        if(RenderSystem.isOnRenderThread())action.run();
        else mc.execute(action);
    }
    /** Non-reserving capacity probe; call only from the render/client thread. */
    boolean canRead(){return slots[0].active==null||slots[1].active==null;}

    Request reserve(Consumer<BufferedImage> receiver){
        return reserveResult((image,retry)->receiver.accept(image));
    }
    private Request reserveResult(BiConsumer<BufferedImage,Boolean> receiver){
        Slot slot=slots[0].active==null?slots[0]:slots[1];
        if(slot.active!=null)return null;
        slot.active=new Request(slot,receiver);
        return slot.active;
    }
    final class Request {
        private final Slot slot;
        private final BiConsumer<BufferedImage,Boolean> receiver;
        private final long sourceAtSubmit;
        private boolean gpu,retry,opaqueCall;

        private Request(Slot slot,BiConsumer<BufferedImage,Boolean> receiver){
            this.slot=slot;this.receiver=receiver;sourceAtSubmit=sourceGeneration;
        }
        private boolean currentSource(){return sourceAtSubmit==sourceGeneration;}

        private boolean submit(Minecraft mc,RenderTarget target,int zoom,int filter,int scale,CallCapture.Target call){
            try{
                var texture=target.getColorTexture();
                if(texture==null||texture.getFormat()!=TextureFormat.RGBA8)return false;
                Region region=samplingPlan(texture.getWidth(0),texture.getHeight(0),zoom,scale,call);
                GpuDevice device=RenderSystem.getDevice();
                slot.allocate(device,region.bytes());
                gpu=true;opaqueCall=call!=null;
                device.createCommandEncoder().copyTextureToBuffer(texture,slot.buffer,0L,
                    ()->onRender(mc,()->mapped(region,filter)),0,region.x,region.y,region.width,region.height);
                return true;
            }catch(RuntimeException|LinkageError ex){
                if(slot.active!=this)return true;
                gpu=false;
                if(currentSource())useVanilla=true;
                slot.retireSubmission();
                return false;
            }
        }
        private void mapped(Region region,int filter){
            if(slot.active!=this||!gpu)return;
            if(slot.retire){finish(null);return;}
            // A resize or target swap may complete an old GPU read after a new one started.
            // Its fence has now signalled; don't map the obsolete image or poison the new
            // target's fallback state. Retry on a later world pass, not after HUD draw.
            if(!currentSource()){retry=true;slot.retire=true;finish(null);return;}
            BufferedImage image=null;
            try(var view=slot.device.createCommandEncoder().mapBuffer(slot.buffer.slice(0,region.bytes()),true,false)){
                image=region.decode(view.data(),filter,opaqueCall);
            }catch(RuntimeException|LinkageError ex){
                // A later readback here might include the HUD. Retry only on the next world pass.
                if(currentSource())useVanilla=true;
                retry=true;
                slot.retire=true;
                image=null;
            }
            finish(image);
        }
        private void vanilla(NativeImage image,int zoom,int filter,int scale,CallCapture.Target call){
            BufferedImage result=null;
            try(image){
                if(slot.active==this&&!slot.retire){
                    if(!currentSource()){retry=true;slot.retire=true;}
                    else if(image!=null)result=PocketClient.crop(image,zoom,filter,scale,call);
                }
            }catch(RuntimeException|LinkageError ex){result=null;}
            finish(result);
        }
        void finish(BufferedImage result){
            if(slot.active!=this)return;
            slot.active=null;
            if(slot.retire){
                slot.retire=false;
                slot.dispose();
                result=null;
            }
            receiver.accept(result,retry);
        }
    }

    /** Idle buffers can be dropped immediately. In-flight requests retire when their fences signal. */
    @Override public void close(){
        plan=null;
        useVanilla=false;lastSource=null;sourceGeneration++;
        for(Slot slot:slots){
            if(slot.active!=null)slot.retire=true;
            else slot.dispose();
        }
    }
}
