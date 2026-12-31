package dev.pocket;

import java.text.Normalizer;
import java.util.Locale;
import java.util.regex.Pattern;

/** Private address-book labels. Only a stable, raw contact ID leaves the UI. */
final class ContactNames {
    static final String FIELD="contact.localName";
    private static final int MAX=32;
    private static final Pattern NUMBER=Pattern.compile("[1-9][0-9]{6}");
    private static final Pattern SPACE=Pattern.compile("[\\p{Zs}\\s]+");
    private record Edit(String peer,String key,long account,String original) {}
    private Edit edit;
    private boolean reset;

    private static String key(Phone p,String id){
        Comms n=p.net;
        if(id==null||id.isEmpty()||id.equals(n.me)||!n.contacts.contains(id)||n.blocked.contains(id)||!Wire.name(id))return "";
        if(n.cloudMode){
            String number=n.number;
            if(!NUMBER.matcher(number).matches()||id.length()!=8||!NUMBER.matcher(id.substring(1)).matches())return "";
            // Cloud.incoming uses N when this contact's P-number equals our Minecraft username.
            if(id.charAt(0)!='P'&&!(id.charAt(0)=='N'&&n.me.equals("P"+id.substring(1))))return "";
            return "contact.name.cloud."+n.me+"."+number+"."+id;
        }
        return "contact.name.local."+n.contactDomain+"."+n.me+"."+id;
    }
    private static String clean(String raw){
        if(raw==null||raw.length()>180)return "";
        String value=SPACE.matcher(Normalizer.normalize(raw,Normalizer.Form.NFC)).replaceAll(" ").strip();
        if(value.isEmpty()||value.codePointCount(0,value.length())>MAX)return "";
        boolean visible=false;
        for(int i=0;i<value.length();){
            int cp=value.codePointAt(i);i+=Character.charCount(cp);
            int type=Character.getType(cp);
            if(type==Character.CONTROL||type==Character.SURROGATE||type==Character.LINE_SEPARATOR||
                    type==Character.PARAGRAPH_SEPARATOR||type==Character.FORMAT&&cp!=0x200d)return "";
            if(type!=Character.FORMAT&&type!=Character.NON_SPACING_MARK&&type!=Character.ENCLOSING_MARK&&
                    !Character.isWhitespace(cp)&&cp!=0x2800&&cp!=0x3164)visible=true;
        }
        return visible?value:"";
    }
    static String label(Phone p,String peer){
        String field=key(p,peer);
        return field.isEmpty()?"":clean(p.album.get(field,""));
    }
    static String identity(Phone p,String peer){
        String raw=p.originalPeer(peer);
        String number=Phone.formatNumber(p.net.numbers.get(peer));
        return number.isEmpty()||raw.equals(number)?raw:raw+"   ·   "+number;
    }
    boolean editing(){return edit!=null;}
    private boolean current(Phone p,Edit shown){
        return shown!=null&&edit==shown&&p.page.equals("Contact")&&shown.peer.equals(p.peer)
                &&shown.account==p.net.accountEpoch&&shown.key.equals(key(p,shown.peer))
                &&shown.original.equals(label(p,shown.peer));
    }
    private void begin(Phone p,String who,String field,long account){
        if(!p.page.equals("Contact")||!who.equals(p.peer)||p.net.incoming||p.alarm||p.shell.guarded(p)||
                field.isEmpty()||!field.equals(key(p,who))||p.net.accountEpoch!=account)return;
        edit=new Edit(who,field,account,label(p,who));
        reset=false;p.inputs.put(FIELD,edit.original);p.input=FIELD;p.select=!edit.original.isEmpty();p.ready=false;
    }
    boolean cancel(Phone p){
        if(edit==null)return false;
        edit=null;reset=false;p.inputs.remove(FIELD);
        if(p.input.equals(FIELD))p.input="";
        p.select=false;p.ready=false;return true;
    }
    void save(Phone p){save(p,edit);}
    private void save(Phone p,Edit shown){
        if(shown==null||shown!=edit||p.net.incoming||p.alarm||p.shell.guarded(p))return;
        String raw=p.get(FIELD),value=clean(raw);
        boolean clear=reset&&raw.isEmpty()&&!shown.original.isEmpty();
        if(!clear&&value.isEmpty())return;
        synchronized(p.net){
            if(!current(p,shown)){cancel(p);p.info("Open this contact again to edit it.");return;}
            if(clear||!shown.original.equals(value))p.album.set(shown.key,clear?null:value);
        }
        cancel(p);
    }
    void heading(Phone p){
        p.title("Contact");
        String who=p.peer,field=key(p,who),alias=label(p,who);
        long account=p.net.accountEpoch;
        if(!field.isEmpty())AppPanel.link(p,"Edit",340,54,p.accent,()->begin(p,who,field,account));
        p.person(who,180,133,43);
        p.mid(p.fit(p.displayPeer(who),319,-23),180,198,-23,p.ink);
        String original=identity(p,who);
        if(!alias.isEmpty()||!original.equals(p.originalPeer(who)))p.mid(p.fit(original,308,14),180,222,14,p.sub);
    }
    void editor(Phone p){
        Edit shown=edit;
        if(!current(p,shown)){
            p.title("Edit contact");p.mid("Contact changed",180,216,-21,p.ink);
            p.mid("Reopen the contact to edit its name.",180,251,15,p.sub);
            AppPanel.action(p,"Done",16,310,328,p.accent,()->cancel(p));return;
        }
        String raw=p.get(FIELD),value=clean(raw);
        if(!raw.isEmpty())reset=false;
        boolean valid=!value.isEmpty()||reset;
        p.mid("Edit contact",180,54,-19,p.ink);
        p.text("Cancel",16,54,16,p.accent);p.hit(4,31,84,46,()->cancel(p));
        p.right("Save",342,54,-16,valid?p.accent:p.sub);
        if(valid)p.hit(275,31,81,46,()->save(p,shown));
        p.person(shown.peer,180,144,45);
        p.mid(p.fit(identity(p,shown.peer),314,-19),180,219,-19,p.ink);
        p.mid(p.net.cloudMode?"Pocket number":"Minecraft contact",180,243,14,p.sub);
        p.text("Display name",20,293,-15,p.ink);
        String counted=value.isEmpty()?raw.strip():value;
        int count=counted.codePointCount(0,counted.length());
        p.right(count+" / "+MAX,338,293,14,count>MAX?Display.RED:p.sub);
        p.field(FIELD,reset?p.originalPeer(shown.peer):"Name on this phone",16,313,328);
        if(!valid&&!raw.isEmpty()){
            p.text(count>MAX?"Use up to 32 characters.":"Enter a name using visible characters.",20,379,14,Display.RED);
        }else{
            p.text(reset?"Save to restore the original name.":"Only you see this name.",20,379,14,p.sub);
        }
        if(!shown.original.isEmpty()&&!reset){
            AppPanel.action(p,"Use original name",16,419,328,p.accent,()->{
                if(!current(p,shown))return;
                p.inputs.remove(FIELD);reset=true;p.input=FIELD;p.select=false;
            });
        }
    }
}
