package dev.pocket;

import java.io.IOException;
import java.nio.file.Path;

/** Optional named-account enrollment on an operator's existing TLS relay. No network IO. */
public final class RelayInvite {
    private RelayInvite(){}
    record Details(String host,int port,String name,String token,String pin){
        public String toString(){return "Private Pocket invitation";}
    }
    static Details parse(String code,String name)throws IOException{
        if(code==null||code.length()>240)throw invalid();
        String[] parts=code.strip().split("\\|",-1);
        if(parts.length!=6||!"pocket-tls1".equals(parts[0])||!Wire.name(name)||!name.equals(parts[3])
            ||!parts[1].matches("(?=.{4,48}$)(?:[A-Za-z0-9](?:[A-Za-z0-9-]*[A-Za-z0-9])?\\.)+[A-Za-z]{2,24}")
            ||!parts[2].matches("[1-9][0-9]{0,4}")||Integer.parseInt(parts[2])>65535
            ||!parts[4].matches("[a-zA-Z0-9_-]{43}")||!parts[5].matches("[a-fA-F0-9]{64}"))throw invalid();
        return new Details(parts[1],Integer.parseInt(parts[2]),parts[3],parts[4],parts[5]);
    }
    private static IOException invalid(){return new IOException("Invalid TLS invite or player name");}
    static String create(Path dir,String name,String host,String port,String fingerprint)throws IOException{
        String prefix="pocket-tls1|"+host+"|"+port+"|"+name+"|";
        String suffix="|"+fingerprint.replace(":","");
        parse(prefix+"A".repeat(43)+suffix,name);
        return prefix+Relay.provision(dir,name)+suffix;
    }
    public static void main(String[] args)throws IOException{
        if(args.length!=4){
            System.out.println("Usage while stopped: java -cp relay.jar dev.pocket.RelayInvite NAME DOMAIN PORT CERT_SHA256");
            return;
        }
        System.out.println("Send this private invite only to the named player. Restart the TLS relay.");
        System.out.println(create(Path.of("pocket-relay"),args[0],args[1],args[2],args[3]));
    }
}