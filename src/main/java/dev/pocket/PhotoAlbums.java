package dev.pocket;

import java.awt.*;
import java.awt.image.BufferedImage;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.List;
import java.util.concurrent.ConcurrentLinkedQueue;

/** Named albums are references to camera-roll files; private photos have a separate encrypted store. */
final class PhotoAlbums {
    final Album album;
    final PhotoVault vault;
    final ConcurrentLinkedQueue<Runnable> done=new ConcurrentLinkedQueue<>();
    List<PhotoVault.Item> hidden=List.of();
    private int pageIndex,pageCount=1;
    PhotoVault.Item selected;
    byte[] key;
    String current="";
    boolean busy,deleting;
    private record Deletion(BufferedImage photo,Path path,PhotoVault.Item hidden){}
    private Deletion pendingDelete;
    int epoch;
    PhotoAlbums(Album a){album=a;vault=new PhotoVault(a.dir);}
    static boolean privatePage(String name){return Set.of("Hidden Gate","Hide Gate","Hidden","Hidden Photo","Delete Hidden Photo","Change Password").contains(name);}
    static boolean passwordPage(String name){return Set.of("Hidden Gate","Hide Gate","Change Password").contains(name);}
    static String encoded(String name){return Base64.getUrlEncoder().withoutPadding().encodeToString(name.getBytes(StandardCharsets.UTF_8));}
    static String decoded(String s){try{return new String(Base64.getUrlDecoder().decode(s),StandardCharsets.UTF_8);}catch(IllegalArgumentException e){return "";}}
    String property(String n){return "photos.album."+encoded(n);}
    List<String> names(){
        ArrayList<String> result=new ArrayList<>();
        for(String k:album.prefs.stringPropertyNames())if(k.startsWith("photos.album.")){String n=decoded(k.substring(13));if(!n.isBlank())result.add(n);}
        result.sort(String.CASE_INSENSITIVE_ORDER);return result;
    }
    Set<String> members(String n){
        Set<String> set=new LinkedHashSet<>();for(String id:album.get(property(n),"").split(","))if(!id.isEmpty())set.add(id);return set;
    }
    String id(BufferedImage b){Path path=album.pathOf(b);return path==null?"":path.getFileName().toString();}
    List<BufferedImage> pictures(String name){
        var members=members(name);return album.pics.stream().filter(b->members.contains(id(b))).toList();
    }
    void create(Phone p){
        String name=p.get("album.name").strip();
        if(name.isEmpty()||name.length()>35||Set.of("hidden","library","all photos","videos").contains(name.toLowerCase(Locale.ROOT))||names().stream().anyMatch(n->n.equalsIgnoreCase(name))||names().size()>=50){
            p.info("Choose a unique name (1-35 characters)");return;
        }
        album.set(property(name),"");p.inputs.remove("album.name");p.back();p.info("Album created");
    }
    void toggle(Phone p,String name){
        String id=id(p.photo);if(id.isEmpty()){p.info("Save this photo to Library first");return;}
        Set<String> set=members(name);boolean added=set.add(id);if(!added)set.remove(id);
        album.set(property(name),String.join(",",set));p.info(added?"Added to "+name:"Removed from "+name);
    }
    void removeFromAlbums(String id){
        for(String n:names()){Set<String> set=members(n);if(set.remove(id))album.set(property(n),String.join(",",set));}
    }
    void clearPassword(Phone p){p.inputs.remove("hidden.pass");p.inputs.remove("hidden.confirm");if(p.input.startsWith("hidden."))p.input="";}
    void lock(Phone p){epoch++;clearPassword(p);if(key!=null)Arrays.fill(key,(byte)0);key=null;hidden=List.of();pageIndex=0;pageCount=1;selected=null;busy=false;}
    private void showPage(PhotoVault.Page page){
        hidden=page.items();pageIndex=page.index();pageCount=page.count();selected=null;
    }
    private void loadPage(Phone p,int index){
        if(key==null||busy||deleting)return;
        byte[] copy=key.clone();int ticket=epoch;busy=true;
        album.io.execute(()->{
            try{
                PhotoVault.Page page=vault.page(copy,index);
                done.add(()->{if(ticket==epoch){busy=false;showPage(page);p.scroll=0;p.ready=false;}});
            }catch(Exception e){
                done.add(()->{if(ticket==epoch){busy=false;p.info("Could not open this page");}});
            }finally{Arrays.fill(copy,(byte)0);}
        });
    }
    void leaving(Phone p,String next){
        if(p.page.equals("Delete Photo")||p.page.equals("Delete Hidden Photo"))pendingDelete=null;
        if(passwordPage(p.page)&&!p.page.equals(next))clearPassword(p);
        if(privatePage(p.page)&&!privatePage(next))lock(p);
    }
    void lockIfPrivate(Phone p){
        if(privatePage(p.page)){lock(p);p.home();p.open("Library");p.open("Albums");}
    }
    void tick(Phone p){for(Runnable r;(r=done.poll())!=null;)r.run();}
    void gate(Phone p,boolean hide){
        p.open(hide?"Hide Gate":"Hidden Gate");p.input="hidden.pass";
    }
    void gateDraw(Phone p){
        boolean setup=!vault.configured(),change=p.page.equals("Change Password");
        p.title(change?"Change password":setup?"Set password":"Hidden album");
        p.mid("Locked photos",180,131,-22,p.ink);
        p.mid(change?"Choose a new private password.":setup?"Choose a password to protect your photos.":"Enter your password to unlock.",180,166,15,p.sub);
        p.field("hidden.pass",setup||change?"New password":"Password",18,207,324);
        if(setup||change)p.field("hidden.confirm","Confirm password",18,261,324);
        p.button(busy?"Working...":change?"Change password":setup?"Set password":"Unlock",18,326,324,44,Display.BLUE,()->submit(p));
        if(setup||change){p.mid("At least 6 characters. No recovery if forgotten.",180,401,13,p.sub);p.mid("Hidden photos are encrypted on this computer.",180,426,13,p.sub);}
    }
    void submit(Phone p){
        if(busy||!passwordPage(p.page))return;
        boolean setup=!vault.configured(),change=p.page.equals("Change Password"),hide=p.page.equals("Hide Gate");
        char[] pass=p.get("hidden.pass").toCharArray(),confirm=p.get("hidden.confirm").toCharArray();
        if((setup||change)&&(!PhotoVault.validPassword(pass)||!Arrays.equals(pass,confirm))){Arrays.fill(pass,'\0');Arrays.fill(confirm,'\0');p.info("Use 6+ matching characters");return;}
        Arrays.fill(confirm,'\0');clearPassword(p);busy=true;int ticket=epoch;byte[] existing=change&&key!=null?key.clone():null;
        album.io.execute(()->{
            byte[] unlocked=null;PhotoVault.Page items=null;String error="";
            try{
                if(change){if(existing==null)throw new IllegalStateException();vault.wrap(existing,pass);}
                else{unlocked=setup?vault.create(pass):vault.unlock(pass);if(!hide)items=vault.page(unlocked,0);}
            }catch(Exception e){error=change||setup?"Could not save password":"Incorrect password or unreadable vault";}
            finally{Arrays.fill(pass,'\0');if(existing!=null)Arrays.fill(existing,(byte)0);}
            byte[] u=unlocked;PhotoVault.Page result=items;String problem=error;
            done.add(()->{
                if(ticket!=epoch){if(u!=null)Arrays.fill(u,(byte)0);return;}
                busy=false;
                if(!problem.isEmpty()){if(u!=null)Arrays.fill(u,(byte)0);p.info(problem);return;}
                if(change){p.back();p.info("Password changed");return;}
                if(key!=null)Arrays.fill(key,(byte)0);key=u;
                if(hide)hidePhoto(p);else{showPage(result);p.go("Hidden");}
            });
        });
    }
    void hidePhoto(Phone p){
        if(key==null||busy||deleting)return;
        BufferedImage photo=p.photo;Path path=photo==null?null:album.pathOf(photo);
        if(path==null){p.info("Save this photo first");return;}
        byte[] k=key.clone();int ticket=epoch;busy=true;String id=path.getFileName().toString();
        album.io.execute(()->{
            String error="";
            try{
                Album.checkedMedia(album.dir,"photos",path,".png");
                album.forgetLocation(photo,path);
                vault.hide(path,k);
                album.pics.remove(photo);album.photoPaths.remove(photo);
            }
            catch(Exception e){error="Could not hide photo";}
            finally{Arrays.fill(k,(byte)0);}
            String problem=error;
            done.add(()->{
                if(problem.isEmpty()){removeFromAlbums(id);p.recent.remove("Library");if(p.photo==photo){p.photo=null;p.photoOrigin="";if(p.page.equals("Photo"))p.go("Library");}}
                if(ticket!=epoch)return;busy=false;
                if(!problem.isEmpty()){p.info(problem);return;}
                p.photo=null;p.photoOrigin="";lock(p);p.home();p.open("Library");p.info("Photo moved to Hidden");
            });
        });
    }
    void restore(Phone p){
        if(key==null||selected==null||busy||deleting)return;
        PhotoVault.Item item=selected;byte[] k=key.clone();int ticket=epoch;busy=true;
        album.io.execute(()->{
            String error="";
            try{vault.restore(item.id(),album.dir.resolve("photos"),k);album.restored(album.dir.resolve("photos").resolve(item.id()),item.image());}
            catch(Exception e){error="Could not restore photo";}
            finally{Arrays.fill(k,(byte)0);}
            String problem=error;
            done.add(()->{
                if(ticket!=epoch)return;busy=false;
                if(!problem.isEmpty()){p.info(problem);return;}
                hidden=hidden.stream().filter(v->!v.id().equals(item.id())).toList();selected=null;
                if(p.page.equals("Hidden Photo"))p.back();
                if(pageCount>1)loadPage(p,pageIndex);
                p.info("Photo restored to Library");
            });
        });
    }
    void requestDelete(Phone p,boolean privatePhoto){
        if(deleting||busy)return;
        if(privatePhoto){
            if(!p.page.equals("Hidden Photo")||key==null||selected==null)return;
            pendingDelete=new Deletion(null,null,selected);
        }else{
            if(!p.page.equals("Photo")||p.photo==null||!p.photoOrigin.isEmpty())return;
            Path path=album.pathOf(p.photo);
            if(path==null||!album.pics.contains(p.photo))return;
            pendingDelete=new Deletion(p.photo,path,null);
        }
        p.open(privatePhoto?"Delete Hidden Photo":"Delete Photo");
    }
    void confirmDelete(Phone p){
        boolean privatePhoto=p.page.equals("Delete Hidden Photo");
        Deletion choice=pendingDelete;
        p.title("Delete photo");
        if(choice==null||privatePhoto&&key==null){p.mid("Photo unavailable",180,285,16,p.sub);return;}
        p.dot(180,164,39,0xffe4e7);
        p.mid("!",180,164,-36,Display.RED);
        p.mid("Delete this photo?",180,230,-22,p.ink);
        p.mid(privatePhoto?"It will be removed from Hidden.":"It will be removed from Library",180,274,15,p.sub);
        if(!privatePhoto)p.mid("and every photo album.",180,296,15,p.sub);
        p.mid("This cannot be undone.",180,336,15,p.sub);
        p.button(deleting?"Deleting...":"Delete permanently",28,388,304,48,Display.RED,()->deleteConfirmed(p));
        p.button("Cancel",28,452,304,44,0x687485,()->{if(!deleting)p.back();});
    }
    void deleteConfirmed(Phone p){
        Deletion choice=pendingDelete;
        if(choice==null||deleting||busy)return;
        boolean privatePhoto=choice.hidden()!=null;
        if(privatePhoto&&(!p.page.equals("Delete Hidden Photo")||key==null||selected!=choice.hidden()))return;
        if(!privatePhoto&&(!p.page.equals("Delete Photo")||p.photo!=choice.photo()))return;
        byte[] k=privatePhoto?key.clone():null;deleting=true;
        album.io.execute(()->{
            boolean success=false;
            try{
                if(privatePhoto)vault.delete(choice.hidden().id(),k);
                else album.delete(choice.photo(),choice.path());
                success=true;
            }catch(Exception ignored){}finally{if(k!=null)Arrays.fill(k,(byte)0);}
            boolean removed=success;
            done.add(()->{
                deleting=false;
                boolean stillConfirming=pendingDelete==choice;
                if(!removed){if(stillConfirming)p.info("Could not delete photo");return;}
                if(privatePhoto){
                    hidden=hidden.stream().filter(v->!v.id().equals(choice.hidden().id())).toList();
                    if(selected!=null&&selected.id().equals(choice.hidden().id()))selected=null;
                }else{
                    removeFromAlbums(choice.path().getFileName().toString());
                    p.recent.remove("Library");
                    if(p.photo==choice.photo()){p.photo=null;p.photoOrigin="";}
                }
                if(stillConfirming){p.back();p.back();}
                else if(privatePhoto&&p.page.equals("Hidden Photo")&&selected==null||!privatePhoto&&p.page.equals("Photo")&&p.photo==null)p.back();
                if(privatePhoto&&pageCount>1)loadPage(p,pageIndex);
                p.info("Photo deleted");
            });
        });
    }
    void albumIndex(Phone p){
        p.title("Albums");p.button("+ New",243,34,100,36,Display.BLUE,()->{p.open("New Album");p.input="album.name";});
        p.row(96,"All Photos",""+album.pics.size(),p::back);
        p.row(149,"Hidden","Locked",()->gate(p,false));p.text("MY ALBUMS",17,221,-13,p.sub);
        int top=241,y=top-p.scroll;Shape clip=p.g.getClip();p.g.clipRect(0,top,360,614-top);
        for(String n:names()){if(y>=top&&y+46<=614)p.row(y,p.fit(n,185,16),""+pictures(n).size(),()->{current=n;p.open("Photo Album");});y+=52;}
        p.g.setClip(clip);p.limit=Math.max(0,y+p.scroll-614);p.scroll=Math.min(p.limit,p.scroll);
        if(names().isEmpty())p.mid("Create an album with + New.",180,307,15,p.sub);
    }
    void newAlbum(Phone p){p.title("New album");p.field("album.name","Album name",18,129,324);p.button("Create",18,196,324,42,Display.BLUE,()->create(p));}
    void membership(Phone p){
        p.title("Add to album");p.row(94,"Hide photo","Locked",()->gate(p,true));
        int top=154,y=top-p.scroll;Shape clip=p.g.getClip();p.g.clipRect(0,top,360,614-top);
        for(String n:names()){if(y>=top&&y+46<=614)p.row(y,p.fit(n,185,16),members(n).contains(id(p.photo))?"Added":"Add",()->toggle(p,n));y+=52;}
        p.g.setClip(clip);p.limit=Math.max(0,y+p.scroll-614);p.scroll=Math.min(p.scroll,p.limit);
        if(names().isEmpty())p.mid("Create albums in Library > Albums.",180,231,14,p.sub);
    }
    void grid(Phone p){
        boolean privateGrid=p.page.equals("Hidden");
        p.title(privateGrid?"Hidden":p.fit(current,204,-19));
        if(privateGrid){
            if(key==null){p.mid("Album locked",180,284,-22,p.ink);p.button("Unlock",90,320,180,42,Display.BLUE,()->p.go("Hidden Gate"));return;}
            if(busy){p.mid("Opening photos…",180,285,16,p.sub);return;}
            p.button("Password",232,38,114,32,0x687485,()->{p.open("Change Password");p.input="hidden.pass";});
            if(pageCount>1){
                if(pageIndex>0)p.button("Previous",12,556,108,44,Display.BLUE,()->loadPage(p,pageIndex-1));
                p.mid((pageIndex+1)+" / "+pageCount,180,578,-15,p.ink);
                if(pageIndex+1<pageCount)p.button("Next",240,556,108,44,Display.BLUE,()->loadPage(p,pageIndex+1));
            }
        }
        List<BufferedImage> pictures=privateGrid?hidden.stream().map(PhotoVault.Item::image).toList():pictures(current);
        if(pictures.isEmpty()){p.mid("No photos yet",180,285,-21,p.ink);p.mid(privateGrid?"Hide photos from their Albums menu.":"Add photos using their Albums menu.",180,318,14,p.sub);}
        int top=91,columns=3,step=114,size=110;Shape clip=p.g.getClip();p.g.clipRect(0,top,360,614-top);
        for(int i=0;i<pictures.size();i++){BufferedImage b=pictures.get(i);int index=i,x=10+i%columns*step,y=top+i/columns*step-p.scroll;
            if(y+size<=top||y>=614)continue;p.cover(b,x,y,size,size,5);
            int y0=Math.max(y,top),y1=Math.min(614,y+size);
            p.hit(x,y0,size,y1-y0,()->{if(privateGrid){if(!busy&&key!=null&&index<hidden.size()&&hidden.get(index).image()==b){selected=hidden.get(index);p.open("Hidden Photo");}}else{p.photo=b;p.photoOrigin="";p.open("Photo");}});
        }
        p.g.setClip(clip);p.limit=Math.max(0,((pictures.size()+columns-1)/columns)*step-(614-top));p.scroll=Math.min(p.scroll,p.limit);
    }
    void hiddenPhoto(Phone p){
        p.title("Hidden photo");if(key==null||selected==null)return;
        p.button("Delete",265,34,81,36,Display.RED,()->requestDelete(p,true));
        BufferedImage b=selected.image();double scale=Math.min(350.0/b.getWidth(),440.0/b.getHeight());int w=(int)(b.getWidth()*scale),h=(int)(b.getHeight()*scale);
        p.g.drawImage(b,(360-w)/2,91+(440-h)/2,w,h,null);
        p.button(busy?"Restoring...":"Unhide to Library",30,556,300,44,Display.BLUE,()->restore(p));
    }
}
