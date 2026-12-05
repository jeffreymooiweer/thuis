package nl.thuis.launcher;

import org.junit.*;
import org.junit.rules.TemporaryFolder;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;
import javax.crypto.*;
import javax.crypto.spec.*;
import static org.junit.Assert.*;

public class LiveTvDiskCacheTest {
    @Rule public TemporaryFolder temp = new TemporaryFolder();
    private final AtomicLong now = new AtomicLong(1000000);
    private final Queue<Runnable> queued = new ArrayDeque<>();
    private final AtomicInteger calls = new AtomicInteger();
    private static final LiveTvDiskCache.Validator VALID = b -> { if (b[0] == '!') throw new IOException("invalid fixture"); };
    private File directory;
    @Before public void setup() throws Exception { directory = temp.newFolder(); }
    private LiveTvDiskCache cache() { return cache(10000, 100, LiveTvDiskCache.PLAIN); }
    private LiveTvDiskCache cache(long budget, int count, LiveTvDiskCache.Codec codec) {
        return new LiveTvDiskCache(directory, budget, count, 1000, 100000, 0, codec, queued::add, now::get);
    }
    private byte[] load(String value) { calls.incrementAndGet(); return value.getBytes(StandardCharsets.UTF_8); }
    private String read(LiveTvDiskCache c, String scope, String key, boolean force, String value) throws Exception {
        return new String(c.get(scope, key, 1000, force, () -> load(value), VALID), StandardCharsets.UTF_8);
    }
    private void refresh() { while (!queued.isEmpty()) queued.remove().run(); }
    @Test public void aNewProcessUsesTheSavedEntryWithoutNetwork() throws Exception {
        assertEquals("first", read(cache(), "account", "channels", false, "first"));
        assertEquals("first", read(cache(), "account", "channels", false, "unexpected"));
        assertEquals(1, calls.get()); assertTrue(queued.isEmpty());
    }
    @Test public void warmLogoMemoryStillHonoursRefreshAge() throws Exception {
        LiveTvDiskCache c = new LiveTvDiskCache(directory, 10000, 100, 1000, 100000, 2000, LiveTvDiskCache.PLAIN, queued::add, now::get);
        read(c, "a", "logo", false, "original"); now.addAndGet(1001);
        assertEquals("original", read(c, "a", "logo", false, "updated")); assertEquals(1, queued.size());
        refresh(); assertEquals("updated", read(c, "a", "logo", false, "unused"));
    }
    @Test public void staleReadsReturnImmediatelyAndOnlyScheduleOneRefresh() throws Exception {
        LiveTvDiskCache c = cache(); read(c, "a", "k", false, "old"); now.addAndGet(1001);
        assertEquals("old", read(c, "a", "k", false, "new"));
        assertEquals("old", read(c, "a", "k", false, "new"));
        assertEquals(1, calls.get()); assertEquals(1, queued.size()); refresh();
        assertEquals(1, c.revision("a")); assertEquals("new", read(c, "a", "k", false, "unused"));
        assertEquals(2, calls.get());
    }
    @Test public void offlineRefreshKeepsDataAndRetriesWithBackoff() throws Exception {
        LiveTvDiskCache c = cache(); read(c, "a", "k", false, "saved"); now.addAndGet(1001);
        assertEquals("saved", new String(c.get("a", "k", 1000, false, () -> { calls.incrementAndGet(); throw new IOException(); }, VALID), StandardCharsets.UTF_8));
        refresh(); assertEquals(2, calls.get());
        assertEquals("saved", read(c, "a", "k", false, "later")); assertTrue(queued.isEmpty());
        now.addAndGet(60001); read(c, "a", "k", false, "later"); refresh();
        assertEquals("later", read(c, "a", "k", false, "unused"));
    }
    @Test public void manualRefreshBypassesFreshCacheAndReportsProviderFailure() throws Exception {
        LiveTvDiskCache c = cache(); read(c, "a", "k", false, "old");
        assertEquals("new", read(c, "a", "k", true, "new"));
        try { c.get("a", "k", 1000, true, () -> { throw new IOException("offline"); }, VALID); fail(); }
        catch (IOException expected) { assertEquals("offline", expected.getMessage()); }
        assertEquals("new", read(c, "a", "k", false, "unused"));
    }
    @Test public void expiredCorruptAndInvalidResponsesNeverBecomeUsableEntries() throws Exception {
        LiveTvDiskCache c = cache(); read(c, "a", "k", false, "old"); now.addAndGet(100001);
        assertEquals("fresh", read(c, "a", "k", false, "fresh")); assertTrue(queued.isEmpty());
        Files.write(directory.listFiles()[0].toPath(), new byte[] {1, 2, 3});
        assertEquals("recovered", read(cache(), "a", "k", false, "recovered"));
        now.addAndGet(1001); read(c, "a", "k", false, "!invalid"); refresh();
        assertEquals("recovered", read(cache(), "a", "k", false, "unused"));
    }
    @Test public void identitiesAndChangedLogoUrlsAreSeparateAndRemovalCannotResurrect() throws Exception {
        LiveTvDiskCache c = cache(); read(c, "a", "logo-v1", false, "one"); read(c, "b", "logo-v1", false, "two");
        assertEquals("three", read(c, "a", "logo-v2", false, "three")); now.addAndGet(1001);
        read(c, "a", "logo-v1", false, "late"); c.removeScope("a"); refresh();
        assertEquals(3, calls.get()); assertEquals(1, directory.listFiles().length);
        try { read(c, "a", "logo-v1", false, "must not load"); fail(); } catch (IOException expected) { }
        assertEquals("two", read(cache(), "b", "logo-v1", false, "unused"));
    }
    @Test public void evictionIsBoundedAndPreservesRecentlyUsedEntries() throws Exception {
        LiveTvDiskCache c = cache(10000, 2, LiveTvDiskCache.PLAIN);
        read(c, "a", "one", false, "1"); now.incrementAndGet(); read(c, "a", "two", false, "2");
        now.incrementAndGet(); read(c, "a", "one", false, "unused"); now.incrementAndGet(); read(c, "a", "three", false, "3");
        assertEquals(2, directory.listFiles().length); assertEquals("1", read(cache(), "a", "one", false, "bad"));
        assertEquals("new two", read(cache(), "a", "two", false, "new two"));
        LiveTvDiskCache small = cache(40, 10, LiveTvDiskCache.PLAIN);
        read(small, "a", "four", false, "4444");
        assertTrue(Arrays.stream(directory.listFiles()).mapToLong(File::length).sum() <= 40);
    }
    @Test public void startupPrunesRemovedSourcesAndInterruptedWrites() throws Exception {
        LiveTvDiskCache c = cache(); read(c, "keep", "k", false, "a"); read(c, "remove", "k", false, "b");
        Files.write(new File(directory, "write-aborted.tmp").toPath(), new byte[] {1});
        c.retainScopes(Collections.singleton("keep")); assertEquals(1, directory.listFiles().length);
        assertEquals("a", read(cache(), "keep", "k", false, "unused"));
    }
    @Test public void concurrentColdReadersShareOneProviderRequest() throws Exception {
        LiveTvDiskCache c = cache(); CountDownLatch entered = new CountDownLatch(1), release = new CountDownLatch(1);
        ExecutorService pool = Executors.newFixedThreadPool(6); List<Future<byte[]>> futures = new ArrayList<>();
        try {
            for (int i = 0; i < 6; i++) futures.add(pool.submit(() -> c.get("a", "k", 1000, false, () -> {
                calls.incrementAndGet(); entered.countDown(); if (!release.await(5, TimeUnit.SECONDS)) throw new IOException(); return "one".getBytes(StandardCharsets.UTF_8);
            }, VALID)));
            assertTrue(entered.await(5, TimeUnit.SECONDS)); release.countDown();
            for (Future<byte[]> f : futures) assertEquals("one", new String(f.get(5, TimeUnit.SECONDS), StandardCharsets.UTF_8));
            assertEquals(1, calls.get());
        } finally { release.countDown(); pool.shutdownNow(); }
    }
    @Test public void encryptedCacheDoesNotContainCredentialsAndHasNoPlaintextFallback() throws Exception {
        SecretKey key = new SecretKeySpec(new byte[32], "AES");
        LiveTvDiskCache.Codec encrypted = new LiveTvDiskCache.Codec() {
            public byte[] seal(byte[] bytes) throws Exception {
                Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding"); cipher.init(Cipher.ENCRYPT_MODE, key);
                ByteArrayOutputStream out = new ByteArrayOutputStream(); out.write(cipher.getIV()); out.write(cipher.doFinal(bytes)); return out.toByteArray();
            }
            public byte[] open(byte[] bytes) throws Exception {
                Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding"); cipher.init(Cipher.DECRYPT_MODE, key, new GCMParameterSpec(128, bytes, 0, 12)); return cipher.doFinal(bytes, 12, bytes.length - 12);
            }
        };
        String privateUrl = "https://provider.example/live/private-user/private-password/1.ts";
        LiveTvDiskCache c = cache(10000, 100, encrypted); read(c, "private-user", privateUrl, false, privateUrl);
        File file = directory.listFiles()[0]; assertFalse(file.getName().contains("private"));
        assertFalse(new String(Files.readAllBytes(file.toPath()), StandardCharsets.ISO_8859_1).contains("private-password"));
        assertEquals(privateUrl, read(cache(10000, 100, encrypted), "private-user", privateUrl, false, "unused"));
        c.removeScope("private-user");
        LiveTvDiskCache broken = cache(10000, 100, new LiveTvDiskCache.Codec() {
            public byte[] seal(byte[] data) throws Exception { throw new IOException("keystore unavailable"); }
            public byte[] open(byte[] data) throws Exception { throw new IOException(); }
        });
        assertEquals(privateUrl, read(broken, "a", "k", false, privateUrl)); assertEquals(0, directory.listFiles().length);
    }
}
