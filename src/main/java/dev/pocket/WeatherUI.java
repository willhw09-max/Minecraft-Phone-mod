package dev.pocket;

import java.awt.*;
import java.awt.geom.*;
import java.awt.image.BufferedImage;
import java.util.*;
import java.util.function.Supplier;
import static dev.pocket.Display.*;

/** Read-only world conditions from the active Minecraft client, not a real-life service or forecast. */
final class WeatherUI {
    enum Precip { NONE, RAIN, SNOW }
    record Reading(boolean available,String biome,String dimension,long clockTicks,boolean standardCycle,
                   boolean weatherPossible,boolean raining,boolean thundering,Precip precipitation,boolean sheltered) {
        static Reading unavailable(){return new Reading(false,"","",0,false,false,false,false,Precip.NONE,false);}
    }
    record Transition(String name,int ticks){}
    Supplier<Reading> source=Reading::unavailable;

    Reading sample(){
        try{Reading result=source.get();return result!=null?result:Reading.unavailable();}
        catch(RuntimeException e){return Reading.unavailable();}
    }
    static int phase(long ticks){return Math.floorMod(ticks,24_000);}
    static String clock(long ticks){
        int minute=Math.floorMod(phase(ticks)*1440/24_000+360,1440);
        return "%02d:%02d".formatted(minute/60,minute%60);
    }
    static String period(long ticks){
        int t=phase(ticks);
        if(t<12_000)return "Daytime";
        if(t<13_000)return "Sunset";
        if(t<23_000)return "Night";
        return "Sunrise";
    }
    static Transition next(long ticks){
        int t=phase(ticks);
        if(t<12_000)return new Transition("Sunset starts",12_000-t);
        if(t<13_000)return new Transition("Night begins",13_000-t);
        if(t<23_000)return new Transition("Sunrise starts",23_000-t);
        return new Transition("Day begins",24_000-t);
    }
    static String realTime(int ticks){
        int seconds=(Math.max(0,ticks)+19)/20;
        return seconds<60?seconds+" sec":"%d min %02d sec".formatted(seconds/60,seconds%60);
    }
    static String niceName(String id){
        if(id==null||id.isBlank())return "Unknown";
        String[] names=(id.startsWith("minecraft:")?id.substring(10):id).split("_");
        StringJoiner text=new StringJoiner(" ");
        for(String s:names)if(!s.isEmpty())text.add(s.substring(0,1).toUpperCase(Locale.ROOT)+s.substring(1));
        return text.toString();
    }
    static String conditions(Reading r){
        if(!r.weatherPossible())return "No weather here";
        if(!r.raining()&&!r.thundering())return "Clear";
        if(r.precipitation()==Precip.NONE)return r.thundering()?"Dry here / thunder":"Dry here / rain elsewhere";
        if(r.thundering())return r.precipitation()==Precip.SNOW?"Thunder & snow":"Thunderstorm";
        return r.precipitation()==Precip.SNOW?"Snow":"Rain";
    }
    static String global(Reading r){
        if(!r.weatherPossible())return "Not supported";
        if(r.thundering())return "Thunderstorm";
        return r.raining()?"Rain active":"Clear";
    }
    void draw(Phone p){
        Reading r=sample();p.title("Weather");p.limit=p.scroll=0;
        if(!r.available()){
            p.mid("World unavailable",180,254,-22,p.ink);
            p.mid("Join a world to see live conditions.",180,287,14,p.sub);return;
        }
        boolean night=r.standardCycle()&&phase(r.clockTicks())>=13_000&&phase(r.clockTicks())<23_000;
        boolean wet=r.weatherPossible()&&(r.raining()||r.thundering());
        int first=wet?0x53647d:night?0x192f58:0x156eab;
        int second=wet?0x263344:night?0x0d1733:0x68b7df;
        Graphics2D q=(Graphics2D)p.g.create();
        q.setPaint(new GradientPaint(16,95,new Color(first),344,285,new Color(second)));
        q.fillRoundRect(16,94,328,186,32,32);q.dispose();
        p.text("LIVE MINECRAFT WORLD",30,114,-11,0xeaf2fa);
        p.text(p.fit(niceName(r.biome()),221,-23),30,141,-23,WHITE);
        p.text(p.fit(conditions(r),245,-20),30,174,-20,WHITE);
        weatherGlyph(p.g,293,166,r,night);
        if(r.standardCycle()){
            p.text(clock(r.clockTicks()),30,223,-37,WHITE);
            p.text(period(r.clockTicks()),31,255,14,0xeaf2fa);
        }else{
            p.text("No standard sky cycle",30,235,-17,WHITE);
            p.text("Local day/night estimate unavailable",31,258,12,0xeaf2fa);
        }
        p.rect(16,294,328,113,15,p.tile);
        stat(p,"Dimension",niceName(r.dimension()),315);
        stat(p,"World weather",global(r),348);
        String local=!r.weatherPossible()?"Unavailable":r.precipitation()==Precip.NONE?"Dry biome":
            (!wet?"None now":(r.precipitation()==Precip.SNOW?"Snow":"Rain")+(r.sheltered()?" / under cover":""));
        stat(p,"Local precipitation",local,381);
        if(r.standardCycle()){
            Transition n=next(r.clockTicks());
            p.rect(16,419,328,152,15,p.tile);
            p.text("DAY / NIGHT CYCLE",30,438,-12,p.sub);
            p.text(n.name(),30,466,-19,p.ink);
            p.right("~ "+realTime(n.ticks()),330,466,-17,p.accent);
            cycle(p,r.clockTicks());
            p.mid("At 20 TPS while time is advancing",180,550,11,p.sub);
        }else{
            p.rect(16,419,328,116,15,p.tile);
            p.mid("No standard day/night estimate",180,464,-16,p.ink);
            p.mid("This dimension may have its own clock.",180,492,13,p.sub);
        }
        p.mid("Weather can change; no future forecast is available.",180,593,11,p.sub);
    }
    private static void stat(Phone p,String label,String value,int y){
        p.text(label,29,y,15,p.ink);p.right(p.fit(value,178,14),330,y,14,p.sub);
        if(y<381)p.rect(29,y+16,301,1,0,p.line);
    }
    private static void cycle(Phone p,long ticks){
        int x=31,y=501,w=298;
        Graphics2D q=(Graphics2D)p.g.create();q.clip(new RoundRectangle2D.Double(x,y,w,12,12,12));
        int[] bounds={0,12000,13000,23000,24000};
        int[] colors={0xf5bf46,0xe77d40,0x3b4c87,0xe9a08e};
        for(int i=0;i<colors.length;i++){
            int begin=x+w*bounds[i]/24000,end=x+w*bounds[i+1]/24000;
            q.setColor(new Color(colors[i]));q.fillRect(begin,y,end-begin,12);
        }
        q.dispose();
        int now=x+Math.clamp(w*phase(ticks)/24000,1,w-1);
        p.rect(now-1,y-5,3,23,1,p.ink);
        p.text("06:00",x,y+27,10,p.sub);p.mid("18:00",x+w/2,y+27,10,p.sub);p.right("06:00",x+w,y+27,10,p.sub);
    }
    private static void weatherGlyph(Graphics2D parent,int x,int y,Reading r,boolean night){
        Graphics2D q=(Graphics2D)parent.create();q.translate(x,y);
        if(!r.weatherPossible()){
            q.setColor(new Color(0xe1e9f3));q.setStroke(new BasicStroke(2.8f));q.drawOval(-21,-21,42,42);q.drawLine(-13,13,13,-13);
        }else if(r.raining()||r.thundering()){
            q.setColor(new Color(0xe7eef4));q.fillOval(-20,-9,22,21);q.fillOval(-10,-20,27,30);
            q.fillOval(8,-8,17,20);q.fillRoundRect(-20,1,46,12,10,10);
            q.setColor(new Color(0xa3d8ff));q.setStroke(new BasicStroke(3,BasicStroke.CAP_ROUND,BasicStroke.JOIN_ROUND));
            if(r.precipitation()==Precip.SNOW){
                for(int i=-11;i<=13;i+=12){q.drawLine(i-3,20,i+3,20);q.drawLine(i,17,i,23);}
            }else if(r.precipitation()==Precip.RAIN){
                for(int i=-11;i<=13;i+=12)q.drawLine(i,20,i-4,27);
            }
            if(r.thundering()){
                Path2D bolt=new Path2D.Double();bolt.moveTo(1,9);bolt.lineTo(-5,21);bolt.lineTo(3,21);bolt.lineTo(-1,33);bolt.lineTo(13,16);bolt.lineTo(5,16);bolt.lineTo(9,9);bolt.closePath();
                q.setColor(new Color(0xffd36a));q.fill(bolt);
            }
        }else if(night){
            Area moon=new Area(new Ellipse2D.Double(-23,-23,46,46));moon.subtract(new Area(new Ellipse2D.Double(-4,-27,41,41)));
            q.setColor(new Color(0xf8e8b9));q.fill(moon);
        }else{
            q.setColor(new Color(0xffd36a));q.fillOval(-15,-15,30,30);q.setStroke(new BasicStroke(3,BasicStroke.CAP_ROUND,BasicStroke.JOIN_ROUND));
            for(int i=0;i<8;i++){double a=i*Math.PI/4;q.drawLine((int)(20*Math.cos(a)),(int)(20*Math.sin(a)),(int)(26*Math.cos(a)),(int)(26*Math.sin(a)));}
        }
        q.dispose();
    }
    static BufferedImage icon(){
        BufferedImage b=canvas(192,192);Graphics2D q=b.createGraphics();
        q.setRenderingHint(RenderingHints.KEY_ANTIALIASING,RenderingHints.VALUE_ANTIALIAS_ON);
        q.setPaint(new GradientPaint(0,0,new Color(0x135dab),192,192,new Color(0x71cbef)));
        q.fillRoundRect(0,0,192,192,44,44);
        q.setColor(new Color(0xffd35c));q.fillOval(78,36,64,64);
        q.setColor(new Color(0xf5f7fb));q.fillOval(29,82,67,55);q.fillOval(60,64,68,73);
        q.fillOval(101,89,56,48);q.fillRoundRect(29,111,128,26,26,26);q.dispose();return b;
    }
}
