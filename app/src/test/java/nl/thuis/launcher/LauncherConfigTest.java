package nl.thuis.launcher;

import android.content.Context;
import android.content.SharedPreferences;
import org.json.*;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.Config;
import static org.junit.Assert.*;

/** First-run persistence and compatibility; never connects to a TV or provider. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk=34)
public class LauncherConfigTest {
    private Context context;
    private SharedPreferences prefs;
    @Before public void setup(){context=RuntimeEnvironment.getApplication();prefs=context.getSharedPreferences("thuis",0);prefs.edit().clear().commit();}
    @After public void clear(){prefs.edit().clear().commit();}

    @Test public void plexClientIdAloneDoesNotSuppressFirstRun()throws Exception{
        prefs.edit().putString("clientId","local-device-id").commit();
        JSONObject result=new LauncherConfig(context).snapshot();
        assertEquals("new",result.getJSONObject("wizard").getString("status"));
        assertEquals(2,result.getJSONObject("wizard").getInt("revision"));
        assertFalse(result.getJSONObject("home").getJSONObject("slider").getBoolean("enabled"));
        assertEquals("new",new LauncherConfig(context).snapshot().getJSONObject("wizard").getString("status"));
    }
    @Test public void initialSnapshotSurvivesLaterServiceInitialisation()throws Exception{
        new LauncherConfig(context).snapshot();
        prefs.edit().putString("clientId","local-device-id").putString("mode","mix").commit();
        assertEquals("new",new LauncherConfig(context).snapshot().getJSONObject("wizard").getString("status"));
    }
    @Test public void realLegacyPreferencesKeepTheirLayoutAndDoNotRestartSetup()throws Exception{
        prefs.edit().putString("mode","continue").putString("appOrder","[\"example.two\",\"example.one\"]").commit();
        JSONObject result=new LauncherConfig(context).snapshot();
        assertEquals("done",result.getJSONObject("wizard").getString("status"));
        assertEquals("example.two",result.getJSONObject("home").getJSONArray("apps").getString(0));
        assertEquals("continue",result.getJSONObject("home").getJSONObject("slider").getString("mode"));
    }
    @Test public void allCurrentStepsAndDecisionsSurviveRestart()throws Exception{
        for(String status:new String[]{"new","inProgress","later","done"})for(int step=0;step<7;step++){
            LauncherConfig config=new LauncherConfig(context);
            JSONObject value=config.snapshot();
            value.put("wizard",new JSONObject().put("status",status).put("step",step).put("revision",2));
            config.save(value);
            JSONObject restored=new LauncherConfig(context).snapshot().getJSONObject("wizard");
            assertEquals(status,restored.getString("status"));assertEquals(step,restored.getInt("step"));
        }
    }
    @Test public void previousWizardStepsMigrateOnlyOnce()throws Exception{
        for(int[] pair:new int[][]{{0,0},{1,1},{2,1},{3,5},{4,6},{5,6},{6,6}}){
            JSONObject input=new JSONObject().put("version",2).put("wizard",new JSONObject().put("status","inProgress").put("step",pair[0]));
            JSONObject migrated=LauncherConfig.normalize(input);
            assertEquals(pair[1],migrated.getJSONObject("wizard").getInt("step"));
            assertEquals(migrated.toString(),LauncherConfig.normalize(migrated).toString());
        }
    }
}
