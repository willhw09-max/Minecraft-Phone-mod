package dev.pocket;

import java.awt.image.*;
import java.nio.*;
import java.util.function.Consumer;
import net.minecraft.client.Minecraft;
import org.lwjgl.opengl.*;
import org.lwjgl.system.MemoryUtil;

final class FrameReader implements AutoCloseable {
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

    private final Request[] active=new Request[2];
    Request reserve(Consumer<BufferedImage> receiver){
        for(int i=0;i<active.length;i++)if(active[i]==null)return active[i]=new Request(i,receiver);
        return null;
    }
    final class Request {
        final int slot;
        final Consumer<BufferedImage> receiver;
        boolean cancelled;
        Request(int index,Consumer<BufferedImage> onFinish){slot=index;receiver=onFinish;}
        void finish(BufferedImage image){
            if(active[slot]!=this)return;
            active[slot]=null;
            receiver.accept(cancelled?null:image);
        }
    }
    private ByteBuffer buffer;
    boolean read(Minecraft mc,int zoom,int filter,int scale,Consumer<BufferedImage> receiver){
        Request job=reserve(receiver);
        if(job==null)return false;
        BufferedImage image=null;
        try{
            var src=mc.getMainRenderTarget();
            Region region=samplingPlan(src.width,src.height,zoom,scale);
            if(buffer==null||buffer.capacity()<region.bytes()){
                if(buffer!=null)MemoryUtil.memFree(buffer);
                buffer=null;buffer=MemoryUtil.memAlloc(region.bytes());
            }
            int old=GL11.glGetInteger(GL30.GL_READ_FRAMEBUFFER_BINDING);
            int alignment=GL11.glGetInteger(GL11.GL_PACK_ALIGNMENT);
            int row=GL11.glGetInteger(GL11.GL_PACK_ROW_LENGTH);
            int binding=GL11.glGetInteger(GL21.GL_PIXEL_PACK_BUFFER_BINDING);
            try{
                GL30.glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER,src.frameBufferId);
                GL15.glBindBuffer(GL21.GL_PIXEL_PACK_BUFFER,0);
                GL11.glPixelStorei(GL11.GL_PACK_ALIGNMENT,1);GL11.glPixelStorei(GL11.GL_PACK_ROW_LENGTH,0);
                buffer.clear();
                GL11.glReadPixels(region.x,region.y,region.width,region.height,GL11.GL_RGBA,GL11.GL_UNSIGNED_BYTE,buffer);
                image=region.decode(buffer,filter);
            }finally{
                GL11.glPixelStorei(GL11.GL_PACK_ROW_LENGTH,row);GL11.glPixelStorei(GL11.GL_PACK_ALIGNMENT,alignment);
                GL15.glBindBuffer(GL21.GL_PIXEL_PACK_BUFFER,binding);
                GL30.glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER,old);
            }
        }catch(RuntimeException|LinkageError ignored){}
        job.finish(image);return true;
    }
    @Override public void close(){
        for(Request job:active)if(job!=null)job.cancelled=true;
        if(buffer!=null)MemoryUtil.memFree(buffer);
        buffer=null;
    }
}
