package nl.thuis.launcher;

import org.json.*;
import java.text.Normalizer;
import java.util.*;
import java.util.regex.Pattern;

/** Reversible presentation of provider channels. No stream is probed to classify a divider. */
final class ChannelLineups {
    static final String COUNTRY="country:";
    private static final Set<String> ISO=new HashSet<>(Arrays.asList(Locale.getISOCountries()));
    // Deliberately requires both a decorated envelope AND a heading vocabulary.
    private static final Pattern ENVELOPE=Pattern.compile("^[^\\p{L}\\p{N}]{2,}.*[^\\p{L}\\p{N}]{2,}$");
    private static final Pattern HEADING=Pattern.compile("(?i)\\b(?:regional[e]?|regionaal|general|others|other|overig|national|nationaal|algemeen|entertainment|entertanment|sport[s]?|kids|children|kinderen|kinder|natur|nature|music|muziek|documentar(?:y|ies)|documentries|cinema|movies|films|news|nieuws|adult|xxx|ppv|channels|zenders|24[/ ]?7|netherlands|nederland|nederlands|belgium|france|germany|united kingdom|npo|via[ -]?play|videoland|espn|formula 1|prime|dazn|hbo max|series|en|and|zone|anime play|rakuten)\\b");
    static JSONObject settings(JSONObject config){JSONObject p=config.optJSONObject("channelLineup");return p==null?new JSONObject():p;}
    static boolean validCountry(String code){return ISO.contains(code);}
    static String countryName(String code){return validCountry(code)?new Locale("",code).getDisplayCountry(Locale.ENGLISH):"Unassigned";}
    static String categoryCountry(String id,String name,JSONObject prefs){JSONObject map=prefs.optJSONObject("countries");String custom=map==null?"":map.optString(id);if(custom.equals("none"))return "";if(validCountry(custom))return custom;try{return XtreamApi.category(id,name).optString("countryCode");}catch(Exception e){return "";}}
    static String country(LiveTvData.Channel c,JSONObject prefs){
        JSONObject map=prefs.optJSONObject("countries");String key=c.categoryId.isEmpty()?c.group:c.categoryId;
        if(map!=null&&map.has(key))return categoryCountry(key,c.group,prefs);
        String inferred=ChannelVariants.identity(c).key.split("\u001f",-1)[0];return validCountry(inferred)?inferred:"";
    }
    static boolean divider(LiveTvData.Channel c){
        String title=Normalizer.normalize(c.title,Normalizer.Form.NFKC).trim();
        if(title.replaceAll("[^\\p{L}\\p{N}]","").isEmpty())return true;
        if(!ENVELOPE.matcher(title).matches())return false;
        // A genuine EPG mapping wins over the heuristic. Some providers use 0/null for no mapping.
        if(!c.epgId.isEmpty()&&!c.epgId.equals("0")&&!c.epgId.equalsIgnoreCase("null"))return false;
        if(!HEADING.matcher(title).find())return false;
        String remainder=HEADING.matcher(title).replaceAll(" ").replaceAll("[^\\p{L}\\p{N}]"," ").trim();
        if(remainder.isEmpty()||validCountry(ChannelVariants.country(remainder)))return true;
        for(String token:remainder.split("\\s+"))if(!validCountry(ChannelVariants.country(token)))return false;
        return true;
    }
    static List<LiveTvData.Channel> deduplicate(List<LiveTvData.Channel> raw){
        Map<String,LiveTvData.Channel> seen=new LinkedHashMap<>();
        for(LiveTvData.Channel c:raw){String key=c.source+":"+c.id;LiveTvData.Channel old=seen.get(key);if(old==null)seen.put(key,new LiveTvData.Channel(c));else{old.groups.addAll(c.groups);old.aliases.addAll(c.aliases);}}
        return new ArrayList<>(seen.values());
    }
    static JSONArray categories(JSONObject config) throws Exception {
        JSONArray out=new JSONArray(),ids=config.optJSONArray("categoryIds");JSONObject names=config.optJSONObject("categoryNames"),prefs=settings(config);
        if(ids!=null)for(int i=0;i<ids.length();i++){String id=ids.optString(i),name=names==null?id:names.optString(id,id),code=categoryCountry(id,name,prefs);out.put(new JSONObject().put("id",id).put("name",name).put("countryCode",code).put("countryName",countryName(code)));}return out;
    }
    static JSONArray bundles(JSONArray categories) throws Exception {
        Map<String,Integer> counts=new TreeMap<>();for(int i=0;i<categories.length();i++){String c=categories.getJSONObject(i).optString("countryCode");if(validCountry(c))counts.put(c,counts.getOrDefault(c,0)+1);}
        List<String> codes=new ArrayList<>(counts.keySet());codes.sort(Comparator.comparing(ChannelLineups::countryName));JSONArray out=new JSONArray();for(String code:codes)out.put(new JSONObject().put("id",COUNTRY+code).put("name",countryName(code)).put("countryCode",code).put("countryName",countryName(code)).put("categoryCount",counts.get(code)).put("bundle",true));return out;
    }
    static List<String> categoryIds(JSONArray categories,String selection){List<String> out=new ArrayList<>();for(int i=0;i<categories.length();i++){JSONObject c=categories.optJSONObject(i);if(c!=null&&(selection.equals(c.optString("id"))||selection.equals(COUNTRY+c.optString("countryCode"))&&!c.optString("countryCode").isEmpty()))out.add(c.optString("id"));}return out;}
    static String defaultSelection(JSONArray categories){if(categories.length()==0)return "";JSONObject first=categories.optJSONObject(0);String code=first.optString("countryCode");return validCountry(code)?COUNTRY+code:first.optString("id");}
    static String selectionName(JSONArray categories,String id){if(id.startsWith(COUNTRY))return countryName(id.substring(COUNTRY.length()));for(int i=0;i<categories.length();i++)if(categories.optJSONObject(i).optString("id").equals(id))return categories.optJSONObject(i).optString("name");return "All channels";}

    private static final Pattern KEY_MARKS=Pattern.compile("[\\p{M}\\p{Cf}]"),KEY_SPACING=Pattern.compile("[\\s\\p{Z}._|:\\-]");
    static String nameKey(String name){return KEY_SPACING.matcher(KEY_MARKS.matcher(Normalizer.normalize(name,Normalizer.Form.NFKD)).replaceAll("").toLowerCase(Locale.ROOT)).replaceAll("");}
    // Provider categories are not standardised. Match whole words in Latin/Cyrillic/Arabic
    // labels and explicit phrases in scripts where spaces are not word separators.
    private static final Pattern[] THEMES={null,
        themeWords("news|nieuws|nachrichten|actualites|informations|noticias|notizie|wiadomosci|zpravy|spravy|hirado|stiri|nyheter|nyheder|uutiset|haber|vesti|novosti|вести|новости|اخبار|أخبار|الاخبار|الأخبار|cnn|bbc news|euronews|al jazeera", "新闻|新聞|ニュース|ข่าว|समाचार"),
        themeWords("cinema|movies?|films?|film1|hbo|cinemax|peliculas|filmes|kino|sinema|filmek|filmy|ταινιες|кино|фильмы|افلام|أفلام|الافلام|الأفلام", "电影|電影|映画|ภาพยนตร์"),
        themeWords("sports?|esports|espn|eurosport|ziggo sport|formula|f1|viaplay|dazn|bein|deportes|desporto|esportes|sportowe|spor|urheilu|idrott|αθλητικα|спорт|رياضة|الرياضة|رياضية|الرياضية", "体育|體育|スポーツ|กีฬา|खेल"),
        themeWords("documentaries|documentries|documentary|discovery|national geographic|nat geo|history|animal planet|documentaires|documentales|documentarios|documentari|dokumentation|dokumentar|dokumentalne|belgesel|وثائقية|الوثائقية", "纪录|紀錄|ドキュメンタリー|สารคดี"),
        themeWords("kids|children|kinder|kinderen|nick|nickelodeon|cartoon|baby|cbeebies|enfants|jeunesse|infantil|infantis|ninos|bambini|ragazzi|dzieci|detske|barn|bambino|cocuk|çocuk|детские|дети|اطفال|أطفال|الاطفال|الأطفال", "少儿|少兒|儿童|兒童|キッズ|เด็ก"),
        themeWords("music|muziek|radio|fm|3fm|mtv|xite|stingray|musique|musica|musik|muzyka|musiikki|muzik|müzik|музыка|موسيقى|الموسيقى", "音乐|音樂|音楽|เพลง"),
        themeWords("regional[e]?|regionaal|local|lokal|rtv|omroep|regionaux|regionale|regionales|regionali|regionais|lokalne|yerel|regionale|региональные|محلية|المحلية", "地方|地域"),
        themeWords("ppv|pay per view|24/7|24h|videoland|anime play|zone\\+", ""),
        themeWords("adult|adults|adultos|adulte|erwachsene|xxx|erotic|erotiek|erotique|erotico|18\\+", "")};
    private static Pattern themeWords(String words,String phrases){return Pattern.compile("(?iu)(?<![\\p{L}\\p{N}])(?:"+words+")(?![\\p{L}\\p{N}])"+(phrases.isEmpty()?"":"|(?:"+phrases+")"));}
    static int theme(LiveTvData.Channel c){String s=Normalizer.normalize(c.title+" "+String.join(" ",c.groups),Normalizer.Form.NFD).replaceAll("\\p{M}","");for(int i=THEMES.length-1;i>0;i--)if(THEMES[i].matcher(s).find())return i;return 0;}
    static int natural(String a,String b){java.util.regex.Matcher x=Pattern.compile("\\d+|\\D+").matcher(a.toLowerCase(Locale.ROOT)),y=Pattern.compile("\\d+|\\D+").matcher(b.toLowerCase(Locale.ROOT));while(x.find()){if(!y.find())return 1;String p=x.group(),q=y.group();int n;if(Character.isDigit(p.charAt(0))&&Character.isDigit(q.charAt(0))){p=p.replaceFirst("^0+(?!$)","");q=q.replaceFirst("^0+(?!$)","");n=Integer.compare(p.length(),q.length());if(n==0)n=p.compareTo(q);}else n=p.compareTo(q);if(n!=0)return n;}return y.find()?-1:0;}
    static List<LiveTvData.Channel> organize(List<LiveTvData.Channel> raw,JSONObject config,String lineup,ChannelVariants.Capabilities caps){
        JSONObject prefs=settings(config);List<LiveTvData.Channel> filtered=new ArrayList<>();
        for(LiveTvData.Channel c:deduplicate(raw))if(!prefs.optBoolean("hideDividers",true)||!divider(c)){String key=c.categoryId.isEmpty()?c.group:c.categoryId;JSONObject maps=prefs.optJSONObject("countries");if(maps!=null&&maps.has(key))c.country=categoryCountry(key,c.group,prefs);filtered.add(c);}
        List<LiveTvData.Channel> out=new ArrayList<>(ChannelVariants.group(filtered,ChannelVariants.settings(config),caps));
        if(!prefs.optString("order","country").equals("provider")){
            Map<String,String> countries=new HashMap<>(),names=new HashMap<>();Map<String,Integer> anchors=new HashMap<>(),themes=new HashMap<>();
            for(LiveTvData.Channel c:out){String code=country(c,prefs),name=ChannelVariants.identity(c).name;countries.put(c.id,code);names.put(c.id,name);anchors.put(c.id,CountryChannelOrder.rank(code,name,prefs));themes.put(c.id,theme(c));}
            out.sort((a,b)->{int n=countries.get(a.id).compareTo(countries.get(b.id));if(n==0)n=Integer.compare(anchors.get(a.id),anchors.get(b.id));if(n==0)n=Integer.compare(themes.get(a.id),themes.get(b.id));if(n==0)n=natural(names.get(a.id),names.get(b.id));return n;});
        }
        int number=0;for(LiveTvData.Channel c:out){c.lineupId=lineup;c.lineupNumber=String.valueOf(++number);}return Collections.unmodifiableList(out);
    }
}
