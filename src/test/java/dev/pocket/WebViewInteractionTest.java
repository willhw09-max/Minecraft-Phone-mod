package dev.pocket;
import java.awt.image.BufferedImage;
import java.nio.file.*;
import java.util.function.BooleanSupplier;

/** Local-only end-to-end web view regression: screenshot pixels -> Phone.click -> CDP page navigation. */
public class WebViewInteractionTest {
    static void await(BooleanSupplier check,String label)throws Exception{
        long end=System.nanoTime()+18_000_000_000L;
        while(System.nanoTime()<end){if(check.getAsBoolean())return;Thread.sleep(20);}
        throw new AssertionError(label);
    }
    static int[] red(BufferedImage b){
        if(b==null)return null;long sx=0,sy=0,n=0;
        for(int y=0;y<b.getHeight();y+=2)for(int x=0;x<b.getWidth();x+=2){
            int rgb=b.getRGB(x,y);if((rgb>>16&255)>160&&(rgb>>8&255)<80&&(rgb&255)<80){sx+=x;sy+=y;n++;}
        }
        return n>30?new int[]{(int)(sx/n),(int)(sy/n)}:null;
    }
    static void one(Path dir,boolean youtube,boolean wide)throws Exception{
        Path file=dir.resolve("start.html"),done=dir.resolve("done.html");
        // Wide layout has no viewport meta and would be clipped at 1x zoom. The colored link
        // is located within the fitted viewport, then clicked at its actual visible pixels.
        Files.writeString(file,"<!doctype html>"+(wide?"":"<meta name='viewport' content='width=device-width, initial-scale=1'>")
            +"<style>body{margin:0;background:#eef9fb;"+(wide?"width:980px;":"")+"}a{position:absolute;left:"+(wide?620:67)+"px;top:"+(wide?220:70)+"px;width:150px;height:100px;background:#e52228;display:block}</style>"
            +"<a href='done.html' aria-label='Open local fixture'></a>");
        Files.writeString(done,"<!doctype html><meta name='viewport' content='width=device-width, initial-scale=1'><body style='background:green'>Local test destination</body>");
        GoogleView.Browser browser=new GoogleView.Browser(youtube?"YouTube":"Google",youtube?95:330);
        try(Phone p=new Phone(dir.resolve("phone"),"Fixture")){
            p.home();p.open(youtube?"YouTube":"Google");if(youtube)p.youtube.view=browser;else p.google.view=browser;
            long start=System.nanoTime();browser.search(file.toUri());
            await(()->red(browser.frame())!=null,"visible "+(wide?"wide":"mobile")+" fixture: "+browser.status());
            long initial=(System.nanoTime()-start)/1_000_000;
            BufferedImage frame=browser.frame();
            if(frame.getWidth()!=720||frame.getHeight()!=900)throw new AssertionError("backing image must be exactly 720x900");
            if(browser.sourceWidth!=720||browser.sourceHeight!=900)throw new AssertionError("CDP did not deliver native high-resolution pixels: "+browser.sourceWidth+"x"+browser.sourceHeight);
            if(!youtube){
                p.transition=p.wake=p.noteUntil=0;p.render();p.click(247,54,0);
                await(()->!browser.highDetail(),"Fast mode via Phone");
                p.render();p.click(247,54,0);
                await(()->browser.highDetail()&&browser.sourceWidth==720&&browser.sourceHeight==900,"return to HD after Fast");
                // Wait for next native capture and check that it remains in true HD.
                Thread.sleep(450);
                if(browser.sourceWidth!=720||browser.sourceHeight!=900)throw new AssertionError("stale Fast frame replaced HD");
                frame=browser.frame();
            }
            int[] pos=red(frame);pos[0]/=2;pos[1]/=2;
            p.transition=p.wake=p.noticeStart=p.noteUntil=0;p.render();
            long click=System.nanoTime();p.click(pos[0],138+pos[1],0);
            await(()->browser.currentUrl()!=null&&browser.currentUrl().getPath().endsWith("done.html"),"Phone.click should navigate visible "+(wide?"wide":"mobile")+" link at "+pos[0]+","+pos[1]);
            System.out.println((youtube?"YouTube":"Google")+" "+(wide?"wide":"mobile")+" viewport first paint="+initial+"ms click->navigate="+(System.nanoTime()-click)/1_000_000+"ms");
        }finally{
            browser.close();browser.worker.join(15000);
            if(browser.worker.isAlive())throw new AssertionError("isolated browser worker did not stop");
        }
    }
    static void form(Path dir,boolean youtube)throws Exception{
        Path file=dir.resolve("form.html"),done=dir.resolve("done.html");
        Files.writeString(file,"<!doctype html><meta name=viewport content='width=device-width, initial-scale=1'>"
            +"<style>body{margin:0;background:white}input{position:absolute;left:30px;top:65px;width:270px;height:55px;font-size:24px}</style>"
            +"<form action='done.html'><input name='q' aria-label='Search fixture'></form>");
        Files.writeString(done,"<!doctype html><meta name=viewport content='width=device-width'>Local result");
        GoogleView.Browser browser=new GoogleView.Browser(youtube?"YouTube":"Google",95);
        try(Phone p=new Phone(dir.resolve(youtube?"phone-form-yt":"phone-form-google"),"Fixture")){
            p.home();p.open(youtube?"YouTube":"Google");if(youtube)p.youtube.view=browser;else p.google.view=browser;
            browser.search(file.toUri());
            await(()->browser.frame()!=null,"form rendered: "+browser.status());
            // Let initial layout metrics settle before clicking the input at visible logical coordinates.
            Thread.sleep(400);p.transition=p.wake=p.noteUntil=0;p.render();p.click(150,138+94,0);
            p.type("wrong");p.key(65,true,"");p.type("iron pickaxz");p.key(259,false,"");p.type("e");p.key(257,false,"");
            await(()->browser.currentUrl()!=null&&browser.currentUrl().toString().contains("done.html?q=iron+pickaxe"),
                "web typing/backspace/select-all/Enter through Phone should submit form: "+browser.currentUrl());
            System.out.println((youtube?"YouTube":"Google")+" native browser form input passed");
        }finally{
            browser.close();browser.worker.join(15000);
            if(browser.worker.isAlive())throw new AssertionError("isolated form browser worker did not stop");
        }
    }
    static int motion(GoogleView.Browser browser,long millis)throws Exception{
        long until=System.nanoTime()+millis*1_000_000L;
        int changes=0,last=0;
        while(System.nanoTime()<until){
            BufferedImage image=browser.frame();
            if(image!=null){
                int color=image.getRGB(image.getWidth()/2,image.getHeight()/2);
                if(color!=last){changes++;last=color;}
            }
            Thread.sleep(3);
        }
        return changes;
    }
    static void stream(Path dir)throws Exception{
        Path animated=dir.resolve("moving.html"),next=dir.resolve("blue.html");
        Files.writeString(animated,"<!doctype html><meta name=viewport content='width=device-width,initial-scale=1'>"
            +"<body><script>let i=0;function paint(){document.body.style.background='rgb('+(i++%210+35)+',10,10)';"
            +"requestAnimationFrame(paint)}paint()</script>");
        Files.writeString(next,"<!doctype html><body style='background:blue'>Blue</body>");
        var b=new GoogleView.Browser("YouTube",40);
        try{
            b.search(animated.toUri());await(()->b.frame()!=null,"first animation frame");
            int hd=motion(b,2000);b.toggleDetail();
            await(()->!b.highDetail(),"select Fast");
            int fast=motion(b,2000);b.toggleDetail();
            await(()->b.highDetail()&&b.sourceWidth==720,"restore HD");
            System.out.println("Two seconds of synthetic local animation, HD "+hd+" changes, Fast "+fast+" changes");
            if(hd<5||fast<5)throw new AssertionError("stalled motion");
            b.search(animated.toUri());b.search(next.toUri());
            await(()->{var f=b.frame();return f!=null&&(f.getRGB(100,400)&255)>235&&(f.getRGB(100,400)>>16&255)<30;},"latest navigation paints");
            Thread.sleep(150);if((b.frame().getRGB(100,400)&255)<230)throw new AssertionError("stale frame");
            Files.writeString(next,"<!doctype html><body style='background:lime'>Green</body>");
            b.reload();
            await(()->{var f=b.frame();return f!=null&&((f.getRGB(100,400)>>8)&255)>230;},"reload paints updated page");
            b.back();await(()->animatedRed(b),"back restores earlier document");
            b.search(dir.resolve("missing-file.html").toUri());
            await(()->b.failed()&&b.frame()==null,"navigation failure clears stale image");
            if(b.status().contains(dir.toString()))throw new AssertionError("private file path in error");
        }finally{b.close();b.worker.join(18000);if(b.worker.isAlive())throw new AssertionError("stream still alive");}
    }
    static boolean animatedRed(GoogleView.Browser b){
        var f=b.frame();if(f==null)return false;
        int pixel=f.getRGB(f.getWidth()/2,f.getHeight()/2);return ((pixel>>16)&255)>30&&(pixel&255)<35;
    }
    public static void main(String[] args)throws Exception{
        if(!java.util.Arrays.asList(args).contains("--fixture")){
            System.out.println("WebViewInteractionTest: local Chromium fixture optional (--fixture)");
            return;
        }
        if(GoogleView.findBrowser()==null){System.out.println("WebViewInteractionTest: Chromium missing, skipped");return;}
        Path dir=Files.createTempDirectory("pocket-web-viewport-");
        try{
            one(dir,false,false);one(dir,true,true);form(dir,false);form(dir,true);stream(dir);
            System.out.println("WebViewInteractionTest: both real Phone click paths passed");
        }finally{
            try(var walk=Files.walk(dir)){for(Path p:walk.sorted(java.util.Comparator.reverseOrder()).toList())Files.deleteIfExists(p);}
        }
    }
}
