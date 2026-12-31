package dev.pocket;

import java.awt.image.*;
import java.nio.*;
import java.util.function.Consumer;
import java.util.function.BiConsumer;
import net.minecraft.client.Minecraft;
import org.lwjgl.opengl.*;
import org.lwjgl.system.MemoryUtil;

final class FrameReader implements AutoCloseable {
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

    private final Request[] active=new Request[2];
    private long sourceGeneration;
    private Object lastSource;
    private int lastBuffer,lastTexture;
    Request reserve(Consumer<BufferedImage> receiver){
        return reserveResult((image,retry)->receiver.accept(image));
    }
    private Request reserveResult(BiConsumer<BufferedImage,Boolean> receiver){
        for(int i=0;i<active.length;i++)if(active[i]==null)return active[i]=new Request(i,receiver);
        return null;
    }
    final class Request {
        final int slot;
        final BiConsumer<BufferedImage,Boolean> receiver;
        final long generation=sourceGeneration;
        boolean cancelled,gpu,opaqueCall;
        Request(int index,BiConsumer<BufferedImage,Boolean> onFinish){slot=index;receiver=onFinish;}
        private void mapped(Region region,int filter){
            if(active[slot]!=this)return;
            if(cancelled||gpu&&generation!=sourceGeneration){finish(null);return;}
            finish(region.decode(buffer,filter,opaqueCall));
        }
        void finish(BufferedImage image){
            if(active[slot]!=this)return;
            active[slot]=null;
            boolean retry=gpu&&!cancelled&&generation!=sourceGeneration;
            receiver.accept(cancelled||retry?null:image,retry);
        }
    }
    private ByteBuffer buffer;
    boolean canRead(){return active[0]==null||active[1]==null;}
    boolean read(Minecraft mc,int zoom,int filter,int scale,CallCapture.Target call,java.util.function.BiConsumer<BufferedImage,Boolean> receiver){
        var src=mc.getMainRenderTarget();
        if(lastSource!=src||lastBuffer!=src.frameBufferId||lastTexture!=src.getColorTextureId()){
            sourceGeneration++;lastSource=src;lastBuffer=src.frameBufferId;lastTexture=src.getColorTextureId();
        }
        Request job=reserveResult(receiver);
        if(job==null)return false;
        job.gpu=true;job.opaqueCall=call!=null;
        Region region;
        try{
            region=samplingPlan(src.width,src.height,zoom,scale,call);
            if(buffer==null||buffer.capacity()<region.bytes()){
                if(buffer!=null)MemoryUtil.memFree(buffer);
                buffer=null;buffer=MemoryUtil.memAlloc(region.bytes());
            }
            int old=GL11.glGetInteger(GL30.GL_READ_FRAMEBUFFER_BINDING);
            int alignment=GL11.glGetInteger(GL11.GL_PACK_ALIGNMENT);
            int row=GL11.glGetInteger(GL11.GL_PACK_ROW_LENGTH);
            int skipX=GL11.glGetInteger(GL11.GL_PACK_SKIP_PIXELS),skipY=GL11.glGetInteger(GL11.GL_PACK_SKIP_ROWS);
            int binding=GL11.glGetInteger(GL21.GL_PIXEL_PACK_BUFFER_BINDING);
            try{
                GL30.glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER,src.frameBufferId);
                GL15.glBindBuffer(GL21.GL_PIXEL_PACK_BUFFER,0);
                GL11.glPixelStorei(GL11.GL_PACK_ALIGNMENT,1);GL11.glPixelStorei(GL11.GL_PACK_ROW_LENGTH,0);
                GL11.glPixelStorei(GL11.GL_PACK_SKIP_PIXELS,0);GL11.glPixelStorei(GL11.GL_PACK_SKIP_ROWS,0);
                if(GL30.glCheckFramebufferStatus(GL30.GL_READ_FRAMEBUFFER)!=GL30.GL_FRAMEBUFFER_COMPLETE||
                   GL11.glGetInteger(GL11.GL_READ_BUFFER)!=GL30.GL_COLOR_ATTACHMENT0)
                    throw new IllegalStateException("Camera target unavailable");
                buffer.clear();
                MemoryUtil.memSet(buffer,0);
                GL11.glReadPixels(region.x,region.y,region.width,region.height,GL11.GL_RGBA,GL11.GL_UNSIGNED_BYTE,buffer);
            }finally{
                GL11.glPixelStorei(GL11.GL_PACK_SKIP_PIXELS,skipX);GL11.glPixelStorei(GL11.GL_PACK_SKIP_ROWS,skipY);
                GL11.glPixelStorei(GL11.GL_PACK_ROW_LENGTH,row);GL11.glPixelStorei(GL11.GL_PACK_ALIGNMENT,alignment);
                GL15.glBindBuffer(GL21.GL_PIXEL_PACK_BUFFER,binding);
                GL30.glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER,old);
            }
        }catch(RuntimeException|LinkageError|OutOfMemoryError unavailable){job.finish(null);return true;}
        if(src!=mc.getMainRenderTarget()||lastBuffer!=src.frameBufferId||lastTexture!=src.getColorTextureId())sourceGeneration++;
        job.mapped(region,filter);
        return true;
    }
    @Override public void close(){
        lastSource=null;sourceGeneration++;
        for(Request job:active)if(job!=null)job.cancelled=true;
        if(buffer!=null)MemoryUtil.memFree(buffer);
        buffer=null;
    }
}
