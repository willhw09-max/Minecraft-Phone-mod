package dev.pocket;

import java.awt.*;
import java.io.*;
import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.util.concurrent.ConcurrentHashMap;

/** Local artwork with Google Noto PNG fallback. Unicode stays intact in messages and on the wire. */
final class EmojiArt {
    static final String PICKS="😀😂🤣😊😍🥳😎🤩😅😭🤯😴😳😡😤🤔👍👎👏🙏💪🤝👀👋❤💙🔥💥⭐✨🎉🎯🏆⛏🎮📸💎🍎🌍🌙";
    static final int[] CODES=PICKS.codePoints().toArray();
    private static final ConcurrentHashMap<Integer,BufferedImage> icons=new ConcurrentHashMap<>();
    static boolean supports(int cp){return cp>=0x2400 && (cp<0xd800||cp>0xdfff) && PICKS.indexOf(cp)>=0;}
    static final String[] BLOCKS="grassgg ore_hype dirt_lol slime_love lava_rage frostcry voidsus sandwow mossnap snowpanic logbruh goldflex shroomoof melonwink brickbonk gemheart hp_half lootbox minewin starxp regen boom rip shield clutch".split(" ");
    static final String[] PIXELS="heart skull sob joy holding_back_tears pleading_face heart_eyes smiling_face_with_hearts slight_smile grin sunglasses smirk neutral_face rolling_eyes thinking flushed cry pensive rage face_with_symbols_over_mouth open_mouth scream melting_face dizzy_face wink stuck_out_tongue_winking_eye sweat_smile rofl nerd partying_face sleeping exploding_head innocent smiling_imp clown ghost cold_face hot_face kissing_heart shushing_face broken_heart orange_heart yellow_heart green_heart blue_heart purple_heart pink_heart black_heart thumbsup thumbsdown wave pray eyes fire sparkles 100 white_check_mark x warning speech_balloon tada gift crown zap".split(" ");
    static final java.util.Map<String,Integer> tags=new java.util.HashMap<>();
    static {
        for(int i=0;i<BLOCKS.length+PIXELS.length;i++)tags.put(name(i),i);
    }
    static String name(int i){return i<BLOCKS.length?BLOCKS[i]:PIXELS[i-BLOCKS.length];}
    private static final int BASE=0x110000;
    static String tag(int i){return ":"+name(i)+":";}
    static int block(String s,int start){
        if(start>=s.length()||s.charAt(start)!=':')return -1;
        for(int j=start+1;j<s.length()&&j<=start+29;j++){
            char c=s.charAt(j);
            if(c==':'){
                return tags.getOrDefault(s.substring(start+1,j),-1);
            }
            if(c!='_'&&(c<'a'||c>'z')&&(c<'0'||c>'9'))break;
        }
        return -1;
    }
    static int next(String s,int i){
        int pack=block(s,i);
        if(pack>=0)return i+name(pack).length()+2;
        int cp=s.codePointAt(i);
        i+=Character.charCount(cp);
        return i<s.length()&&s.charAt(i)=='\ufe0f'&&supports(cp)?i+1:i;
    }
    static int previous(String s,int end){
        if(s.charAt(end-1)==':'){
            int start=s.lastIndexOf(':',end-2);
            if(start>=0&&block(s,start)>=0)return start;
        }
        int i=s.offsetByCodePoints(end,-1);
        return i>0&&s.charAt(i)=='\ufe0f'&&supports(s.codePointBefore(i))?s.offsetByCodePoints(i,-1):i;
    }
    static int sizeIfShort(String s){
        int n=0;
        for(int i=0;i<s.length();i=next(s,i))
            if(++n>3||!supports(s.codePointAt(i))&&block(s,i)<0)return 16;
        return n==0?16:36;
    }

    // Both measurement and painting must advance by the same amount.
    static int layout(Graphics2D g,String text,int left,int center,boolean paint){
        var fm=g.getFontMetrics();
        int x=left,start=0,baseline=center+(fm.getAscent()-fm.getDescent())/2;
        int span=g.getFont().getSize()+4;
        for(int i=0;i<text.length();){
            int pack=block(text,i),cp=pack<0?text.codePointAt(i):BASE+pack;
            if(pack<0&&!supports(cp)){i+=Character.charCount(cp);continue;}
            if(start<i){
                String run=text.substring(start,i);
                if(paint)g.drawString(run,x,baseline);
                x+=fm.stringWidth(run);
            }
            if(paint)draw(g,cp,x+span/2,center,span);
            x+=span;
            start=i=next(text,i);
        }
        if(start<text.length()){
            String run=text.substring(start);
            if(paint)g.drawString(run,x,baseline);
            x+=fm.stringWidth(run);
        }
        return x-left;
    }
    static void drawBlock(Graphics2D g,int i,int x,int y,int size){draw(g,BASE+i,x,y,size);}
    private static final class Atlases {
        static final BufferedImage small=read(16),medium=read(32),large=read(64);
        static BufferedImage read(int n){
            try(var in=EmojiArt.class.getResourceAsStream("/assets/pocket/pixels/"+n+".png")){
                if(in!=null)return ImageIO.read(in);
            }catch(IOException ignored){}
            return Display.canvas(n*8,n*8);
        }
    }
    static void pixel(Graphics2D g,int index,int x,int y,int size){
        var sheet=size<=20?Atlases.small:size<=40?Atlases.medium:Atlases.large;
        int n=sheet.getWidth()/8,sx=index%8*n,sy=index/8*n,dx=x-size/2,dy=y-size/2;
        Graphics2D q=(Graphics2D)g.create();
        q.setRenderingHint(RenderingHints.KEY_INTERPOLATION,RenderingHints.VALUE_INTERPOLATION_NEAREST_NEIGHBOR);
        q.drawImage(sheet,dx,dy,dx+size,dy+size,sx,sy,sx+n,sy+n,null);q.dispose();
    }
    static void draw(Graphics2D g,int cp,int x,int y,int size){
        if(cp>=BASE+BLOCKS.length){pixel(g,cp-BASE-BLOCKS.length,x,y,size);return;}
        var b=local.get(cp);
        if(b==null)b=icons.computeIfAbsent(cp,EmojiArt::noto);
        Graphics2D q=(Graphics2D)g.create();
        q.setRenderingHint(RenderingHints.KEY_INTERPOLATION,cp>=BASE?RenderingHints.VALUE_INTERPOLATION_NEAREST_NEIGHBOR:RenderingHints.VALUE_INTERPOLATION_BILINEAR);
        q.drawImage(b,x-size/2,y-size/2,size,size,null);
        q.dispose();
    }

    private static volatile java.util.Map<Integer,BufferedImage> local=java.util.Map.of();
    static void load(java.nio.file.Path dir){local=LocalEmoji.load(dir);}
    static BufferedImage noto(int cp){
        String file=cp>=BASE?"/assets/pocket/emotes/"+BLOCKS[cp-BASE]+".png":"/assets/pocket/emoji/emoji_u"+Integer.toHexString(cp)+".png";
        try(var in=EmojiArt.class.getResourceAsStream(file)){
            if(in!=null)return Display.resized(ImageIO.read(in),128,128);
        }catch(IOException ignored){}
        return Display.canvas(128,128);
    }
}
