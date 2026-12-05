package nl.thuis.launcher;
import org.json.*;
import java.net.*;
import java.io.*;
import java.util.*;
import java.util.concurrent.atomic.AtomicInteger;
import com.sun.net.httpserver.HttpServer;

public final class PreviewDataTest {
 static int checks;
 static void check(boolean condition,String name){checks++;if(!condition)throw new AssertionError(name);}
 public static void main(String[] args)throws Exception{
  PreviewData.Window w=PreviewData.recap(188000,464000);check(w.start==128000&&w.end==188000,"one minute BEFORE saved position");
  w=PreviewData.recap(21000,464000);check(w.start==0&&w.end==21000,"early progress never negative or beyond saved point");
  w=PreviewData.recap(999000,464000);check(w.end==464000&&w.length()==60000,"stale offset clamped to duration");
  w=PreviewData.recap(348214,416000);PreviewStream retained=new PreviewStream("https://fixture.invalid/stream.m3u8","application/x-mpegURL","https://fixture.invalid",Collections.emptyMap(),w.start,w.end,null);
  check(retained.startMs==288214&&retained.endMs==348214,"Plex full HLS timeline preserves millisecond clip endpoints beyond the first minute");retained.close();
  for(long v:new long[]{0,-1,Long.MIN_VALUE})check(PreviewData.recap(v,10000)==null,"invalid offset unavailable");
  check(PreviewData.recap(1000,0)==null,"no duration unavailable");
  check(PreviewData.trailer(0).length()==180000,"unknown trailer bounded");check(PreviewData.trailer(20000).length()==20000,"short trailer length");check(PreviewData.trailer(Long.MAX_VALUE).length()==180000,"long trailer bounded");
  check(PreviewData.localTrailerRoute("emby","user1","8").equals("/Users/user1/Items/8/LocalTrailers"),"Emby uses its user-scoped trailer endpoint");
  check(PreviewData.localTrailerRoute("jellyfin","user1","abc").equals("/Items/abc/LocalTrailers?UserId=user1"),"Jellyfin keeps its item trailer endpoint");
  boolean invalidTrailer=false;try{PreviewData.localTrailerRoute("emby","user1","../8");}catch(IllegalArgumentException expected){invalidTrailer=true;}check(invalidTrailer,"invalid trailer IDs cannot alter the route");
  JSONObject movie=new JSONObject("{Extras:{Metadata:[{ratingKey:'7',extraType:2},{ratingKey:'8',extraType:1}]}}");check(PreviewData.plexTrailer(movie).optString("ratingKey").equals("8"),"choose trailer, not behind-scenes feature");
  check(PreviewData.plexTrailer(new JSONObject())==null,"missing trailer stays absent");check(PreviewData.plexPath(new JSONObject("{key:'/library/metadata/4'}")).equals("/library/metadata/4"),"Plex local path");
  check(PreviewData.plexPath(new JSONObject("{key:'https://foreign.invalid/movie'}")).isEmpty(),"reject arbitrary transcode target");
  check(PreviewData.plexPath(new JSONObject().put("key","plex://movie/trailer\r\n")).isEmpty(),"reject control characters");
  check(PreviewData.plexPath(new JSONObject().put("key","plex://extras/trailer/id")).startsWith("plex://"),"server-provided online extra");
  check(PreviewData.localTrailer(new JSONArray("[{Id:'abc',Type:'Movie'},{Id:'def',Type:'Trailer'}]")).optString("Id").equals("def"),"only actual trailer");
  check(PreviewData.localTrailer(new JSONArray("[{Id:'../../x',Type:'Trailer'}]"))==null,"invalid trailer identifier");
  check(PreviewData.remoteTrailer(new JSONObject("{RemoteTrailers:[{Url:'https://youtube.com/watch?v=x'},{Url:'https://cdn.example/trailer.mp4?sig=a'}]}")).equals("https://cdn.example/trailer.mp4?sig=a"),"direct trailer only; never scrape YouTube");
  check(PreviewData.remoteTrailer(new JSONObject("{RemoteTrailers:[{Url:'file:///tmp/trailer.mp4'},{Url:'https://user:secret@cdn.example/x.mp4'}]}")).isEmpty(),"no file or credential URLs");
  check(PreviewData.sameOrigin("https://test.invalid","https://TEST.invalid:443/path"),"default port same origin");check(!PreviewData.sameOrigin("https://test.invalid","http://test.invalid/path"),"no downgrade");check(!PreviewData.sameOrigin("https://test.invalid","https://foreign.invalid/path"),"no credential leakage");
  HttpServer server=HttpServer.create(new InetSocketAddress("127.0.0.1",0),0),foreign=HttpServer.create(new InetSocketAddress("127.0.0.1",0),0);AtomicInteger requests=new AtomicInteger(),foreignRequests=new AtomicInteger(),closed=new AtomicInteger();
  String origin="http://127.0.0.1:"+server.getAddress().getPort(),other="http://127.0.0.1:"+foreign.getAddress().getPort();
  server.createContext("/stream",e->{requests.incrementAndGet();check("fixture-token".equals(e.getRequestHeaders().getFirst("X-Plex-Token")),"native auth header");check("bytes=2-3".equals(e.getRequestHeaders().getFirst("Range")),"range preserved");e.sendResponseHeaders(206,2);e.getResponseBody().write(new byte[]{2,3});e.close();});
  server.createContext("/redirect",e->{e.getResponseHeaders().set("Location",other+"/leak");e.sendResponseHeaders(302,-1);e.close();});foreign.createContext("/leak",e->{foreignRequests.incrementAndGet();e.sendResponseHeaders(200,-1);e.close();});server.start();foreign.start();
  try{PreviewStream stream=new PreviewStream(origin+"/stream","video/mp4",origin,Collections.singletonMap("X-Plex-Token","fixture-token"),0,60000,closed::incrementAndGet);
   HttpURLConnection c=stream.connect(stream.url,Collections.singletonMap("Range","bytes=2-3"));check(c.getInputStream().read()==2,"range stream is readable");c.disconnect();check(requests.get()==1,"only the requested media is fetched");
   boolean blocked=false;try{stream.connect(origin+"/redirect",Collections.emptyMap());}catch(IOException e){blocked=true;}check(blocked&&foreignRequests.get()==0,"cross-origin redirect blocked before credentials leave");
   blocked=false;try{stream.connect("file:///etc/passwd",Collections.emptyMap());}catch(IOException e){blocked=true;}check(blocked,"nested playlist cannot open local files");stream.close();stream.close();check(closed.get()==1,"server session stopped exactly once");
  }finally{server.stop(0);foreign.stop(0);}
  System.out.println(checks+" preview policy/HTTP checks passed");
 }
}
