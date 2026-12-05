package nl.thuis.launcher;

import org.junit.*;
import java.io.*;
import java.net.*;
import java.util.*;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.junit.Assert.*;

public class RecordingStreamTest {
    @Test public void rejectsEncryptedFmp4AndSeparateAudio()throws Exception{
        for(String tag:new String[]{"#EXT-X-KEY:METHOD=AES-128,URI=\"key\"","#EXT-X-KEY:METHOD=SAMPLE-AES,URI=\"key\"","#EXT-X-MAP:URI=\"init.mp4\"","#EXT-X-BYTERANGE:10@0","#EXT-X-MEDIA:TYPE=AUDIO,URI=\"a.m3u8\""})try{RecordingStream.parse("#EXTM3U\n"+tag+"\nsegment.ts","https://fixture.test/live.m3u8");fail(tag);}catch(IOException expected){}
    }
    @Test public void hlsSequenceAndOriginResolutionAreStable()throws Exception{
        RecordingStream.Playlist p=RecordingStream.parse("#EXTM3U\n#EXT-X-MEDIA-SEQUENCE:91\n#EXT-X-TARGETDURATION:6\n#EXTINF:6,\na.ts\n#EXTINF:6,\nb.ts\n#EXT-X-ENDLIST","https://fixture.test/live/list.m3u8");assertEquals(91,p.segments.get(0).sequence);assertEquals(92,p.segments.get(1).sequence);assertEquals("https://fixture.test/live/a.ts",p.segments.get(0).url);assertEquals(6,p.target);assertTrue(p.ended);
    }
    private byte[] packets(){byte[] data=new byte[188*100];for(int n=0;n<data.length;n+=188){data[n]=0x47;data[n+1]=0x1f;data[n+2]=(byte)0xff;data[n+3]=0x10;}return data;}
    @Test public void directRecordingCopiesBytesUntilStopped()throws Exception{
        byte[] data=packets();ServerSocket server=new ServerSocket(0,1,InetAddress.getByName("127.0.0.1"));Thread responder=new Thread(()->{try(Socket socket=server.accept()){BufferedReader request=new BufferedReader(new InputStreamReader(socket.getInputStream()));String line;while((line=request.readLine())!=null&&!line.isEmpty()){}OutputStream reply=socket.getOutputStream();reply.write(("HTTP/1.1 200 OK\r\nContent-Type: video/mp2t\r\nContent-Length: "+data.length+"\r\nConnection: close\r\n\r\n").getBytes("US-ASCII"));reply.write(data);reply.flush();}catch(Exception e){throw new RuntimeException(e);}});responder.setDaemon(true);responder.start();
        AtomicBoolean running=new AtomicBoolean(true);ByteArrayOutputStream out=new ByteArrayOutputStream();try{RecordingStream recorder=new RecordingStream(url->(HttpURLConnection)new URL(url).openConnection(),new RecordingStream.Control(){public boolean running(){return running.get();}public void bytes(long n){if(n>=data.length)running.set(false);}});recorder.record("http://127.0.0.1:"+server.getLocalPort()+"/live.ts",out);assertArrayEquals(data,out.toByteArray());}finally{server.close();responder.join(2000);}
    }
    @Test public void neverWritesHtmlErrorAsVideo()throws Exception{try{RecordingStream.checkTs("<html>This is a login page</html>".getBytes(),32);fail();}catch(IOException expected){assertTrue(expected.getMessage().contains("format"));}}
}
