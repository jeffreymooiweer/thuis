package nl.thuis.launcher;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.security.MessageDigest;
import java.util.*;
import java.util.concurrent.*;
import java.util.function.LongSupplier;

/** Bounded, account-scoped cache. Stale reads never wait for a provider refresh. */
final class LiveTvDiskCache {
    interface Codec { byte[] seal(byte[] data) throws Exception; byte[] open(byte[] data) throws Exception; }
    interface Loader { byte[] load() throws Exception; }
    interface Validator { void check(byte[] data) throws Exception; }
    static final Codec PLAIN = new Codec() {
        public byte[] seal(byte[] data) { return data; }
        public byte[] open(byte[] data) { return data; }
    };
    private static final int MAGIC = 0x54435631;
    private static final long RETRY_MS = 60000;
    private static final ExecutorService REFRESH = new ThreadPoolExecutor(2, 2, 30, TimeUnit.SECONDS,
        new ArrayBlockingQueue<>(64), r -> { Thread t = new Thread(r, "thuis-tv-cache"); t.setDaemon(true); return t; });
    private final File directory;
    private final long maxBytes, freshMs, usableMs, memoryBytes;
    private final int maxFiles;
    private final Codec codec;
    private final Executor executor;
    private final LongSupplier clock;
    private final Object lock = new Object();
    private final Map<String, FutureTask<byte[]>> jobs = new HashMap<>();
    private final Map<String, Long> epochs = new HashMap<>(), revisions = new HashMap<>();
    private final Set<String> removed = new HashSet<>();
    private final LinkedHashMap<String, Long> failures = new LinkedHashMap<>();
    private final LinkedHashMap<String, Entry> memory = new LinkedHashMap<>(16, .75f, true);
    private static final class Entry {
        final long saved; final byte[] bytes;
        Entry(long saved, byte[] bytes) { this.saved = saved; this.bytes = bytes; }
    }

    LiveTvDiskCache(File directory, long maxBytes, int maxFiles, long freshMs, long usableMs, long memoryBytes, Codec codec) {
        this(directory, maxBytes, maxFiles, freshMs, usableMs, memoryBytes, codec, REFRESH, System::currentTimeMillis);
    }
    LiveTvDiskCache(File directory, long maxBytes, int maxFiles, long freshMs, long usableMs, long memoryBytes,
                    Codec codec, Executor executor, LongSupplier clock) {
        this.directory = directory; this.maxBytes = maxBytes; this.maxFiles = maxFiles;
        this.freshMs = freshMs; this.usableMs = usableMs; this.memoryBytes = memoryBytes;
        this.codec = codec; this.executor = executor; this.clock = clock;
    }
    static String hash(String value) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8));
            StringBuilder out = new StringBuilder(64);
            for (byte b : digest) out.append(String.format(Locale.ROOT, "%02x", b & 255));
            return out.toString();
        } catch (Exception e) { throw new IllegalStateException(e); }
    }
    private String prefix(String scope) { return hash(scope) + "-"; }
    private String filename(String scope, String key) { return prefix(scope) + hash(key) + ".cache"; }
    long revision(String scope) { synchronized (lock) { return revisions.getOrDefault(scope, 0L); } }

    byte[] get(String scope, String key, int limit, boolean force, Loader loader, Validator validator) throws Exception {
        String name = filename(scope, key); Entry hit;
        synchronized (lock) {
            if (removed.contains(scope)) throw new IOException("This TV source is no longer connected.");
            hit = force ? null : read(name, limit, validator);
        }
        if (hit != null) {
            if (clock.getAsLong() - hit.saved >= freshMs) refresh(scope, name, limit, loader, validator);
            return hit.bytes;
        }
        FutureTask<byte[]> job; boolean owner;
        synchronized (lock) {
            if (removed.contains(scope)) throw new IOException("This TV source is no longer connected.");
            job = jobs.get(name); owner = job == null;
            if (owner) {
                // Another caller may have finished between the initial read and this reservation.
                Entry completed = force ? null : read(name, limit, validator);
                if (completed != null) {
                    if (clock.getAsLong() - completed.saved >= freshMs) refresh(scope, name, limit, loader, validator);
                    return completed.bytes;
                }
                if (!force && blocked(name)) throw new IOException("The TV source is temporarily unavailable.");
                job = task(scope, name, limit, loader, validator, false); jobs.put(name, job);
            }
        }
        if (owner) job.run();
        try { return job.get(); }
        catch (InterruptedException e) { Thread.currentThread().interrupt(); throw e; }
        catch (ExecutionException e) {
            Throwable cause = e.getCause(); if (cause instanceof Exception) throw (Exception) cause;
            throw new IOException("Could not load TV data.", cause);
        }
    }
    private void refresh(String scope, String name, int limit, Loader loader, Validator validator) {
        synchronized (lock) {
            if (removed.contains(scope) || jobs.containsKey(name) || blocked(name)) return;
            FutureTask<byte[]> job = task(scope, name, limit, loader, validator, true); jobs.put(name, job);
            try { executor.execute(job); }
            catch (RejectedExecutionException e) { jobs.remove(name); failure(name); }
        }
    }
    private FutureTask<byte[]> task(String scope, String name, int limit, Loader loader, Validator validator, boolean background) {
        long epoch = epochs.getOrDefault(scope, 0L);
        return new FutureTask<byte[]>(() -> {
            try {
                synchronized (lock) {
                    if (removed.contains(scope) || epochs.getOrDefault(scope, 0L) != epoch)
                        throw new IOException("This TV source is no longer connected.");
                }
                byte[] bytes = loader.load();
                if (bytes == null || bytes.length == 0 || bytes.length > limit) throw new IOException("Invalid TV cache response.");
                validator.check(bytes);
                synchronized (lock) {
                    if (removed.contains(scope) || epochs.getOrDefault(scope, 0L) != epoch)
                        throw new IOException("This TV source changed while loading.");
                    // Cache failures must not make a working provider unusable. Never fall back to plaintext.
                    boolean saved = write(name, new Entry(clock.getAsLong(), bytes)); failures.remove(name);
                    if (background && saved) revisions.put(scope, revisions.getOrDefault(scope, 0L) + 1);
                }
                return bytes;
            } catch (Exception e) { synchronized (lock) { failure(name); } throw e; }
        }) {
            @Override protected void done() { synchronized (lock) { jobs.remove(name, this); } }
        };
    }
    private boolean blocked(String name) {
        Long failed = failures.get(name); long now = clock.getAsLong();
        return failed != null && now >= failed && now - failed < RETRY_MS;
    }
    private void failure(String name) {
        failures.put(name, clock.getAsLong());
        while (failures.size() > 256) failures.remove(failures.keySet().iterator().next());
    }
    private Entry read(String name, int limit, Validator validator) {
        File file = new File(directory, name); Entry entry = memory.get(name);
        try {
            if (entry == null) {
                if (!file.isFile()) return null;
                if (file.length() > limit + 256L) throw new IOException();
                try (DataInputStream in = new DataInputStream(new FileInputStream(file))) {
                    if (in.readInt() != MAGIC) throw new IOException();
                    long saved = in.readLong(); int length = in.readInt();
                    if (length <= 0 || length > limit + 128 || file.length() != length + 16L) throw new IOException();
                    byte[] sealed = new byte[length]; in.readFully(sealed);
                    entry = new Entry(saved, codec.open(sealed));
                }
                if (entry.bytes.length == 0 || entry.bytes.length > limit) throw new IOException();
                validator.check(entry.bytes);
            }
            long age = clock.getAsLong() - entry.saved;
            if (age < 0 || age >= usableMs) throw new IOException();
            file.setLastModified(clock.getAsLong()); remember(name, entry); return entry;
        } catch (Exception e) { memory.remove(name); file.delete(); return null; }
    }
    private void remember(String name, Entry entry) {
        if (memoryBytes <= 0 || entry.bytes.length > memoryBytes) return;
        memory.put(name, entry); long size = 0; for (Entry e : memory.values()) size += e.bytes.length;
        Iterator<Entry> it = memory.values().iterator();
        while (it.hasNext() && (size > memoryBytes || memory.size() > 48)) { size -= it.next().bytes.length; it.remove(); }
    }
    private boolean write(String name, Entry entry) {
        File temp = null;
        try {
            byte[] sealed = codec.seal(entry.bytes);
            if (sealed.length + 16L > maxBytes || !directory.isDirectory() && !directory.mkdirs()) return false;
            temp = File.createTempFile("write-", ".tmp", directory);
            try (DataOutputStream out = new DataOutputStream(new FileOutputStream(temp))) {
                out.writeInt(MAGIC); out.writeLong(entry.saved); out.writeInt(sealed.length); out.write(sealed);
            }
            File target = new File(directory, name);
            try { Files.move(temp.toPath(), target.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING); }
            catch (AtomicMoveNotSupportedException e) { Files.move(temp.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING); }
            target.setLastModified(clock.getAsLong()); remember(name, entry); prune();return true;
        } catch (Exception ignored) { /* Read-through data still works when storage or the keystore is unavailable. */ }
        finally { if (temp != null) temp.delete(); }
        return false;
    }
    private void prune() {
        File[] files = directory.listFiles(f -> f.getName().endsWith(".cache")); if (files == null) return;
        Arrays.sort(files, Comparator.comparingLong(File::lastModified)); long size = 0;
        for (File f : files) size += f.length(); int count = files.length;
        for (File f : files) {
            if (size <= maxBytes && count <= maxFiles) break;
            long length = f.length(); if (f.delete()) { size -= length; count--; memory.remove(f.getName()); }
        }
    }
    void removeScope(String scope) {
        synchronized (lock) {
            removed.add(scope); epochs.put(scope, epochs.getOrDefault(scope, 0L) + 1); revisions.remove(scope);
            String prefix = prefix(scope);
            memory.keySet().removeIf(k -> k.startsWith(prefix)); failures.keySet().removeIf(k -> k.startsWith(prefix));
            File[] files = directory.listFiles(f -> f.getName().startsWith(prefix));
            if (files != null) for (File f : files) f.delete();
        }
    }
    /** Startup cleanup: disconnected accounts and interrupted writes must not accumulate. */
    void retainScopes(Collection<String> scopes) {
        synchronized (lock) {
            Set<String> keep = new HashSet<>(); for (String scope : scopes) keep.add(prefix(scope));
            File[] files = directory.listFiles();
            if (files != null) for (File f : files) {
                String name = f.getName();
                if (name.length() != 135 || !name.endsWith(".cache") || !keep.contains(name.substring(0, 65))) f.delete();
            }
            prune();
        }
    }
}
