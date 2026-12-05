package nl.thuis.launcher;

import android.app.Application;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=32,qualifiers="nl-rNL")
public class LiveTvMessagesTest {
    @Test public void knownFailuresAreDutchAndActionable(){Application app=RuntimeEnvironment.getApplication();assertEquals("Inloggen mislukt. Controleer je gebruikersnaam en wachtwoord.",LiveTvMessages.error(app,"Login failed. Check your provider username and password."));assertTrue(LiveTvMessages.error(app,"This channel is no longer available. Refresh the guide.").contains("Vernieuw de gids"));}
    @Test public void unknownErrorsCannotExposeProviderCredentials(){Application app=RuntimeEnvironment.getApplication();String raw="https://provider.invalid/live/secret-user/secret-password?token=private";String text=LiveTvMessages.error(app,raw);assertEquals(app.getString(R.string.live_source_unreachable),text);assertFalse(text.contains("secret"));assertEquals(text,LiveTvMessages.error(app,null));}
    @Test public void spacingAndFormatArgumentsArePreserved(){Application app=RuntimeEnvironment.getApplication();assertEquals("80 zenders · OK om te openen",80+app.getString(R.string.live_bundle_hint));assertEquals("Zender 12 is niet gevonden.",app.getString(R.string.live_channel_not_found,"12"));}
    @Test public void occupiedRecordingConnectionHasAnActionableMessage(){String key="All stream connections are in use. Stop watching or try again later.";Application app=RuntimeEnvironment.getApplication();assertEquals(AppLanguage.text(app,key),LiveTvMessages.error(app,key));assertNotEquals(app.getString(R.string.live_source_unreachable),LiveTvMessages.error(app,key));}
}
