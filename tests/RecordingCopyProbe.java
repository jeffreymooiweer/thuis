package nl.thuis.launcher;

import java.io.*;
import java.net.*;
import java.util.concurrent.atomic.AtomicBoolean;

/** Host-only byte-copy probe; its caller serves generated video on loopback. */
public final class RecordingCopyProbe {
    public static void main(String[] args)throws Exception{
        if(!new URL(args[0]).getHost().equals("127.0.0.1"))throw new IllegalArgumentException("Loopback fixture only");
        long expected=Long.parseLong(args[2]);AtomicBoolean running=new AtomicBoolean(true);long[] received={0};
        RecordingStream recorder=new RecordingStream(url->{HttpURLConnection c=(HttpURLConnection)new URL(url).openConnection();c.setConnectTimeout(3000);c.setReadTimeout(3000);return c;},new RecordingStream.Control(){
            public boolean running(){return running.get();}
            public void bytes(long count){received[0]=count;if(count>=expected)running.set(false);}
        });
        try(OutputStream out=new FileOutputStream(args[1])){recorder.record(args[0],out);}
        if(received[0]!=expected)throw new AssertionError("Wrong saved length: "+received[0]+" / "+expected);
        System.out.println("Saved "+received[0]+" bytes of generated video.");
    }
}
