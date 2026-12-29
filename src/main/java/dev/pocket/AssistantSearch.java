package dev.pocket;

import com.google.gson.*;
import java.io.IOException;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.TimeUnit;

/** One explicit Google search, in a fresh browser profile. Results are inert, public page text. */
final class AssistantSearch {
    static final URI HOME=URI.create("https://www.google.com/");
    static final int LIMIT=6, QUERY_LIMIT=240;
    static final int TITLE_LIMIT=160,SNIPPET_LIMIT=360;

    record Hit(String title,URI url,String snippet){}
    record Result(List<Hit> results,String status,URI fallback){
        Result{results=List.copyOf(results);}
    }
    @FunctionalInterface interface Backend{JsonObject get(URI url)throws Exception;}
    final Backend backend;
    AssistantSearch(){this(uri->readPage(uri,false));}
    AssistantSearch(Backend backend){this.backend=Objects.requireNonNull(backend);}

    Result search(String query)throws Exception{
        String q=query==null?"":query.strip();
        q=q.replaceAll("[\\p{Cc}]"," ").strip();
        if(q.isEmpty())return new Result(List.of(),"Enter something to search for.",HOME);
        if(q.length()>QUERY_LIMIT)return new Result(List.of(),"Keep searches under "+QUERY_LIMIT+" characters.",HOME);
        URI url=GoogleView.searchUrl(q);
        try{
            return parse(backend.get(url),url);
        }catch(InterruptedException e){throw e;}
        catch(Exception e){
            if(Thread.currentThread().isInterrupted())throw new InterruptedException();
            return new Result(List.of(),"Search is unavailable. Open Google in your browser.",url);
        }
    }

    static String clean(String s,int limit){
        if(s==null)return "";
        String trimmed=s.replaceAll("[\\p{Cc}\\p{Cf}]"," ").replaceAll("\\s+"," ").strip();
        if(trimmed.length()<=limit)return trimmed;
        int end=limit;
        if(Character.isHighSurrogate(trimmed.charAt(end-1)))end--;
        return trimmed.substring(0,end).stripTrailing();
    }
    static String value(JsonObject j,String key){
        JsonElement el=j==null?null:j.get(key);
        return el!=null&&el.isJsonPrimitive()&&el.getAsJsonPrimitive().isString()?el.getAsString():"";
    }
    static boolean googleHost(String h){
        return h!=null&&(h.equalsIgnoreCase("google.com")||h.toLowerCase(Locale.ROOT).endsWith(".google.com"));
    }
    static URI destination(String raw){
        if(raw==null||raw.length()>2048)return null;
        try{
            URI uri=URI.create(raw.strip());
            if(!uri.isAbsolute()&&raw.startsWith("/url?"))uri=HOME.resolve(uri);
            if(googleHost(uri.getHost())&&"/url".equals(uri.getPath())){
                String query=uri.getRawQuery();
                if(query==null)return null;
                String embedded=null;
                for(String part:query.split("&")){
                    int eq=part.indexOf('=');
                    if(eq<0)continue;
                    String name=part.substring(0,eq);
                    if(name.equals("q")||name.equals("url")){embedded=URLDecoder.decode(part.substring(eq+1),StandardCharsets.UTF_8);break;}
                }
                if(embedded==null||embedded.length()>2048)return null;
                uri=URI.create(embedded);
            }
            String protocol=uri.getScheme(),host=uri.getHost();
            if(host==null||protocol==null||uri.getUserInfo()!=null||!protocol.equalsIgnoreCase("https")&&!protocol.equalsIgnoreCase("http"))return null;
            if(uri.getPort()!=-1&&uri.getPort()!=80&&uri.getPort()!=443)return null;
            host=host.toLowerCase(Locale.ROOT);
            // No literal IPs, unqualified/local destinations, or Google control pages.
            if(host.indexOf('.')<0||host.contains(":")||host.matches("[0-9.]+")||host.endsWith(".local")||host.endsWith(".localhost")
                ||host.endsWith(".internal")||host.endsWith(".lan")||host.endsWith(".home")||host.endsWith(".test")||host.endsWith(".onion")
                ||host.endsWith("."))return null;
            if(googleHost(host)&&("/url".equals(uri.getPath())||"/search".equals(uri.getPath())||uri.getPath().startsWith("/sorry")))return null;
            return uri;
        }catch(IllegalArgumentException e){return null;}
    }

    static Result parse(JsonObject payload,URI fallback){
        String phase=value(payload,"phase");
        if(phase.equals("verification"))return new Result(List.of(),"Google requests human verification. Open in browser.",fallback);
        if(phase.equals("consent"))return new Result(List.of(),"Google needs consent or sign-in. Open in browser.",fallback);
        if(phase.equals("unavailable"))return new Result(List.of(),"Search is unavailable. Open Google in your browser.",fallback);
        ArrayList<Hit> hits=new ArrayList<>();
        Set<URI> seen=new HashSet<>();
        JsonElement entries=payload==null?null:payload.get("hits");
        if(entries!=null&&entries.isJsonArray()){
            for(JsonElement el:entries.getAsJsonArray()){
                if(!el.isJsonObject())continue;
                JsonObject row=el.getAsJsonObject();
                URI url=destination(value(row,"url"));
                String title=clean(value(row,"title"),TITLE_LIMIT);
                String snippet=clean(value(row,"snippet"),SNIPPET_LIMIT);
                if(url==null||title.isEmpty()||!seen.add(url))continue;
                hits.add(new Hit(title,url,snippet));
                if(hits.size()>=LIMIT)break;
            }
        }
        return new Result(hits,hits.isEmpty()?"No readable results. Open Google in your browser.":"",fallback);
    }

    /** Reads only rendered result headings, anchors and visible adjacent snippet text. */
    static final String EXTRACT="""
            (() => {
              const visible = el => {
                if (!el || !el.getClientRects().length || el.closest('[hidden],[aria-hidden="true"]')) return false;
                const s=getComputedStyle(el);
                return s.display !== 'none' && s.visibility !== 'hidden' && s.opacity !== '0';
              };
              const txt = el => visible(el) ? String(el.innerText || '').trim().replace(/\\s+/g,' ') : '';
              const hits=[];
              const bodyText=(document.body?.innerText||'').slice(0,4000).toLowerCase();
              const where=location.hostname.toLowerCase();
              const path=location.pathname;
              if(path.startsWith('/sorry') || document.querySelector('#captcha-form, form[action*="/sorry/"]') ||
                 (document.querySelector('iframe[src*="/recaptcha/"]')&&bodyText.includes('unusual traffic')))
                return {phase:'verification',hits};
              if(where==='consent.google.com'||where==='accounts.google.com'||
                (document.querySelector('form[action*="consent.google"]')&&bodyText.includes('before you continue')))
                return {phase:'consent',hits};
              for(const h of document.querySelectorAll('h3')){
                if(!visible(h) || h.closest('[data-text-ad], .uEierd, [aria-label="Ads"], [aria-label="Sponsored"]')) continue;
                const a=h.closest('a[href]')||h.parentElement?.querySelector('a[href]');
                if(!a||!visible(a)) continue;
                const title=txt(h);
                const url=a.href;
                if(!title||!url) continue;
                const block=h.closest('.MjjYud,.g,.tF2Cxc,article,[data-result]')||a.parentElement;
                let snippet='';
                if(block){
                  for(const k of block.querySelectorAll('.VwiC3b,.IsZvec,[data-sncf],.description,[data-snippet]')){
                    const t=txt(k);
                    if(t && t!==title){snippet=t;break;}
                  }
                }
                hits.push({title:title.slice(0,160),url:url.slice(0,2048),snippet:snippet.slice(0,360)});
                if(hits.length>=12) break;
              }
              if(hits.length)return {phase:'results',hits};
              if(document.readyState==='complete'&&(/did not match any documents|no results found/.test(bodyText)))return {phase:'empty',hits};
              return {phase:'loading',hits};
            })()
            """;

    static JsonObject readPage(URI url,boolean localFixture)throws Exception{
        // Production calls use the explicit, encoded Google search URI. Local fixture is test-only.
        if(localFixture){
            if(!"file".equals(url.getScheme()))throw new IOException("Expected local fixture");
        }else if(!"https".equals(url.getScheme())||!"www.google.com".equals(url.getHost())||!"/search".equals(url.getPath()))
            throw new IOException("Google search required");
        String executable=GoogleView.findBrowser();
        if(executable==null)return GoogleView.obj("phase","unavailable");
        Path profile=null;
        Process process=null;
        GoogleView.CDP browser=null,page=null;
        try{
            profile=Files.createTempDirectory("pocket-assistant-");
            process=GoogleView.launch(executable,profile);
            int port=awaitPort(profile,12);
            if(port<=0)return GoogleView.obj("phase","unavailable");
            String base="http://127.0.0.1:"+port;
            browser=browser(base,port);
            browser.call("Browser.setDownloadBehavior",GoogleView.obj("behavior","deny"));
            JsonArray pages=GoogleView.read(base+"/json/list").getAsJsonArray();
            for(JsonElement element:pages){
                JsonObject target=element.getAsJsonObject();
                if("page".equals(value(target,"type"))&&"about:blank".equals(value(target,"url"))){
                    page=new GoogleView.CDP(GoogleView.localSocket(value(target,"webSocketDebuggerUrl"),port));break;
                }
            }
            if(page==null)return GoogleView.obj("phase","unavailable");
            page.call("Page.enable",GoogleView.obj());
            // User's normal browser profile is never accessed. No clicks, logins, form submission, or result following.
            JsonObject navigation=page.call("Page.navigate",GoogleView.obj("url",url.toString()));
            if(navigation!=null&&navigation.has("errorText"))return GoogleView.obj("phase","unavailable");
            long end=System.nanoTime()+TimeUnit.SECONDS.toNanos(12);
            while(System.nanoTime()<end){
                Thread.sleep(350);
                JsonObject history=page.call("Page.getNavigationHistory",GoogleView.obj());
                JsonObject current=history.getAsJsonArray("entries").get(history.get("currentIndex").getAsInt()).getAsJsonObject();
                URI actual=URI.create(value(current,"url"));
                if(actual.toString().equals("about:blank"))continue;
                if(!localFixture){
                    if(!googleHost(actual.getHost()))return GoogleView.obj("phase","unavailable");
                    if(actual.getPath().startsWith("/sorry"))return GoogleView.obj("phase","verification");
                    if("consent.google.com".equals(actual.getHost())||"accounts.google.com".equals(actual.getHost()))return GoogleView.obj("phase","consent");
                }else if(!"file".equals(actual.getScheme()))return GoogleView.obj("phase","unavailable");
                JsonObject eval=page.call("Runtime.evaluate",GoogleView.obj("expression",EXTRACT,"returnByValue",true,"silent",true));
                if(eval==null||eval.has("exceptionDetails"))continue;
                JsonElement result=eval.getAsJsonObject("result").get("value");
                if(result==null||!result.isJsonObject())continue;
                JsonObject data=result.getAsJsonObject();
                if(!value(data,"phase").equals("loading"))return data;
            }
            return GoogleView.obj("phase","empty");
        }finally{
            GoogleView.closePrivateBrowser(profile,process,browser,page);
        }
    }

    private static GoogleView.CDP browser(String base,int port)throws Exception{
        JsonObject version=GoogleView.read(base+"/json/version").getAsJsonObject();
        return new GoogleView.CDP(GoogleView.localSocket(value(version,"webSocketDebuggerUrl"),port));
    }

    private static int awaitPort(Path profile,int timeoutSeconds)throws InterruptedException{
        long end=System.nanoTime()+TimeUnit.SECONDS.toNanos(timeoutSeconds);
        Path path=profile.resolve("DevToolsActivePort");
        while(System.nanoTime()<end){
            try{
                if(Files.isRegularFile(path,LinkOption.NOFOLLOW_LINKS)){
                    List<String> lines=Files.readAllLines(path);
                    if(lines.size()>=2){
                        int port=Integer.parseInt(lines.getFirst());
                        if(port>0&&port<=65535)return port;
                    }
                }
            }catch(IOException|NumberFormatException ignored){}
            Thread.sleep(75);
        }
        return -1;
    }
}
