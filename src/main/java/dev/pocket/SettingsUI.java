package dev.pocket;

import java.awt.*;
import java.awt.geom.*;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Inset, grouped iOS-inspired Settings for the phone's real local controls. */
final class SettingsUI {
    private static final int TOP=128,BOTTOM=614,ROW=44;
    private static final String QUERY="settings.search";
    private String lastQuery="";
    private record Setting(String icon,String title,String value,String keywords,int color,Boolean enabled,Runnable action) {
        boolean matches(String query){
            return (title+" "+value+" "+keywords).toLowerCase(Locale.ROOT).contains(query);
        }
    }
    private record Group(String name,List<Setting> rows) {}
    private Setting route(String icon,String title,String value,String keywords,int color,Runnable action){
        return new Setting(icon,title,value,keywords,color,null,action);
    }
    private Setting toggle(Phone p,String icon,String title,String key,String keywords,int color){
        return new Setting(icon,title,"",keywords,color,p.album.yes(key),()->p.album.set(key,!p.album.yes(key)));
    }
    private List<Group> groups(Phone p){
        return List.of(
            new Group("BASICS",List.of(
                route("wifi","Wi-Fi & calling",p.net.online?"Connected":"Set up","internet network phone face time friends code discord cloud",0x007aff,()->p.open("Wi-Fi")),
                route("guide","User Guide","","help manual how to instructions tips phone guide controls discord recovery troubleshooting",0xf28a24,()->p.open("User Guide"))
            )),
            new Group("DISPLAY & APPEARANCE",List.of(
                route("wall","Wallpaper & case",p.album.get("wall",Display.WALLS[0]),"background color customize",0x36a6bb,()->p.open("Wallpaper")),
                route("display","Display",Quality.name(p.density),"resolution quality screen pixel",0x007aff,()->p.open("Display")),
                toggle(p,"dark","Dark mode","dark","appearance light night theme",0x27272b),
                toggle(p,"hand","Hold in right hand","right","orientation left hand controls",0x747a87)
            )),
            new Group("SOUNDS & FOCUS",List.of(
                toggle(p,"focus","Do Not Disturb","quiet","silence notifications quiet focus",0x6252c8),
                route("bell","Ringtone",new String[]{"Glass","Bell","Pluck"}[p.ring],"call ring alert notification",0xff3b30,
                    ()->{p.ring=(p.ring+1)%3;p.album.set("ring",p.ring);p.ping(4+p.ring);}),
                route("volume","Sound volume",p.volume==0?"Silent":p.volume*25+"%","sound audio speaker mute loudness",0xf69d24,
                    ()->{p.volume=(p.volume+1)%5;p.album.set("volume",p.volume);p.ping(1);})
            )),
            new Group("PRIVACY",List.of(
                route("blocked","Blocked contacts",p.net.online?Integer.toString(p.net.blocked.size()):"Offline","privacy people blacklist",0x8e8e93,()->p.open("Blocked")),
                route("lock",PrivacyControls.PAGE,p.privacy.paused()?"Paused":"","security permissions microphone camera pause disconnect cloud stop sharing",0x24795a,()->p.open(PrivacyControls.PAGE)),
                route("credits",AllowanceUI.PAGE,"Free plan","tokens usage allowance balance data packets cloud",0x087567,()->p.open(AllowanceUI.PAGE))
            )),
            new Group("DEVICE",List.of(
                route("lock","Lock phone","","lock screen sleep",0x2787ed,p::lock),
                route("bell","Notifications","","previews alerts messages lock screen",0xff3b30,()->p.open("Notifications")),
                route("lock","Lock Screen","","time clock date shortcuts colors",0x6557d7,()->p.open("Lock Screen")),
                route("bell","Notification Center","","unread clear inbox activity alerts",0x4853da,()->p.open("Notification Center")),
                route("wall","Home & appearance","","folders move wallpaper widgets shortcuts",0x2778ff,()->p.open("Appearance")),
                route("lock","Passcode","","pin screen lock",0x24a770,()->p.open("Passcode")),
                route("keys","Keybinds","","bindings keyboard mouse shortcuts unused controls conflict input",0x3666ae,()->p.open("Keybinds")),
                route("display","Performance","","battery refresh fps diagnostics",0x904db5,()->p.open("Performance"))
            ))
        );
    }
    void draw(Phone p){
        String query=p.get(QUERY).strip().toLowerCase(Locale.ROOT);
        if(!query.equals(lastQuery)){p.scroll=0;lastQuery=query;}
        List<Group> visible=new ArrayList<>();
        int total=134+(query.isEmpty()?80:0);
        for(Group group:groups(p)){
            List<Setting> rows=group.rows().stream().filter(s->s.matches(query)).toList();
            if(!rows.isEmpty()){visible.add(new Group(group.name(),rows));total+=20+rows.size()*ROW+12;}
        }
        p.limit=Math.max(0,total+8-BOTTOM);
        p.scroll=Math.clamp(p.scroll,0,p.limit);
        Shape clip=p.g.getClip();p.g.clipRect(0,TOP,360,BOTTOM-TOP);
        int y=134-p.scroll;
        if(query.isEmpty()){
            p.rect(15,y,330,64,12,p.tile);
            p.person(p.net.me,48,y+32,23);
            p.text(p.fit(p.displayPeer(p.net.me),246,-17),82,y+22,-17,p.ink);
            p.text(p.net.online?(p.net.cloudMode?"Pocket Cloud   ·   "+Phone.formatNumber(p.net.number):"Connected"):p.privacy.paused()?"Pocket Cloud paused":"Offline",82,y+43,14,p.sub);
            p.right("›",330,y+31,23,p.sub);
            if(y+64>TOP)p.hit(15,Math.max(TOP,y),330,y+64-Math.max(TOP,y),()->p.open("Wi-Fi"));
            y+=80;
        }
        for(Group group:visible){
            p.text(group.name(),27,y+9,-11,p.sub);y+=20;
            p.rect(15,y,330,group.rows().size()*ROW,12,p.tile);
            for(int i=0;i<group.rows().size();i++){
                Setting setting=group.rows().get(i);
                int yy=y+i*ROW;
                if(i>0)p.rect(55,yy,290,1,0,p.line);
                if(yy+ROW>TOP&&yy<BOTTOM)drawRow(p,setting,yy);
            }
            y+=group.rows().size()*ROW+12;
        }
        if(visible.isEmpty()){
            p.mid("No settings found",180,255,-19,p.ink);
            p.mid("Try wallpaper, display, or sound.",180,280,14,p.sub);
        }
        p.g.setClip(clip);
        if(p.limit>0){
            int h=Math.max(18,(BOTTOM-TOP)*(BOTTOM-TOP)/(BOTTOM-TOP+p.limit));
            int pos=TOP+(BOTTOM-TOP-h)*p.scroll/p.limit;
            p.tint(352,pos,3,h,2,p.sub,90);
        }
        header(p,"Settings",QUERY);
    }
    static void header(Phone p,String heading,String QUERY){
        p.rect(0,26,360,102,0,p.paper);
        Graphics2D q=(Graphics2D)p.g.create();
        q.setColor(new Color(p.accent));q.setStroke(new BasicStroke(2f,BasicStroke.CAP_ROUND,BasicStroke.JOIN_ROUND));
        q.drawLine(19,37,13,43);q.drawLine(13,43,19,49);q.dispose();
        p.text("Back",25,43,14,p.accent);p.hit(5,29,75,27,p::back);
        p.text(heading,16,68,-30,p.ink);
        int searchColor=p.dark?0x1c1c1e:0xe3e3e8;
        p.rect(16,88,328,34,10,searchColor);
        q=(Graphics2D)p.g.create();q.setColor(new Color(p.sub));q.setStroke(new BasicStroke(2f,BasicStroke.CAP_ROUND,BasicStroke.JOIN_ROUND));
        q.drawOval(28,98,11,11);q.drawLine(37,107,42,112);q.dispose();
        String value=p.get(QUERY);
        boolean active=QUERY.equals(p.input);
        while(p.width(value,16)>251&&!value.isEmpty())value=value.substring(value.offsetByCodePoints(0,1));
        if(active&&p.select&&!value.isEmpty())p.tint(50,92,p.width(value,16)+3,26,3,p.accent,60);
        p.text(value.isEmpty()?"Search":value,50,105,16,value.isEmpty()?p.sub:p.ink);
        if(active&&p.now%1050<620)p.rect(50+p.width(value,16),96,1,18,0,p.accent);
        p.hit(16,88,328,34,()->{p.input=QUERY;p.select=false;});
        if(!value.isEmpty()){
            p.dot(327,105,8,p.sub);
            q=(Graphics2D)p.g.create();q.setStroke(new BasicStroke(1.6f,BasicStroke.CAP_ROUND,BasicStroke.JOIN_ROUND));q.setColor(new Color(searchColor));
            q.drawLine(324,102,330,108);q.drawLine(330,102,324,108);q.dispose();
            p.hit(310,88,34,34,()->{p.inputs.remove(QUERY);p.input=QUERY;p.select=false;p.scroll=0;});
        }
    }
    private void drawRow(Phone p,Setting s,int y){
        icon(p,s.icon(),26,y+8,s.color());
        int left=64;
        if(s.enabled()!=null){
            p.text(p.fit(s.title(),209,16),left,y+22,16,p.ink);
            boolean on=s.enabled();
            p.rect(283,y+8,46,28,14,on?0x34c759:(p.dark?0x39393d:0xe3e3e8));
            p.dot(on?315:297,y+22,12,Display.WHITE);
        }else{
            int textColor=s.icon().equals("lock")?p.accent:p.ink;
            String value=p.fit(s.value(),98,14);
            int width=p.width(value,14);
            p.text(p.fit(s.title(),248-width-(value.isEmpty()?0:10),16),left,y+22,16,textColor);
            if(!value.isEmpty())p.right(value,314,y+22,14,p.sub);
            Graphics2D q=(Graphics2D)p.g.create();
            q.setStroke(new BasicStroke(2f,BasicStroke.CAP_ROUND,BasicStroke.JOIN_ROUND));q.setColor(new Color(p.dark?0x54545a:0xb9b9c0));
            q.drawLine(326,y+17,331,y+22);q.drawLine(331,y+22,326,y+27);q.dispose();
        }
        int y0=Math.max(TOP,y),y1=Math.min(BOTTOM,y+ROW);
        if(y1>y0)p.hit(15,y0,330,y1-y0,s.action());
    }
    private static void icon(Phone p,String type,int x,int y,int color){
        p.rect(x,y,28,28,7,color);
        Graphics2D q=(Graphics2D)p.g.create();
        q.translate(x,y);q.setColor(Color.WHITE);q.setStroke(new BasicStroke(1.7f,BasicStroke.CAP_ROUND,BasicStroke.JOIN_ROUND));
        switch(type){
            case "credits" -> {
                q.drawRoundRect(5,6,18,15,4,4);
                q.drawLine(9,16,9,17);q.drawLine(14,13,14,17);q.drawLine(19,10,19,17);
            }
            case "keys" -> {
                q.drawRoundRect(4,7,20,14,3,3);
                for(int row=0;row<2;row++)for(int k=0;k<5;k++)q.fillRect(7+3*k,10+row*3,2,2);
                q.drawLine(10,18,18,18);
            }
            case "guide" -> {
                Path2D book=new Path2D.Double();
                book.moveTo(14,8);book.quadTo(10,5,4.5,6.5);book.lineTo(4.5,20);
                book.quadTo(10,18.5,14,21.5);book.quadTo(18,18.5,23.5,20);
                book.lineTo(23.5,6.5);book.quadTo(18,5,14,8);book.closePath();
                q.draw(book);q.drawLine(14,8,14,21);
            }
            case "wifi" -> {q.drawArc(3,8,22,15,37,106);q.drawArc(7,12,14,10,34,112);q.drawArc(11,16,6,5,30,120);q.fillOval(12,20,4,4);}
            case "wall" -> {q.drawRoundRect(6,5,16,18,3,3);q.fillOval(9,8,4,4);Path2D m=new Path2D.Double();m.moveTo(7,20);m.lineTo(12,15);m.lineTo(15,18);m.lineTo(19,12);m.lineTo(21,18);q.draw(m);}
            case "display" -> {q.setFont(new Font(Display.family,Font.BOLD,13));q.drawString("A",4,18);q.setFont(new Font(Display.family,Font.PLAIN,10));q.drawString("a",16,19);}
            case "dark" -> {q.drawOval(6,6,16,16);q.fillArc(6,6,16,16,90,180);}
            case "hand" -> {q.drawRoundRect(8,4,11,17,3,3);q.drawLine(11,7,16,7);q.drawLine(12,18,15,18);q.drawArc(12,13,12,12,175,145);}
            case "focus" -> {Area moon=new Area(new Ellipse2D.Double(6,5,17,18));moon.subtract(new Area(new Ellipse2D.Double(13,2,14,15)));q.fill(moon);}
            case "bell" -> {Path2D b=new Path2D.Double();b.moveTo(6,19);b.lineTo(9,16);b.lineTo(9,12);b.curveTo(9,5,19,5,19,12);b.lineTo(19,16);b.lineTo(22,19);b.closePath();q.fill(b);q.fillOval(12,20,4,3);}
            case "volume" -> {Path2D b=new Path2D.Double();b.moveTo(5,11);b.lineTo(9,11);b.lineTo(14,7);b.lineTo(14,21);b.lineTo(9,17);b.lineTo(5,17);b.closePath();q.fill(b);q.drawArc(10,9,9,10,-55,110);q.drawArc(9,5,15,18,-54,108);}
            case "blocked" -> {q.drawOval(6,6,16,16);q.drawLine(9,14,19,14);}
            case "lock" -> {q.drawRoundRect(9,5,10,13,8,8);q.fillRoundRect(6,12,16,11,4,4);q.setColor(new Color(color));q.fillOval(13,15,3,3);q.fillRect(14,17,1,3);}
            default -> q.drawOval(6,6,16,16);
        }
        q.dispose();
    }
}
