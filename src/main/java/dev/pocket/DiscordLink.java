package dev.pocket;

import java.io.*;
import java.net.URI;
import java.net.http.*;
import java.nio.charset.StandardCharsets;
import java.security.*;
import java.time.Duration;
import java.util.*;
import com.google.gson.*;

/** Discord pairing client. The local device credential goes only to the fixed service.
 * Call network methods on a background thread. Only the device holds the approval handle. */
final class DiscordLink {
    enum Action { CREATE, ATTACH, RESUME, RESTORE;
        String wire(){return name().toLowerCase(Locale.ROOT);}
    }
    enum Route { DISCORD, BROWSER }
    interface Transport {
        JsonObject post(String operation,String deviceKey,JsonObject message) throws Exception;
    }
    static final class Problem extends IOException {
        final int status;
        Problem(int status){super("Pocket link response "+status);this.status=status;}
    }
    static final class Attempt {
        final String code,phrase;
        final Action action;
        final Route route;
        private final String id;
        final long until;
        private Attempt(JsonObject payload,Action action,Route route)throws Problem{
            this.route=route;this.action=action;
            id=field(payload,"id","[0-9a-f]{48}");
            code=field(payload,"code","[0-9a-f]{4}(-[0-9a-f]{4}){2}");
            phrase=field(payload,"phrase","[0-9a-f]{8}");
            if(!payload.has("expires")||!payload.get("expires").isJsonPrimitive()||
              !payload.getAsJsonPrimitive("expires").isNumber())throw new Problem(502);
            long ms=payload.get("expires").getAsLong()-System.currentTimeMillis();
            if(ms<=0||ms>330000)throw new Problem(410);
            until=System.nanoTime()+Math.min(ms,300000L)*1_000_000L;
        }
        long remaining(){return Math.max(0,(until-System.nanoTime()+999999999L)/1000000000L);}
    }
    static final class Review {
        private final Attempt request;
        final Action action;
        final String account;
        private final String approval;
        private Review(Attempt request,JsonObject data)throws Problem{
            this.request=request;
            action=Action.valueOf(field(data,"action","create|attach|resume|restore").toUpperCase(Locale.ROOT));
            if((request.action!=action&&!(request.action==Action.CREATE&&action==Action.RESTORE&&request.route==Route.DISCORD))||
                !request.phrase.equals(field(data,"phrase","[0-9a-f]{8}")))throw new Problem(409);
            account=field(data,"account","@[A-Za-z0-9._]{2,32} \\([0-9]{4}\\)|Discord ending [0-9]{4}");
            approval=field(data,"approval","[0-9a-f]{48}");
        }
    }
    private final Transport transport;
    private final String deviceKey;
    private final URI origin;
    DiscordLink(URI origin,Transport transport,String isolatedKey){
        if(!origin.toASCIIString().matches("https://[a-z0-9][a-z0-9-]{0,61}\\.([a-z0-9-]+\\.)*[a-z]{2,}")||
            origin.getHost()==null)throw new IllegalArgumentException("Expected a fixed origin");
        this.origin=origin;this.transport=transport;
        if(!isolatedKey.matches("[a-f0-9]{64}"))throw new IllegalArgumentException("Invalid device");
        deviceKey=isolatedKey;
    }
    static DiscordLink service(URI fixed,String isolatedKey){
        if(!fixed.toASCIIString().equals("https://pocket-relay.worcesterwill1-3a3.workers.dev"))throw new IllegalArgumentException("Unexpected service");
        HttpClient http=HttpClient.newBuilder().followRedirects(HttpClient.Redirect.NEVER)
            .connectTimeout(Duration.ofSeconds(6)).build();
        return new DiscordLink(fixed,(operation,secret,payload)->{
            HttpRequest request=HttpRequest.newBuilder(fixed.resolve("/v1/"+operation))
              .header("Authorization","Bearer "+secret).header("Content-Type","application/json")
              .timeout(Duration.ofSeconds(9)).POST(HttpRequest.BodyPublishers.ofString(payload.toString())).build();
            HttpResponse<InputStream> res=http.send(request,HttpResponse.BodyHandlers.ofInputStream());
            try(InputStream input=res.body()){
                if(res.statusCode()!=200)throw new Problem(res.statusCode());
                if(!res.headers().firstValue("Content-Type").orElse("").split(";")[0].trim().equalsIgnoreCase("application/json"))throw new Problem(502);
                byte[] raw=input.readNBytes(4097);
                if(raw.length>4096)throw new Problem(502);
                return JsonParser.parseString(new String(raw,StandardCharsets.UTF_8)).getAsJsonObject();
            }
        },isolatedKey);
    }
    String testHash(){
        try{return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(deviceKey.getBytes(StandardCharsets.US_ASCII)));}
        catch(NoSuchAlgorithmException ex){throw new AssertionError(ex);}
    }
    URI browser(){return origin.resolve("/browser");}
    Action options()throws Exception{
        String mode=field(transport.post("options",deviceKey,new JsonObject()),"action","create|resume|attach");
        return Action.valueOf(mode.toUpperCase(Locale.ROOT));
    }
    private static String field(JsonObject body,String key,String pattern)throws Problem{
        var value=body.get(key);
        if(value==null||!value.isJsonPrimitive()||!value.getAsJsonPrimitive().isString()||
            !value.getAsString().matches(pattern))throw new Problem(502);
        return value.getAsString();
    }
    private static JsonObject packet(Attempt a){
        JsonObject body=new JsonObject();body.addProperty("id",a.id);return body;
    }
    Attempt start(Action action,Route route)throws Exception{
        JsonObject body=new JsonObject();
        body.addProperty("action",action.wire());body.addProperty("notice","discord-only-2");
        body.addProperty("route",route==Route.BROWSER?"browser":"discord");
        return new Attempt(transport.post("start",deviceKey,body),action,route);
    }
    Review status(Attempt a)throws Exception{
        if(a.remaining()==0)throw new Problem(410);
        var result=transport.post("status",deviceKey,packet(a));
        return field(result,"state","waiting|review").equals("waiting")?null:new Review(a,result);
    }
    static final class Verified {
        final String number,session,device;
        private Verified(String number,String session,String device){
            this.number=number;this.session=session;this.device=device;
        }
    }
    Verified confirm(Attempt a,Review review)throws Exception{
        if(review==null||review.request!=a||a.remaining()==0)throw new Problem(409);
        var data=packet(a);data.addProperty("phrase",a.phrase);data.addProperty("approval",review.approval);
        data.addProperty("action",review.action.wire());
        return verified(transport.post("confirm",deviceKey,data));
    }
    private JsonObject consent(){
        var data=new JsonObject();data.addProperty("notice","discord-only-2");return data;
    }
    Verified reconnect()throws Exception{
        return verified(transport.post("reconnect",deviceKey,consent()));
    }
    void forget()throws Exception{
        field(transport.post("forget",deviceKey,consent()),"state","forgotten");
    }
    private Verified verified(JsonObject result)throws Exception{
        field(result,"state","linked");
        return new Verified(field(result,"number","[1-9][0-9]{6}"),field(result,"grant","[a-f0-9]{64}"),deviceKey);
    }
    void cancel(Attempt a)throws Exception{
        field(transport.post("cancel",deviceKey,packet(a)),"state","canceled");
    }
}
