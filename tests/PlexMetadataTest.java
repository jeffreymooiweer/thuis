package nl.thuis.launcher;
import org.json.*;
import java.util.*;

public final class PlexMetadataTest {
    private static int checks;
    private static void check(boolean value,String message){if(!value)throw new AssertionError(message);checks++;}
    private static JSONObject rows(JSONObject... items) throws Exception {return new JSONObject().put("MediaContainer",new JSONObject().put("Metadata",new JSONArray(Arrays.asList(items))));}
    private static JSONObject item(String key,String type,String summary) throws Exception {return new JSONObject().put("ratingKey",key).put("type",type).put("summary",summary);}
    public static void main(String[] args) throws Exception {
        PlexMetadata resolver=new PlexMetadata();List<List<String>> calls=new ArrayList<>();
        JSONObject series=item("10","show","De beschrijving van de serie.").put("Genre",new JSONArray().put(new JSONObject().put("tag","Drama")));
        JSONObject episode=item("12","episode","").put("grandparentRatingKey","10");
        JSONObject season=item("11","season","").put("parentRatingKey","10");
        JSONObject full=item("20","movie","Eigen beschrijving behouden.");
        PlexMetadata.Fetch source=keys->{calls.add(keys);List<JSONObject> result=new ArrayList<>();for(String key:keys){if(key.equals("10"))result.add(series);if(key.equals("11"))result.add(season);if(key.equals("12"))result.add(episode);}return rows(result.toArray(new JSONObject[0]));};
        JSONObject recent=rows(season,full),continuing=rows(episode,new JSONObject(episode.toString()));
        check(resolver.enrich(recent,continuing,source,1000),"parent details fill missing summaries");
        check(season.getString("summary").equals(series.getString("summary")),"season inherits show summary");
        check(episode.getString("summary").equals(series.getString("summary")),"episode falls back to series");
        check(full.getString("summary").equals("Eigen beschrijving behouden."),"existing description preserved");
        check(calls.size()==2&&calls.get(0).size()==2&&calls.get(1).equals(Arrays.asList("10")),"batch and deduplicate shared parents");
        check(season.getJSONArray("Genre").length()==1,"genre follows source description");
        JSONObject fresh=item("13","episode","").put("grandparentRatingKey","10");calls.clear();
        resolver.enrich(rows(fresh),rows(),source,2000);
        check(calls.size()==1&&!calls.get(0).contains("10"),"cached parent avoids repeated network query");
        check(fresh.getString("summary").equals(series.getString("summary")),"parent cache works across refreshes");
        JSONObject bad=item("bad/../../1","show","");calls.clear();
        check(!resolver.enrich(rows(bad),rows(),source,3000)&&calls.isEmpty(),"invalid keys never fetched");
        JSONObject empty=item("33","show","");calls.clear();resolver.enrich(rows(empty),rows(),source,3000);resolver.enrich(rows(empty),rows(),source,4000);
        check(calls.size()==1,"missing details have a short negative cache");
        resolver.enrich(rows(empty),rows(),source,400000);check(calls.size()==2,"missing descriptions can be retried");
        check(!resolver.enrich(rows(item("44","show","")),rows(),keys->{throw new Exception("offline");},5000),"offline server keeps the usable feed");
        JSONObject own=item("50","episode","").put("grandparentRatingKey","10");
        resolver.enrich(rows(own),rows(),keys->rows(item("50","episode","Afleveringsbeschrijving")),6000);
        check(own.getString("summary").equals("Afleveringsbeschrijving"),"specific episode summary wins");
        check(PlexData.first(new JSONObject("{\"summary\":\"  \",\"parentSummary\":\"null\",\"grandparentSummary\":\"Serie\"}"),"summary","parentSummary","grandparentSummary").equals("Serie"),"blank and null summaries fall through");
        resolver.clear();calls.clear();resolver.enrich(rows(item("10","show","")),rows(),source,7000);
        check(calls.size()==1,"changing accounts can clear the metadata cache");
        JSONObject many=rows();JSONArray list=many.getJSONObject("MediaContainer").getJSONArray("Metadata");for(int i=100;i<300;i++)list.put(item(""+i,"show",""));calls.clear();resolver.enrich(many,rows(),source,8000);
        check(calls.size()==1&&calls.get(0).size()==24,"oversized server feeds cannot cause unbounded requests");
        System.out.println(checks+" Plex metadata checks passed.");
    }
}
