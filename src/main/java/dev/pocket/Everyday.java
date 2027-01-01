package dev.pocket;

import java.awt.Shape;
import java.util.*;

/** Shared layouts for the phone's main lists and small tools. */
final class Everyday {
    static void empty(Phone p,String app,boolean blocked){
        boolean live=p.net.online,cloud=p.net.cloudMode;
        String key=blocked?"Contacts":app;
        p.icon(key,180,201,74);
        String title=blocked?(live?"No blocked contacts":"Blocked contacts"):switch(app){
            case "Phone"->"No recent calls";
            case "Messages"->"No conversations";
            case "FaceTime"->"No video calls";
            default->"No contacts yet";
        };
        p.mid(title,180,280,-23,p.ink);
        String first,second;
        if(!live){
            first="Connect to see your "+(blocked?"blocked contacts.":app.equals("Messages")?"messages.":"contacts.");
            second="Open Wi-Fi to connect to Pocket Cloud.";
        }else if(blocked){
            first="People you block will appear here.";
            second="Tap a name to unblock them.";
        }else{
            first=cloud?"Ask a friend for their Pocket number.":"Add a friend on your network.";
            second=switch(app){
                case "Messages"->"Once they accept, send a message.";
                case "Phone","FaceTime"->"Call once they accept your request.";
                default->"They’ll see your request in Contacts.";
            };
        }
        p.mid(first,180,321,16,p.sub);p.mid(second,180,343,16,p.sub);
        if(live&&blocked)return;
        p.button(live?"Add contact":"Set up Wi-Fi",53,384,254,48,p.BLUE,()->p.open(live?"New Contact":"Wi-Fi"));
        if(live&&cloud&&p.net.number.length()==7){
            p.mid("My number",180,484,14,p.sub);
            p.mid(Phone.formatNumber(p.net.number),180,511,-22,p.ink);
            p.mid("Copy number",180,547,-15,p.accent);p.hit(66,494,228,75,p::copyNumber);
        }else if(!live){
            p.mid("Open User Guide",180,470,-15,p.accent);p.hit(65,447,230,46,()->p.open("User Guide"));
        }
    }
    static void clock(Phone p,long elapsed,long end,Runnable reset,Runnable toggle,Runnable cancel,java.util.function.IntConsumer start,boolean running){
        p.title("Clock");p.mid(p.clock(),180,130,-47,p.ink);p.mid(java.time.LocalDate.now().format(Phone.DATE),180,174,16,p.sub);
        p.rect(15,210,330,179,20,p.tile);
        p.text("Stopwatch",34,236,-18,p.ink);
        p.mid(Phone.duration(elapsed)+".%02d".formatted(elapsed%1000/10),180,282,41,p.ink);
        p.tint(30,326,140,44,22,p.sub,p.dark?65:22);p.mid("Reset",100,348,-16,p.ink);p.hit(30,326,140,44,reset);
        int action=running?0xff453a:0x30c459;
        p.tint(190,326,140,44,22,action,p.dark?57:30);p.mid(running?"Stop":"Start",260,348,-16,p.dark?action:running?0xbb2019:0x087d35);p.hit(190,326,140,44,toggle);
        p.rect(15,405,330,185,20,p.tile);
        p.text("Timer",34,434,-18,p.ink);
        p.mid(end==0?"00:00":Phone.duration(end-p.now+999),180,478,41,p.ink);
        if(end!=0)p.button("Cancel",74,527,212,44,0xd3413c,cancel);
        else for(int i=0;i<3;i++){
            int m=new int[]{1,5,15}[i],x=29+i*103;
            p.tint(x,527,96,44,22,p.accent,p.dark?53:21);
            p.mid(m+" min",x+48,549,-15,p.accent);p.hit(x,527,96,44,()->start.accept(m));
        }
    }
    static String subtitle(String n){
        return switch(n){
            case "Google"->"Search the web";
            case "Weather"->"Your world, right now";
            case "Maps"->"Mark places to revisit";
            case "Snap"->"One-view photos";
            case "Music"->"Play local tracks";
            case "Notes"->"Lists and coordinates";
            case "Assistant"->"Minecraft help";
            case "YouTube"->"Search and watch";
            case "TikTok"->"Browse short videos";
            case "Game Center"->"Scores and challenges";
            case "AirDrop"->"Share with friends";
            case "Find My"->"Share a location";
            case "Arcade"->"Play a quick round";
            case "Files"->"On this device";
            case "Wallet"->"Trophies and rewards";
            case "Voice Memos"->"Record a message";
            case "Compass"->"Find your bearings";
            case "Calendar"->"Set a reminder";
            case "Shortcuts"->"Quick actions";
            case "Health"->"Distance travelled";
            case "Circle"->"Private posts";
            case "Widgets"->"Home Screen tiles";
            case "Keybinds"->"Keyboard and mouse controls";
            default->n.startsWith("@")?"Community app":"Game";
        };
    }
    static void store(Phone p){
        var catalog=new LinkedHashSet<String>();
        catalog.addAll(Phone.OPTIONAL_APPS);catalog.addAll(PhoneShell.NEW);
        catalog.addAll(Arrays.asList(Games.TITLES));catalog.addAll(p.community.keys());
        String term=p.get("store.search").strip().toLowerCase(Locale.ROOT);
        var visible=catalog.stream().filter(n->(p.community.label(n)+" "+subtitle(n)).toLowerCase(Locale.ROOT).contains(term)).toList();
        int top=135,base=612;
        p.limit=Math.max(0,top+visible.size()*69+14-base);p.scroll=Math.clamp(p.scroll,0,p.limit);
        Shape prev=p.g.getClip();p.g.clipRect(0,top,360,base-top);
        int y=top-p.scroll;
        if(visible.isEmpty()){
            p.mid("No apps found",180,270,-20,p.ink);p.mid("Try a shorter name.",180,301,16,p.sub);
        }else p.rect(14,y,332,69*visible.size(),17,p.tile);
        for(String name:visible){
            if(y<base&&y+69>top){
                boolean has=p.installed(name);
                if(y>top-p.scroll)p.rect(83,y,263,1,0,p.line);
                p.icon(name,49,y+35,49);
                String label=p.community.label(name);
                p.text(p.fit(label,146,-15),84,y+24,-15,p.ink);
                p.text(p.fit(subtitle(name),146,13),84,y+45,13,p.sub);
                int x=has?236:260;
                p.rect(x,y+18,65,33,17,p.dark?0x323237:0xeef1f6);p.mid(has?"OPEN":"GET",x+32,y+34,-13,p.accent);
                int a=Math.max(top,y+5),b=Math.min(base,y+64);
                if(b>a)p.hit(17,a,has?286:325,b-a,()->{
                    if(has)p.open(name);else{p.album.set("hide."+name,false);p.info(label+" installed");}
                });
                if(has){
                    p.tint(324,y+34,1,1,0,p.sub,1);
                    p.dot(324,y+34,10,p.dark?0x523133:0xffe5e6);p.rect(319,y+33,10,2,1,p.RED);
                    if(b>a)p.hit(304,a,41,b-a,()->{p.album.set("hide."+name,true);p.recent.remove(name);p.info(label+" hidden");});
                }
            }
            y+=69;
        }
        p.g.setClip(prev);
        SettingsUI.header(p,"App Store","store.search");
        p.right("My Apps",338,67,-15,p.accent);p.hit(235,43,113,44,()->p.open("My Apps"));
    }
}
