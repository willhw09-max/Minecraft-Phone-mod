package dev.pocket;

import java.awt.*;
import java.awt.image.BufferedImage;
import java.io.*;
import javax.imageio.*;
import javax.imageio.plugins.jpeg.JPEGImageWriteParam;
import javax.imageio.stream.MemoryCacheImageOutputStream;

/** The larger image fits inside the existing encrypted frame envelope. Only the encoder
 * thread allocates scaled images and JPEG buffers. Lower tiers buy time for voice. */
final class CallVideo {
    static final String CAPABILITY="video1080v1";
    static final int MAX_BYTES=40_960,MAX_LONG=1920,MAX_SHORT=1080;
    private static final int[] EDGE={MAX_LONG,1280,960,640,480,384,288};
    static final int LAST=EDGE.length-1;
    private CallVideo(){}
    static int edge(int step){return EDGE[Math.clamp(step,0,LAST)];}
    static int fps(int step){return step<3?24:step<5?18:12;}
    static int budget(int step){return step<5?MAX_BYTES:step==5?28_672:16_384;}
    static boolean fits(int width,int height){
        return width>0&&height>0&&Math.max(width,height)<=MAX_LONG&&Math.min(width,height)<=MAX_SHORT;
    }

    record Encoded(byte[] bytes,int step) {}

    /** One replacement slot upstream means a very detailed frame must not monopolize the
     * encoder. Estimate the next tier from the measured size, then keep the result for
     * following frames. A small overshoot gets one quality adjustment at native size. */
    static Encoded encode(BufferedImage image,int start)throws IOException{
        int w=image.getWidth(),h=image.getHeight();
        int step=Math.clamp(start,0,LAST);
        int budget=budget(step);
        for(int attempt=0;attempt<4;attempt++){
            int max=edge(step);
            double ratio=Math.min(1d,Math.min(max/(double)Math.max(w,h),MAX_SHORT/(double)Math.min(w,h)));
            int width=Math.max(1,(int)Math.round(w*ratio)),height=Math.max(1,(int)Math.round(h*ratio));
            BufferedImage rgb=image;
            if(width!=w||height!=h||image.getType()!=BufferedImage.TYPE_INT_RGB){
                rgb=new BufferedImage(width,height,BufferedImage.TYPE_INT_RGB);
                Graphics2D g=rgb.createGraphics();
                try{
                    g.setRenderingHint(RenderingHints.KEY_INTERPOLATION,RenderingHints.VALUE_INTERPOLATION_BILINEAR);
                    g.drawImage(image,0,0,width,height,null);
                }finally{g.dispose();}
            }
            float quality=switch(attempt){case 0->.61f;case 1->.43f;case 2->.32f;default->.20f;};
            byte[] bytes=jpeg(rgb,quality);
            if(bytes.length<=budget)return new Encoded(bytes,step);
            if(attempt==0&&bytes.length<=budget*5/4)continue;
            // Skip tiers that would be far over budget, even at a lower quality.
            int estimate=(int)(Math.max(width,height)*Math.sqrt((double)budget/bytes.length)*1.12);
            if(attempt>=2)step=LAST;
            else if(step<LAST){
                do{step++;}while(step<LAST&&edge(step)>estimate);
            }
        }
        throw new IOException("Video frame exceeds budget");
    }
    private static byte[] jpeg(BufferedImage rgb,float quality)throws IOException{
        var codecs=ImageIO.getImageWritersByFormatName("JPEG");
        if(!codecs.hasNext())throw new IOException("No JPEG writer");
        ImageWriter writer=codecs.next();
        var buffer=new ByteArrayOutputStream(MAX_BYTES);
        try(var output=new MemoryCacheImageOutputStream(buffer)){
            var param=(JPEGImageWriteParam)writer.getDefaultWriteParam();
            param.setCompressionMode(ImageWriteParam.MODE_EXPLICIT);
            param.setCompressionQuality(quality);
            // Flat world backgrounds otherwise spend much of the budget on empty blocks.
            param.setOptimizeHuffmanTables(true);
            writer.setOutput(output);
            writer.write(null,new IIOImage(rgb,null,null),param);
        }finally{writer.dispose();}
        return buffer.toByteArray();
    }
}
