package nl.thuis.launcher;
import org.json.*;
import java.io.*;
import java.util.*;

public final class DiscoveryApiTest {
 static int checks;static void check(boolean ok,String reason){checks++;if(!ok)throw new AssertionError(reason);}
 interface Task{void run()throws Exception;}static void rejects(Task t)throws Exception{try{t.run();throw new AssertionError("Expected rejection");}catch(IOException expected){checks++;}}
 static class Fixture implements RequestApi.Transport {
  final String source;String route,method;JSONObject body;int calls;
  Fixture(String source){this.source=source;}
  public Object call(String method,String route,JSONObject body)throws Exception {
   this.route=route;this.method=method;this.body=body;calls++;
   if(route.contains("/search")||route.contains("/Search/multi")) {
    JSONArray rows=new JSONArray("[{id:42,mediaType:'movie',title:'A film',posterPath:'/poster.jpg',releaseDate:'2026-01-01'},{id:72,media_type:'tv',name:'A series',first_air_date:'2024-01-01'},{id:90,mediaType:'person',name:'A director',profilePath:'/person.jpg',knownForDepartment:'Directing'},{id:99,mediaType:'movie',title:'Excluded',adult:true},{id:32,mediaType:'music',title:'Not supported'}]");
    return source.equals("ombi")?rows:new JSONObject().put("results",rows).put("totalPages",2);
   }
   if(route.contains("combined_credits")||route.contains("/actor/")) {
    JSONArray cast=new JSONArray(),crew=new JSONArray();for(int i=1;i<=80;i++)cast.put(new JSONObject().put("id",i).put("media_type","movie").put("title","Film "+i).put("character","A role").put("popularity",81-i));
    crew.put(new JSONObject("{id:1,mediaType:'movie',title:'Film 1',job:'Director',popularity:80}"));
    return new JSONObject().put("cast",cast).put("crew",crew);
   }
   if(route.contains("/person/"))return new JSONObject("{id:90,name:'A director',biography:'<b>Biography</b>',known_for_department:'Directing',profile_path:'/person.jpg'}");
   return new JSONObject("{id:42,title:'A film',name:'A series',overview:'<p>A description</p>',runtime:120,original_title:'Original film',release_date:'2026-01-01',genres:[{name:'Drama'}],external_ids:{imdb_id:'tt1234567'},poster_path:'/poster.jpg',backdropPath:'/backdrop.webp',credits:{cast:[{id:91,name:'An actor',character:'Lead',profile_path:'/actor.jpg'}],crew:[{id:90,name:'A director',job:'Director',profilePath:'/person.jpg'}]},seasons:[{seasonNumber:1}],mediaInfo:{status:1},requestedBy:{plexToken:'must-not-leak'}}");
  }
 }
 static DiscoveryApi api(Fixture f){return new DiscoveryApi(f.source,f,(path,backdrop)->DiscoveryApi.imagePath(path));}
 public static void main(String[] args)throws Exception {
  for(String source:new String[]{"overseerr","ombi","tmdb"}) {
   Fixture f=new Fixture(source);DiscoveryApi a=api(f);
   check(a.search("x",1).getJSONArray("items").length()==0&&f.calls==0,"Short search does not fetch");
   JSONObject page=a.search("M&M test",1);check(page.getJSONArray("items").length()==3,"Films, series and people included; unsupported/adult excluded");
   check(f.route.contains("M%26M%20test"),"Query encoded");
   if(source.equals("ombi")){check(f.body.getBoolean("people"),"Ombi people search enabled");check(page.getBoolean("limited")&&page.getInt("next")==-1,"Ombi page limit made explicit");rejects(()->a.search("test",2));}
   else {check(f.method.equals("GET")&&page.getInt("next")==2,"Paged read-only catalogue");if(source.equals("tmdb"))check(f.route.contains("include_adult=false"),"Direct TMDB excludes adult results");}
   if(!source.equals("ombi")){a.search("Journaal",1,"nl-NL");check(f.route.contains("language=nl-NL"),"Programme search uses requested language");a.search("Journaal",1,"nl&include_adult=true");check(f.route.contains("language=en")&&!f.route.contains("include_adult=true"),"Language cannot inject query parameters");a.detail("tv:72","fr");check(f.route.contains("language=fr"),"Programme details support app language");}
   JSONObject movie=a.detail("movie:42");check(movie.getString("catalogKey").equals("movie:42"),"Stable typed TMDB identity");check(movie.getString("summary").equals("A description"),"Plain text descriptions");check(movie.getLong("duration")==7200000,"Runtime in milliseconds");check(movie.getJSONObject("externalIds").getString("imdb").equals("tt1234567"),"External identity for library lookup");check(movie.getJSONArray("people").length()==2,"Clickable cast and director");check(movie.getJSONArray("people").getJSONObject(0).getString("role").equals("Director"),"Director appears before cast");check(!movie.toString().contains("must-not-leak"),"Private backend fields never leave adapter");
   JSONObject person=a.detail("person:90");check(person.getString("title").equals("A director"),"Person identity retained");if(!source.equals("ombi"))check(person.getString("summary").equals("Biography"),"Biography normalized");
   JSONObject credits=a.credits("person:90",0);check(credits.getJSONArray("items").length()==36&&credits.getInt("next")==36,"Long filmography paginated");check(credits.getJSONArray("items").getJSONObject(0).getString("credit").contains("Director"),"Multiple roles on one title retained");check(a.credits("person:90",72).getJSONArray("items").length()==8,"Last credits page preserves remaining films");
   rejects(()->a.detail("person:../settings"));rejects(()->a.detail("movie:0"));rejects(()->a.credits("movie:42",0));rejects(()->a.search("test",501));
  }
  check(DiscoveryApi.imagePath("https://image.tmdb.org/t/p/w500/abc.jpg").equals("/abc.jpg"),"Known image CDN accepted");
  int[] lookups={0};DiscoveryApi missingNames=new DiscoveryApi("ombi",(method,route,body)->{
   if(route.contains("/actor/")&&route.endsWith("/movie"))return new JSONObject("{cast:[],crew:[]}");
   if(route.contains("/actor/"))return new JSONObject("{cast:[{id:900,title:null,poster_path:'/series.jpg',character:'Self'}],crew:[]}");
   lookups[0]++;return new JSONObject("{id:900,name:'Resolved series',firstAirDate:'2025-01-01'}");
  },(path,b)->DiscoveryApi.imagePath(path));
  JSONObject repaired=missingNames.credits("person:90",0).getJSONArray("items").getJSONObject(0);check(repaired.getString("title").equals("Resolved series")&&repaired.getString("catalogKey").equals("tv:900"),"Ombi TV DTO omissions do not discard series credits");missingNames.credits("person:90",0);check(lookups[0]==1,"Resolved credit names are reused");
  DiscoveryApi failedNames=new DiscoveryApi("ombi",(method,route,body)->{if(route.contains("/actor/"))return new JSONObject("{cast:[{id:901,character:'Self'}]}");throw new IOException("Offline");},(path,b)->"");
  JSONObject partial=failedNames.credits("person:90",0);check(!partial.optString("warning").isEmpty()&&partial.getJSONArray("items").length()>0,"Incomplete credit metadata remains visible and honest");
  DiscoveryApi longCrew=new DiscoveryApi("overseerr",(method,route,body)->{JSONArray crew=new JSONArray();for(int i=0;i<250;i++)crew.put(new JSONObject().put("id",1000+i).put("name","Crew "+i).put("job","Technician"));crew.put(new JSONObject("{id:90,name:'Director at the end',job:'Director'}"));return new JSONObject().put("id",42).put("title","Large production").put("credits",new JSONObject().put("crew",crew));},(path,bg)->"");
  check(longCrew.detail("movie:42").getJSONArray("people").getJSONObject(0).getString("title").equals("Director at the end"),"Director survives large technical crew lists");
  DiscoveryApi sharedRoles=new DiscoveryApi("tmdb",(method,route,body)->new JSONObject("{id:42,title:'Film',credits:{crew:[{id:90,name:'Filmmaker',job:'Director'},{id:90,name:'Filmmaker',job:'Writer'}],cast:[{id:90,name:'Filmmaker',character:'Lead'}]}}"),(path,bg)->"");
  JSONArray combined=sharedRoles.detail("movie:42").getJSONArray("people");check(combined.length()==1&&combined.getJSONObject(0).getString("role").equals("Director · Writer · Lead"),"One person card retains multiple creative and acting roles");
  DiscoveryApi appearances=new DiscoveryApi("tmdb",(method,route,body)->new JSONObject("{cast:[{id:1,media_type:'tv',name:'Talk show',character:'Self - Guest',popularity:900},{id:2,media_type:'movie',title:'Lead role',character:'Hero',popularity:5},{id:3,media_type:'movie',title:'Directed film',character:'Self',popularity:10}],crew:[{id:3,media_type:'movie',title:'Directed film',job:'Director',popularity:10}]}"),(path,bg)->"");
  JSONArray ordered=appearances.credits("person:90",0).getJSONArray("items");check(ordered.getJSONObject(0).getString("title").equals("Directed film")&&ordered.getJSONObject(1).getString("title").equals("Lead role")&&ordered.getJSONObject(2).getString("title").equals("Talk show"),"Credited roles precede self appearances without dropping them");
  for(String path:new String[]{"https://attacker.example/a.jpg","//attacker/a.jpg","/../a.jpg","/abc.svg","/abc.jpg?token=secret"})check(DiscoveryApi.imagePath(path).isEmpty(),"Unsafe image excluded");
  JSONObject plex=MediaIdentity.ids(new JSONObject("{type:'movie',Guid:[{id:'tmdb://42'},{id:'imdb://tt1234567'}]}"),true);
  check(plex.getString("tmdb").equals("42"),"Plex modern GUID");check(MediaIdentity.ids(new JSONObject("{type:'show',guid:'com.plexapp.agents.thetvdb://123?lang=en'}"),true).getString("tvdb").equals("123"),"Legacy Plex GUID");
  check(MediaIdentity.ids(new JSONObject("{Type:'Series',ProviderIds:{Tmdb:'72',Imdb:'tt1234567'}}"),false).getString("tmdb").equals("72"),"Service IDs normalized");check(MediaIdentity.ids(new JSONObject("{Type:'Episode',ProviderIds:{Tmdb:'42'}}"),false).length()==0,"Episode ID cannot impersonate a series");
  JSONObject a=new JSONObject().put("type","movie").put("externalIds",plex),b=new JSONObject().put("type","movie").put("externalIds",new JSONObject("{tmdb:'42'}"));
  check(MediaIdentity.matches(a,b),"Exact external ID matches");b.put("type","series");check(!MediaIdentity.matches(a,b),"Same numeric movie/TV ID remains distinct");b.put("type","movie").put("externalIds",new JSONObject("{tmdb:'99',imdb:'tt1234567'}"));check(!MediaIdentity.matches(a,b),"Conflicting TMDB IDs cannot fall through to weaker match");check(!MediaIdentity.matches(a,new JSONObject("{type:'movie',title:'A film'}")),"A title alone is not proof of availability");
  Fixture f=new Fixture("overseerr");RequestApi requests=new RequestApi("overseerr",f);JSONObject item=requests.inspect("movie:42");check(item.getString("title").equals("A film"),"Catalogue title can enter request flow without separate search");check(requests.prepare("movie:42",0).has("ticket"),"Imported title still requires explicit confirmation");check(!f.route.equals("/api/v1/request"),"Opening and preparing never sends a request");rejects(()->requests.inspect("person:90"));rejects(()->requests.inspect("movie:42/../settings"));
  DiscoveryApi gallery=new DiscoveryApi("tmdb",(method,route,body)->{check(route.contains("include_image_language=nl,en,null"),"Include text-free artwork and English image fallback");return new JSONObject("{id:72,name:'Een serie',origin_country:['NL'],networks:[{name:'NPO 1'}],images:{backdrops:[{file_path:'/wide.jpg',width:1920}]}}");},(path,backdrop)->DiscoveryApi.imagePath(path));JSONObject enriched=gallery.detail("tv:72","nl-NL");check(enriched.getString("art").equals("/wide.jpg")&&enriched.getJSONArray("countries").getString(0).equals("NL")&&enriched.getJSONArray("networks").getString(0).equals("NPO 1"),"Image gallery and broadcast identity survive normalization");
  for(String source:new String[]{"tmdb","overseerr"}){DiscoveryApi episodes=new DiscoveryApi(source,(method,route,body)->{check(method.equals("GET")&&route.equals((source.equals("tmdb")?"/3/tv/72/season/2/episode/3":"/api/v1/tv/72/season/2")+"?language=nl"),"Read only exact episode/season route with language");return source.equals("tmdb")?new JSONObject("{season_number:2,episode_number:3,still_path:'/episode.jpg',overview:'Episode description',privateField:'must-not-leak'}"):new JSONObject("{episodes:[{seasonNumber:2,episodeNumber:2,stillPath:'/wrong.jpg'},{seasonNumber:2,episodeNumber:3,stillPath:'/episode.jpg',overview:'Episode description',privateField:'must-not-leak'}]}");},(path,backdrop)->DiscoveryApi.imagePath(path));JSONObject ep=episodes.episode("tv:72",2,3,"nl");check(ep.getString("art").equals("/episode.jpg")&&ep.getString("summary").equals("Episode description")&&!ep.toString().contains("must-not-leak"),"Correct episode is selected and private backend fields are stripped");rejects(()->episodes.episode("movie:72",2,3,"nl"));rejects(()->episodes.episode("tv:72",-1,3,"nl"));}
  DiscoveryApi noEpisode=new DiscoveryApi("ombi",(method,route,body)->{throw new AssertionError("Do not invent an Ombi episode API");},(path,backdrop)->path);check(noEpisode.episode("tv:72",2,3,"nl").length()==0,"Unsupported catalogue episode lookup falls back without a network request");
  rejects(()->new DiscoveryApi.TmdbHttp("invalid"));DiscoveryApi.TmdbHttp http=new DiscoveryApi.TmdbHttp("a".repeat(50));rejects(()->http.call("POST","/3/movie/42",new JSONObject()));rejects(()->http.call("GET","https://other.example",null));
  System.out.println(checks+" discovery and availability checks passed.");
 }
}
