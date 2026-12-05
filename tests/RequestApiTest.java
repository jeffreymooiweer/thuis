package nl.thuis.launcher;
import org.json.*;
import java.io.*;
import java.net.*;
import java.util.*;
import java.util.concurrent.atomic.AtomicInteger;
import com.sun.net.httpserver.HttpServer;
public final class RequestApiTest {
 static int checks;static void check(boolean b,String m){checks++;if(!b)throw new AssertionError(m);}
 interface Action{void run()throws Exception;}static void reject(Action a,String message)throws Exception{try{a.run();throw new AssertionError(message);}catch(IOException expected){checks++;}}
 static class Fake implements RequestApi.Transport {
  boolean available,fail;int posts;String route;JSONObject body;final String provider;
  Fake(String p){provider=p;}
  public Object call(String method,String path,JSONObject value)throws Exception {
   if(path.contains("/search?")||path.contains("/Search/multi/")){JSONArray rows=new JSONArray().put(new JSONObject("{id:42,mediaType:'movie',title:'Test film'}")).put(new JSONObject("{id:72,mediaType:'tv',title:'Test series'}"));return provider.equals("overseerr")?new JSONObject().put("results",rows):rows;}
   if(method.equals("POST")){posts++;route=path;body=value;if(fail)throw new IOException("Connection lost after submission");return new JSONObject("{result:true,id:1}");}
   if(path.contains("?take="))return new JSONObject("{results:[{type:'movie',status:1,media:{tmdbId:42,status:2}}]}");
   return new JSONObject("{overview:'Details',seasons:[{seasonNumber:1},{seasonNumber:2}],seasonRequests:[{seasonNumber:1,episodes:[{episodeNumber:1},{episodeNumber:2,available:true}]},{seasonNumber:2,episodes:[{episodeNumber:1}]}]}")
    .put("available",available).put("mediaInfo",new JSONObject().put("status",available?5:1));
  }
 }
 public static void main(String[] args)throws Exception {
  for(String p:new String[]{"overseerr","ombi"}){
   Fake f=new Fake(p);RequestApi api=new RequestApi(p,f);check(api.search("t").length()==0,"short search ignored");check(api.search("test").length()==2,"movie and series search");
   reject(()->api.prepare("movie:999",0),"unknown IDs cannot be submitted");
   JSONObject review=api.prepare("movie:42",0);check(f.posts==0,"review never submits a request");api.submit(review.getString("ticket"));check(f.posts==1,"explicit confirmation submits once");
   check(p.equals("ombi")?f.body.getLong("theMovieDbId")==42:f.body.getLong("mediaId")==42,"native TMDB ID retained");
   String used=review.getString("ticket");reject(()->api.submit(used),"confirmation cannot be replayed");
   reject(()->api.prepare("tv:72",99),"season must exist");review=api.prepare("tv:72",1);api.submit(review.getString("ticket"));
   check(p.equals("ombi")?f.route.equals("/api/v2/Requests/tv"):f.route.equals("/api/v1/request"),"provider-specific TV endpoint");
   if(p.equals("ombi")){check(f.body.getJSONArray("seasons").length()==1,"only selected season");check(f.body.getJSONArray("seasons").getJSONObject(0).getJSONArray("episodes").length()==1,"already available episode excluded");}
   else check(f.body.getJSONArray("seasons").getInt(0)==1,"season number sent");
   String stale=api.prepare("movie:42",0).getString("ticket");f.available=true;int before=f.posts;reject(()->api.submit(stale),"fresh availability prevents duplicate request");check(f.posts==before,"no mutation when already available");f.available=false;
   String old=api.prepare("movie:42",0).getString("ticket");api.prepare("tv:72",2);reject(()->api.submit(old),"new review invalidates old confirmation");
   String uncertain=api.prepare("movie:42",0).getString("ticket");f.fail=true;reject(()->api.submit(uncertain),"uncertain acknowledgement reported");reject(()->api.submit(uncertain),"uncertain submission never replayed automatically");
   if(p.equals("overseerr")){check(api.requests().getJSONObject(0).getString("title").equals("Test film"),"request list uses known titles without N+1 calls");}
  }
  check(RequestApi.status(new JSONObject("{mediaInfo:{status:6}}")).equals("Not requested"),"Overseerr deleted media is not a declined request");
  HttpServer server=HttpServer.create(new InetSocketAddress("127.0.0.1",0),0);AtomicInteger leaks=new AtomicInteger();
  server.createContext("/api/redirect",e->{e.getResponseHeaders().set("Location","/api/leak");e.sendResponseHeaders(302,-1);e.close();});
  server.createContext("/api/leak",e->{leaks.incrementAndGet();e.sendResponseHeaders(200,2);e.getResponseBody().write("{}".getBytes());e.close();});
  server.createContext("/api/login",e->{e.getResponseHeaders().set("Set-Cookie","connect.sid=test; Path=/; HttpOnly");e.sendResponseHeaders(200,2);e.getResponseBody().write("{}".getBytes());e.close();});server.start();
  try{RequestApi.Http http=new RequestApi.Http("http://127.0.0.1:"+server.getAddress().getPort(),"overseerr");http.call("POST","/api/login",new JSONObject());check(http.credential.equals("connect.sid=test"),"session cookie extracted");reject(()->http.call("GET","/api/redirect",null),"redirect refused");check(leaks.get()==0,"credentials do not follow redirects");reject(()->http.call("GET","/other",null),"routes constrained");}finally{server.stop(0);}
  System.out.println(checks+" request API checks passed");
 }
}
