package nl.thuis.launcher;

import org.json.*;
import java.io.*;
import java.net.*;
import java.util.*;

/** Bounded, redirect-free request-service adapter; independent of Android for contract tests. */
final class RequestApi {
    interface Transport { Object call(String method,String route,JSONObject body) throws Exception; }
    static final class Http implements Transport {
        final String base,provider;String credential="",mode="session";
        Http(String base,String provider){this.base=base;this.provider=provider;}
        public Object call(String method,String route,JSONObject body) throws Exception {
            if(!route.startsWith("/api/")||route.contains(".."))throw new IOException("Ongeldige API-route.");
            HttpURLConnection c=(HttpURLConnection)new URL(base+route).openConnection();
            c.setConnectTimeout(6000);c.setReadTimeout(15000);c.setInstanceFollowRedirects(false);c.setRequestMethod(method);c.setRequestProperty("Accept","application/json");
            if(!credential.isEmpty())c.setRequestProperty(mode.equals("key")?(provider.equals("ombi")?"ApiKey":"X-Api-Key"):provider.equals("ombi")?"Authorization":"Cookie",mode.equals("session")&&provider.equals("ombi")?"Bearer "+credential:credential);
            try {
                if(body!=null){c.setDoOutput(true);c.setRequestProperty("Content-Type","application/json");try(OutputStream out=c.getOutputStream()){out.write(body.toString().getBytes("UTF-8"));}}
                int code=c.getResponseCode();if(code<200||code>=300)throw new IOException(code==401||code==403?"Log opnieuw in of vraag de serverbeheerder om toestemming.":"De aanvraagdienst gaf HTTP-fout "+code+".");
                if(provider.equals("overseerr")&&mode.equals("session")){Map<String,List<String>> headers=c.getHeaderFields();for(Map.Entry<String,List<String>> e:headers.entrySet())if("Set-Cookie".equalsIgnoreCase(e.getKey()))for(String value:e.getValue())if(value.startsWith("connect.sid="))credential=value.split(";",2)[0];}
                try(InputStream in=c.getInputStream();ByteArrayOutputStream out=new ByteArrayOutputStream()){byte[] b=new byte[8192];int n;while((n=in.read(b))>=0){if(out.size()+n>4000000)throw new IOException("Het antwoord van de dienst is te groot.");out.write(b,0,n);}String raw=out.toString("UTF-8").trim();return raw.isEmpty()?new JSONObject():raw.startsWith("[")?new JSONArray(raw):new JSONObject(raw);}
            } finally {c.disconnect();}
        }
    }
    final String provider;final Transport transport;
    private final Map<String,JSONObject> known=new LinkedHashMap<>();
    private final Map<String,Ticket> tickets=new HashMap<>();
    static final class Ticket { final String key;final JSONObject item,body;final long expires;Ticket(String key,JSONObject item,JSONObject body){this.key=key;this.item=item;this.body=body;expires=System.currentTimeMillis()+120000;} }
    RequestApi(String provider,Transport transport){if(!Arrays.asList("overseerr","ombi").contains(provider))throw new IllegalArgumentException();this.provider=provider;this.transport=transport;}
    private static String text(JSONObject o,String key,int max){String s=o.optString(key,"").replaceAll("<[^>]*>","").trim();return s.substring(0,Math.min(max,s.length()));}
    private static String encode(String s)throws Exception{return URLEncoder.encode(s,"UTF-8").replace("+","%20");}
    private JSONObject get(String route)throws Exception{return (JSONObject)transport.call("GET",route,null);}
    JSONArray search(String term)throws Exception {
        term=term.trim();if(term.length()<2||term.length()>120)return new JSONArray();Object data=provider.equals("overseerr")?transport.call("GET","/api/v1/search?query="+encode(term)+"&page=1&language=en",null):transport.call("POST","/api/v2/Search/multi/"+encode(term),new JSONObject().put("movies",true).put("tvShows",true));
        JSONArray raw=data instanceof JSONArray?(JSONArray)data:((JSONObject)data).optJSONArray("results"),out=new JSONArray();
        if(raw!=null)for(int i=0;i<Math.min(48,raw.length());i++){JSONObject row=raw.optJSONObject(i);if(row==null)continue;String type=row.optString("mediaType");long id=row.optLong("id");if(id<=0||!Arrays.asList("movie","tv").contains(type))continue;String key=type+":"+id;
            JSONObject item=new JSONObject().put("id",key).put("mediaId",id).put("type",type).put("title",text(row,row.has("title")?"title":"name",240)).put("summary",text(row,"overview",1500)).put("year",text(row,type.equals("tv")?"firstAirDate":"releaseDate",4)).put("status",status(row));known.put(key,item);out.put(item);
        }
        while(known.size()>150)known.remove(known.keySet().iterator().next());return out;
    }
    static String status(JSONObject raw){JSONObject info=raw.optJSONObject("mediaInfo");int state=info==null?0:info.optInt("status");if(raw.optBoolean("available")||state==5)return "Available";if(state==4)return "Partly available";if(raw.optBoolean("denied"))return "Declined";if(raw.optBoolean("approved")||state==3)return "Processing";if(raw.optBoolean("requested")||state==2)return "Requested";return "Not requested";}
    private JSONObject rawDetail(JSONObject item)throws Exception {String type=item.getString("type"),id=String.valueOf(item.getLong("mediaId"));return get(provider.equals("overseerr")?"/api/v1/"+type+"/"+id:"/api/v2/Search/"+(type.equals("tv")?"tv/moviedb/":"movie/")+id);}
    JSONObject inspect(String key)throws Exception {
        if(key==null||!key.matches("(movie|tv):[1-9][0-9]{0,9}"))throw new IOException("Kies een geldige film of serie.");
        String[] parts=key.split(":");JSONObject seed=new JSONObject().put("id",key).put("type",parts[0]).put("mediaId",Long.parseLong(parts[1]));
        JSONObject raw=rawDetail(seed);String title=DiscoveryApi.text(raw,240,"title","name");if(title.isEmpty())throw new IOException("Deze titel is niet beschikbaar in de aanvraagdienst.");
        seed.put("title",title).put("summary",text(raw,"overview",2000)).put("year",DiscoveryApi.text(raw,4,"releaseDate","firstAirDate","release_date","first_air_date"));known.put(key,seed);
        while(known.size()>150)known.remove(known.keySet().iterator().next());
        return detailResult(seed,raw);
    }
    JSONObject detail(String key)throws Exception {
        JSONObject item=known.get(key);if(item==null)throw new IOException("Zoek deze titel opnieuw.");return detailResult(item,rawDetail(item));
    }
    private JSONObject detailResult(JSONObject item,JSONObject raw)throws Exception {
        JSONObject out=new JSONObject(item.toString());out.put("status",status(raw));String summary=text(raw,"overview",2000);if(!summary.isEmpty())out.put("summary",summary);
        JSONArray seasons=raw.optJSONArray(provider.equals("overseerr")?"seasons":"seasonRequests"),numbers=new JSONArray();Set<Integer> seen=new TreeSet<>();if(seasons!=null)for(int i=0;i<seasons.length();i++){JSONObject season=seasons.optJSONObject(i);if(season!=null){int n=season.optInt("seasonNumber");if(n>0&&n<1000)seen.add(n);}}for(int n:seen)numbers.put(n);out.put("seasons",numbers);return out;
    }
    JSONObject prepare(String key,int season)throws Exception {
        tickets.clear();JSONObject item=detail(key);String status=item.getString("status");if(Arrays.asList("Available","Requested","Processing").contains(status))throw new IOException("Deze titel is al beschikbaar, aangevraagd of in behandeling.");
        boolean tv=item.getString("type").equals("tv");JSONArray selected=new JSONArray();if(tv){JSONArray available=item.getJSONArray("seasons");if(available.length()==0)throw new IOException("De dienst gaf geen seizoenen door. Open de aanvraagdienst om afleveringen te kiezen.");for(int i=0;i<available.length();i++)if(season==-1||season==available.getInt(i))selected.put(available.getInt(i));if(selected.length()==0)throw new IOException("Kies een beschikbaar seizoen.");}
        JSONObject body;if(provider.equals("overseerr")){body=new JSONObject().put("mediaType",item.getString("type")).put("mediaId",item.getLong("mediaId")).put("is4k",false);if(tv)body.put("seasons",selected);}
        else{body=new JSONObject().put("theMovieDbId",item.getLong("mediaId")).put("languageCode","en");if(tv){JSONObject raw=rawDetail(item);JSONArray input=raw.optJSONArray("seasonRequests"),seasons=new JSONArray();for(int i=0;input!=null&&i<input.length();i++){JSONObject s=input.getJSONObject(i);boolean include=false;for(int j=0;j<selected.length();j++)if(s.optInt("seasonNumber")==selected.getInt(j))include=true;if(!include)continue;JSONArray episodes=new JSONArray(),a=s.optJSONArray("episodes");for(int j=0;a!=null&&j<a.length();j++){JSONObject e=a.getJSONObject(j);if(!e.optBoolean("available")&&!e.optBoolean("requested"))episodes.put(new JSONObject().put("episodeNumber",e.getInt("episodeNumber")));}if(episodes.length()>0)seasons.put(new JSONObject().put("seasonNumber",s.getInt("seasonNumber")).put("episodes",episodes));}if(seasons.length()==0)throw new IOException("Alle beschikbare afleveringen in deze selectie zijn al aangevraagd.");body.put("seasons",seasons).put("requestAll",false);}else body.put("is4kRequest",false);}
        String ticket=UUID.randomUUID().toString();tickets.put(ticket,new Ticket(key,item,body));return new JSONObject().put("ticket",ticket).put("title",item.getString("title")).put("scope",tv?(season==-1?"Alle getoonde seizoenen":"Seizoen "+season):"Film").put("service",provider);
    }
    JSONObject submit(String ticket)throws Exception {
        Ticket t=tickets.remove(ticket);if(t==null||t.expires<System.currentTimeMillis())throw new IOException("De bevestiging is verlopen. Controleer de aanvraag opnieuw.");
        String current=status(rawDetail(t.item));if(Arrays.asList("Available","Requested","Processing").contains(current))throw new IOException("Deze titel is al beschikbaar, aangevraagd of in behandeling. Vernieuw de status.");
        String route=provider.equals("overseerr")?"/api/v1/request":t.item.getString("type").equals("tv")?"/api/v2/Requests/tv":"/api/v1/Request/movie";
        JSONObject response;
        try{response=(JSONObject)transport.call("POST",route,t.body);}catch(Exception e){throw new IOException("Het resultaat van de aanvraag kon niet worden bevestigd. Controleer de status voordat je het opnieuw probeert.");}
        if(provider.equals("ombi")&&!response.optBoolean("result"))throw new IOException("De dienst heeft de aanvraag geweigerd. Controleer je limieten, rechten en aanvraagstatus.");
        return new JSONObject().put("message","Aanvraag verstuurd. Je server beheert de goedkeuring en beschikbaarheid.");
    }
    JSONArray requests()throws Exception {
        JSONArray out=new JSONArray();if(provider.equals("overseerr")){JSONArray list=get("/api/v1/request?take=30&skip=0&sort=added&filter=all").optJSONArray("results");for(int i=0;list!=null&&i<Math.min(30,list.length());i++){JSONObject r=list.getJSONObject(i),media=r.optJSONObject("media");if(media==null)continue;String type=r.optString("type",media.optString("mediaType"));long id=media.optLong("tmdbId");if(id<=0||!Arrays.asList("tv","movie").contains(type))continue;JSONObject cached=known.get(type+":"+id);String title=cached==null?(type.equals("tv")?"Serie":"Film")+" · TMDB "+id:cached.getString("title");out.put(new JSONObject().put("title",title).put("status",r.optInt("status")==3?"Declined":media.optInt("status")==5?"Available":r.optInt("status")==2?"Approved":"Pending approval"));}}
        else for(String type:new String[]{"movie","tv"}){Object value=transport.call("GET","/api/v1/Request/"+type,null);JSONArray list=value instanceof JSONArray?(JSONArray)value:new JSONArray();for(int i=0;i<Math.min(30,list.length());i++){JSONObject row=list.getJSONObject(i);out.put(new JSONObject().put("title",text(row,"title",240)).put("status",status(row).equals("Not requested")?"Pending approval":status(row)));}}
        return out;
    }
}
