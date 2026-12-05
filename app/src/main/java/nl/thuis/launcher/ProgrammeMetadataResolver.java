package nl.thuis.launcher;

import org.json.*;
import java.net.URLEncoder;
import java.util.*;
import java.util.function.LongSupplier;
import java.io.IOException;

/** Bounded read-only catalogue lookup. Broadcast timing always remains in the EPG. */
final class ProgrammeMetadataResolver {
    interface Catalogue { JSONObject call(JSONObject query)throws Exception; }
    interface Maze { Object get(String path)throws Exception; }
    private final Catalogue catalogue;private final Maze maze;private final LongSupplier clock;private final DutchProgrammeArtwork dutch;
    ProgrammeMetadataResolver(Catalogue catalogue,Maze maze){this(catalogue,maze,System::nanoTime);}
    ProgrammeMetadataResolver(Catalogue catalogue,Maze maze,LongSupplier clock){this(catalogue,maze,clock,null);}
    ProgrammeMetadataResolver(Catalogue catalogue,Maze maze,LongSupplier clock,DutchProgrammeArtwork dutch){this.catalogue=catalogue;this.maze=maze;this.clock=clock;this.dutch=dutch;}
    private final class Budget {
        final long deadline=clock.getAsLong()+20000000000L;int calls;
        void check()throws IOException{if(clock.getAsLong()>=deadline||++calls>18)throw new IOException("Programme lookup will continue later");}
        Object get(String path)throws Exception{check();return maze.get(path);}
    }
    static String language(JSONObject p,String fallback){
        String value=p.optString("language").split("[,; ]")[0].toLowerCase(Locale.ROOT);
        if(value.matches("[a-z]{2}(?:-[a-z]{2})?"))return value;
        // Only a query-language hint; never infer a programme's country from the UI language.
        String[] groups={"nl:NL","de:DE,AT","fr:FR","en:GB,US,IE,AU,NZ","es:ES,MX,AR,CL,CO","pt:PT,BR","it:IT","da:DK","sv:SE","nb:NO","fi:FI","pl:PL","cs:CZ","sk:SK","hu:HU","ro:RO","el:GR","tr:TR","ja:JP","ko:KR","zh:CN,TW","uk:UA","he:IL","hi:IN","id:ID"};
        for(String group:groups){String[] part=group.split(":");if(Arrays.asList(part[1].split(",")).contains(p.optString("country")))return part[0];}
        return DiscoveryApi.language(fallback);
    }
    JSONObject resolve(JSONObject p,String locale)throws Exception{
        JSONObject extra=new JSONObject(),localArt=null;boolean failed=false;JSONArray candidates=new JSONArray();JSONObject match=null;Budget budget=new Budget();
        if(dutch!=null&&p.optString("art").isEmpty()&&DutchProgrammeArtwork.candidate(p)!=null)try{budget.check();localArt=dutch.resolve(p);}catch(Exception e){failed=true;}
        LinkedHashSet<String> languages=new LinkedHashSet<>(Arrays.asList(language(p,locale),DiscoveryApi.language(locale),"en"));
        List<String> queries=ProgrammeMetadata.queries(p);int calls=0;
        // Translated search results expose local titles that an English-only response omits.
        outer:for(String lang:languages)for(String query:queries){
            if(++calls>5)break outer;
            try{budget.check();JSONObject response=catalogue.call(new JSONObject().put("op","search").put("query",query).put("language",lang));if(response.optBoolean("unconfigured"))break outer;
                JSONArray list=response.optJSONArray("items");for(int i=0;list!=null&&i<list.length();i++)candidates.put(list.get(i));
                match=ProgrammeMetadata.match(p,candidates);if(match!=null)break outer;
            }catch(Exception e){failed=true;break outer;}
        }
        if(match!=null){
            extra=new JSONObject(match.toString());
            try{budget.check();JSONObject full=catalogue.call(new JSONObject().put("op","detail").put("id",match.getString("catalogKey")).put("language",DiscoveryApi.language(locale))).optJSONObject("item");if(full!=null){for(Iterator<String> it=full.keys();it.hasNext();){String key=it.next();Object v=full.get(key);if(!(v instanceof String)||!((String)v).isEmpty())extra.put(key,v);}}}catch(Exception e){failed=true;}
            extra.put("metadataSource","TMDB").put("metadataUrl","https://www.themoviedb.org/"+match.optString("catalogKey").replace(':','/')).put("artKind","programme");
            if(match.optString("type").equals("tv")&&p.optInt("seasonNumber",-1)>=0&&p.optInt("episodeNumber",0)>0)try{
                budget.check();JSONObject ep=catalogue.call(new JSONObject().put("op","episode").put("id",match.getString("catalogKey")).put("season",p.getInt("seasonNumber")).put("episode",p.getInt("episodeNumber")).put("language",DiscoveryApi.language(locale))).optJSONObject("item");
                if(ep!=null){if(!ep.optString("art").isEmpty()){if(!extra.optString("art").isEmpty())extra.put("artFallback",extra.getString("art"));extra.put("art",ep.getString("art")).put("artKind","episode");}if(!ep.optString("summary").isEmpty())extra.put("summary",ep.getString("summary"));}
            }catch(Exception e){failed=true;}
        }
        // A verified Dutch photo already solves the generic artwork lookup. Only keep
        // searching another service when an exact episode image could improve it.
        if(!ProgrammeMetadata.movie(p)&&(extra.optString("art").isEmpty()&&localArt==null||p.optInt("episodeNumber",0)>0&&!extra.optString("artKind").equals("episode"))){
            try{JSONObject found=tvmaze(p,extra,budget);
                if(found!=null){failed|=found.optBoolean("incomplete");boolean replace=extra.optString("art").isEmpty()||found.optString("artKind").equals("episode");
                    if(replace&&!found.optString("art").isEmpty()){
                        if(!extra.optString("art").isEmpty())extra.put("artFallback",extra.getString("art"));
                        for(String key:new String[]{"art","artKind","metadataSource","metadataUrl"})if(found.has(key))extra.put(key,found.get(key));
                    }
                    for(String key:new String[]{"summary","genres","year","type","posterArt","metadataSource","metadataUrl"})if((!extra.has(key)||extra.optString(key).isEmpty())&&found.has(key))extra.put(key,found.get(key));
                    if(!found.optString("episodeSummary").isEmpty())extra.put("summary",found.getString("episodeSummary"));
                    // A Dutch broadcast title may be a TVmaze alias while the catalogue only knows
                    // the original series title. Retry that verified identity, never a fuzzy web image.
                    if(extra.optString("art").isEmpty()&&localArt==null)try{JSONObject alternative=catalogueArtwork(p,found,locale,budget);if(alternative!=null)for(String key:new String[]{"art","artKind","metadataSource","metadataUrl"})extra.put(key,alternative.get(key));}catch(Exception e){failed=true;}
                }
            }catch(Exception e){failed=true;}
        }
        // A correctly identified Dutch programme photo takes priority over generic catalogue art.
        // An exact episode still remains preferable unless the UI already reported a broken image.
        if(localArt!=null&&(!extra.optString("artKind").equals("episode")||p.optBoolean("artFailed"))){
            extra.remove("artFallback");for(String key:new String[]{"art","artKind","metadataSource","metadataUrl"})extra.put(key,localArt.get(key));
        }
        // Do not persist a transient API failure as a permanent 'not found'.
        return extra.put("lookupComplete",!failed);
    }
    private JSONObject catalogueArtwork(JSONObject p,JSONObject show,String locale,Budget budget)throws Exception{
        if(ProgrammeMetadata.queries(p).stream().anyMatch(q->HomeTvData.titleKey(q).equals(HomeTvData.titleKey(show.optString("title")))))return null;
        budget.check();JSONObject response=catalogue.call(new JSONObject().put("op","search").put("query",show.getString("title")).put("language","en"));JSONArray rows=response.optJSONArray("items");if(rows==null)return null;
        JSONObject identity=new JSONObject(p.toString()).put("title",show.getString("title")).put("year",show.optString("year"));JSONObject match=ProgrammeMetadata.match(identity,rows);if(match==null||!match.optString("type").equals("tv"))return null;
        budget.check();JSONObject full=catalogue.call(new JSONObject().put("op","detail").put("id",match.getString("catalogKey")).put("language",DiscoveryApi.language(locale))).optJSONObject("item");if(full==null||full.optString("art").isEmpty())return null;
        JSONObject a=show.optJSONObject("externalIds"),b=full.optJSONObject("externalIds");for(String key:new String[]{"imdb","tvdb"})if(a!=null&&b!=null&&!a.optString(key).isEmpty()&&!b.optString(key).isEmpty()&&!a.optString(key).equals(b.optString(key)))return null;
        return new JSONObject().put("art",full.getString("art")).put("artKind","programme").put("metadataSource","TMDB").put("metadataUrl","https://www.themoviedb.org/"+match.getString("catalogKey").replace(':','/'));
    }
    private JSONObject tvmaze(JSONObject p,JSONObject primary,Budget budget)throws Exception{
        JSONObject show=null,external=primary.optJSONObject("externalIds");
        if(external!=null)for(String id:new String[]{"tvdb","imdb"}){String value=external.optString(id);if(!value.matches(id.equals("imdb")?"tt[0-9]+":"[0-9]+"))continue;
            Object lookup=budget.get("/lookup/shows?"+(id.equals("tvdb")?"thetvdb":"imdb")+"="+value);if(lookup instanceof JSONObject&&((JSONObject)lookup).optInt("id")>0){show=(JSONObject)lookup;break;}}
        if(show==null){
            JSONArray candidates=new JSONArray();Map<Integer,JSONObject> originals=new HashMap<>();int aliases=0;
            for(String query:ProgrammeMetadata.queries(p)){
                Object response=budget.get("/search/shows?q="+URLEncoder.encode(query,"UTF-8"));if(!(response instanceof JSONArray))continue;JSONArray rows=(JSONArray)response;
                for(int i=0;i<Math.min(12,rows.length());i++){
                    JSONObject wrapper=rows.optJSONObject(i),s=wrapper==null?null:wrapper.optJSONObject("show");if(s==null||originals.containsKey(s.optInt("id")))continue;
                    JSONObject c=normal(s);originals.put(s.optInt("id"),s);
                    if(ProgrammeMetadata.localProgramme(p)&&!p.optString("country").isEmpty()&&c.getJSONArray("countries").length()>0&&!ProgrammeMetadata.country(p,c))continue;
                    if(aliases<3&&i<3&&!HomeTvData.titleKey(query).equals(HomeTvData.titleKey(c.optString("title")))){
                        aliases++;Object raw=budget.get("/shows/"+s.getInt("id")+"/akas");JSONArray akas=new JSONArray();if(raw instanceof JSONArray)for(int a=0;a<((JSONArray)raw).length();a++){JSONObject aka=((JSONArray)raw).optJSONObject(a);if(aka!=null)akas.put(aka.optString("name"));}c.put("aliases",akas);
                    }candidates.put(c);
                }
                JSONObject chosen=ProgrammeMetadata.match(p,candidates);if(chosen!=null){show=originals.get(chosen.getInt("id"));break;}
            }
        }
        if(show==null)return null;JSONObject result=normal(show);String poster=result.optString("art");
        Object images=null;try{images=budget.get("/shows/"+show.getInt("id")+"/images");}catch(Exception e){result.put("incomplete",true);}String background=background(images instanceof JSONArray?(JSONArray)images:new JSONArray());
        result.put("art",background).put("artKind","programme");
        int season=p.optInt("seasonNumber",-1),episode=p.optInt("episodeNumber",0);
        if(season>=0&&episode>0)try{Object raw=budget.get("/shows/"+show.getInt("id")+"/episodebynumber?season="+season+"&number="+episode);if(raw instanceof JSONObject){JSONObject ep=(JSONObject)raw;String still=image(ep.optJSONObject("image"));if(!still.isEmpty())result.put("art",still).put("artKind","episode");String summary=ProgrammeMetadata.clean(ep.optString("summary","").replaceAll("<[^>]+>",""));if(!summary.isEmpty())result.put("episodeSummary",summary);}}catch(Exception e){result.put("incomplete",true);}
        if(!poster.isEmpty())result.put("posterArt",poster);return result;
    }
    static JSONObject normal(JSONObject s)throws Exception{
        JSONObject network=s.optJSONObject("network");if(network==null)network=s.optJSONObject("webChannel");JSONObject country=network==null?null:network.optJSONObject("country");JSONArray countries=new JSONArray(),networks=new JSONArray();
        if(country!=null)countries.put(country.optString("code"));if(network!=null)networks.put(network.optString("name"));JSONObject external=s.optJSONObject("externals"),ids=new JSONObject();if(external!=null){if(!external.isNull("imdb"))ids.put("imdb",external.optString("imdb"));if(!external.isNull("thetvdb"))ids.put("tvdb",external.optString("thetvdb"));}
        return new JSONObject().put("id",s.optInt("id")).put("type","tv").put("title",s.optString("name")).put("year",s.optString("premiered","").replaceFirst("-.*$", "")).put("countries",countries).put("networks",networks)
            .put("art",image(s.optJSONObject("image"))).put("summary",ProgrammeMetadata.clean(s.optString("summary","").replaceAll("<[^>]+>",""))).put("genres",s.optJSONArray("genres"))
            .put("externalIds",ids).put("metadataSource","TVmaze · CC BY-SA").put("metadataUrl","https://www.tvmaze.com/shows/"+s.optInt("id"));
    }
    static String image(JSONObject image){if(image==null)return "";String url=image.optString("original",image.optString("medium"));return url.matches("https://static\\.tvmaze\\.com/uploads/images/[A-Za-z0-9/_.-]+")?url:"";}
    static String background(JSONArray rows)throws Exception{String best="";double score=-1;for(int i=0;i<rows.length();i++){JSONObject row=rows.optJSONObject(i);if(row==null||!(row.optString("type").equals("background")||row.optString("type").equals("poster")||row.isNull("type")||row.optString("type").isEmpty()))continue;JSONObject res=row.optJSONObject("resolutions"),original=res==null?null:res.optJSONObject("original");if(original==null)continue;
        int w=original.optInt("width"),h=original.optInt("height");if(w<480||h<=0||w/(double)h<1.3||w/(double)h>2.2)continue;
        String url=image(new JSONObject().put("original",original.optString("url")));double rank=(row.optString("type").equals("background")?2000:0)+Math.min(w,1920)-Math.abs(w/(double)h-16d/9d)*500+(row.optBoolean("main")?100:0);if(!url.isEmpty()&&rank>score){score=rank;best=url;}
    }return best;}
}
