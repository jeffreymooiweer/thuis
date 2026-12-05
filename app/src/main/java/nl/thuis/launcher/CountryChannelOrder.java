package nl.thuis.launcher;

import org.json.*;
import java.util.*;

/** Offline, country-scoped presentation ranks. Never used for stream identity or grouping. */
final class CountryChannelOrder {
    static final int UNMATCHED = 1000;
    static final String THEMES = "themes";
    static final class Profile {
        final String id, country, label, description;
        final Map<String,Integer> ranks;
        final List<String> preview;
        Profile(String id, String country, String label, String description, String[] entries) {
            this.id=id; this.country=country; this.label=label; this.description=description;
            Map<String,Integer> values=new HashMap<>();List<String> sample=new ArrayList<>();
            for(int i=0;i<entries.length;i++) {
                String[] names=entries[i].split("\\|");if(i<6)sample.add(names[0]);
                for(String alias:names) {
                    String key=ChannelLineups.nameKey(alias);
                    Integer previous=values.put(key,i);
                    if(previous!=null&&previous!=i)throw new IllegalArgumentException("Conflicting channel rank: "+id);
                }
            }
            ranks=Collections.unmodifiableMap(values);
            preview=Collections.unmodifiableList(sample);
        }
    }
    private static final Map<String,Profile> PROFILES;
    static {
        Map<String,Profile> values=new LinkedHashMap<>();
        ChannelOrderData.populate(values);
        PROFILES=Collections.unmodifiableMap(values);
    }
    static Collection<Profile> profiles(){return PROFILES.values();}
    static String selected(String country,JSONObject prefs) {
        JSONObject choices=prefs.optJSONObject("profiles");
        String id=choices==null?"":choices.optString(country);
        if(id.equals(THEMES))return id;
        Profile p=PROFILES.get(id);
        return p!=null&&p.country.equals(country)&&!id.equals(country.toLowerCase(Locale.ROOT)+"-main")?id:"";
    }
    static Profile effective(String country,JSONObject prefs) {
        String id=selected(country,prefs);
        return id.equals(THEMES)?null:PROFILES.get(id.isEmpty()?country.toLowerCase(Locale.ROOT)+"-main":id);
    }
    static boolean validChoice(String country,String id) {
        if(!ChannelLineups.validCountry(country))return false;
        if(id.isEmpty()||id.equals(THEMES))return true;
        Profile p=PROFILES.get(id);return p!=null&&p.country.equals(country);
    }
    static int rank(String country,String name,JSONObject prefs) {
        Profile p=effective(country,prefs);
        return p==null?UNMATCHED:p.ranks.getOrDefault(ChannelLineups.nameKey(name),UNMATCHED);
    }
    static JSONObject withChoice(JSONObject prefs,String country,String id) throws Exception {
        if(!validChoice(country,id))throw new java.io.IOException("Choose a profile for this country.");
        JSONObject copy=new JSONObject(prefs.toString()),choices=copy.optJSONObject("profiles");
        if(choices==null)choices=new JSONObject();
        if(id.isEmpty())choices.remove(country);else choices.put(country,id);
        copy.put("profiles",choices);return copy;
    }
    static JSONArray options(Set<String> countryCodes,JSONObject prefs) throws Exception {
        List<String> countries=new ArrayList<>(countryCodes);
        countries.removeIf(code->!ChannelLineups.validCountry(code));
        countries.sort(Comparator.comparing(ChannelLineups::countryName));
        JSONArray result=new JSONArray();
        for(String code:countries) {
            Profile baseline=PROFILES.get(code.toLowerCase(Locale.ROOT)+"-main");
            JSONArray choices=new JSONArray();
            choices.put(new JSONObject().put("id","").put("label",baseline==null?"Default · themes and names":"Default · "+baseline.label)
                .put("description",baseline==null?"No curated main-network profile yet. All channels remain available.":baseline.description));
            for(Profile p:PROFILES.values())if(p.country.equals(code)&&p!=baseline)choices.put(new JSONObject().put("id",p.id).put("label",p.label).put("description",p.description));
            choices.put(new JSONObject().put("id",THEMES).put("label","Themes and names only").put("description","Do not prioritise main networks."));
            Profile active=effective(code,prefs);
            result.put(new JSONObject().put("countryCode",code).put("countryName",ChannelLineups.countryName(code))
                .put("selected",selected(code,prefs)).put("options",choices).put("curated",baseline!=null)
                .put("description",active==null?"Grouped by theme, then by natural channel name.":active.description)
                .put("preview",new JSONArray(active==null?Collections.emptyList():active.preview)));
        }
        return result;
    }
}
