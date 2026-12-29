package dev.pocket;

import java.awt.*;
import java.awt.geom.RoundRectangle2D;
import java.awt.image.BufferedImage;
import java.util.*;
import java.util.List;

/** A local, north-up surface map. Destinations provide bearings, not a path through unseen terrain. */
final class MapsUI {
    static final int X=14,Y=98,SIZE=332,CELLS=48;
    static final int MAX_PINS=32;
    static final int[] STEPS={1,2,4,8};
    private static final int BLUE=0x187cdb,DARK=0x263e45,RED=0xd55450,GREEN=0x3f8457,UNKNOWN=0xa7a9a0;
    record Pin(int x,int y,int z) {}
    record Player(String name,double x,double z) {}
    record Snapshot(String worldKey,String dimension,double x,double y,double z,float yaw,int west,int north,int step,BufferedImage surface,List<Player> players) {}
    Snapshot view,shown;
    int zoom=1;
    long nextUpdate;
    String loadedKey="";
    final ArrayList<Pin> pins=new ArrayList<>();
    Pin destination;
    boolean savedDestination;
    int cursor=-1;
    int step(){return STEPS[zoom];}
    void suspend(){view=shown=null;nextUpdate=0;}
    void set(Snapshot value){view=value;}
    void zoom(int n){zoom=Math.clamp(zoom+n,0,STEPS.length-1);nextUpdate=0;}
    static int floor(double p){return (int)Math.floor(p);}
    static double distance(double x,double z,Pin dest){return Math.hypot(dest.x()+.5-x,dest.z()+.5-z);}
    static double bearing(double x,double z,Pin dest){return (Math.toDegrees(Math.atan2(dest.x()+.5-x,z-dest.z()-.5))+360)%360;}
    static double heading(float yaw){return ((yaw+180)%360+360)%360;}
    static double turn(double heading,double bearing){return ((bearing-heading+540)%360)-180;}
    static String cardinal(double bearing){return new String[]{"N","NE","E","SE","S","SW","W","NW"}[(int)Math.round(bearing/45)%8];}
    static int pixel(double block,int origin,int step){return (int)Math.floor((block-origin)*SIZE/(CELLS*step));}
    static int block(int pixel,int origin,int step){return origin+floor((pixel+.5)*CELLS*step/SIZE);}
    static String key(String world){return "maps.pins."+world;}
    static List<Pin> decode(String raw){
        List<Pin> out=new ArrayList<>();
        for(String s:raw.split(";")) {
            String[] p=s.split(",",-1);if(p.length!=3)continue;
            try{
                Pin point=new Pin(Integer.parseInt(p[0]),Integer.parseInt(p[1]),Integer.parseInt(p[2]));
                if(Math.abs((long)point.x())<=30_000_000&&Math.abs((long)point.z())<=30_000_000&&Math.abs((long)point.y())<30000&&!out.contains(point))out.add(point);
            }catch(NumberFormatException ignored){}
            if(out.size()>=MAX_PINS)break;
        }
        return out;
    }
    static String encode(List<Pin> pins){
        StringJoiner out=new StringJoiner(";");
        for(Pin p:pins)out.add(p.x()+","+p.y()+","+p.z());
        return out.toString();
    }
    void load(Phone p){
        if(view==null||view.worldKey().equals(loadedKey))return;
        loadedKey=view.worldKey();pins.clear();pins.addAll(decode(p.album.get(key(loadedKey),"")));
        destination=null;savedDestination=false;cursor=-1;
    }
    void persist(Phone p){p.album.set(key(loadedKey),encode(pins));}
    void save(Phone p,Pin point){
        if(point==null||view==null)return;load(p);
        if(!pins.contains(point)&&pins.size()>=MAX_PINS){p.info("Remove a pin before adding more");return;}
        if(!pins.contains(point)){pins.add(point);persist(p);}
        destination=point;savedDestination=true;cursor=pins.indexOf(point);
    }
    void remove(Phone p){
        if(view==null||!savedDestination||destination==null)return;
        pins.remove(destination);persist(p);destination=null;savedDestination=false;cursor=-1;
    }
    void browse(){
        if(pins.isEmpty())return;
        cursor=(cursor+1)%pins.size();destination=pins.get(cursor);savedDestination=true;
    }
    void pick(Phone p,Snapshot s,int px,int py){
        for(Pin pin:pins){
            int x=X+pixel(pin.x()+.5,s.west(),s.step()),y=Y+pixel(pin.z()+.5,s.north(),s.step());
            if(Math.hypot(px-x,py-y)<=10){destination=pin;savedDestination=true;cursor=pins.indexOf(pin);return;}
        }
        destination=new Pin(block(px-X,s.west(),s.step()),floor(s.y()),block(py-Y,s.north(),s.step()));
        cursor=-1;savedDestination=pins.contains(destination);
    }
    // Display-generated hit regions use exactly the cells visible in this rendered frame.
    void draw(Phone p){
        p.title("Maps");
        Snapshot s=view;
        if(s==null){shown=null;p.rect(X,Y,SIZE,SIZE,18,p.tile);p.mid("Waiting for world data",180,248,-19,p.ink);p.mid("Open a Minecraft world",180,278,14,p.sub);return;}
        load(p);
        p.rect(X,Y,SIZE,SIZE,16,UNKNOWN);
        Shape prev=p.g.getClip();p.g.clip(new RoundRectangle2D.Float(X,Y,SIZE,SIZE,26,26));
        Object hint=p.g.getRenderingHint(RenderingHints.KEY_INTERPOLATION);
        p.g.setRenderingHint(RenderingHints.KEY_INTERPOLATION,RenderingHints.VALUE_INTERPOLATION_NEAREST_NEIGHBOR);
        if(s.surface()!=null)p.g.drawImage(s.surface(),X,Y,SIZE,SIZE,null);
        if(hint!=null)p.g.setRenderingHint(RenderingHints.KEY_INTERPOLATION,hint);
        p.g.setColor(new Color(0x30,0x52,0x66,35));for(int i=0;i<=SIZE;i+=SIZE/6){p.g.drawLine(X+i,Y,X+i,Y+SIZE);p.g.drawLine(X,Y+i,X+SIZE,Y+i);}
        int sx=X+pixel(s.x(),s.west(),s.step()),sy=Y+pixel(s.z(),s.north(),s.step());
        if(destination!=null){
            int dx=X+pixel(destination.x()+.5,s.west(),s.step()),dy=Y+pixel(destination.z()+.5,s.north(),s.step());
            p.g.setColor(new Color(0x1858bc));Stroke old=p.g.getStroke();p.g.setStroke(new BasicStroke(2.5f,BasicStroke.CAP_ROUND,BasicStroke.JOIN_ROUND,1,new float[]{7,5},0));p.g.drawLine(sx,sy,dx,dy);p.g.setStroke(old);
            marker(p,Math.clamp(dx,X+9,X+SIZE-9),Math.clamp(dy,Y+9,Y+SIZE-9),0x105cc7,8);
        }
        for(Pin pin:pins){int x=X+pixel(pin.x()+.5,s.west(),s.step()),y=Y+pixel(pin.z()+.5,s.north(),s.step());if(x>=X&&x<X+SIZE&&y>=Y&&y<Y+SIZE&&!pin.equals(destination))marker(p,x,y,RED,6);}
        for(Player player:s.players()){
            int x=X+pixel(player.x(),s.west(),s.step()),y=Y+pixel(player.z(),s.north(),s.step());
            if(x<X||x>=X+SIZE||y<Y||y>=Y+SIZE)continue;
            marker(p,x,y,0x8b55bb,5);p.rect(x-36,y+9,72,16,7,0x33434d);p.mid(p.fit(player.name(),67,11),x,y+17,11,Display.WHITE);
        }
        p.dot(sx,sy,11,Display.WHITE);p.dot(sx,sy,8,BLUE);
        double rad=Math.toRadians(heading(s.yaw()));int tx=sx+(int)(17*Math.sin(rad)),ty=sy-(int)(17*Math.cos(rad));
        p.g.setStroke(new BasicStroke(3f,BasicStroke.CAP_ROUND,BasicStroke.JOIN_ROUND));p.g.setColor(Color.WHITE);p.g.drawLine(sx,sy,tx,ty);p.g.setStroke(new BasicStroke(1));
        p.g.setClip(prev);
        shown=s;
        p.rect(X+8,Y+8,40,30,12,0x364b51);p.mid("N ↑",X+28,Y+23,-14,Display.WHITE);
        p.button("−",X+SIZE-84,Y+8,34,32,DARK,()->zoom(1));p.button("+",X+SIZE-44,Y+8,34,32,DARK,()->zoom(-1));
        p.rect(X+9,Y+SIZE-31,120,23,9,0x364b51);p.mid((s.step()*CELLS)+" blocks across",X+69,Y+SIZE-19,12,Display.WHITE);
        p.text(p.fit(s.dimension()+"   XYZ "+floor(s.x())+", "+floor(s.y())+", "+floor(s.z()),332,13),15,445,13,p.ink);
        if(destination==null){
            p.mid("Tap map to set destination",180,477,-16,p.ink);p.mid("Purple: visible players • red: saved pins",180,499,12,p.sub);
        }else{
            double d=distance(s.x(),s.z(),destination),b=bearing(s.x(),s.z(),destination),t=turn(heading(s.yaw()),b);
            String instruction=d<4?"You have arrived":Math.abs(t)<12?"Go straight":(Math.abs(t)>165?"Turn around":(t<0?"Turn left ":"Turn right ")+Math.round(Math.abs(t))+"°");
            p.mid(instruction+" • "+Math.round(d)+"m "+cardinal(b),180,476,-16,p.ink);
            p.mid("Destination X "+destination.x()+" Z "+destination.z()+" • direct line",180,498,12,p.sub);
        }
        p.button("Pin here",14,519,104,36,GREEN,()->save(p,new Pin(floor(s.x()),floor(s.y()),floor(s.z()))));
        p.button(savedDestination?"Remove pin":"Save pin",123,519,114,36,savedDestination?RED:BLUE,()->{if(savedDestination)remove(p);else save(p,destination);});
        p.button("Pins ("+pins.size()+")",242,519,104,36,DARK,this::browse);
        p.button("Clear destination",86,563,188,32,0x62747b,()->{destination=null;savedDestination=false;cursor=-1;});
        p.mid("Client-loaded terrain • no road routing",180,611,11,p.sub);
    }
    boolean click(Phone p,int x,int y){if(shown==null||x<X||y<Y||x>=X+SIZE||y>=Y+SIZE)return false;pick(p,shown,x,y);return true;}
    static void marker(Phone p,int x,int y,int color,int r){p.dot(x,y,r+2,Display.WHITE);p.dot(x,y,r,color);}
    static BufferedImage icon(){
        BufferedImage b=Display.canvas(96,96);Graphics2D q=b.createGraphics();q.setRenderingHint(RenderingHints.KEY_ANTIALIASING,RenderingHints.VALUE_ANTIALIAS_ON);
        q.setClip(new RoundRectangle2D.Float(0,0,96,96,25,25));q.setColor(new Color(0xdce8c7));q.fillRect(0,0,96,96);
        q.setColor(new Color(0x8fc2dd));q.fillPolygon(new int[]{74,96,96,64,57,67},new int[]{0,0,96,96,61,35},6);
        q.setColor(new Color(0xb0d19b));q.fillRect(0,0,31,96);q.setColor(Color.WHITE);q.setStroke(new BasicStroke(9));q.drawLine(0,76,89,37);q.drawLine(24,0,68,96);
        q.setColor(new Color(0x3978d5));q.setStroke(new BasicStroke(5));q.drawLine(1,76,45,56);q.drawLine(45,56,31,23);
        q.setColor(new Color(0xd7564d));q.fillOval(34,17,31,31);q.fillPolygon(new int[]{36,63,49},new int[]{37,37,64},3);q.setColor(Color.WHITE);q.fillOval(43,25,13,13);q.dispose();return b;
    }
}



