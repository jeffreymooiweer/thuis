package nl.thuis.launcher;

import android.content.*;
import android.os.*;
import org.json.*;
import org.junit.*;
import org.junit.rules.TemporaryFolder;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.android.controller.ServiceController;
import org.robolectric.annotation.*;
import java.io.*;
import java.net.*;
import java.lang.reflect.Field;
import java.util.*;
import java.util.concurrent.atomic.AtomicInteger;
import static org.junit.Assert.*;

/** Real service/connection/file lifecycle, using a loopback TS fixture only. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk=34,qualifiers="en-rGB")
@LooperMode(LooperMode.Mode.PAUSED)
public class RecordingServiceTest {
    @Rule public TemporaryFolder temp=new TemporaryFolder();
    private Context context;private RecordingManager manager;private LiveTvClient client;private LiveTvClient.Playback playback;
    private ServiceController<RecordingService> controller;private JSONObject row;private ServerSocket server;private volatile Socket socket;
    private final AtomicInteger connections=new AtomicInteger();
    private LiveTvDiskCache cache()throws Exception{return new LiveTvDiskCache(temp.newFolder(),1000000,20,100000,200000,0,LiveTvDiskCache.PLAIN,Runnable::run,System::currentTimeMillis);}
    private static void instance(Class<?> type,Object value)throws Exception{Field f=type.getDeclaredField("instance");f.setAccessible(true);f.set(null,value);}
    @Before public void setup()throws Exception{
        context=RuntimeEnvironment.getApplication();context.getSharedPreferences("recordings",0).edit().clear().commit();new File(context.getFilesDir(),"recordings-v1.json").delete();instance(RecordingManager.class,null);
        manager=RecordingManager.get(context);manager.store.chooseInternal();Shadows.shadowOf((PowerManager)context.getSystemService(Context.POWER_SERVICE)).setIsInteractive(true);
        server=new ServerSocket(0,1,InetAddress.getByName("127.0.0.1"));
        Thread responder=new Thread(()->{try(Socket accepted=server.accept()){socket=accepted;connections.incrementAndGet();BufferedReader input=new BufferedReader(new InputStreamReader(accepted.getInputStream()));String line;while((line=input.readLine())!=null&&!line.isEmpty()){}OutputStream out=accepted.getOutputStream();out.write("HTTP/1.1 200 OK\r\nContent-Type: video/mp2t\r\nConnection: close\r\n\r\n".getBytes("US-ASCII"));byte[] packets=new byte[188*100];for(int i=0;i<packets.length;i+=188){packets[i]=0x47;packets[i+1]=0x1f;packets[i+2]=(byte)0xff;packets[i+3]=0x10;}while(!accepted.isClosed()){out.write(packets);out.flush();Thread.sleep(10);}}catch(Exception ignored){}});responder.setDaemon(true);responder.start();
        String id="src_bbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbb",base="http://127.0.0.1:"+server.getLocalPort();LiveTvClient.Source source=new LiveTvClient.Source(new JSONObject().put("id",id).put("type","hdhomerun").put("name","Fixture").put("url",base));
        LiveTvData.Channel channel=new LiveTvData.Channel(id,"one","Test channel","1","","one",base+"/live.ts",false);source.channels=Collections.singletonList(channel);playback=new LiveTvClient.Playback(source,channel,source.channels,null);
        client=new LiveTvClient(context,cache(),cache(),(s,url,max)->{throw new IOException("No catalogue request expected");});Field sources=LiveTvClient.class.getDeclaredField("sources");sources.setAccessible(true);((Map<String,LiveTvClient.Source>)sources.get(client)).put(id,source);instance(LiveTvClient.class,client);
        long now=System.currentTimeMillis();row=new JSONObject().put("id",UUID.randomUUID().toString()).put("sourceId",id).put("channelId",channel.id).put("channelTitle",channel.title).put("title","Local fixture").put("start",now-1000).put("end",now+60000).put("storage","internal").put("status","scheduled");
    }
    private void start()throws Exception{manager.store.put(row);controller=Robolectric.buildService(RecordingService.class).create();controller.get().onStartCommand(new Intent(context,RecordingService.class),0,1);}
    private JSONObject finished()throws Exception{for(int i=0;i<500;i++){JSONObject current=manager.store.find(row.getString("id"));if(!Arrays.asList("scheduled","recording").contains(current.optString("status"))&&!RecordingService.active(row.getString("id")))return current;Thread.sleep(10);}throw new AssertionError("Recording service did not finish");}
    @After public void close()throws Exception{if(controller!=null)controller.destroy();if(socket!=null)socket.close();server.close();instance(RecordingManager.class,null);}
    @Test public void standbyIsOptInAndDoesNotOpenProviderConnection()throws Exception{Shadows.shadowOf((PowerManager)context.getSystemService(Context.POWER_SERVICE)).setIsInteractive(false);start();JSONObject done=finished();assertEquals("failed",done.getString("status"));assertTrue(done.getString("message").contains("standby"));assertEquals(0,connections.get());}
    @Test public void occupiedSubscriptionFailsBeforeCreatingVideo()throws Exception{try(LiveConnections.Lease held=client.connection(playback,false)){start();JSONObject done=finished();assertEquals("failed",done.getString("status"));assertTrue(done.getString("message").contains("connections"));assertFalse(done.has("uri"));assertEquals(0,connections.get());assertEquals(1,LiveConnections.used(LiveConnections.account(playback)));}}
    @Test public void expiredScheduleIsMarkedMissedWithoutOpeningStream()throws Exception{row.put("end",System.currentTimeMillis()-1);start();assertEquals("missed",finished().getString("status"));assertEquals(0,connections.get());}
    @Test public void cancellingActiveRecordingPreservesItsFileAndReleasesLease()throws Exception{
        start();boolean written=false;for(int i=0;i<500;i++){JSONObject current=manager.store.find(row.getString("id"));String uri=current.optString("uri");if(!uri.isEmpty()&&new File(android.net.Uri.parse(uri).getPath()).length()>188){written=true;break;}Thread.sleep(10);}assertTrue("The service wrote video bytes",written);
        manager.handle(new JSONObject().put("op","cancel").put("id",row.getString("id")));JSONObject done=finished();assertEquals("stopped",done.getString("status"));assertTrue(done.getLong("bytes")>0);assertEquals(done.getLong("bytes"),new File(android.net.Uri.parse(done.getString("uri")).getPath()).length());assertEquals(1,connections.get());assertEquals(0,LiveConnections.used(LiveConnections.account(playback)));
    }
}
