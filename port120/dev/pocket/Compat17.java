package dev.pocket;

import java.util.*;
import java.util.concurrent.ThreadFactory;

/** Bridge Java 17's platform threads and collection APIs without changing the shared source. */
final class Compat17 {
    static int clamp(long x,int low,int high){return (int)Math.min(high,Math.max(low,x));}
    static long clamp(long x,long low,long high){return Math.min(high,Math.max(low,x));}
    static float clamp(float x,float low,float high){return Math.min(high,Math.max(low,x));}
    static double clamp(double x,double low,double high){return Math.min(high,Math.max(low,x));}
    static <T> T last(List<T> list){return list.get(list.size()-1);}
    static <K,V> void push(LinkedHashMap<K,V> m,K k,V v){
        LinkedHashMap<K,V> old=new LinkedHashMap<>(m);
        old.remove(k);m.clear();m.put(k,v);m.putAll(old);
    }
    static <K,V> void pop(LinkedHashMap<K,V> m){
        Iterator<K> it=m.keySet().iterator();
        while(it.hasNext())it.next();it.remove();
    }
    static Thread spawn(Runnable task){return new Compat17().start(task);}
    private String name="Pocket worker";
    Compat17 name(String value){name=value;return this;}
    Compat17 daemon(){return this;}
    Thread unstarted(Runnable task){
        Thread t=new Thread(task,name);t.setDaemon(true);return t;
    }
    Thread start(Runnable task){Thread t=unstarted(task);t.start();return t;}
    ThreadFactory factory(){return this::unstarted;}
}
