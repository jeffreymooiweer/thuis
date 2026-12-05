package nl.thuis.launcher;

import org.json.*;
import java.util.*;
import java.util.regex.*;

/** Programme identity, independently testable without network or Android state. */
final class ProgrammeMetadata {
    private static final Pattern EPISODE=Pattern.compile("(?iu)\\s*(?:[-–:|]\\s*)?(?:s\\d{1,3}\\s*e\\d{1,4}|(?:afl(?:evering)?|episode|ep|folge|épisode|episodio|episódio)\\.?\\s*\\d{1,4}(?:\\s*/\\s*\\d+)?|(?:seizoen|season|staffel|saison|temporada)\\s*\\d+)(?:\\s*[-–:]\\s*.*)?$");
    private static final Pattern EDITION=Pattern.compile("(?iu)\\s*[-–:|]\\s*(?:late? (?:editie|edition)|vroege editie|laat|herhaling|rerun|repeat|wiederholung|rediffusion|répétition|repetición|reprise)\\s*$");
    static String clean(String s){return s==null?"":s.replace("&amp;","&").replace("&#39;","'").replace("&apos;","'").replace("&quot;","\"").replace("&nbsp;"," ").replace('\u00a0',' ').replaceAll("\\s+"," ").trim();}
    static List<String> queries(JSONObject programme){
        LinkedHashSet<String> terms=new LinkedHashSet<>();String title=clean(programme.optString("title"));add(terms,title);
        String base=title.replaceAll("(?iu)\\s*[\\[(](?:HD|FHD|UHD|4K|R|herhaling|repeat|wiederholung)[\\])]\\s*$","");
        base=EPISODE.matcher(base).replaceFirst("").trim();base=EDITION.matcher(base).replaceFirst("").trim();
        base=base.replaceAll("(?iu)\\b(\\d{1,2})[.:](\\d{2})\\s*uur\\b","$1:$2");add(terms,base);
        // Only remove a subtitle when the EPG explicitly identifies it as such.
        String sub=clean(programme.optString("subtitle"));if(!sub.isEmpty()&&base.endsWith(sub))add(terms,base.substring(0,base.length()-sub.length()).replaceFirst("\\s*[-–:|]\\s*$", ""));
        if(movie(programme))add(terms,base.replaceFirst("\\s*\\((?:19|20)\\d{2}\\)$", ""));
        return new ArrayList<>(terms);
    }
    private static void add(Set<String> list,String value){value=value.trim();if(value.length()>=2&&value.length()<=120)list.add(value);}
    static boolean movie(JSONObject p){return p.optString("category").toLowerCase(Locale.ROOT).matches(".*\\b(movie|film|cinema|película|filme|spielfilm)\\b.*");}
    static String year(JSONObject p){String year=p.optString("year");if(year.matches("(?:19|20)[0-9]{2}"))return year;if(movie(p)){Matcher m=Pattern.compile("\\((19[0-9]{2}|20[0-9]{2})\\)$").matcher(p.optString("title"));if(m.find())return m.group(1);}return "";}
    static boolean localProgramme(JSONObject p){String s=(p.optString("category")+" "+p.optString("title")).toLowerCase(Locale.ROOT);return s.matches(".*\\b(nieuws|journaal|news|nachrichten|tagesschau|journal|noticias|notizie|weerbericht|weather|météo)\\b.*");}
    static String channelKey(String s){return HomeTvData.titleKey(clean(s).replaceAll("(?iu)\\b(?:HD|FHD|UHD|4K)\\b", ""));}
    static boolean network(JSONObject p,JSONObject candidate){String channel=channelKey(p.optString("channelTitle"));JSONArray names=candidate.optJSONArray("networks");for(int i=0;!channel.isEmpty()&&names!=null&&i<names.length();i++)if(channel.equals(channelKey(names.optString(i))))return true;return false;}
    static boolean country(JSONObject p,JSONObject candidate){String code=p.optString("country");JSONArray countries=candidate.optJSONArray("countries");for(int i=0;!code.isEmpty()&&countries!=null&&i<countries.length();i++)if(code.equalsIgnoreCase(countries.optString(i)))return true;return false;}
    static JSONObject match(JSONObject programme,JSONArray candidates){
        JSONObject best=null;int top=-1,runner=-1;Map<String,JSONObject> matches=new LinkedHashMap<>();Map<String,Integer> scores=new HashMap<>();List<String> queries=queries(programme);
        for(int i=0;i<candidates.length();i++){
            JSONObject c=candidates.optJSONObject(i);if(c==null||c.optString("type").equals("person")||c.optBoolean("adult"))continue;
            String id=c.optString("catalogKey",c.optString("id"));if(id.isEmpty())id=c.optString("type")+":"+c.optString("title")+":"+c.optString("year");
            String type=c.optString("type");if(movie(programme)&&!type.equals("movie"))continue;
            String year=year(programme),candidateYear=c.optString("year");
            if(!year.isEmpty()&&!candidateYear.isEmpty()&&(type.equals("movie")&&!year.equals(candidateYear)||type.equals("tv")&&year.compareTo(candidateYear)<0))continue;
            if(localProgramme(programme)&&!programme.optString("country").isEmpty()&&c.optJSONArray("countries")!=null&&c.optJSONArray("countries").length()>0&&!country(programme,c))continue;
            List<String> titles=new ArrayList<>(Arrays.asList(c.optString("title"),c.optString("originalTitle")));JSONArray aliases=c.optJSONArray("aliases");for(int a=0;aliases!=null&&a<aliases.length();a++)titles.add(aliases.optString(a));
            int score=-1;for(int q=0;q<queries.size();q++)for(String t:titles)if(!t.isEmpty()&&HomeTvData.titleKey(queries.get(q)).equals(HomeTvData.titleKey(clean(t))))score=Math.max(score,q==0?100:92);
            if(score<0)continue;
            if(network(programme,c))score+=18;
            if(country(programme,c))score+=8;
            if(!year.isEmpty()&&year.equals(candidateYear))score+=12;
            if(score>scores.getOrDefault(id,-1)){scores.put(id,score);matches.put(id,c);}
        }
        for(String id:scores.keySet()){int score=scores.get(id);if(score>top){runner=top;top=score;best=matches.get(id);}else runner=Math.max(runner,score);}
        return top-runner>=10?best:null;
    }
    static String cacheKey(JSONObject p,String language){
        return "v5|"+language+"|"+p.optString("country")+"|"+channelKey(p.optString("channelTitle"))+"|"+HomeTvData.titleKey(clean(p.optString("title")))+"|"+p.optString("year")+"|"+p.optString("category")+"|"+p.optString("seasonNumber")+"|"+p.optString("episodeNumber");
    }
    static JSONObject merge(JSONObject original,JSONObject extra)throws Exception{
        JSONObject result=new JSONObject(original.toString());
        if(result.optString("art").isEmpty()&&!extra.optString("art").isEmpty())result.put("art",extra.getString("art")).put("artKind",extra.optString("artKind","programme"));
        if(result.optString("summary").isEmpty()&&!extra.optString("summary").isEmpty())result.put("summary",extra.getString("summary"));
        for(String key:new String[]{"genres","people","trailer","metadataSource","metadataUrl","artFallback"})if(extra.has(key))result.put(key,extra.get(key));
        // EPG dates, titles, episode labels and descriptions must not become series-premiere data.
        if(result.optString("year").isEmpty()&&extra.optString("type").equals("movie"))result.put("year",extra.optString("year"));
        return result;
    }
}
