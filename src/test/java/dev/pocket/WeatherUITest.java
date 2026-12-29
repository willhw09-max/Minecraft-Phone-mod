package dev.pocket;

import java.nio.file.*;

public final class WeatherUITest {
    static int checks;
    static void check(boolean value,String reason){if(!value)throw new AssertionError(reason);checks++;}
    static WeatherUI.Reading reading(boolean weather,boolean rain,boolean thunder,WeatherUI.Precip type){
        return new WeatherUI.Reading(true,"minecraft:snowy_plains","minecraft:overworld",12_345,true,weather,rain,thunder,type,false);
    }
    public static void main(String[] args)throws Exception{
        check(WeatherUI.clock(0).equals("06:00"),"dawn clock");
        check(WeatherUI.clock(6000).equals("12:00"),"noon clock");
        check(WeatherUI.clock(12000).equals("18:00"),"evening clock");
        check(WeatherUI.clock(18000).equals("00:00"),"midnight clock");
        check(WeatherUI.clock(24000+6000).equals("12:00"),"new day cycle");
        check(WeatherUI.phase(-1)==23999,"negative time wraps");
        check(WeatherUI.next(11999).equals(new WeatherUI.Transition("Sunset starts",1)),"sunset transition");
        check(WeatherUI.next(12000).equals(new WeatherUI.Transition("Night begins",1000)),"night transition");
        check(WeatherUI.next(13000).equals(new WeatherUI.Transition("Sunrise starts",10000)),"sunrise transition");
        check(WeatherUI.next(23999).equals(new WeatherUI.Transition("Day begins",1)),"day transition");
        check(WeatherUI.realTime(1200).equals("1 min 00 sec"),"20 TPS estimate");
        check(WeatherUI.conditions(reading(true,true,false,WeatherUI.Precip.SNOW)).equals("Snow"),"actual snow");
        check(WeatherUI.conditions(reading(true,true,true,WeatherUI.Precip.RAIN)).equals("Thunderstorm"),"actual thunderstorm");
        check(WeatherUI.conditions(reading(true,true,false,WeatherUI.Precip.NONE)).startsWith("Dry here"),"dry biome during global rain");
        check(WeatherUI.conditions(reading(false,false,false,WeatherUI.Precip.NONE)).equals("No weather here"),"no weather dimension");
        check(WeatherUI.conditions(reading(true,false,false,WeatherUI.Precip.SNOW)).equals("Clear"),"snow biome isn't continuously snowing");
        check(WeatherUI.niceName("minecraft:snowy_plains").equals("Snowy Plains"),"registry id label");
        Path dir=Files.createTempDirectory(Path.of("build"),"weather-ui-");
        try(Phone p=new Phone(dir,"Alex")){
            p.home();p.open("Weather");p.transition=p.wake=0;
            check(!p.weatherUI.sample().available(),"no fabricated default weather");check(p.render()!=null,"empty world screen");
            var snow=reading(true,true,false,WeatherUI.Precip.SNOW);
            p.weatherUI.source=()->snow;check(p.weatherUI.sample().equals(snow),"reads live source");check(p.render()!=null,"renders snow");
            var nether=new WeatherUI.Reading(true,"minecraft:nether_wastes","minecraft:the_nether",0,false,false,false,false,WeatherUI.Precip.NONE,true);
            p.weatherUI.source=()->nether;check(!p.weatherUI.sample().standardCycle(),"fixed/no-clock dimension has no estimate");
            p.album.set("dark",true);check(p.render()!=null,"dark render");
            p.weatherUI.source=()->{throw new IllegalStateException("world left");};check(!p.weatherUI.sample().available(),"world change handled");
            check(p.render()!=null,"unavailable render");
        }
        System.out.println("Weather UI PASS "+checks+" checks");
    }
}
