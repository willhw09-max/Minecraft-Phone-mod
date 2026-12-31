package dev.pocket;

import java.awt.*;
import java.awt.image.BufferedImage;
import java.net.URI;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.Set;
import java.util.function.Supplier;
import java.util.regex.Pattern;

/** A user-operated view of TikTok's own website. No credentials or posts stored by Pocket. */
final class TikTokUI implements AutoCloseable {
    static final URI HOME=URI.create("https://www.tiktok.com/");
    static final String QUERY="tiktok.query",WEB="tiktok.web";
    static final int TOP=138,PINK=0xe52450,BLACK=0x101115;
    static final Set<String> HOSTS=Set.of("tiktok.com","www.tiktok.com","m.tiktok.com","vm.tiktok.com","vt.tiktok.com");
    static final Pattern POST=Pattern.compile("^/(?:@[A-Za-z0-9._]+/(?:video|photo)|v|player/v1)/([0-9]{8,22})/?$");
    Supplier<GoogleView.View> factory=()->GoogleView.Browser.videoSite("TikTok");
    GoogleView.View view;
    URI last,post;
    final GoogleView.Surface surface=new GoogleView.Surface();
    static boolean allowed(URI u){
        return BrowserLinks.valid(u)&&"https".equalsIgnoreCase(u.getScheme())&&(u.getPort()==-1||u.getPort()==443)
                &&HOSTS.contains(u.getHost().toLowerCase(Locale.ROOT));
    }
    static URI destination(String query){
        String q=query.strip();
        if(q.isEmpty())return HOME;
        if(q.matches("@[A-Za-z0-9._]{1,32}"))return HOME.resolve(q);
        if(q.matches("(?i)(?:(?:www|vm|vt|m)\\.)?tiktok\\.com/.*"))q="https://"+q;
        // A colon in a title such as "Minecraft: Java" is ordinary search text.
        if(q.matches("(?i)^[a-z][a-z0-9+.-]*:.*")&&!q.matches("(?i)^[a-z0-9.-]+:\\s+[^/].*")||q.startsWith("//")){
            try{URI u=URI.create(q);return allowed(u)?u:null;}
            catch(IllegalArgumentException bad){return null;}
        }
        return HOME.resolve("search?q="+URLEncoder.encode(q,StandardCharsets.UTF_8));
    }
    static URI player(URI source){
        if(!allowed(source))return null;
        var m=POST.matcher(source.getRawPath());
        return m.matches()?HOME.resolve("player/v1/"+m.group(1)+"?controls=1&autoplay=0"):null;
    }
    void navigate(Phone p,URI u){
        if(!allowed(u)){p.info("Use an HTTPS TikTok link");return;}
        if(view!=null&&view.failed()){view.close();view=null;}
        if(view==null)view=factory.get();
        p.input="";p.select=false;
        if(!matchesSavedPost(u))post=null;
        last=u;view.search(u);
    }
    void search(Phone p){navigate(p,destination(p.get(QUERY)));}
    URI current(){
        URI u=view==null?null:view.currentUrl();
        return allowed(u)?u:last;
    }
    private boolean matchesSavedPost(URI u){
        URI saved=player(post);
        return saved!=null&&allowed(u)&&u.getRawPath().equals(saved.getRawPath());
    }
    void external(Phone p){
        URI u=p.input.equals(QUERY)||last==null?destination(p.get(QUERY)):current();
        if(matchesSavedPost(u))u=post;
        if(!allowed(u)){p.info("Use an HTTPS TikTok link");return;}
        p.openWeb.accept(u);
    }
    boolean live(){return view!=null&&view.frame()!=null&&allowed(view.currentUrl());}
    void draw(Phone p){
        p.title("TikTok");
        if(live()){
            p.rect(83,31,141,49,0,p.paper);p.mid("TikTok",127,54,-17,p.ink);
            GoogleView.reloadButton(p,view);GoogleView.zoomButtons(p,view);
        }
        p.field(QUERY,"Search, @user or paste a link",12,85,260);
        p.button("Go",278,86,70,40,PINK,()->search(p));
        BufferedImage frame=surface.draw(view);
        if(frame!=null&&live()){
            GoogleView.drawFrame(p,frame,TOP);GoogleView.busyHint(p,view);
        }else{
            p.rect(10,TOP,340,445,22,BLACK);
            p.icon("TikTok",180,223,87);
            p.mid("TikTok",180,293,-29,Display.WHITE);
            boolean outside=frame!=null&&!allowed(view.currentUrl());
            String hint=view==null?"Browse the official TikTok website":outside?"This page left TikTok.":view.status();
            p.mid(p.fit(hint,310,14),180,332,14,0xe0e2eb);
            if(view==null||view.failed()||outside)
                p.button(view==null?"Open TikTok":"Try again",68,360,224,45,PINK,()->navigate(p,last==null?HOME:last));
            else p.mid("Opening a temporary browser…",180,382,14,Display.WHITE);
            p.mid("Swipe or scroll through posts",180,454,-15,0x64f1ed);
            p.mid("Your in-game session ends when you leave.",180,488,13,0xced0da);
            p.mid("Use your browser for your usual account.",180,511,13,0xced0da);
        }
        if(view!=null)p.button("‹ Page",7,592,55,29,0x506280,()->{if(view!=null)view.back();});
        if(view!=null)p.button("Home",66,592,59,29,0x506280,()->{p.inputs.remove(QUERY);navigate(p,HOME);});
        URI u=current(),embedded=player(u);
        boolean inPlayer=matchesSavedPost(u);
        if(embedded!=null&&live()&&(inPlayer||!u.getPath().startsWith("/player/v1/"))){
            p.button(inPlayer?"Post":"Player",129,592,67,29,PINK,()->{
                if(inPlayer)navigate(p,post);else{post=u;navigate(p,embedded);}
            });
        }else if(live())p.button("Next",129,592,67,29,0x506280,()->scroll(-3));
        p.button(BrowserLinks.label(),200,592,153,29,0x506280,()->external(p));
    }
    boolean click(Phone p,int x,int y){
        if(!live()||x<0||x>=360||y<TOP||y>=TOP+450)return false;
        surface.begin(p,view,WEB,x,y-TOP);return true;
    }
    void release(int x,int y){if(live())surface.end(view,x,y-TOP,true);}
    boolean shortcut(String op){
        var site=view;
        if(site==null)return false;
        synchronized(site){
            if(site.failed()||!surface.valid(site)||!allowed(site.currentUrl()))return false;
            if(op.equals("play_pause"))return site.playerKey(GoogleView.PlayerKey.SPACE);
            // Use the same scroll amount as an upward swipe. The single-post player has no feed.
            if(site.currentUrl().getPath().startsWith("/player/"))return false;
            if(!op.equals("next")&&!op.equals("previous"))return false;
            site.scroll(op.equals("next")?-3:3);
            return true;
        }
    }
    void scroll(double n){if(live())view.scroll(n);}
    void text(String s){if(live())view.text(s);}
    void key(int key,boolean ctrl,String paste){if(live())view.key(key,ctrl,paste);}
    void leave(Phone p){p.inputs.remove(QUERY);close();}
    public void close(){surface.clear();if(view!=null)view.close();view=null;last=post=null;}
    static BufferedImage icon(){
        BufferedImage image=Display.canvas(192,192);Graphics2D g=image.createGraphics();g.scale(2,2);
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING,RenderingHints.VALUE_ANTIALIAS_ON);
        g.setColor(new Color(0x020205));g.fillRoundRect(0,0,96,96,23,23);
        for(int i=-1;i<=1;i++){
            int x=i==1?0:i==0?3:-3,y=x;
            g.setColor(new Color(i<0?0x26efec:i==0?0xff2654:0xffffff));
            g.setStroke(new BasicStroke(10,BasicStroke.CAP_BUTT,BasicStroke.JOIN_ROUND));
            g.drawArc(24+x,47+y,25,25,74,376-74);
            g.drawLine(49+x,60+y,49+x,18+y);
            g.drawArc(49+x,0+y,40,40,180,90);
        }
        g.dispose();return image;
    }
}
