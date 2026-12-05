package nl.thuis.launcher;

import org.json.*;
import java.text.Normalizer;
import java.util.*;
import java.util.regex.*;

/** Provider-scoped channel identities. Original streams are retained, never deleted. */
final class ChannelVariants {
    interface Capabilities { boolean supports(String codec,int height); }
    static final Capabilities ANY=(codec,height)->true;
    private static final String SEP="[\\s|:._\\-\\[\\]()]+";
    private static final String LABEL="(?:FULL[ _-]?HD|FHD|UHD|HD|SD|[248]K|(?:480|576|720|1080|1440|2160|4320)[PI]|HEVC|AVC|H[ .]?26[45]|(?:25|30|50|60)[ _-]?FPS)";
    private static final Pattern SUFFIX=Pattern.compile("(?i)"+SEP+"("+LABEL+")[\\s|:._\\-\\[\\]()]*$");
    private static final Pattern PREFIX=Pattern.compile("(?i)^\\s*[\\[(]?("+LABEL+")"+SEP);
    private static final Pattern COUNTRY=Pattern.compile("^\\s*[\\[(]?([\\p{L}]{2,3})[\\])]?[\\s]*[|:┃│/-]\\s*",Pattern.CASE_INSENSITIVE);
    private static final Map<String,String> COUNTRY_CODES=new HashMap<>();
    static { for(String code:Locale.getISOCountries()){Locale l=new Locale("",code);COUNTRY_CODES.put(code,code);COUNTRY_CODES.put(l.getISO3Country(),code);COUNTRY_CODES.put(l.getDisplayCountry(Locale.ENGLISH).toUpperCase(Locale.ROOT),code);}COUNTRY_CODES.put("UK","GB"); }
    static final class Identity {
        final String name,key,codec;final int height;final boolean labelled;
        Identity(String name,String key,String codec,int height,boolean labelled){this.name=name;this.key=key;this.codec=codec;this.height=height;this.labelled=labelled;}
    }
    static String country(String value){String s=value.trim().toUpperCase(Locale.ROOT);return COUNTRY_CODES.getOrDefault(s,s);}
    static Identity identity(LiveTvData.Channel channel){return identity(channel,null);}
    private static String categoryCountry(String group){
        if(group.isEmpty())return "";
        try{return XtreamApi.category("0",group).optString("countryCode");}catch(Exception ignored){return "";}
    }
    private static Identity identity(LiveTvData.Channel channel,Map<String,String> countries){
        String name=Normalizer.normalize(channel.title,Normalizer.Form.NFKC).trim(),region=country(channel.country);
        // Flag emoji are decoration, but still carry country information.
        if(name.codePointCount(0,name.length())>=2){int a=name.codePointAt(0),n=Character.charCount(a),b=name.codePointAt(n);if(a>=0x1f1e6&&a<=0x1f1ff&&b>=0x1f1e6&&b<=0x1f1ff){String flag=""+(char)('A'+a-0x1f1e6)+(char)('A'+b-0x1f1e6);region=region.isEmpty()?flag:region.equals(flag)?region:region+"/"+flag;name=name.substring(n+Character.charCount(b)).replaceFirst("^[\\s|:]+","");}}
        Matcher prefix=COUNTRY.matcher(name);if(prefix.find()){String code=COUNTRY_CODES.get(prefix.group(1).toUpperCase(Locale.ROOT));if(code!=null){region=region.isEmpty()?code:region.equals(code)?region:region+"/"+code;name=name.substring(prefix.end()).trim();}}
        if(region.isEmpty())region=countries==null?categoryCountry(channel.group):countries.computeIfAbsent(channel.group,ChannelVariants::categoryCountry);
        int height=0;String codec="";boolean labelled=false;
        for(int i=0;i<12;i++){Matcher end=SUFFIX.matcher(name),start=PREFIX.matcher(name);String tag;
            if(end.find()){tag=end.group(1);name=name.substring(0,end.start()).trim();}
            else if(start.find()){tag=start.group(1);name=name.substring(start.end()).trim();}
            else break;
            labelled=true;tag=tag.toUpperCase(Locale.ROOT).replaceAll("[ ._-]","");
            if(Arrays.asList("HEVC","H265").contains(tag))codec="hevc";else if(Arrays.asList("AVC","H264").contains(tag))codec="avc";
            else if(tag.equals("8K")||tag.startsWith("4320"))height=Math.max(height,4320);
            else if(tag.equals("4K")||tag.equals("UHD")||tag.startsWith("2160"))height=Math.max(height,2160);
            else if(tag.equals("2K")||tag.startsWith("1440"))height=Math.max(height,1440);
            else if(tag.equals("FHD")||tag.equals("FULLHD")||tag.startsWith("1080"))height=Math.max(height,1080);
            else if(tag.equals("HD")||tag.startsWith("720"))height=Math.max(height,720);
            else if(tag.equals("SD")||tag.startsWith("576")||tag.startsWith("480"))height=Math.max(height,576);
        }
        String canonical=name.toLowerCase(Locale.ROOT).replaceAll("[\\s._|:\\-]","");
        // Preserve +1, Extra, regions, language suffixes and other meaningful name parts.
        if(canonical.isEmpty()){canonical=channel.id;name=channel.title;}
        return new Identity(name,region+"\u001f"+channel.language.trim().toLowerCase(Locale.ROOT)+"\u001f"+canonical,codec,height,labelled);
    }
    static JSONObject settings(JSONObject config){JSONObject s=config.optJSONObject("channelVariants");return s==null?new JSONObject():s;}
    static List<String> keys(JSONObject object){List<String> out=new ArrayList<>();for(Iterator<String> i=object.keys();i.hasNext();)out.add(i.next());return out;}
    static Set<String> strings(JSONArray a){Set<String> out=new LinkedHashSet<>();if(a!=null)for(int i=0;i<a.length();i++)out.add(a.optString(i));return out;}
    static String groupId(String source,String key){return LiveTvData.hash(source+":variants:"+key);}
    static List<LiveTvData.Channel> group(List<LiveTvData.Channel> raw,JSONObject settings,Capabilities capabilities){
        Map<String,Identity> identities=new HashMap<>();Map<String,String> countries=new HashMap<>();Map<String,Set<String>> epgs=new HashMap<>();
        for(LiveTvData.Channel c:raw){Identity n=identity(c,countries);identities.put(c.id,n);if(!c.epgId.isEmpty())epgs.computeIfAbsent(c.source+"\u001f"+n.key,k->new HashSet<>()).add(c.epgId);}
        JSONObject manuals=settings.optJSONObject("manualGroups");Map<String,String> manualKeys=new HashMap<>();
        if(manuals!=null)for(String key:keys(manuals)){JSONObject m=manuals.optJSONObject(key);if(m!=null)for(String id:strings(m.optJSONArray("members")))manualKeys.put(id,"manual:"+key);}
        Set<String> separate=strings(settings.optJSONArray("separate"));Map<String,List<LiveTvData.Channel>> groups=new LinkedHashMap<>();Map<String,String> keys=new HashMap<>();
        for(LiveTvData.Channel c:raw){Identity n=identities.get(c.id);String key=n.key;Set<String> gids=epgs.getOrDefault(c.source+"\u001f"+key,Collections.emptySet());
            // Conflicting EPG IDs are evidence for different feeds; unknown IDs cannot bridge them.
            if(gids.size()>1)key+="\u001fepg:"+(c.epgId.isEmpty()?c.id:c.epgId);
            String automatic=key;if(manualKeys.containsKey(c.id))key=manualKeys.get(c.id);
            c.aliases=new LinkedHashSet<>();c.aliases.add(groupId(c.source,automatic));if(!key.equals(automatic))c.aliases.add(groupId(c.source,key));
            if(!settings.optBoolean("enabled",true)||separate.contains(c.id)){key="separate:"+c.id;}
            String bucket=c.source+"\u001e"+key;keys.put(bucket,key);groups.computeIfAbsent(bucket,k->new ArrayList<>()).add(c);
        }
        List<LiveTvData.Channel> out=new ArrayList<>();JSONObject preferred=settings.optJSONObject("preferred");String quality=settings.optString("quality","auto");
        for(Map.Entry<String,List<LiveTvData.Channel>> entry:groups.entrySet()){
            List<LiveTvData.Channel> members=entry.getValue();LiveTvData.Channel first=members.get(0);String key=keys.get(entry.getKey());Identity n=identities.get(first.id);
            boolean evidence=key.startsWith("manual:")||members.size()==1,sharedEpg=!first.epgId.isEmpty();for(LiveTvData.Channel c:members){evidence|=identities.get(c.id).labelled;sharedEpg&=c.epgId.equals(first.epgId);}evidence|=sharedEpg;
            if(key.startsWith("separate:")||!evidence){out.addAll(members);continue;}
            String id=groupId(first.source,key);LiveTvData.Channel chosen=choose(members,preferred==null?"":preferred.optString(id),quality,capabilities,identities);
            String title=n.name;if(key.startsWith("manual:")){JSONObject m=manuals.optJSONObject(key.substring(7));if(m!=null)title=m.optString("title",title);}
            LiveTvData.Channel combined=new LiveTvData.Channel(first.source,"variants:"+key,title,first.number,first.group,chosen.tvg,chosen.stream,chosen.drm,chosen.logo,first.categoryId).metadata(chosen.epgId,chosen.country,chosen.language);
            combined.variants=Collections.unmodifiableList(new ArrayList<>(members));combined.variantId=chosen.id;combined.aliases.add(combined.id);
            for(LiveTvData.Channel c:members){combined.aliases.add(c.id);combined.aliases.addAll(c.aliases);combined.groups.addAll(c.groups);}out.add(combined);
        }
        return Collections.unmodifiableList(out);
    }
    static LiveTvData.Channel choose(List<LiveTvData.Channel> members,String preferred,String quality,Capabilities caps){
        return choose(members,preferred,quality,caps,null);
    }
    private static LiveTvData.Channel choose(List<LiveTvData.Channel> members,String preferred,String quality,Capabilities caps,Map<String,Identity> identities){
        for(LiveTvData.Channel c:members)if(c.id.equals(preferred))return c;
        int cap=quality.equals("sd")?576:quality.equals("hd")?720:quality.equals("fhd")?1080:quality.equals("uhd")?2160:Integer.MAX_VALUE;
        LiveTvData.Channel best=members.get(0);int score=Integer.MIN_VALUE;
        for(LiveTvData.Channel c:members){Identity n=identities==null?identity(c):identities.get(c.id);int s=c.drm||c.stream.isEmpty()?-100000:0;if(!caps.supports(n.codec,n.height))s-=50000;
            s+=n.height>cap?-10000-n.height:n.height;
            // Codec is compatibility information, not a resolution or a quality multiplier.
            if(s>score){best=c;score=s;}}
        return best;
    }
    static LiveTvData.Channel find(List<LiveTvData.Channel> channels,String id){for(LiveTvData.Channel c:channels)if(c.id.equals(id))return c;for(LiveTvData.Channel c:channels)if(c.matches(id))return c;return null;}
    static JSONArray programs(JSONArray programs,List<LiveTvData.Channel> channels) throws Exception {
        Map<String,LiveTvData.Channel> selected=new HashMap<>();for(LiveTvData.Channel c:channels)selected.put(c.variantId.isEmpty()?c.id:c.variantId,c);
        JSONArray out=new JSONArray();Set<String> seen=new HashSet<>();for(int i=0;i<programs.length();i++){JSONObject p=programs.optJSONObject(i);if(p==null)continue;LiveTvData.Channel c=selected.get(p.optString("channel"));if(c==null)continue;JSONObject mapped=new JSONObject(p.toString()).put("channel",c.id).put("id",LiveTvData.hash(c.id+":"+p.optLong("start")));if(seen.add(mapped.getString("id")))out.put(mapped);}return out;
    }
    static JSONObject describe(LiveTvData.Channel channel,JSONObject settings,Capabilities caps) throws Exception {
        JSONArray variants=new JSONArray();for(LiveTvData.Channel c:channel.members()){Identity n=identity(c);variants.put(new JSONObject().put("id",c.id).put("name",c.title).put("height",n.height).put("codec",n.codec).put("supported",caps.supports(n.codec,n.height)).put("selected",c.id.equals(channel.variantId.isEmpty()?channel.id:channel.variantId)));}
        JSONObject preferred=settings.optJSONObject("preferred");String chosen=preferred==null?"":preferred.optString(channel.id);if(!chosen.isEmpty()){boolean exists=false;for(LiveTvData.Channel c:channel.members())exists|=c.id.equals(chosen);if(!exists)chosen="";}return new JSONObject().put("channel",channel.publicJson()).put("variants",variants).put("preferred",chosen).put("enabled",settings.optBoolean("enabled",true));
    }
}
