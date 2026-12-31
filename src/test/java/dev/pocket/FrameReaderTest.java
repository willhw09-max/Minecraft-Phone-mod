package dev.pocket;

import java.awt.image.BufferedImage;
import java.awt.image.DataBufferInt;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayList;

/** Synthetic RGBA rows. Does not initialize a game, camera or GPU device. */
public final class FrameReaderTest {
    private static int checked;
    private static void require(boolean ok,String message){
        if(!ok)throw new AssertionError(message);
    }
    private static int pattern(int x,int y){
        return (x*0x73e119+y*0xb53c81)&0xffffff;
    }
    private static int expected(int x,int y,int filter){
        int rgb=pattern(x,y),r=rgb>>16,g=rgb>>8&255,b=rgb&255;
        if(filter==1)r=g=b=(r*3+g*6+b)/10;
        if(filter==2){r=Math.min(255,r+22);b=b*4/5;}
        return 0xff000000|(r<<16)|(g<<8)|b;
    }
    private static void compare(int w,int h,int zoom,int scale){
        var crop=FrameReader.Region.plan(w,h,zoom,scale);
        int width=360*scale,height=480*scale;
        require(crop.x()>=0&&crop.y()>=0&&crop.width()+2*crop.x()==w&&crop.height()+2*crop.y()==h,"center");
        if(w==1920&&h==1080&&zoom==1)
            require(crop.x()==555&&crop.width()==810&&crop.height()==1080,"1080p transfer bounds");
        int offset=11;
        ByteBuffer buffer=ByteBuffer.allocateDirect(crop.bytes()+offset).order(ByteOrder.LITTLE_ENDIAN);
        buffer.position(offset);
        for(int sy=0;sy<crop.height();sy++){
            int top=h-1-(sy+crop.y());
            for(int sx=0;sx<crop.width();sx++){
                int rgb=pattern(sx+crop.x(),top);
                buffer.put((byte)(rgb>>>16)).put((byte)(rgb>>>8)).put((byte)rgb).put((byte)(sx+sy));
            }
        }
        buffer.flip().position(offset);
        double step=Math.min((double)w/width,(double)h/height)/zoom;
        for(int filter=0;filter<3;filter++){
            var image=crop.decode(buffer,filter);
            require(image.getWidth()==width&&image.getHeight()==height,"resolution");
            require(buffer.position()==offset&&buffer.order()==ByteOrder.LITTLE_ENDIAN,"changed buffer");
            int[] actual=((DataBufferInt)image.getRaster().getDataBuffer()).getData();
            // Reference mirrors PocketClient.crop applied after a full, vertically flipped read.
            for(int y=0;y<height;y++){
                int top=(int)(h*.5+(y+.5-height*.5)*step);
                for(int x=0;x<width;x++){
                    int col=(int)(w*.5+(x+.5-width*.5)*step);
                    if(actual[y*width+x]!=expected(col,top,filter))
                        throw new AssertionError("Mismatch at "+x+","+y+" in "+w+"x"+h+" zoom "+zoom);
                }
            }
            int saved=actual[0];
            int index=offset+4*(crop.rows()[0]+crop.columns()[0]);
            byte before=buffer.get(index);
            buffer.put(index,(byte)~before);
            require(actual[0]==saved,"Output aliased a mapped buffer");
            buffer.put(index,before);
            checked++;
        }
        buffer.limit(buffer.limit()-1);
        try{crop.decode(buffer,0);throw new AssertionError("Short read accepted");}
        catch(IllegalArgumentException expected){}
    }
    private static void slots(){
        FrameReader reader=new FrameReader();
        var received=new ArrayList<BufferedImage>();
        var sample=new BufferedImage(1,1,BufferedImage.TYPE_INT_ARGB);
        require(reader.canRead(),"new reader has capacity");
        var one=reader.reserve(received::add);
        require(reader.canRead(),"one occupied slot leaves capacity");
        var two=reader.reserve(received::add);
        require(one!=null&&two!=null&&reader.reserve(received::add)==null,"bounded transfers");
        require(!reader.canRead(),"two in-flight reads consume capacity");
        two.finish(sample);
        require(reader.canRead(),"completion restores capacity");
        var three=reader.reserve(received::add);
        two.finish(null);
        require(three!=null&&reader.reserve(received::add)==null,"stale callback");
        reader.close();
        require(reader.reserve(received::add)==null&&received.size()==1,"deferred close");
        require(!reader.canRead(),"close retires busy slots until callbacks arrive");
        one.finish(sample);
        require(reader.canRead(),"retired completion frees one slot");
        var four=reader.reserve(received::add);
        require(four!=null,"reuse while old request retires");
        three.finish(sample);
        four.finish(sample);
        require(reader.canRead(),"all callbacks complete, reader reusable");
        reader.close();
        reader.close();
        require(received.size()==4&&received.get(0)==sample&&received.get(1)==null&&
                received.get(2)==null&&received.get(3)==sample,"one completion per request");
    }
    /**
     * Simulate a target identity change while a GPU copy is waiting on its fence.
     * No texture/device exists: the old callback must exit before attempting to
     * map pixels, and request a fresh capture on the next world pass.
     */
    private static void sourceEpoch()throws Exception{
        var reader=new FrameReader();
        var reserve=FrameReader.class.getDeclaredMethod("reserveResult",java.util.function.BiConsumer.class);
        reserve.setAccessible(true);
        var epoch=FrameReader.class.getDeclaredField("sourceGeneration");
        epoch.setAccessible(true);
        var result=new ArrayList<BufferedImage>();
        var retries=new ArrayList<Boolean>();
        java.util.function.BiConsumer<BufferedImage,Boolean> receiver=(image,retry)->{
            result.add(image);retries.add(retry);
        };
        var old=(FrameReader.Request)reserve.invoke(reader,receiver);
        require(old!=null,"old GPU slot");
        var gpu=old.getClass().getDeclaredField("gpu");gpu.setAccessible(true);gpu.setBoolean(old,true);
        epoch.setLong(reader,epoch.getLong(reader)+1);
        var current=(FrameReader.Request)reserve.invoke(reader,receiver);
        require(current!=null&&!reader.canRead(),"old and new targets have separate slots");
        var mapped=old.getClass().getDeclaredMethod("mapped",FrameReader.Region.class,int.class);
        mapped.setAccessible(true);
        mapped.invoke(old,FrameReader.Region.plan(48,64,1,1),0);
        require(result.size()==1&&result.getFirst()==null&&retries.getFirst()&&reader.canRead(),
            "obsolete target returns retry without mapping stale pixels");
        var image=new BufferedImage(1,1,BufferedImage.TYPE_INT_ARGB);
        current.finish(image);
        mapped.invoke(old,FrameReader.Region.plan(48,64,1,1),0);
        require(result.size()==2&&result.getLast()==image&&!retries.getLast(),
            "late obsolete callback cannot retire the new source's slot");
        reader.close();
    }
    public static void main(String[] args)throws Exception{
        slots();sourceEpoch();
        for(int[] size:new int[][]{{1920,1080},{1281,721},{602,1031},{320,240},{1,1},{3840,2160}})
            for(int zoom=1;zoom<=3;zoom++)
                for(int scale=1;scale<=2;scale++)compare(size[0],size[1],zoom,scale);
        System.out.println("FrameReader PASS  "+checked+" synthetic captures matched the full-frame reference");
    }
}
