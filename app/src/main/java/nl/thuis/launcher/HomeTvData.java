package nl.thuis.launcher;

import org.json.*;
import java.text.Normalizer;
import java.time.*;
import java.util.*;

/** Deterministic, explainable highlights; the provider's schedule is always authoritative. */
final class HomeTvData {
    static String titleKey(String value) {
        return Normalizer.normalize(value == null ? "" : value, Normalizer.Form.NFKD)
            .replaceAll("\\p{M}", "").toLowerCase(Locale.ROOT).replaceAll("[^\\p{L}\\p{N}]", "");
    }
    static JSONObject select(JSONArray channels, JSONArray programmes, Set<String> favourites, long now, ZoneId zone) throws Exception {
        Map<String,JSONObject> byChannel = new LinkedHashMap<>();
        for(int i=0;i<channels.length();i++){JSONObject c=channels.getJSONObject(i);byChannel.put(c.getString("id"),c);}
        List<JSONObject> live=new ArrayList<>(),today=new ArrayList<>();
        LocalDate date=Instant.ofEpochMilli(now).atZone(zone).toLocalDate();
        for(int i=0;i<programmes.length();i++){
            JSONObject p=programmes.getJSONObject(i),c=byChannel.get(p.optString("channel"));
            long start=p.optLong("start"),end=p.optLong("end");
            if(c==null||end<=now||end<=start||p.optString("title").trim().isEmpty())continue;
            JSONObject item=new JSONObject(p.toString()).put("sourceId",c.getString("sourceId"))
                .put("channelId",c.getString("id")).put("channelTitle",c.optString("title"))
                .put("channelLogo",c.optString("logo")).put("country",c.optString("country"))
                .put("language",p.optString("language").isEmpty()?c.optString("language"):p.optString("language")).put("categoryId",c.optString("categoryId")).put("canPlay",c.optBoolean("canPlay"))
                .put("provider","television").put("duration",end-start);
            boolean favourite=favourites.contains(c.getString("id"));
            int hour=Instant.ofEpochMilli(start).atZone(zone).getHour();
            int score=(favourite?30:0)+(hour>=18&&hour<24?15:0)+(!p.optString("summary").isEmpty()?4:0)+(!p.optString("art").isEmpty()?3:0);
            String category=p.optString("category").toLowerCase(Locale.ROOT);
            if(category.matches(".*(movie|film|drama|document|sport|series|serie|cinema|fiction).*"))score+=8;
            item.put("score",score).put("highlightReason",favourite?"favourite":hour>=18?"evening":"guide");
            if(start<=now)live.add(item);
            else if(Instant.ofEpochMilli(start).atZone(zone).toLocalDate().equals(date))today.add(item);
        }
        live.sort(Comparator.comparingInt((JSONObject p)->favourites.contains(p.optString("channelId"))?0:1));
        today.sort(Comparator.comparingInt((JSONObject p)->-p.optInt("score")).thenComparingLong(p->p.optLong("start")));
        JSONArray nowRow=new JSONArray(),todayRow=new JSONArray();Set<String> usedChannels=new HashSet<>(),titles=new HashSet<>();Map<String,Integer> diversity=new HashMap<>();
        for(JSONObject p:live)if(nowRow.length()<10&&usedChannels.add(p.optString("channelId")))nowRow.put(p.put("source","now"));
        for(JSONObject p:today){String channel=p.optString("channelId"),key=titleKey(p.optString("title"));
            if(todayRow.length()>=12)break;if(diversity.getOrDefault(channel,0)>=2||!titles.add(key))continue;
            diversity.put(channel,diversity.getOrDefault(channel,0)+1);todayRow.put(p.put("source","today"));
        }
        return new JSONObject().put("now",nowRow).put("today",todayRow).put("updated",now).put("date",date.toString()).put("timezone",zone.getId());
    }
    /** Require an exact normalized title and reject remakes/ambiguous matches. */
    static JSONObject match(JSONObject programme, JSONArray results) {
        JSONObject match=null;String title=titleKey(programme.optString("title")),year=programme.optString("year");
        for(int i=0;i<results.length();i++){JSONObject p=results.optJSONObject(i);if(p==null||p.optString("type").equals("person"))continue;
            if(!title.equals(titleKey(p.optString("title")))&&!title.equals(titleKey(p.optString("originalTitle"))))continue;
            if(!year.isEmpty()&&!year.equals(p.optString("year")))continue;
            if(match!=null)return null;match=p;
        }return match;
    }
}
