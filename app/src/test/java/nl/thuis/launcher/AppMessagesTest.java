package nl.thuis.launcher;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.Config;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=34,qualifiers="nl-rNL")
public class AppMessagesTest {
    @Test public void translatedAndStoredEnglishMessagesUseTheSameDutchCopy() {
        String expected="De aanvraagdienst kon deze actie niet uitvoeren.";
        assertEquals(expected,AppMessages.text(RuntimeEnvironment.getApplication(),"The request service could not complete this action.","fallback"));
        assertEquals(expected,AppMessages.text(RuntimeEnvironment.getApplication(),expected,"fallback"));
        assertEquals("Vijf minuten gepauzeerd.",AppMessages.text(RuntimeEnvironment.getApplication(),"Paused for five minutes.","fallback"));
    }
    @Test public void networkFailuresUseDutchFallbackWithoutExposingCredentials() {
        String fallback="Controleer de verbinding en probeer het opnieuw.";
        assertEquals(fallback,AppMessages.text(RuntimeEnvironment.getApplication(),"Unable to connect to https://user:password@example.invalid/?apiKey=secret",fallback));
        assertEquals(fallback,AppMessages.text(RuntimeEnvironment.getApplication(),null,fallback));
        assertEquals("De catalogus gaf HTTP-fout 503. Probeer het opnieuw.",AppMessages.text(RuntimeEnvironment.getApplication(),"De catalogus gaf HTTP-fout 503",fallback));
    }
    @Test public void stoppedFilterDoesNotRetainAnActiveOrPausedMessageAfterAnUpdate() {
        android.content.Context c=RuntimeEnvironment.getApplication();
        String old=DnsFilterService.status;
        try {
            DnsFilterService.status="off";
            for(String message:new String[]{"DNS filter active. Encrypted DNS in apps and direct IP addresses can bypass it.","DNS-filter actief. Versleutelde DNS in apps en directe IP-adressen kunnen het omzeilen.","Paused for five minutes.","Vijf minuten gepauzeerd."}) {
                FilterSettings.prefs(c).edit().putString("message",message).commit();
                assertEquals("Het filter staat uit.",FilterSettings.snapshot(c).optString("message"));
            }
        }finally{DnsFilterService.status=old;FilterSettings.prefs(c).edit().clear().commit();}
    }
}
