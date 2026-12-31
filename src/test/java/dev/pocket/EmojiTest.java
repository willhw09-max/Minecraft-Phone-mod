package dev.pocket;

import java.nio.file.*;
import java.util.*;

public class EmojiTest {
    static void check(boolean ok,String message){if(!ok)throw new AssertionError(message);}
    static void draw(Phone p){p.noteUntil=p.transition=p.wake=0;p.render();}
    public static void main(String[] args)throws Exception{
        Set<Integer> unique=new HashSet<>();
        for(int cp:EmojiArt.CODES){
            var image=Display.canvas(40,40);
            var g=image.createGraphics();EmojiArt.draw(g,cp,20,20,40);g.dispose();
            int[] pixels=image.getRGB(0,0,40,40,null,0,40);
            check(Arrays.stream(pixels).anyMatch(v->(v>>>24)>150&&(v&255)!=((v>>>16)&255)),"missing color "+cp);
            check(unique.add(Arrays.hashCode(pixels)),"duplicate emoji "+cp);
        }
        check(unique.size()==40,"incomplete picker");
        try(Phone p=new Phone(Files.createTempDirectory(Path.of("build"),"emoji-"),"Alex")){
            p.home();p.thread("Taylor");p.type("Hi ");draw(p);
            for(int i=0;i<EmojiArt.CODES.length;i++){
                p.click(257,587,0);draw(p);
                check(p.page.equals("Emoji"),"open picker "+i);
                p.click(45+i%5*67,158+i/5*58,0);draw(p);
                check(p.page.equals("Thread")&&p.get("chat.Taylor").equals("Hi "+Character.toString(EmojiArt.CODES[i])),"insert "+i);
                p.key(259,false,"");check(p.get(p.input).equals("Hi "),"delete "+i);
            }
            p.click(257,587,0);draw(p);p.click(250,102,0);draw(p);
            for(int i=0;i<25;i++){
                String tag=EmojiArt.tag(i);
                if(i>0){p.click(257,587,0);draw(p);}
                p.click(46+i%5*67,165+i/5*90,0);draw(p);
                check(p.page.equals("Thread")&&p.get(p.input).equals("Hi "+tag),"block "+i);
                check(p.width(tag,16)==20&&EmojiArt.sizeIfShort(tag+tag)==36,"size "+i);
                p.key(259,false,"");check(p.get(p.input).equals("Hi "),"remove "+i);
                var out=Display.canvas(40,40);var g=out.createGraphics();EmojiArt.drawBlock(g,i,20,20,40);g.dispose();
                check(out.getRGB(20,20)!=0&&unique.add(Arrays.hashCode(out.getRGB(0,0,40,40,null,0,40))),"art "+i);
                draw(p);
            }
            p.click(257,587,0);draw(p);p.click(174,102,0);draw(p);
            for(int i=0;i<64;i++){
                String tag=EmojiArt.tag(i+25);
                if(i>0){p.click(257,587,0);draw(p);}
                p.click(33+i%8*42,161+i/8*54,0);draw(p);
                check(p.page.equals("Thread")&&p.get(p.input).equals("Hi "+tag),"pixel "+i);
                check(p.width(tag,16)==20&&EmojiArt.sizeIfShort(tag+tag)==36,"pixel width "+i);
                p.key(259,false,"");check(p.get(p.input).equals("Hi "),"pixel delete "+i);
                for(int size:new int[]{16,32,64}){
                    var out=Display.canvas(size,size);var g=out.createGraphics();
                    EmojiArt.pixel(g,i,size/2,size/2,size);g.dispose();
                    int[] rgba=out.getRGB(0,0,size,size,null,0,size);
                    check(Arrays.stream(rgba).anyMatch(c->c!=0),"empty artwork "+i);
                    if(size==64)check(unique.add(Arrays.hashCode(rgba)),"duplicate pixel emoji "+i);
                }
                draw(p);
            }
            check(EmojiArt.sizeIfShort(":100::grassgg:😀")==36,"mixed tokens");
            p.type("❤️");p.key(259,false,"");check(p.get(p.input).equals("Hi "),"variation selector");
            check(p.width("Hi ❤️😀",16)==p.width("Hi ",16)+40,"emoji width");
            check(EmojiArt.sizeIfShort("😀❤️")==36&&EmojiArt.sizeIfShort("a😀")==16,"short message sizing");
        }
        System.out.println("All 40 classic, 25 block and 64 Pocket Pixels emoji passed picker, typing and layout tests.");
    }
}
