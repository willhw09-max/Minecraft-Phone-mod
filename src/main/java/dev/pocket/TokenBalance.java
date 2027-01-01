package dev.pocket;

import java.io.IOException;
import java.time.Instant;
import java.time.YearMonth;
import java.time.ZoneOffset;
import java.util.regex.Pattern;

/** Read-only server snapshot. The phone never grants credits or estimates accepted packets. */
record TokenBalance(String month,int usedFrames) {
    static final int TOKENS=400,PER_TOKEN=500,MAX_FRAMES=TOKENS*PER_TOKEN;
    private static final Pattern DATA=Pattern.compile(
        "([1-9][0-9]{3}-(?:0[1-9]|1[0-2])),"+TOKENS+","+PER_TOKEN+",(0|[1-9][0-9]{0,5})");

    static TokenBalance parse(String data,long serverMillis,TokenBalance previous)throws IOException{
        var fields=DATA.matcher(data);
        if(!fields.matches())throw new IOException("Invalid usage");
        String month=fields.group(1);
        int used=Integer.parseInt(fields.group(2));
        YearMonth period=YearMonth.from(Instant.ofEpochMilli(serverMillis).atZone(ZoneOffset.UTC));
        if(!month.equals(period.toString())||used>MAX_FRAMES)throw new IOException("Invalid usage");
        if(previous!=null){
            if(month.equals(previous.month)){
                if(used<previous.usedFrames)throw new IOException("Regressive usage");
            }else if(!previous.month.equals(period.minusMonths(1).toString())){
                throw new IOException("Invalid usage rollover");
            }
        }
        return new TokenBalance(month,used);
    }

    // Two 25-second heartbeats plus a grace period. Never show last month's balance after reset.
    long freshnessMillis(long serverMillis){
        long reset=YearMonth.parse(month).plusMonths(1).atDay(1).atStartOfDay(ZoneOffset.UTC)
            .toInstant().toEpochMilli();
        return Math.min(60_000L,reset-serverMillis);
    }
}
