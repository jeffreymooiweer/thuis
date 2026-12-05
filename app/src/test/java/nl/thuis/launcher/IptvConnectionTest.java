package nl.thuis.launcher;

import org.json.*;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.Config;
import static org.junit.Assert.*;
import java.io.*;
import java.net.*;
import java.lang.reflect.*;
import java.util.*;
import java.util.concurrent.atomic.*;
import java.util.zip.GZIPOutputStream;

@RunWith(RobolectricTestRunner.class) @Config(sdk=34)
public class IptvConnectionTest {
    @Test public void providerAndXmltvUseTheirOwnAgentsAndCompressedGuidesAreDecoded()throws Exception {
        AtomicReference<String> agent=new AtomicReference<>(),authorization=new AtomicReference<>();
        ServerSocket server=new ServerSocket(0,5,InetAddress.getByName("127.0.0.1"));
        Thread worker=new Thread(()->{while(!server.isClosed())try(Socket socket=server.accept()){
            BufferedReader reader=new BufferedReader(new InputStreamReader(socket.getInputStream(),"US-ASCII"));String line;agent.set(null);authorization.set(null);
            while((line=reader.readLine())!=null&&!line.isEmpty()){if(line.toLowerCase(Locale.ROOT).startsWith("user-agent:"))agent.set(line.substring(11).trim());if(line.toLowerCase(Locale.ROOT).startsWith("authorization:"))authorization.set(line.substring(14).trim());}
            ByteArrayOutputStream compressed=new ByteArrayOutputStream();try(GZIPOutputStream out=new GZIPOutputStream(compressed)){out.write("<tv/>".getBytes("UTF-8"));}byte[] bytes=compressed.toByteArray();OutputStream response=socket.getOutputStream();response.write(("HTTP/1.1 200 OK\r\nContent-Length: "+bytes.length+"\r\nConnection: close\r\n\r\n").getBytes("US-ASCII"));response.write(bytes);response.flush();
        }catch(IOException ignored){}});worker.setDaemon(true);worker.start();
        try{String url="http://127.0.0.1:"+server.getLocalPort()+"/guide.xml";
            LiveTvClient.Source s=new LiveTvClient.Source(new JSONObject().put("id","test").put("type","xtream").put("url",url).put("user","private").put("password","secret").put("userAgent","ProviderClient").put("epgUserAgent","GuideClient"));
            HttpURLConnection connection=LiveTvClient.connect(url,Collections.emptyMap(),s);connection.disconnect();assertEquals("ProviderClient",agent.get());assertNull(authorization.get());
            LiveTvClient client=new LiveTvClient(RuntimeEnvironment.getApplication(),null,null,null);Method method=LiveTvClient.class.getDeclaredMethod("openGuide",LiveTvClient.Source.class,String.class);method.setAccessible(true);
            try(InputStream in=(InputStream)method.invoke(client,s,url);ByteArrayOutputStream out=new ByteArrayOutputStream()){byte[] buffer=new byte[64];int n;while((n=in.read(buffer))!=-1)out.write(buffer,0,n);assertEquals("<tv/>",out.toString("UTF-8"));}
            assertEquals("GuideClient",agent.get());assertNull(authorization.get());
            s.config.remove("epgUserAgent");try(InputStream in=(InputStream)method.invoke(client,s,url)){assertTrue(in.read()>=0);}assertEquals("ProviderClient",agent.get());
        }finally{server.close();worker.join(1000);}
    }
}
