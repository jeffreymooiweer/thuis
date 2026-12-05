package nl.thuis.launcher;

import static org.junit.Assert.*;
import android.content.pm.Signature;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.net.URL;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
public class LauncherUpdatesTest {
    private static final String HASH = "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad";
    private JSONObject release(String version) throws Exception {
        String tag = "v" + version, name = "Thuis-" + version + ".apk";
        return new JSONObject().put("tag_name", tag).put("published_at", "2026-12-01T00:00:00Z")
            .put("assets",new JSONArray().put(new JSONObject().put("state","uploaded")
                .put("name",name).put("size",3).put("digest","sha256:"+HASH)
                .put("browser_download_url","https://github.com/" + UpdateFeed.PROJECT + "/releases/download/" + tag + "/" + name)));
    }
    @Test public void releasesAreComparedNumericallyIncludingPreviewsAndStable() throws Exception {
        JSONArray releases = new JSONArray().put(release("0.7.0-dev101")).put(release("0.7.0-dev9"))
            .put(release("0.8.0-dev1").put("draft",true)).put(release("0.7.0-dev100"));
        assertEquals("0.7.0-dev101",UpdateFeed.select(releases,"0.7.0-dev99").version);
        assertNull(UpdateFeed.select(releases,"0.7.0-dev101"));
        releases.put(release("0.7.0"));
        assertEquals("0.7.0",UpdateFeed.select(releases,"0.7.0-dev101").version);
        assertNull(UpdateFeed.select(releases,"0.7.0"));
    }
    @Test public void unrelatedAndIncompleteAssetsAreNotUpdates() throws Exception {
        for (String field : new String[]{"digest","browser_download_url","name","size","state"}) {
            JSONObject item = release("0.8.0");
            item.getJSONArray("assets").getJSONObject(0).put(field,"bad");
            assertNull(field,UpdateFeed.select(new JSONArray().put(item),"0.7.0"));
        }
        assertNull(UpdateFeed.select(new JSONArray().put(release("0.8.0").put("published_at","")),"0.7.0"));
        assertFalse(UpdateFeed.trustedDownload(new URL("http://github.com/example")));
        assertFalse(UpdateFeed.trustedDownload(new URL("https://github.com.example.org/test")));
        assertTrue(UpdateFeed.trustedDownload(new URL("https://release-assets.githubusercontent.com/download")));
    }
    @Test public void downloadRequiresBothExactLengthAndDigest() throws Exception {
        UpdateFeed.Release target=new UpdateFeed.Release("0.8.0",HASH,3);
        ByteArrayOutputStream out=new ByteArrayOutputStream();
        UpdateFeed.verifyCopy(new ByteArrayInputStream(new byte[]{97,98,99}),out,target);
        assertEquals("abc",out.toString("UTF-8"));
        for (byte[] bytes : new byte[][]{{97,98},{97,98,100},{97,98,99,100}}) {
            assertThrows(IOException.class,()->UpdateFeed.verifyCopy(new ByteArrayInputStream(bytes),new ByteArrayOutputStream(),target));
        }
    }
    @Test public void updatingRequiresTheInstalledPublishersSignature() {
        Signature github=new Signature(new byte[]{1}), other=new Signature(new byte[]{2});
        assertTrue(LauncherUpdates.sameSigner(new Signature[]{github},new Signature[]{github}));
        assertFalse(LauncherUpdates.sameSigner(new Signature[]{github},new Signature[]{other}));
        assertFalse(LauncherUpdates.sameSigner(new Signature[0],new Signature[0]));
    }
}
