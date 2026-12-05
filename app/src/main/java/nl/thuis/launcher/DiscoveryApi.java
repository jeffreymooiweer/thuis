package nl.thuis.launcher;

import org.json.*;
import java.io.*;
import java.net.*;
import java.util.*;

/** Public-catalogue adapter. Search and credits do not create media requests. */
final class DiscoveryApi {
    interface Artwork { String image(String path,boolean backdrop); }
    final String source;
    final RequestApi.Transport transport;
    final Artwork artwork;
    private final Map<String,JSONObject> people=new LinkedHashMap<>();
    private final Map<String,JSONObject> creditNames=new LinkedHashMap<>();
    DiscoveryApi(String source,RequestApi.Transport transport,Artwork artwork) {
        if(!Arrays.asList("overseerr","ombi","tmdb").contains(source))throw new IllegalArgumentException();
        this.source=source;this.transport=transport;this.artwork=artwork;
    }
    static String key(String value)throws IOException {
        if(value==null||!value.matches("(movie|tv|person):[1-9][0-9]{0,9}"))throw new IOException("Kies een geldige titel of persoon uit de catalogus.");
        return value;
    }
    static String text(JSONObject o,int max,String...fields) {
        for(String field:fields) { String s=o.optString(field,"").replaceAll("<[^>]*>","").trim();
            if(!s.isEmpty()&&!s.equals("null"))return s.substring(0,Math.min(max,s.length())); }
        return "";
    }
    private static String encode(String value)throws Exception{return URLEncoder.encode(value,"UTF-8").replace("+","%20");}
    private JSONObject get(String route)throws Exception{return (JSONObject)transport.call("GET",route,null);}
    private String prefix(){return source.equals("tmdb")?"/3":"/api/v1";}
    JSONObject search(String term,int page)throws Exception {
        return search(term,page,"en");
    }
    static String language(String value){return value!=null&&value.matches("[a-z]{2,3}(?:-[A-Za-z]{2,4})?")?value:"en";}
    JSONObject search(String term,int page,String language)throws Exception {
        term=term.trim();if(term.length()<2||term.length()>120)return page(new JSONArray(),1,0,false);
        if(page<1||page>500)throw new IOException("Ongeldige zoekpagina.");
        Object raw;
        if(source.equals("ombi")) {
            if(page!=1)throw new IOException("Deze Ombi-zoekopdracht heeft geen volgende pagina. Verfijn je zoekopdracht.");
            raw=transport.call("POST","/api/v2/Search/multi/"+encode(term),new JSONObject().put("movies",true).put("tvShows",true).put("people",true).put("music",false));
        } else raw=get(prefix()+"/search"+(source.equals("tmdb")?"/multi":"")+"?query="+encode(term)+"&page="+page+"&language="+language(language)+(source.equals("tmdb")?"&include_adult=false":""));
        JSONArray rows=raw instanceof JSONArray?(JSONArray)raw:((JSONObject)raw).optJSONArray("results"),items=new JSONArray();
        for(int i=0;rows!=null&&i<Math.min(100,rows.length());i++) {JSONObject row=rows.optJSONObject(i);if(row==null||row.optBoolean("adult"))continue;JSONObject item=normal(row,text(row,20,"mediaType","media_type"),0);if(item!=null)items.put(item);}
        int total=raw instanceof JSONObject?((JSONObject)raw).optInt("totalPages",((JSONObject)raw).optInt("total_pages",1)):1;
        return page(items,page,Math.min(500,total),source.equals("ombi"));
    }
    private JSONObject page(JSONArray items,int page,int total,boolean limited)throws Exception {
        return new JSONObject().put("items",items).put("page",page).put("next",page<total?page+1:-1).put("source",source).put("limited",limited);
    }
    JSONObject detail(String key)throws Exception {
        return detail(key,"en");
    }
    JSONObject detail(String key,String language)throws Exception {
        String[] parts=key(key).split(":");String type=parts[0];long id=Long.parseLong(parts[1]);
        if(type.equals("person"))return person(id);
        String route=source.equals("ombi")?"/api/v2/Search/"+(type.equals("tv")?"tv/moviedb/":"movie/")+id:prefix()+"/"+type+"/"+id+"?language="+language(language)+(source.equals("tmdb")?"&append_to_response=credits,external_ids,videos,images&include_image_language="+language(language).split("-")[0]+",en,null":"");
        JSONObject raw=get(route);if(raw.optBoolean("adult"))throw new IOException("Deze titel wordt niet in de cataloguszoekopdracht opgenomen.");
        JSONObject item=normal(raw,type,id);if(item==null)throw new IOException("Deze titel is niet meer beschikbaar in de catalogus.");
        if(item.optString("art").isEmpty()){JSONObject images=raw.optJSONObject("images");JSONArray backdrops=images==null?null:images.optJSONArray("backdrops");if(backdrops!=null)for(int i=0;i<Math.min(30,backdrops.length());i++){JSONObject image=backdrops.optJSONObject(i);if(image==null||image.optInt("width")<640)continue;String path=imagePath(image.optString("file_path"));if(!path.isEmpty()){item.put("art",artwork.image(path,true));break;}}}
        JSONArray genres=new JSONArray(),g=raw.optJSONArray("genres");for(int i=0;g!=null&&i<Math.min(8,g.length());i++){JSONObject row=g.optJSONObject(i);if(row!=null)genres.put(text(row,80,"name"));}
        item.put("genres",genres).put("duration",Math.max(0,raw.optLong("runtime"))*60000);
        JSONObject external=raw.optJSONObject("externalIds");if(external==null)external=raw.optJSONObject("external_ids");
        if(external!=null){MediaIdentity.add(item.getJSONObject("externalIds"),"imdb",text(external,24,"imdbId","imdb_id"));MediaIdentity.add(item.getJSONObject("externalIds"),"tvdb",text(external,24,"tvdbId","tvdb_id"));}
        JSONObject credits=raw.optJSONObject("credits");if(credits==null)credits=raw;
        JSONArray cast=credits.optJSONArray("cast"),crew=orderedCrew(credits.optJSONArray("crew")),people=new JSONArray();
        // Directors/creators come first, followed by cast. Keep each credited role.
        Set<String> seen=new HashSet<>();Map<Long,JSONObject> credited=new HashMap<>();
        for(int pass=0;pass<2;pass++){JSONArray list=pass==0?crew:cast;for(int i=0;list!=null&&i<Math.min(120,list.length())&&people.length()<40;i++){
            JSONObject row=list.optJSONObject(i);if(row==null)continue;
            String job=text(row,100,"job","department"),name=text(row,240,"name","person");
            if(pass==0&&!Arrays.asList("Director","Writer","Creator","Screenplay","Executive Producer").contains(job))continue;
            long pid=row.optLong("id");if(pid<=0||pid>9999999999L||name.isEmpty()||!seen.add(pid+":"+(pass==0?job:"cast")))continue;
            String role=pass==0?job:text(row,120,"character","role");
            if(credited.containsKey(pid)){JSONObject existing=credited.get(pid);if(!role.isEmpty()&&!existing.optString("role").contains(role))existing.put("role",existing.optString("role")+" · "+role);continue;}
            JSONObject p=new JSONObject().put("id",pid).put("name",name).put("profilePath",text(row,300,"profilePath","profile_path","image"));
            JSONObject n=normal(p,"person",pid);n.put("role",role);people.put(n);credited.put(pid,n);
        }}
        JSONArray creators=raw.optJSONArray("createdBy");if(creators==null)creators=raw.optJSONArray("created_by");
        for(int i=0;creators!=null&&i<Math.min(8,creators.length());i++){JSONObject row=creators.optJSONObject(i);if(row==null)continue;JSONObject p=normal(row,"person",0);if(p!=null&&seen.add(p.optLong("tmdbId")+":Creator")){JSONObject existing=credited.get(p.optLong("tmdbId"));if(existing!=null)existing.put("role",existing.optString("role")+" · Creator");else people.put(p.put("role","Creator"));}}
        JSONArray trailers=raw.optJSONArray("relatedVideos");JSONObject videos=raw.optJSONObject("videos");if(videos!=null)trailers=videos.optJSONArray("results");
        for(int i=0;trailers!=null&&i<trailers.length();i++){JSONObject video=trailers.optJSONObject(i);if(video==null)continue;String site=video.optString("site"),typeName=video.optString("type"),videoKey=video.optString("key");if(site.equalsIgnoreCase("YouTube")&&typeName.equalsIgnoreCase("Trailer")&&videoKey.matches("[A-Za-z0-9_-]{11}")){item.put("trailer",videoKey);break;}}
        return item.put("people",people).put("requestStatus",source.equals("tmdb")?"":RequestApi.status(raw)).put("source",source);
    }
    JSONObject episode(String series,int season,int episode,String language)throws Exception {
        if(!key(series).startsWith("tv:")||season<0||season>9999||episode<1||episode>99999)throw new IOException("Invalid episode identity");
        if(source.equals("ombi"))return new JSONObject();
        String route=prefix()+"/tv/"+series.substring(3)+"/season/"+season;
        if(source.equals("tmdb"))route+="/episode/"+episode;
        JSONObject raw=get(route+"?language="+language(language)),chosen=null;
        if(source.equals("tmdb"))chosen=raw;
        else {JSONArray rows=raw.optJSONArray("episodes");for(int i=0;rows!=null&&i<Math.min(10000,rows.length());i++){JSONObject e=rows.optJSONObject(i);if(e!=null&&e.optInt("episodeNumber",e.optInt("episode_number",-1))==episode&&e.optInt("seasonNumber",e.optInt("season_number",season))==season){chosen=e;break;}}}
        if(chosen==null||chosen.optInt("episodeNumber",chosen.optInt("episode_number",-1))!=episode||chosen.optInt("seasonNumber",chosen.optInt("season_number",season))!=season)return new JSONObject();
        return new JSONObject().put("art",artwork.image(imagePath(text(chosen,500,"stillPath","still_path")),true)).put("summary",text(chosen,10000,"overview"));
    }
    private static JSONArray orderedCrew(JSONArray raw) {
        List<String> roles=Arrays.asList("Director","Creator","Writer","Screenplay","Executive Producer");
        List<JSONObject> rows=new ArrayList<>();
        // Directors can occur after hundreds of technical credits in TMDB responses.
        for(int i=0;raw!=null&&i<Math.min(3000,raw.length());i++) {
            JSONObject row=raw.optJSONObject(i);if(row!=null&&roles.contains(text(row,100,"job","department")))rows.add(row);
        }
        rows.sort(Comparator.comparingInt(row->roles.indexOf(text(row,100,"job","department"))));
        return new JSONArray(rows.subList(0,Math.min(12,rows.size())));
    }
    private JSONObject person(long id)throws Exception {
        if(source.equals("ombi")) {
            JSONObject saved=people.get("person:"+id);return new JSONObject(saved==null?normal(new JSONObject().put("id",id).put("name","Persoon"),"person",id).toString():saved.toString()).put("source",source);
        }
        JSONObject raw=get(prefix()+"/person/"+id+"?language=en");
        if(raw.optBoolean("adult"))throw new IOException("Deze persoon wordt niet in de cataloguszoekopdracht opgenomen.");
        JSONObject item=normal(raw,"person",id);if(item==null)throw new IOException("Persoonsgegevens niet beschikbaar.");
        return item.put("summary",text(raw,12000,"biography")).put("department",text(raw,120,"knownForDepartment","known_for_department")).put("birthday",text(raw,40,"birthday")).put("placeOfBirth",text(raw,200,"placeOfBirth","place_of_birth")).put("source",source);
    }
    JSONObject credits(String key,int offset)throws Exception {
        String[] parts=key(key).split(":");if(!parts[0].equals("person")||offset<0||offset>10000)throw new IOException("Ongeldige filmografiepagina.");
        Map<String,JSONObject> merged=new LinkedHashMap<>();
        if(source.equals("ombi"))for(String type:new String[]{"movie","tv"})collectCredits(get("/api/v2/Search/actor/"+parts[1]+"/"+type),type,merged);
        else collectCredits(get(prefix()+"/person/"+parts[1]+"/combined_credits?language=en"),"",merged);
        List<JSONObject> all=new ArrayList<>(merged.values());
        all.sort((a,b)->{int appearances=Integer.compare(appearanceRank(a),appearanceRank(b));return appearances!=0?appearances:Double.compare(b.optDouble("popularity"),a.optDouble("popularity"));});
        JSONArray items=new JSONArray();boolean incomplete=false;int lookups=0;long deadline=System.nanoTime()+10000000000L;
        for(int i=offset;i<Math.min(offset+36,all.size());i++) {
            JSONObject item=all.get(i);
            if(item.optBoolean("needsTitle")) {
                String id=item.getString("catalogKey");JSONObject cached=creditNames.get(id);
                if(cached==null&&lookups<12&&System.nanoTime()<deadline)try {
                    lookups++;JSONObject raw=get("/api/v2/Search/tv/moviedb/"+item.getString("tmdbId"));cached=normal(raw,"tv",Long.parseLong(item.getString("tmdbId")));
                    if(cached!=null){creditNames.put(id,cached);while(creditNames.size()>300)creditNames.remove(creditNames.keySet().iterator().next());}
                }catch(Exception ignored){}
                if(cached!=null){item.put("title",cached.getString("title")).put("year",cached.optString("year")).put("summary",cached.optString("summary"));if(!cached.optString("posterArt").isEmpty())item.put("posterArt",cached.getString("posterArt"));item.remove("needsTitle");}
                else incomplete=true;
            }
            items.put(item);
        }
        return new JSONObject().put("items",items).put("next",offset+36<all.size()?offset+36:-1).put("total",all.size()).put("source",source).put("warning",incomplete?"Sommige serienamen waren niet beschikbaar via Ombi. Open een poster voor de gegevens.":"");
    }
    private static int appearanceRank(JSONObject item) {
        for(String role:item.optString("credit").toLowerCase(Locale.ROOT).split(" · "))
            if(!role.matches("^(self|himself|herself|themself|themselves|archive footage)\\b.*"))return 0;
        return 1;
    }
    private void collectCredits(JSONObject raw,String defaultType,Map<String,JSONObject> all)throws Exception {
        for(String field:new String[]{"cast","crew"}) {JSONArray rows=raw.optJSONArray(field);
            for(int i=0;rows!=null&&i<Math.min(10000,rows.length());i++) {
                JSONObject row=rows.optJSONObject(i);if(row==null||row.optBoolean("adult"))continue;
                String type=text(row,20,"mediaType","media_type");if(type.isEmpty())type=defaultType;
                // Ombi's TV-credit DTO can omit TMDB's name field. Preserve the credit
                // and resolve missing names only for the visible page, within a budget.
                boolean needsTitle=source.equals("ombi")&&type.equals("tv")&&text(row,240,"title","name").isEmpty();
                if(needsTitle){row=new JSONObject(row.toString());row.put("title","Seriegegevens");}
                JSONObject item=normal(row,type,0);if(item==null||item.getString("type").equals("person"))continue;
                if(needsTitle)item.put("needsTitle",true);
                String role=text(row,120,field.equals("crew")?"job":"character");if(role.isEmpty())role=field.equals("crew")?"Crew":"Cast";
                JSONObject old=all.get(item.getString("catalogKey"));
                if(old==null)all.put(item.getString("catalogKey"),item.put("credit",role));
                else if(!old.optString("credit").contains(role)&&old.optString("credit").length()<350)old.put("credit",old.getString("credit")+" · "+role);
            }
        }
    }
    private JSONObject normal(JSONObject raw,String type,long fallback)throws Exception {
        long id=fallback>0?fallback:raw.optLong("id");if(id<=0||id>9999999999L||!Arrays.asList("movie","tv","person").contains(type))return null;
        String title=text(raw,240,"title","name");if(title.isEmpty())return null;
        String key=type+":"+id;
        JSONObject out=new JSONObject().put("id","discover:"+key).put("catalogKey",key).put("tmdbId",String.valueOf(id)).put("externalIds",new JSONObject().put("tmdb",String.valueOf(id))).put("type",type).put("title",title).put("originalTitle",text(raw,240,"originalTitle","original_title","originalName","original_name"));
        String poster=text(raw,500,type.equals("person")?"profilePath":"posterPath",type.equals("person")?"profile_path":"poster_path","poster");
        out.put("posterArt",artwork.image(poster,false)).put("art",type.equals("person")?"":artwork.image(text(raw,500,"backdropPath","backdrop_path"),true)).put("year",text(raw,4,"releaseDate","release_date","firstAirDate","first_air_date")).put("summary",text(raw,10000,"overview","biography")).put("rating",raw.optDouble("voteAverage",raw.optDouble("vote_average",0))).put("popularity",raw.optDouble("popularity",0)).put("department",text(raw,120,"knownForDepartment","known_for_department")).put("source",source);
        JSONArray countries=raw.optJSONArray("originCountry");if(countries==null)countries=raw.optJSONArray("origin_country");if(countries!=null)out.put("countries",countries);
        JSONArray networks=raw.optJSONArray("networks"),names=new JSONArray();for(int i=0;networks!=null&&i<networks.length();i++){JSONObject n=networks.optJSONObject(i);if(n!=null)names.put(n.optString("name"));}out.put("networks",names);
        if(type.equals("person")){people.put(key,new JSONObject(out.toString()));while(people.size()>300)people.remove(people.keySet().iterator().next());}
        return out;
    }
    static String imagePath(String raw) {
        if(raw==null)return "";
        if(raw.startsWith("https://image.tmdb.org/t/p/"))raw=raw.substring("https://image.tmdb.org/t/p/".length()).replaceFirst("^[^/]+","");
        return raw.matches("/[A-Za-z0-9_-]{1,160}\\.(jpg|png|webp)")?raw:"";
    }
    static final class TmdbHttp implements RequestApi.Transport {
        private final String token;
        TmdbHttp(String token)throws IOException {if(token==null||!token.matches("[A-Za-z0-9_.-]{40,4096}"))throw new IOException("Gebruik je TMDB API-leestoegangssleutel.");this.token=token;}
        public Object call(String method,String route,JSONObject body)throws Exception {
            if(!method.equals("GET")||body!=null||!route.startsWith("/3/")||route.contains(".."))throw new IOException("Ongeldige catalogusactie.");
            HttpURLConnection c=(HttpURLConnection)new URL("https://api.themoviedb.org"+route).openConnection();
            c.setInstanceFollowRedirects(false);c.setConnectTimeout(6000);c.setReadTimeout(15000);c.setRequestProperty("Authorization","Bearer "+token);c.setRequestProperty("Accept","application/json");c.setRequestProperty("User-Agent","Thuis/0.7");
            try {int code=c.getResponseCode();if(code<200||code>=300)throw new IOException(code==401||code==403?"Controleer je TMDB API-leestoegangssleutel.":code==429?"De catalogus is druk. Probeer het zo opnieuw.":"De catalogus gaf HTTP-fout "+code+".");
                try(InputStream in=c.getInputStream();ByteArrayOutputStream out=new ByteArrayOutputStream()){byte[] b=new byte[8192];int n;while((n=in.read(b))!=-1){if(out.size()+n>4000000)throw new IOException("Het antwoord van de catalogus is te groot.");out.write(b,0,n);}return new JSONObject(out.toString("UTF-8"));}
            } finally {c.disconnect();}
        }
    }
}
