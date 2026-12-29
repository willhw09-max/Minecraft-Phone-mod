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
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;

/** Two asynchronous transfers from the world target. All slot state lives on the render thread. */
final class FrameReader implements AutoCloseable {
    private final Slot[] slots={new Slot(),new Slot()};
    private boolean useVanilla;
    private GpuTexture lastSource;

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
    private int width,height,lens,density;
    Region samplingPlan(int w,int h,int zoom,int scale){
        if(plan==null||w!=width||h!=height||lens!=zoom||density!=scale){
            plan=Region.plan(w,h,zoom,scale);
            width=w;height=h;lens=zoom;density=scale;
        }
        return plan;
    }

    /** The view covers the exact crop rounded out to texels. Input rows start at the bottom. */
    record Region(int x,int y,int width,int height,int[] columns,int[] rows){
        static Region plan(int w,int h,int zoom,int scale){
            if(w<=0||h<=0||zoom<1||zoom>3||scale<1||scale>2)throw new IllegalArgumentException();
            int outW=360*scale,outH=480*scale;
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
        BufferedImage decode(ByteBuffer src,int filter){
            if(src.remaining()<bytes())throw new IllegalArgumentException("Short camera transfer");
            var rgba=src.slice().order(ByteOrder.BIG_ENDIAN).asIntBuffer();
            BufferedImage result=Display.canvas(columns.length,rows.length);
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
    boolean read(Minecraft mc,int zoom,int filter,int scale,Consumer<BufferedImage> receiver){
        RenderTarget target;
        GpuTexture source;
        try{
            target=mc.getMainRenderTarget();
            source=target==null?null:target.getColorTexture();
        }catch(RuntimeException|LinkageError ex){receiver.accept(null);return true;}
        if(source!=lastSource){lastSource=source;useVanilla=false;}
        // The Minecraft screenshot fallback also assumes a readable RGBA8 resolved target.
        if(source==null||source.isClosed()||source.getFormat()!=TextureFormat.RGBA8||
            (source.usage()&GpuTexture.USAGE_COPY_SRC)==0){
            receiver.accept(null);return true;
        }
        Request job=reserve(receiver);
        if(job==null)return false;
        try{
            if(!useVanilla&&job.submit(mc,target,zoom,filter,scale))return true;
            Screenshot.takeScreenshot(target,img->onRender(mc,()->job.vanilla(img,zoom,filter,scale)));
        }catch(RuntimeException|LinkageError ex){
            job.finish(null);
        }
        return true;
    }
    private static void onRender(Minecraft mc,Runnable action){
        if(RenderSystem.isOnRenderThread())action.run();
        else mc.execute(action);
    }
    Request reserve(Consumer<BufferedImage> receiver){
        Slot slot=slots[0].active==null?slots[0]:slots[1];
        if(slot.active!=null)return null;
        slot.active=new Request(slot,receiver);
        return slot.active;
    }
    final class Request {
        private final Slot slot;
        private final Consumer<BufferedImage> receiver;
        private boolean gpu;

        private Request(Slot slot,Consumer<BufferedImage> receiver){
            this.slot=slot;this.receiver=receiver;
        }
        private boolean submit(Minecraft mc,RenderTarget target,int zoom,int filter,int scale){
            try{
                var texture=target.getColorTexture();
                if(texture==null||texture.getFormat()!=TextureFormat.RGBA8)return false;
                Region region=samplingPlan(texture.getWidth(0),texture.getHeight(0),zoom,scale);
                GpuDevice device=RenderSystem.getDevice();
                slot.allocate(device,region.bytes());
                gpu=true;
                device.createCommandEncoder().copyTextureToBuffer(texture,slot.buffer,0L,
                    ()->onRender(mc,()->mapped(region,filter)),0,region.x,region.y,region.width,region.height);
                return true;
            }catch(RuntimeException|LinkageError ex){
                if(slot.active!=this)return true;
                gpu=false;
                useVanilla=true;
                slot.retireSubmission();
                return false;
            }
        }
        private void mapped(Region region,int filter){
            if(slot.active!=this||!gpu)return;
            if(slot.retire){finish(null);return;}
            BufferedImage image=null;
            try(var view=slot.device.createCommandEncoder().mapBuffer(slot.buffer.slice(0,region.bytes()),true,false)){
                image=region.decode(view.data(),filter);
            }catch(RuntimeException|LinkageError ex){
                // A later readback here might include the HUD. Retry only on the next world pass.
                useVanilla=true;
                slot.retire=true;
                image=null;
            }
            finish(image);
        }
        private void vanilla(NativeImage image,int zoom,int filter,int scale){
            BufferedImage result=null;
            try(image){
                if(slot.active==this&&!slot.retire&&image!=null)
                    result=PocketClient.crop(image,zoom,filter,scale);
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
            receiver.accept(result);
        }
    }

    /** Idle buffers can be dropped immediately. In-flight requests retire when their fences signal. */
    @Override public void close(){
        plan=null;
        useVanilla=false;lastSource=null;
        for(Slot slot:slots){
            if(slot.active!=null)slot.retire=true;
            else slot.dispose();
        }
    }
}
