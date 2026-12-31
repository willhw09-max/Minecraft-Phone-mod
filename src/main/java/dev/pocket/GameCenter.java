package dev.pocket;

import java.awt.image.BufferedImage;
import java.time.LocalDate;
import java.util.*;
import java.util.concurrent.*;
import static dev.pocket.Display.*;

/** Shared progression. Network scores are voluntary, self-reported, and session-local. */
final class GameCenter implements AutoCloseable {
    static final List<String> games=new ArrayList<>();
    static{games.addAll(List.of(Games.TITLES));games.addAll(List.of(ArcadeHub.NAMES));}
    private static final String[] sections={"Overview","Records","Friends","History"};
    private final Map<String,int[]> scores=new TreeMap<>();
    private final ArrayDeque<BufferedImage> recent=new ArrayDeque<>();
    private List<BufferedImage> last=List.of();
    private volatile String mode="",sending="",watch="",viewer="",pending="",tracking="",replayGame="";
    private int tab,selection,frame;
    private long epoch=-1,next,expire,until,await,clipStart;
    private volatile BufferedImage feed;
    private volatile boolean sendingFrame,receivingFrame;
    private volatile long broadcast,watchSession;
    private volatile Object broadcastBinding,watchBinding,pendingBinding;
    private static boolean current(Phone p,String who,Object bound){
        return !who.isEmpty()&&bound!=null&&p.net.mediaBinding(who)==bound;
    }
    private final ExecutorService codec=Executors.newSingleThreadExecutor(Thread.ofVirtual().factory());
    private static int val(Phone p,String key){return Math.max(0,p.number("center."+key,0));}
    private static void add(Phone p,String key,int delta){p.album.set("center."+key,Math.clamp((long)val(p,key)+delta,0,Integer.MAX_VALUE));}
    private static String today(){return LocalDate.now().toString();}
    private static int daily(){return (int)Math.floorMod(LocalDate.now().toEpochDay(),games.size());}
    static int coins(Phone p){return val(p,"coins");}
    static boolean owned(Phone p,int i){return p.album.yes("reward."+i);}
    static int trim(Phone p){int i=p.number("reward.case",-1);return i>=0&&i<3&&owned(p,i)?i:-1;}
    void record(Phone p,String game,int score,boolean won,String opponent){
        int i=games.indexOf(game);if(i<0)return;
        score=Math.clamp(score,0,99999999);
        add(p,"played",1);add(p,"plays"+i,1);
        if(won){add(p,"wins",1);add(p,"wins"+i,1);}
        if(opponent!=null&&!opponent.isEmpty())add(p,"social",1);
        int best=val(p,"best"+i);
        if(score>best)add(p,"best"+i,score-best);
        boolean bonus=i==daily()&&!today().equals(p.album.get("center.daily",""));
        if(bonus)p.album.set("center.daily",today());
        int gain=(won?12:3)+(bonus?30:0);
        add(p,"coins",gain);
        String row=game+"|"+(won?"Won":"Played")+" · "+score+" pts|"+today()+"  +"+gain;
        List<String> entries=new ArrayList<>(List.of(p.album.get("center.history","").split("\n")));
        entries.removeIf(String::isBlank);entries.addFirst(row);
        p.album.set("center.history",String.join("\n",entries.subList(0,Math.min(32,entries.size()))));
        if(tracking.equals(game)&&!recent.isEmpty()){last=List.copyOf(recent);replayGame=game;recent.clear();}
    }
    void share(Phone p,String text){sending=text;p.open("Game Center");set(p,"Share");}
    String viewer(){return viewer;}
    boolean motion(){return mode.equals("Replay")||mode.equals("Watch");}
    void capture(Phone p,BufferedImage screen){
        if(!p.game()||p.games.current.done)return;
        capture(p,screen,p.page);
    }
    void captureArcade(Phone p,String title){
        if(p.page.equals("Arcade")&&p.arcade.active())capture(p,p.portrait,title);
    }
    void endRound(Phone p){
        recent.clear();tracking="";next=0;stop(p);
    }
    private void capture(Phone p,BufferedImage screen,String title){
        if(!p.focused||p.alarm||p.net.incoming||p.now<next)return;
        next=p.now+250;
        if(!tracking.equals(title)){tracking=title;recent.clear();}
        BufferedImage image=resized(screen,p.wide()?224:126,p.wide()?126:224);
        recent.addLast(image);if(recent.size()>96)recent.removeFirst();
        if(!viewer.isEmpty()&&!sendingFrame&&current(p,viewer,broadcastBinding)&&until>p.now){
            Object bound=broadcastBinding;
            String to=viewer;long account=p.net.accountEpoch,session=broadcast;sendingFrame=true;
            codec.submit(()->{
                try{
                    String data=Base64.getEncoder().encodeToString(Comms.jpeg(image,178,2900));
                    synchronized(this){if(session==broadcast&&viewer.equals(to)&&account==p.net.accountEpoch&&Circle.connected(p,to))p.net.boundMedia(new Wire.P("GAME",to,"GC:F"+data),bound);}
                }catch(Exception ignored){}finally{sendingFrame=false;}
            });
        }
    }
    synchronized void stop(Phone p){
        if(!viewer.isEmpty()&&epoch==p.net.accountEpoch&&p.net.present.contains(viewer))p.net.boundMedia(new Wire.P("GAME",viewer,"GC:X"),broadcastBinding);
        viewer="";broadcastBinding=null;until=0;broadcast++;
    }
    private synchronized void stopWatching(Phone p,boolean notify){
        if(notify&&!watch.isEmpty()&&epoch==p.net.accountEpoch&&Circle.connected(p,watch))p.net.boundMedia(new Wire.P("GAME",watch,"GC:X"),watchBinding);
        watch="";watchBinding=null;feed=null;watchSession++;
    }
    void tick(Phone p){
        if(epoch!=p.net.accountEpoch||!p.net.online){
            if(!watch.isEmpty())stopWatching(p,false);
            if(!viewer.isEmpty())stop(p);
            epoch=p.net.accountEpoch;pending="";scores.clear();
        }
        scores.keySet().removeIf(name->!p.net.contacts.contains(name));
        if(p.now>expire||!pending.isEmpty()&&(!Circle.connected(p,pending)||!current(p,pending,pendingBinding)))pending="";
        if(!viewer.isEmpty()&&(p.now>until||!current(p,viewer,broadcastBinding)||!Circle.connected(p,viewer)||!p.focused||p.alarm||p.net.incoming))stop(p);
        if(!watch.isEmpty()&&(await<p.now||!current(p,watch,watchBinding)||!Circle.connected(p,watch)||!p.focused||p.alarm||p.net.incoming))stopWatching(p,true);
    }
    void receive(Phone p,String from,String msg){
        if(!Circle.connected(p,from))return;
        if(msg.equals("Q")&&pending.isEmpty()&&viewer.isEmpty()){
            pendingBinding=p.net.mediaBinding(from);if(pendingBinding==null)return;
            pending=from;expire=p.now+30000;
            p.notify(from,"Wants to watch your next game","Game Center");
        }else if(msg.equals("X")){
            if(watch.equals(from))stopWatching(p,false);
            if(viewer.equals(from))stop(p);
            if(pending.equals(from))pending="";
        }else if(msg.startsWith("S")){
            String[] t=msg.substring(1).split(",");if(t.length!=games.size())return;
            int[] values=new int[games.size()];
            for(int i=0;i<values.length;i++){if(!t[i].matches("[0-9]{1,8}"))return;values[i]=Integer.parseInt(t[i]);}
            scores.put(from,values);
        }else if(msg.startsWith("F")&&current(p,watch,watchBinding)&&watch.equals(from)&&p.page.equals("Game Center")&&mode.equals("Watch")&&!receivingFrame){
            long account=p.net.accountEpoch,session=watchSession;receivingFrame=true;await=p.now+12000;
            codec.submit(()->{
                try{
                    var decoded=Comms.decode(Base64.getDecoder().decode(msg.substring(1)),192);
                    synchronized(this){if(session==watchSession&&account==p.net.accountEpoch&&watch.equals(from)&&current(p,watch,watchBinding))feed=decoded;}
                }catch(Exception ignored){}finally{receivingFrame=false;}
            });
        }
    }
    void leave(Phone p,String nextPage){
        if(p.game()&&!nextPage.equals(p.page))endRound(p);
        if(p.page.equals("Game Center")){
            stopWatching(p,true);mode="";sending="";
        }
    }
    private void set(Phone p,String s){mode=s;p.scroll=0;p.limit=0;}
    boolean back(Phone p){
        if(!p.page.equals("Game Center")||mode.isEmpty())return false;
        stopWatching(p,true);set(p,"");return true;
    }
    private void choose(Phone p,int i){
        String game=games.get(i);
        if(i>=Games.TITLES.length){boolean resume=p.arcade.minimized;p.open("Arcade");if(!resume)p.arcade.selected=i-Games.TITLES.length;}
        else{if(!p.installed(game))p.album.set("hide."+game,false);p.open(game);}
    }
    private void card(Phone p,String title,int y,String desc,String value){
        p.rect(14,y,332,69,16,p.tile);p.text(p.fit(title,Math.max(30,293-p.width(value,-14)),-16),29,y+23,-16,p.ink);
        p.text(p.fit(desc,304,13),29,y+47,13,p.sub);p.right(value,332,y+23,-14,p.accent);
    }
    void draw(Phone p){
        if(p.page.equals("Wallet")){wallet(p);return;}
        p.title(mode.isEmpty()?"Game Center":mode);
        if(mode.equals("Cup")){cup(p);return;}
        if(mode.equals("Replay")||mode.equals("Watch")){
            boolean live=mode.equals("Watch");
            BufferedImage b=null;
            if(live)b=watch.isEmpty()?null:feed;
            else if(!last.isEmpty()){frame=(int)Math.floorMod((p.now-clipStart)/250,last.size());b=last.get(frame);}
            p.rect(12,118,336,403,17,0x10182d);
            if(b!=null){
                double scale=Math.min(328d/b.getWidth(),391d/b.getHeight());
                int w=Math.max(1,(int)(scale*b.getWidth())),h=Math.max(1,(int)(scale*b.getHeight()));
                p.g.drawImage(b,(360-w)/2,319-h/2,w,h,null);
            }else p.mid(watch.isEmpty()?"Stream ended":"Waiting for their game…",180,306,15,WHITE);
            p.mid(p.fit(live?p.displayPeer(watch):replayGame+"   ·   "+(frame+1)+" / "+last.size(),312,-15),180,97,-15,p.ink);
            p.button(live?"Stop watching":"Done",32,550,296,43,BLUE,p::back);return;
        }
        if(mode.equals("Share")||mode.equals("Challenge")||mode.equals("Send records")||mode.equals("Spectate")){
            p.mid(mode.equals("Spectate")?"The player must agree to share their game.":"Choose a friend",180,109,14,p.sub);
            int y=142-p.scroll;
            for(String who:p.net.contacts){
                if(!mode.equals("Share")&&!p.net.present.contains(who))continue;
                if(y>=131&&y<=558)p.row(y,p.fit(p.displayPeer(who),180,16),mode.equals("Spectate")?"Request":"Choose",()->{
                    if(!p.net.online||!Circle.member(p,who)){p.info("Friend unavailable");return;}
                    if(mode.equals("Spectate")){
                        Object binding=p.net.mediaBinding(who);
                        if(!p.net.boundMedia(new Wire.P("GAME",who,"GC:Q"),binding)){p.info("Couldn’t send request");return;}
                        watchBinding=binding;watchSession++;watch=who;await=p.now+90000;feed=null;set(p,"Watch");
                    }
                    else if(mode.equals("Share")){
                        String text=sending;p.thread(who);if(p.get("chat."+who).isBlank())p.inputs.put("chat."+who,text);else p.info("Finish your current draft first");
                    }else if(mode.equals("Challenge"))p.openAs("Play",who);
                    else{
                        var values=new StringJoiner(",");
                        for(int j=0;j<games.size();j++)values.add(""+Math.clamp(val(p,"best"+j),0,99999999));
                        String data="GC:S"+values;
                        if(!p.net.boundMedia(new Wire.P("GAME",who,data),p.net.mediaBinding(who))){
                            p.info(p.net.cloudMode&&data.length()>200?"Scores not sent. Check both versions.":"Couldn’t send scores");return;
                        }
                        set(p,"");p.info("Personal bests queued");
                    }
                });
                y+=53;
            }
            if(y+p.scroll==142)p.mid("No eligible friends",180,267,16,p.sub);
            p.limit=Math.max(0,y+p.scroll-594);return;
        }
        for(int i=0;i<4;i++){
            int n=i,x=12+i*85;
            p.rect(x,87,82,32,12,i==tab?BLUE:p.tile);p.mid(sections[i],x+41,103,-13,i==tab?WHITE:p.sub);
            p.hit(x,86,82,36,()->{tab=n;p.scroll=0;});
        }
        if(tab==0){
            p.rect(14,134,332,105,22,0x282459);p.person(p.net.me,55,180,26);
            p.text(p.net.me,94,165,-20,WHITE);p.text(val(p,"played")+" plays    "+val(p,"wins")+" wins    "+coins(p)+" coins",94,199,14,0xc9c6ff);
            if(!pending.isEmpty()){
                String asking=pending;
                card(p,p.displayPeer(asking),250,"Share game only for up to 5 min?","Observer");
                long request=expire;
                p.button("Decline",18,324,152,36,0x737989,()->{if(request==expire&&asking.equals(pending)){p.net.game(asking,"GC:X");pending="";}});
                p.button("Allow",182,324,161,36,BLUE,()->{if(p.focused&&!p.net.incoming&&!p.alarm&&request==expire&&p.now<request&&Circle.connected(p,asking)&&asking.equals(pending)&&current(p,asking,pendingBinding)){broadcast++;broadcastBinding=pendingBinding;viewer=asking;pending="";until=p.now+300000;}});
            }else{
                card(p,games.get(daily()),250,"Daily challenge   ·   Finish one round",today().equals(p.album.get("center.daily",""))?"Claimed":"+30 coins");
                p.hit(14,250,332,69,()->choose(p,daily()));
                if(!viewer.isEmpty())p.button(p.fit("Stop sharing with "+p.displayPeer(viewer),302,-14),15,325,330,37,RED,()->stop(p));
                else p.mid("Tap today’s challenge to play",180,344,14,p.sub);
            }
            p.row(372,"Four-player cup","Local",()->set(p,"Cup"));
            p.row(427,"Watch a friend","Live",()->set(p,"Spectate"));
            p.row(482,"Challenge a friend","Invite",()->set(p,"Challenge"));
            p.row(537,"Wallet & trophies",coins(p)+" coins",()->p.open("Wallet"));return;
        }
        if(tab==1){
            int y=134-p.scroll;
            for(int i=0;i<games.size();i++){
                int n=i;
                if(y>=123&&y<549){card(p,games.get(i),y,val(p,"plays"+i)+" plays   ·   "+val(p,"wins"+i)+" wins","Best "+val(p,"best"+i));p.hit(14,y,332,69,()->choose(p,n));}
                y+=75;
            }
            p.limit=Math.max(0,y+p.scroll-573);return;
        }
        if(tab==2){
            p.row(139,games.get(selection),"Next game",()->{selection=(selection+1)%games.size();p.scroll=0;});
            p.button("Share personal bests",16,196,328,40,BLUE,()->set(p,"Send records"));
            p.mid("Scores are shared by friends this session.",180,260,13,p.sub);
            Map<String,Integer> ranking=new TreeMap<>();ranking.put(p.net.me,val(p,"best"+selection));
            scores.forEach((who,values)->ranking.put(who,values[selection]));
            int y=285-p.scroll,place=0;
            for(var row:ranking.entrySet().stream().sorted(Map.Entry.<String,Integer>comparingByValue().reversed()).toList()){
                place++;if(y>=270&&y<560){p.rect(15,y,330,44,13,p.tile);p.text(p.fit(place+"    "+p.displayPeer(row.getKey()),204,-16),32,y+22,-16,p.ink);p.right(""+row.getValue(),329,y+22,-16,p.accent);}y+=51;
            }p.limit=Math.max(0,y+p.scroll-580);return;
        }
        p.button(last.isEmpty()?"No replay yet":"Replay last round · "+replayGame,15,137,330,40,last.isEmpty()?0x767783:BLUE,()->{if(!last.isEmpty()){clipStart=p.now;set(p,"Replay");}});
        p.mid("Recent games   ·   Tap a score to share",180,202,14,p.sub);
        int y=226-p.scroll;
        for(String r:p.album.get("center.history","").split("\n")){
            String[] parts=r.split("[|]");if(parts.length!=3)continue;
            if(y>=215&&y<=542){card(p,parts[0],y,parts[1],parts[2]);p.hit(14,y,332,69,()->share(p,parts[0]+" · "+parts[1]));}y+=75;
        }p.limit=Math.max(0,y+p.scroll-566);
    }
    private void wallet(Phone p){
        p.title("Wallet");
        p.rect(14,97,332,135,22,0x103d38);p.text("POCKET     /     ARCADE",36,127,-13,0x8bdfc0);
        p.text(coins(p)+" coins",36,173,-32,WHITE);p.text("Earned in games · No cash value",36,210,14,0xaff2d5);
        p.text("Trophies",19,266,-20,p.ink);
        String[] medals={"First play","10 wins","Social"};boolean[] earned={val(p,"played")>0,val(p,"wins")>=10,val(p,"social")>0};
        for(int i=0;i<3;i++){int x=70+i*110;p.dot(x,311,24,earned[i]?0xffc650:p.line);p.mid(earned[i]?"★":"•",x,311,-20,earned[i]?0x894401:p.sub);p.mid(medals[i],x,350,-13,p.ink);}
        p.text("Case finishes",19,388,-19,p.ink);
        int[] rgb={0x238d72,0xc44aef,0xf67836};String[] title={"Jade","Orchid","Sunset"};
        for(int i=0;i<3;i++){
            int k=i,cost=25*(k+1);p.row(407+i*54,title[i],owned(p,i)?"Equip":cost+" coins",()->{
                if(!owned(p,k)){if(coins(p)<cost){p.info("Play a few more games first");return;}add(p,"coins",-cost);p.album.set("reward."+k,true);}
                p.caseRgb=rgb[k];p.album.set("case",p.caseRgb);p.info(title[k]+" equipped");
            });p.dot(215,430+i*54,10,rgb[i]);
        }
    }
    private void cup(Phone p){
        String a=p.album.get("cup.a",""),b=p.album.get("cup.b",""),c=p.album.get("cup.c","");
        String left=a.isEmpty()?"Player 1":b.isEmpty()?"Player 3":a;
        String right=a.isEmpty()?"Player 2":b.isEmpty()?"Player 4":b;
        p.mid("LOCAL TOURNAMENT",180,117,-15,p.sub);
        p.mid(c.isEmpty()?left+"   vs   "+right:c+" wins!",180,171,-24,p.ink);
        card(p,"Semifinal 1",215,"Player 1 vs Player 2",a);card(p,"Semifinal 2",294,"Player 3 vs Player 4",b);
        if(c.isEmpty()){
            p.button("Play Checkers",16,381,328,42,BLUE,()->choose(p,games.indexOf("Checkers")));
            p.mid("Return here to select the winner",180,451,14,p.sub);
            String key=a.isEmpty()?"cup.a":b.isEmpty()?"cup.b":"cup.c";
            p.button(left,16,476,158,42,0x318875,()->p.album.set(key,left));
            p.button(right,185,476,158,42,0x318875,()->p.album.set(key,right));
        }
        p.button("Reset bracket",22,554,316,41,0x676b80,()->{for(String s:List.of("a","b","c"))p.album.set("cup."+s,"");});
    }
    public void close(){codec.shutdownNow();}
}
