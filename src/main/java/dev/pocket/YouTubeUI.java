package dev.pocket;

import java.awt.image.BufferedImage;
import java.net.URI;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.function.Supplier;

/** User-operated YouTube webpage, running in a separate temporary browser profile. */
final class YouTubeUI implements AutoCloseable {
    static final URI HOME=URI.create("https://m.youtube.com/");
    static final int TOP=138;
    static URI searchUrl(String query){
        String q=query.strip();
        return q.isEmpty()?HOME:URI.create("https://m.youtube.com/results?search_query="+URLEncoder.encode(q,StandardCharsets.UTF_8));
    }
    static boolean youtubeUrl(URI uri){
        if(uri==null||!"https".equalsIgnoreCase(uri.getScheme())||uri.getUserInfo()!=null||uri.getPort()!=-1&&uri.getPort()!=443)return false;
        String host=uri.getHost();
        if(host==null)return false;
        host=host.toLowerCase(Locale.ROOT);
        return host.equals("youtube.com")||host.endsWith(".youtube.com");
    }
    Supplier<GoogleView.View> factory=()->new GoogleView.Browser("YouTube",95);
    GoogleView.View view;
    URI last;
    void navigate(URI url){
        if(!youtubeUrl(url))return;
        if(view!=null&&view.failed()){view.close();view=null;}
        if(view==null)view=factory.get();
        last=url;view.search(url);
    }
    void search(Phone p){
        p.input="";navigate(searchUrl(p.get("youtube.query")));
    }
    void external(Phone p){
        URI current=view==null?null:view.currentUrl();
        URI url=youtubeUrl(current)?current:youtubeUrl(last)?last:searchUrl(p.get("youtube.query"));
        p.openWeb.accept(url);
    }
    void draw(Phone p){
        p.title("YouTube");GoogleView.zoomButtons(p,view);
        if(view!=null&&view.frame()!=null){
            p.rect(83,31,141,49,0,p.paper);p.mid("YouTube",129,54,-17,p.ink);
            GoogleView.reloadButton(p,view);
        }
        p.field("youtube.query","Search YouTube",12,85,260);
        p.button("Go",278,86,70,40,0xe02436,()->search(p));
        BufferedImage img=view==null?null:view.frame();
        if(img!=null){
            GoogleView.drawFrame(p,img,TOP);GoogleView.busyHint(p,view);
        }else{
            p.rect(0,TOP,360,450,0,p.tile);
            p.icon("YouTube",180,223,84);
            p.mid("YouTube",180,285,-24,p.ink);
            p.mid(p.fit(view==null?"Search for videos or open YouTube":view.status(),334,14),180,325,14,p.sub);
            if(view==null)p.button("Open YouTube",92,358,176,38,0xe02436,()->navigate(HOME));
            else if(view.failed()&&last!=null)p.button("Try again",92,358,176,38,0xe02436,()->navigate(last));
            else p.mid("Use your browser if playback is unavailable.",180,356,13,p.sub);
            p.mid("Separate browser profile. No offline downloads.",180,411,13,p.sub);
        }
        p.button("< Page",10,592,78,29,0x677789,()->{if(view!=null)view.back();});
        p.button("Home",94,592,72,29,0x677789,()->navigate(HOME));
        p.button("Open in browser",173,592,177,29,0x677789,()->external(p));
    }
    boolean click(Phone p,int x,int y){
        if(view!=null&&view.frame()!=null&&x>=0&&x<GoogleView.WIDTH&&y>=TOP&&y<TOP+GoogleView.HEIGHT){
            p.input="youtube.web";p.select=false;view.click(x,y-TOP);return true;
        }
        return false;
    }
    void scroll(double n){if(view!=null)view.scroll(n);}
    void text(String value){if(view!=null)view.text(value);}
    void key(int key,boolean ctrl,String paste){if(view!=null)view.key(key,ctrl,paste);}
    public void close(){if(view!=null){view.close();view=null;}last=null;}
}
