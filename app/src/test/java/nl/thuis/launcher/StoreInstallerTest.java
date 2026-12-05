package nl.thuis.launcher;

import android.app.Activity;
import android.content.*;
import android.content.pm.PackageInstaller;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.Config;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class) @Config(sdk=28)
public class StoreInstallerTest {
    Activity activity;StoreInstaller installer;SharedPreferences prefs;
    @Before public void setup(){activity=Robolectric.buildActivity(Activity.class).setup().get();prefs=activity.getSharedPreferences("store-installer",0);prefs.edit().clear().commit();installer=new StoreInstaller(activity);prefs.edit().putInt("session",42).putString("nonce","expected-nonce").putString("package","example.app").putString("status","installing").commit();}
    @After public void stop(){activity.finish();}
    Intent result(int status){return new Intent(StoreInstaller.ACTION).setData(StoreInstaller.callbackUri(42,"expected-nonce")).putExtra(PackageInstaller.EXTRA_SESSION_ID,42).putExtra(PackageInstaller.EXTRA_STATUS,status);}
    @Test public void successOnlyFollowsMatchingAndroidResult(){installer.result(result(PackageInstaller.STATUS_SUCCESS).setData(StoreInstaller.callbackUri(42,"wrong")));assertEquals("installing",installer.snapshot().optString("status"));installer.result(result(PackageInstaller.STATUS_SUCCESS));assertEquals("installed",installer.snapshot().optString("status"));assertEquals(-1,prefs.getInt("session",0));}
    @Test public void pendingUserActionOpensRealAndroidConfirmation(){Intent confirmation=new Intent("android.content.pm.action.CONFIRM_INSTALL");installer.result(result(PackageInstaller.STATUS_PENDING_USER_ACTION).putExtra(Intent.EXTRA_INTENT,confirmation));assertEquals("confirm",installer.snapshot().optString("status"));Intent shown=Shadows.shadowOf(activity).getNextStartedActivity();assertNotNull(shown);assertEquals(confirmation.getAction(),shown.getAction());assertTrue((shown.getFlags()&Intent.FLAG_ACTIVITY_NEW_TASK)!=0);}
    @Test public void refusalAndConflictAreNotReportedAsInstalled(){installer.result(result(PackageInstaller.STATUS_FAILURE_CONFLICT));assertEquals("error",installer.snapshot().optString("status"));assertEquals("conflict",installer.snapshot().optString("error"));}
    @Test public void cancellationPersistsAcrossRecreation(){installer.result(result(PackageInstaller.STATUS_FAILURE_ABORTED));assertEquals("cancelled",new StoreInstaller(activity).snapshot().optString("status"));}
    @Test public void malformedConfirmationShowsFailure(){installer.result(result(PackageInstaller.STATUS_PENDING_USER_ACTION));assertEquals("error",installer.snapshot().optString("status"));assertNull(Shadows.shadowOf(activity).getNextStartedActivity());}
    @Test public void interruptedPreparationDoesNotStayBusyForever(){prefs.edit().putInt("session",-1).commit();installer.recover();assertFalse(installer.busy());assertEquals("installInterrupted",installer.snapshot().optString("error"));}
    @Test public void unrelatedSessionCannotCompleteThisInstallation(){installer.result(result(PackageInstaller.STATUS_SUCCESS).putExtra(PackageInstaller.EXTRA_SESSION_ID,99));assertEquals("installing",installer.snapshot().optString("status"));}
}
