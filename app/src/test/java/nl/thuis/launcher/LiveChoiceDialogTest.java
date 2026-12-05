package nl.thuis.launcher;
import android.app.Activity;
import android.view.*;
import android.widget.TextView;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;
import java.util.*;
import java.util.concurrent.atomic.AtomicInteger;
import static org.junit.Assert.*;
@RunWith(RobolectricTestRunner.class)
@Config(sdk=34,qualifiers="nl-rNL-w960dp-h540dp-land-xhdpi")
public class LiveChoiceDialogTest {
 @Test public void currentChoiceIsFocusedAndSelectingClosesSheet(){Activity a=Robolectric.buildActivity(Activity.class).setup().get();AtomicInteger choice=new AtomicInteger(-1);LiveChoiceDialog d=new LiveChoiceDialog(a,"Stream",Arrays.asList("Auto","HD","FHD"),1,choice::set);d.show();View focused=d.getWindow().getDecorView().findFocus();assertEquals("live-choice-1",focused.getTag());assertTrue(focused.isSelected());View next=d.getWindow().getDecorView().findViewWithTag("live-choice-2");next.performClick();assertFalse(d.isShowing());assertEquals(2,choice.get());a.finish();}
 @Test public void BackDoesNotChangeSelection(){Activity a=Robolectric.buildActivity(Activity.class).setup().get();AtomicInteger choice=new AtomicInteger(-1);LiveChoiceDialog d=new LiveChoiceDialog(a,"Audio",Arrays.asList("Auto","English"),0,choice::set);d.show();d.getWindow().getDecorView().findViewWithTag("live-choice-back").performClick();assertEquals(-1,choice.get());assertFalse(d.isShowing());a.finish();}
 @Test public void longListsStayWithinTheScreen(){Activity a=Robolectric.buildActivity(Activity.class).setup().get();LiveChoiceDialog d=new LiveChoiceDialog(a,"Subtitles",Collections.nCopies(30,"An example subtitle track"),29,i->{});d.show();assertTrue(d.getWindow().getAttributes().height<a.getResources().getDisplayMetrics().heightPixels);assertEquals("live-choice-29",d.getWindow().getDecorView().findFocus().getTag());d.dismiss();a.finish();}
}
