package nl.thuis.launcher;

import org.json.*;
import java.text.Normalizer;
import java.util.*;
import java.util.regex.*;

/** Presentation groups only: every original stream remains selectable inside its bundle. */
final class PlayerChannelList {
    static final class Row {
        final String key,title;final List<LiveTvData.Channel> channels;final boolean bundle;
        Row(LiveTvData.Channel channel){key=channel.id;title=channel.title;channels=Collections.singletonList(channel);bundle=false;}
        Row(String key,String title){this.key=key;this.title=title;channels=new ArrayList<>();bundle=true;}
        boolean contains(String id){for(LiveTvData.Channel c:channels)if(c.matches(id))return true;return false;}
    }
    private static final String[][] NETWORKS={
        {"Viaplay","\\bvia\\s*play\\b"},{"ESPN","\\bespn\\b"},{"DAZN","\\bdazn\\b"},{"Sky Sports","\\bsky\\s*sports?\\b"},
        {"beIN Sports","\\bbe\\s*in\\s*sports?\\b"},{"TNT Sports","\\btnt\\s*sports?\\b"},{"Ziggo Sport","\\bziggo\\s*sport\\b"},
        {"SuperSport","\\bsuper\\s*sport\\b"},{"TSN","\\btsn\\b"},{"Sportsnet","\\bsportsnet\\b"},{"Eurosport","\\beurosport\\b"},
        {"Discovery+","\\bdiscovery\\s*\\+"},{"Optus Sport","\\boptus\\s*sport\\b"},{"Sport TV","\\bsport\\s*tv\\b"}
    };
    private static final List<Pattern> PATTERNS=new ArrayList<>();
    static {for(String[] network:NETWORKS)PATTERNS.add(Pattern.compile(network[1]));}
    private static final Pattern REGULAR=Pattern.compile("^(?:espn\\s*[1-4]?|espn\\s*(?:u|news|deportes)|viaplay\\s*tv\\s*\\+?|ziggo\\s*sport(?:\\s*(?:totaal|select|voetbal|racing|golf|tennis|docu))?|sky\\s*sports?\\s*(?:main event|premier league|football|f1|golf|cricket|tennis|news|mix|arena|action)|eurosport\\s*[12]|tnt\\s*sports?\\s*[1-4]|tsn\\s*[1-5])$");
    private static final Pattern EXTRA=Pattern.compile("\\b(extra|events?|evenementen|eventos?|overflow|ppv|feeds?|court\\s*\\d+|match\\s*\\d+)\\b|espn\\s*\\+");
    private static String norm(String value){return Normalizer.normalize(value,Normalizer.Form.NFKD).replaceAll("\\p{M}","").toLowerCase(Locale.ROOT).replaceAll("\\s+"," ").trim();}
    static String brand(LiveTvData.Channel c){for(String text:Arrays.asList(norm(c.title),norm(c.group+" "+String.join(" ",c.groups))))for(int i=0;i<PATTERNS.size();i++)if(PATTERNS.get(i).matcher(text).find())return NETWORKS[i][0];return "";}
    static String country(LiveTvData.Channel c){String code=ChannelVariants.country(c.country);if(code.matches("[A-Z]{2}"))return code;Matcher m=Pattern.compile("^country:([A-Z]{2})$").matcher(c.browseId());if(m.find())return m.group(1);for(String value:Arrays.asList(c.group,c.title)){m=Pattern.compile("^\\W*([A-Z]{2})\\s*[|:/]",Pattern.CASE_INSENSITIVE).matcher(value);if(m.find()){code=m.group(1).toUpperCase(Locale.ROOT);return code.equals("UK")?"GB":code;}}return "";}
    private static boolean regular(LiveTvData.Channel c){String title=norm(c.title).replaceFirst("^[a-z]{2}\\s*[|:/-]\\s*","").replaceAll("\\s*(?:fhd|uhd|hd|sd|4k|hevc|h\\.?26[45])\\b","").trim();return REGULAR.matcher(title).matches();}
    private static boolean numbered(LiveTvData.Channel c){return c.title.matches(".*[0-9].*");}
    private static String choice(LiveTvData.Channel c,JSONObject values){if(values==null)return "";for(String id:ids(c))if(values.has(id))return values.optString(id);return "";}
    private static Set<String> ids(LiveTvData.Channel c){Set<String> ids=new HashSet<>(c.aliases);ids.add(c.id);return ids;}
    static List<Row> rows(List<LiveTvData.Channel> channels,JSONObject config){
        if(config==null)config=new JSONObject();Map<String,Integer> dense=new HashMap<>();Map<String,String> brands=new HashMap<>(),keys=new HashMap<>();
        Set<String> pinned=new HashSet<>();for(String field:Arrays.asList("favorites","channelOrder")){JSONArray values=config.optJSONArray(field);if(values!=null)for(int i=0;i<values.length();i++)pinned.add(values.optString(i));}
        for(LiveTvData.Channel c:channels){String brand=brand(c),key=c.source+"|"+country(c)+"|"+brand;brands.put(c.id,brand);keys.put(c.id,key);if(!brand.isEmpty()&&!regular(c)&&numbered(c))dense.put(key,dense.getOrDefault(key,0)+1);}
        List<Row> out=new ArrayList<>();Map<String,Row> bundles=new LinkedHashMap<>();
        for(LiveTvData.Channel c:channels){String brand=brands.get(c.id),key=keys.get(c.id),manual=choice(c,config.optJSONObject("sportsChannels"));boolean event=manual.equals("event")||!manual.equals("regular")&&!brand.isEmpty()&&!regular(c)&&(EXTRA.matcher(norm(c.title+" "+c.group)).find()||dense.getOrDefault(key,0)>=8&&numbered(c));
            if(!config.optBoolean("compactSports",true)||!event||!Collections.disjoint(ids(c),pinned)){out.add(new Row(c));continue;}
            Row row=bundles.get(key);if(row==null){row=new Row("bundle:"+key,brand.isEmpty()?"Other sport":brand);bundles.put(key,row);out.add(row);}row.channels.add(c);
        }
        return out;
    }
    static List<LiveTvData.Channel> zap(List<Row> rows,String playing){List<LiveTvData.Channel> out=new ArrayList<>();for(Row row:rows){LiveTvData.Channel chosen=row.channels.get(0);for(LiveTvData.Channel c:row.channels)if(c.matches(playing)){chosen=c;break;}out.add(chosen);}return out;}
}
