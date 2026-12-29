package dev.pocket;

import java.awt.image.BufferedImage;
import java.nio.file.*;
import java.util.List;
import javax.imageio.ImageIO;

public final class MapsTest {
    static int checks;
    static void check(boolean ok,String text){if(!ok)throw new AssertionError(text);checks++;}
    static void draw(Phone p){p.transition=p.wake=p.noticeStart=0;p.noteUntil=0;p.render();}
    static void tap(Phone p,int x,int y){draw(p);p.click(x,y,0);}
    static MapsUI.Snapshot terrain(String key,int step){
        BufferedImage map=new BufferedImage(48,48,BufferedImage.TYPE_INT_RGB);
        // Synthetic client terrain to verify actual map UI independently of a live server.
        for(int x=0;x<48;x++)for(int y=0;y<48;y++)map.setRGB(x,y,(x+y)%9==0?0x79a8da:((x>23&&y>15&&y<32)?0xbaa998:0x679e55+(x%3)*0x040400));
        return new MapsUI.Snapshot(key,"overworld",0.5,64,0.5,0,-24*step,-24*step,step,map,List.of(new MapsUI.Player("Alex",14,-12)));
    }
    public static void main(String[] args)throws Exception{
        MapsUI.Pin north=new MapsUI.Pin(0,64,-10);
        check(MapsUI.distance(.5,.5,north)==10,"horizontal distance");
        check(MapsUI.bearing(.5,.5,north)==0,"north bearing");
        check(MapsUI.cardinal(90).equals("E"),"east compass");
        check(MapsUI.heading(0)==180&&MapsUI.heading(-90)==90,"Minecraft yaw to compass");
        check(MapsUI.turn(350,10)==20&&MapsUI.turn(10,350)==-20,"wrap turn");
        check(MapsUI.block(0,-24,1)==-24&&MapsUI.pixel(0,-24,1)==166,"negative coordinate projection");
        var pin=new MapsUI.Pin(-33,64,4);
        check(MapsUI.decode(MapsUI.encode(List.of(pin,north))).equals(List.of(pin,north)),"save/load geometry");
        check(MapsUI.decode("safe;100000000,0,0;-33,64,4;-33,64,4").equals(List.of(pin)),"invalid and duplicate pin rejection");
        Path dir=Files.createTempDirectory("pocket-maps-test");
        try(Phone p=new Phone(dir,"Steve")){
            check(!p.installed("Maps"),"Maps app optional by default");
            p.home();p.open("App Store");tap(p,281,349);check(p.installed("Maps"),"GET Maps from store");tap(p,281,349);check(p.page.equals("Maps"),"OPEN Maps from store");p.maps.set(terrain("a",2));draw(p);
            tap(p,300,185);check(p.maps.destination!=null&&!p.maps.savedDestination,"tap exact map destination");
            MapsUI.Pin selected=p.maps.destination;
            tap(p,178,537);check(p.maps.pins.equals(List.of(selected))&&p.maps.savedDestination,"save destination");
            tap(p,65,537);check(p.maps.pins.size()==2&&p.maps.destination.equals(new MapsUI.Pin(0,64,0)),"save current location");
            tap(p,290,537);check(p.maps.destination.equals(selected),"browse pins");
            tap(p,180,579);check(p.maps.destination==null&&p.maps.pins.size()==2,"clear leaves saved pins");
            tap(p,290,537);check(p.maps.destination.equals(selected),"reselect saved destination");
            tap(p,178,537);check(p.maps.pins.size()==1,"remove only selected pin");
            int zoom=p.maps.zoom;tap(p,290,114);check(p.maps.zoom==zoom+1,"zoom out");
            p.maps.set(terrain("a",p.maps.step()));tap(p,327,114);check(p.maps.zoom==zoom,"zoom in");
            p.maps.set(terrain("b",2));draw(p);check(p.maps.pins.isEmpty()&&p.maps.destination==null,"separate world/dimension pins");
            p.maps.set(terrain("a",2));draw(p);check(p.maps.pins.equals(List.of(new MapsUI.Pin(0,64,0))),"world pins restored");
            if(args.length>0){tap(p,300,185);draw(p);ImageIO.write(p.portrait,"png",Path.of(args[0]).toFile());}
            p.maps.suspend();draw(p);check(p.maps.view==null&&p.maps.shown==null,"no stale data after leaving world");
        }
        try(Phone p=new Phone(dir,"Steve")){
            p.open("Maps");p.maps.set(terrain("a",2));draw(p);
            check(p.maps.pins.equals(List.of(new MapsUI.Pin(0,64,0))),"pin persisted across restart");
        }
        System.out.println("Maps app: "+checks+" checks passed");
    }

}


