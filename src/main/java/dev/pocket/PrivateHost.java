package dev.pocket;

import java.io.IOException;
import java.io.InputStream;
import java.net.BindException;
import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.NetworkInterface;
import java.net.SocketException;
import java.nio.channels.FileChannel;
import java.nio.channels.OverlappingFileLockException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.security.KeyStore;
import java.security.SecureRandom;
import java.util.Arrays;
import java.util.Base64;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.TimeUnit;
import javax.net.ssl.KeyManagerFactory;
import javax.net.ssl.SSLContext;

/** Explicitly started LAN relay. The caller owns this session and closes it on stop or disconnect. */
final class PrivateHost implements AutoCloseable {
    private final Relay relay;
    private final Path folder;
    private volatile PeerHub pairs;
    private final FileChannel lease;
    private final String owner,host,pin;
    private String localInvite;

    record Invite(String host,int port,String name,String token,String pin){
        @Override public String toString(){return "Pocket invite [private]";}
    }
    private record Identity(SSLContext context,String pin){}

    // Reject shorthand and leading zeros. Parsing an invitation must never resolve a hostname.
    static Inet4Address numeric(String value,boolean vpn) throws IOException{
        if(value==null||value.length()>15||!value.matches("(?:[0-9]{1,3}\\.){3}[0-9]{1,3}"))
            throw new IOException("Expected a private IPv4 address");
        String[] parts=value.split("\\.");
        byte[] octets=new byte[4];
        for(int i=0;i<4;i++){
            int n=Integer.parseInt(parts[i]);
            if(n>255||parts[i].length()>1&&parts[i].startsWith("0"))
                throw new IOException("Invalid IPv4 address");
            octets[i]=(byte)n;
        }
        Inet4Address ip=(Inet4Address)InetAddress.getByAddress(octets);
        if(vpn?!shared(ip):!ip.isSiteLocalAddress())throw new IOException("Choose a private network address");
        return ip;
    }

    // Shared address space alone is not evidence of a VPN. Host selection
    // also requires a matching local adapter and user confirmation.
    private static boolean shared(Inet4Address ip){
        byte[] b=ip.getAddress();
        return b[0]==100&&(b[1]&0xc0)==0x40;
    }
    static boolean overlay(String address){
        if(address==null||!address.startsWith("100."))return false;
        try{return shared(numeric(address,true));}catch(IOException ex){return false;}
    }
    static boolean recognizedAdapter(String label){
        if(label==null)return false;
        String name=label.toLowerCase(Locale.ROOT);
        return name.contains("tailscale")||name.contains("zerotier")||name.contains("wireguard");
    }
    static List<String> addresses(){
        var found=new LinkedHashSet<String>();
        var vpn=new LinkedHashSet<String>();
        try{
            for(var nic:Collections.list(NetworkInterface.getNetworkInterfaces())){
                try{
                    if(!nic.isUp()||nic.isLoopback())continue;
                    for(var ip:Collections.list(nic.getInetAddresses())){
                        if(!(ip instanceof Inet4Address v4))continue;
                        if(ip.isSiteLocalAddress())found.add(ip.getHostAddress());
                        else if(shared(v4)&&(recognizedAdapter(nic.getDisplayName())||recognizedAdapter(nic.getName())))
                            vpn.add(ip.getHostAddress());
                    }
                }catch(SocketException ignored){/* Interface changed during enumeration. */}
            }
        }catch(SocketException|SecurityException ignored){return List.of();}
        found.addAll(vpn);
        return List.copyOf(found);
    }

    static Invite parse(String pasted,String myName) throws IOException{
        if(pasted==null||pasted.length()>280)throw new IOException("Invalid Pocket invitation");
        String[] f=pasted.strip().split("\\|",-1);
        if(f.length!=6||(!f[0].equals("pocket1")&&!f[0].equals("pocket-vpn1"))||!Wire.name(f[3])||
                !f[2].matches("[1-9][0-9]{0,4}")||!f[4].matches("[A-Za-z0-9_-]{43}")||
                !f[5].matches("[0-9a-fA-F]{64}"))throw new IOException("Invalid Pocket invitation");
        numeric(f[1],f[0].equals("pocket-vpn1"));
        int p=Integer.parseInt(f[2]);
        if(p>65535)throw new IOException("Invalid host port");
        if(!f[3].equals(myName))throw new IOException("Invite is for a different player");
        return new Invite(f[1],p,f[3],f[4],f[5].toLowerCase(Locale.ROOT));
    }

    /** Key generation and filesystem work belong on the caller's worker thread. */
    static PrivateHost start(Path directory,String hostName,String address) throws Exception{
        Inet4Address local=numeric(address,overlay(address));
        if(!addresses().contains(address))throw new IOException("LAN address no longer available");
        return bind(directory,hostName,local,24751);
    }

    private static PrivateHost bind(Path directory,String name,Inet4Address address,int preferred) throws Exception{
        if(!Wire.name(name))throw new IOException("Invalid host player name");
        Path folder=directory.resolve("owner-"+name.toLowerCase(Locale.ROOT));
        Files.createDirectories(folder);
        FileChannel lease=FileChannel.open(folder.resolve("hosting.lock"),StandardOpenOption.CREATE,StandardOpenOption.WRITE);
        Relay relay=null;
        boolean owned=false;
        try{
            try{
                if(lease.tryLock()==null)throw new IOException("Already hosting for this account");
            }catch(OverlappingFileLockException busy){throw new IOException("Already hosting for this account");}
            Identity identity=identity(folder,address.getHostAddress());
            if(Thread.currentThread().isInterrupted())throw new InterruptedException();
            String ownerToken=Relay.newHostSession(folder,name);
            try{relay=new Relay(folder,address,preferred,identity.context());}
            catch(BindException busy){
                if(preferred==0)throw busy;
                relay=new Relay(folder,address,0,identity.context());
            }
            PrivateHost result=new PrivateHost(folder,relay,lease,address.getHostAddress(),identity.pin(),name,ownerToken);
            Thread.ofVirtual().name("Pocket private relay").start(relay::run);
            owned=true;
            return result;
        }finally{
            if(!owned){
                try{if(relay!=null)relay.close();}finally{lease.close();}
            }
        }
    }

    private PrivateHost(Path folder,Relay relay,FileChannel lease,String host,String pin,String owner,String token){
        this.folder=folder;this.relay=relay;this.lease=lease;this.host=host;this.pin=pin;this.owner=owner;
        localInvite=encode(owner,token);
    }
    private String encode(String name,String token){
        return (overlay(host)?"pocket-vpn1|":"pocket1|")+host+"|"+port()+"|"+name+"|"+token+"|"+pin;
    }
    int port(){return relay.port();}
    synchronized String ownerInvite(){return localInvite;}
    synchronized String invite(String exactUsername) throws IOException{
        if(localInvite.isEmpty())throw new IOException("Hosting stopped");
        if(!Wire.name(exactUsername)||owner.equalsIgnoreCase(exactUsername))
            throw new IOException("Enter a guest's exact player name");
        return encode(exactUsername,relay.invite(exactUsername));
    }
    synchronized PeerHub enablePairs()throws Exception{
        if(localInvite.isEmpty())throw new IOException("Host stopped");
        if(pairs==null)pairs=new PeerHub(folder,owner,InetAddress.getByName(host),relay);
        return pairs;
    }
    PeerHub pairs(){return pairs;}
    @Override public synchronized void close(){
        if(localInvite.isEmpty())return;
        localInvite="";
        if(pairs!=null){pairs.close();pairs=null;}
        try{relay.close();}finally{try{lease.close();}catch(IOException ignored){}}
    }

    private static Identity identity(Path folder,String ip) throws Exception{
        byte[] random=new byte[32];new SecureRandom().nextBytes(random);
        char[] pass=Base64.getUrlEncoder().withoutPadding().encodeToString(random).toCharArray();
        try{
            byte[] store=keyStore(folder,ip,pass,false);
            KeyStore keys=KeyStore.getInstance("PKCS12");
            try(var file=new java.io.ByteArrayInputStream(store)){keys.load(file,pass);}
            KeyManagerFactory managers=KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm());
            managers.init(keys,pass);
            SSLContext context=SSLContext.getInstance("TLS");
            context.init(managers.getKeyManagers(),null,null);
            return new Identity(context,Wire.fingerprint(keys.getCertificate("pocket")));
        }finally{Arrays.fill(pass,'\0');Arrays.fill(random,(byte)0);}
    }
    static byte[] keyStore(Path folder,String ip,char[] pass,boolean device)throws Exception{
        Path javaBin=Path.of(System.getProperty("java.home"),"bin");
        Path tool=javaBin.resolve(java.io.File.separatorChar=='\\'?"keytool.exe":"keytool");
        if(!Files.isRegularFile(tool)||!Files.isExecutable(tool))throw new IOException("Java keytool unavailable");
        Path temp=Files.createTempDirectory(folder,"session-");
        Path store=temp.resolve("identity.p12");
        try{
            ProcessBuilder task=new ProcessBuilder(tool.toString(),"-genkeypair","-alias","pocket",
                    "-keyalg","EC","-groupname","secp256r1","-sigalg","SHA256withECDSA",
                    "-dname","CN=Pocket","-ext","SAN=ip:"+ip,"-ext",device?"EKU=serverAuth,clientAuth":"EKU=serverAuth",
                    "-validity",device?"3650":"30","-storetype","PKCS12","-keystore",store.toAbsolutePath().toString(),
                    "-storepass:env","POCKET_KEY_PASS","-noprompt");
            task.redirectOutput(ProcessBuilder.Redirect.DISCARD).redirectError(ProcessBuilder.Redirect.DISCARD);
            var env=task.environment();
            env.remove("JAVA_TOOL_OPTIONS");env.remove("_JAVA_OPTIONS");env.remove("JDK_JAVA_OPTIONS");
            env.put("POCKET_KEY_PASS",new String(pass));
            Process process;
            try{process=task.start();}finally{env.remove("POCKET_KEY_PASS");}
            try{
                process.getOutputStream().close();
                if(!process.waitFor(20,TimeUnit.SECONDS))throw new IOException("Creating the host certificate timed out");
                if(process.exitValue()!=0)throw new IOException("Unable to create host certificate");
            }finally{
                if(process.isAlive()){
                    process.destroyForcibly();
                    try{process.waitFor(3,TimeUnit.SECONDS);}
                    catch(InterruptedException interrupted){Thread.currentThread().interrupt();}
                }
            }
            return Files.readAllBytes(store);
        }finally{
            try{Files.deleteIfExists(store);}finally{Files.deleteIfExists(temp);}
        }
    }
}
