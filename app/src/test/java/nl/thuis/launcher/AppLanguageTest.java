package nl.thuis.launcher;

import android.content.Context;
import android.os.LocaleList;
import android.view.View;
import org.json.*;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.Config;
import java.util.Locale;
import static org.junit.Assert.*;

/** Local locale/resource contracts; no provider or TV calls. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk=34,qualifiers="en-rUS")
public class AppLanguageTest {
    private Context context;
    @Before public void setup(){context=RuntimeEnvironment.getApplication();context.getSharedPreferences("thuis",0).edit().clear().commit();}
    @After public void clear(){context.getSharedPreferences("thuis",0).edit().clear().commit();}
    @Test public void supportedRegionsResolveWithoutLoadingArbitraryAssetPaths(){
        assertEquals("de",AppLanguage.resolve("de-CH"));assertEquals("pt-BR",AppLanguage.resolve("pt-BR"));
        assertEquals("zh-Hant",AppLanguage.resolve("zh-TW"));assertEquals("zh-Hans",AppLanguage.resolve("zh-CN"));
        assertEquals("nb",AppLanguage.resolve("no-NO"));assertEquals("en",AppLanguage.resolve("xx"));
        assertFalse(AppLanguage.valid("../en"));assertFalse(AppLanguage.valid(null));
    }
    private void choose(String language)throws Exception{LauncherConfig config=new LauncherConfig(context);JSONObject next=config.snapshot();next.put("language",language);config.save(next);}
    @Test public void choiceSurvivesConfigNormalisationAndPreservesLayout()throws Exception{
        LauncherConfig config=new LauncherConfig(context);JSONObject original=config.snapshot();original.getJSONObject("home").put("apps",new JSONArray().put("example.one").put("example.two"));config.save(original);choose("fr");
        assertEquals("fr",new LauncherConfig(context).snapshot().getString("language"));assertEquals("example.one",config.snapshot().getJSONObject("home").getJSONArray("apps").getString(0));
        original=config.snapshot();original.put("language","../fr");config.save(original);assertEquals("auto",AppLanguage.preference(context));
    }
    @Test public void appContextLocalisesNativeControlsWithoutChangingTheSystem()throws Exception{
        String system=LocaleList.getDefault().toLanguageTags();choose("en");Context english=AppLanguage.wrap(context);assertEquals("Information",english.getString(R.string.live_information));assertEquals("Settings",AppLanguage.text(context,"Instellingen"));
        choose("de");Context german=AppLanguage.wrap(context);assertEquals("de",german.getResources().getConfiguration().getLocales().get(0).getLanguage());assertEquals("Einstellungen",AppLanguage.text(context,"Instellingen"));
        choose("ar");Context arabic=AppLanguage.wrap(context);assertEquals(View.LAYOUT_DIRECTION_RTL,arabic.getResources().getConfiguration().getLayoutDirection());assertEquals("الإعدادات",AppLanguage.text(context,"Instellingen"));assertEquals(system,LocaleList.getDefault().toLanguageTags());
    }
    @Test public void onlyAuthoredMessagesAreTranslatedAndProviderValuesStayIntact()throws Exception{
        choose("en");JSONObject data=new JSONObject().put("title","Instellingen").put("message","Instellingen").put("summary","Sluiten").put("channel","Zoeken");AppLanguage.localizeMessages(context,data);
        assertEquals("Settings",data.getString("message"));assertEquals("Instellingen",data.getString("title"));assertEquals("Sluiten",data.getString("summary"));assertEquals("Zoeken",data.getString("channel"));
        assertEquals("Instellingen is opened on TV.",AppLanguage.message(context,"Instellingen wordt op de tv geopend."));
        assertEquals("",AppLanguage.message(context,null));
    }
    @Test public void namesFollowTheAppLanguageButMediaNamesAndSystemLocaleDoNotChange()throws Exception{
        String system=LocaleList.getDefault().toLanguageTags();
        for(String[] language:new String[][]{{"en","Home"},{"nl","Thuis"},{"de","Zuhause"},{"fr","Maison"},{"ar","البيت"},{"ja","ホーム"},{"zh-Hant","家"}}){
            choose(language[0]);Context localized=AppLanguage.wrap(context);
            assertEquals(language[1],localized.getString(R.string.app_name));
            assertEquals(language[1],AppLanguage.text(context,"Thuis"));
            assertTrue(localized.getString(R.string.home_bridge_label).startsWith(language[1]));
            assertTrue(localized.getString(R.string.screensaver_label).startsWith(language[1]));
        }
        assertEquals(R.string.app_name,context.getApplicationInfo().labelRes);
        choose("en");assertEquals("Install Home",AppLanguage.text(context,"Install Thuis"));
        assertEquals("Thuis {appName} is opened on TV.",AppLanguage.text(context,"{0} wordt op de tv geopend.","Thuis {appName}"));
        JSONObject media=new JSONObject().put("title","Thuis").put("summary","A story about Thuis");
        AppLanguage.localizeMessages(context,media);assertEquals("Thuis",media.getString("title"));assertEquals("A story about Thuis",media.getString("summary"));
        assertEquals(system,LocaleList.getDefault().toLanguageTags());
    }
}
