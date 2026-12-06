package nl.thuis.launcher;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.security.MessageDigest;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.json.JSONArray;
import org.json.JSONObject;

/** Only published release assets from this project can be offered as a launcher update. */
final class UpdateFeed {
    static final String PROJECT = "jeffreymooiweer/thuis";
    private static final String API = "https://api.github.com/repos/" + PROJECT;
    private static final String DOWNLOAD = "https://github.com/" + PROJECT + "/releases/download/";
    private static final Pattern NAME = Pattern.compile("(\\d{1,8})\\.(\\d{1,8})\\.(\\d{1,8})(?:-dev(\\d{1,8}))?");
    static final int MAX_APK = 96 * 1024 * 1024;
    interface Source { Release check(String installed, boolean experimental) throws Exception; }

    static final class Release {
        final String version, url, sha;
        final int bytes;
        Release(String version, String sha, int bytes) {
            this.version = version;
            this.url = DOWNLOAD + "v" + version + "/Thuis-" + version + ".apk";
            this.sha = sha;
            this.bytes = bytes;
        }
    }

    static int compare(String a, String b) {
        Matcher left = NAME.matcher(a), right = NAME.matcher(b);
        if (!left.matches() || !right.matches()) throw new IllegalArgumentException("Invalid release version");
        for (int i = 1; i <= 4; i++) {
            int l = left.group(i) == null ? Integer.MAX_VALUE : Integer.parseInt(left.group(i));
            int r = right.group(i) == null ? Integer.MAX_VALUE : Integer.parseInt(right.group(i));
            if (l != r) return Integer.compare(l, r);
        }
        return 0;
    }

    static boolean matchesChannel(String version, boolean experimental) {
        Matcher match = NAME.matcher(version);
        return match.matches() && (match.group(4) != null) == experimental;
    }

    static Release published(JSONObject item, String version, boolean experimental) throws IOException {
        String branch = experimental ? "dev" : "main";
        if (!matchesChannel(version, experimental) || !("v" + version).equals(item.optString("tag_name"))
                || !branch.equals(item.optString("target_commitish")) || item.optBoolean("draft", true)
                || !Boolean.valueOf(experimental).equals(item.opt("prerelease"))
                || item.isNull("published_at") || item.optString("published_at").isEmpty())
            throw new IOException("Release does not match the selected channel");
        JSONArray assets = item.optJSONArray("assets");
        for (int j = 0; assets != null && j < assets.length(); j++) {
            JSONObject asset = assets.optJSONObject(j);
            if (asset == null || !asset.optString("name").equals("Thuis-" + version + ".apk") ||
                    !asset.optString("state").equals("uploaded")) continue;
            long size = asset.optLong("size");
            String digest = asset.optString("digest");
            if (size <= 0 || size > MAX_APK || !digest.matches("sha256:[0-9a-f]{64}")) continue;
            Release candidate = new Release(version, digest.substring(7), (int) size);
            if (candidate.url.equals(asset.optString("browser_download_url"))) return candidate;
        }
        throw new IOException("Published release APK is missing or incomplete");
    }

    static Release check(String installed, boolean experimental) throws Exception {
        String branch = experimental ? "dev" : "main";
        JSONObject channel = getJson(API + "/contents/updates/channel.json?ref=" + branch, "application/vnd.github.raw+json", 2048);
        String version = channel.getString("version");
        if (!branch.equals(channel.getString("branch")) || !matchesChannel(version, experimental))
            throw new IOException("Invalid channel version");
        if (compare(version, installed) <= 0) return null;
        return published(getJson(API + "/releases/tags/v" + version, "application/vnd.github+json", 512 * 1024), version, experimental);
    }

    private static JSONObject getJson(String url, String accept, int limit) throws Exception {
        HttpURLConnection conn = open(new URL(url));
        try {
            conn.setRequestProperty("Accept", accept);
            conn.setRequestProperty("X-GitHub-Api-Version", "2022-11-28");
            if (conn.getResponseCode() != 200) throw new IOException("Release feed unavailable");
            ByteArrayOutputStream data = new ByteArrayOutputStream();
            try (InputStream in = conn.getInputStream()) { copy(in, data, limit, null); }
            return new JSONObject(data.toString("UTF-8"));
        } finally { conn.disconnect(); }
    }

    private static HttpURLConnection open(URL url) throws IOException {
        HttpURLConnection conn = (HttpURLConnection) url.openConnection();
        conn.setInstanceFollowRedirects(false);
        conn.setConnectTimeout(12000);
        conn.setReadTimeout(20000);
        conn.setUseCaches(false);
        conn.setRequestProperty("User-Agent", "Thuis-Android-TV");
        return conn;
    }

    static boolean trustedDownload(URL url) {
        String host = url.getHost();
        return url.getProtocol().equals("https") && url.getUserInfo() == null &&
            (url.getPort() == -1 || url.getPort() == 443) &&
            (host.equals("github.com") || host.equals("release-assets.githubusercontent.com") ||
             host.equals("objects.githubusercontent.com") || host.equals("github-releases.githubusercontent.com"));
    }

    static void download(Release release, File destination) throws Exception {
        URL url = new URL(release.url);
        for (int step = 0; step < 6; step++) {
            if (!trustedDownload(url)) throw new IOException("Untrusted release address");
            HttpURLConnection conn = open(url);
            try {
                int status = conn.getResponseCode();
                if (status == 301 || status == 302 || status == 303 || status == 307 || status == 308) {
                    String location = conn.getHeaderField("Location");
                    if (location == null) throw new IOException("Missing download location");
                    url = new URL(url, location);
                    continue;
                }
                if (status != 200) throw new IOException("Download unavailable");
                try (InputStream in = conn.getInputStream(); OutputStream out = new FileOutputStream(destination)) {
                    verifyCopy(in, out, release);
                }
                return;
            } finally { conn.disconnect(); }
        }
        throw new IOException("Too many redirects");
    }

    static void verifyCopy(InputStream in, OutputStream out, Release release) throws Exception {
        MessageDigest hash = MessageDigest.getInstance("SHA-256");
        int size = copy(in, out, release.bytes, hash);
        StringBuilder hex = new StringBuilder(64);
        for (byte b : hash.digest()) hex.append(String.format(Locale.ROOT, "%02x", b & 255));
        if (size != release.bytes || !release.sha.equals(hex.toString())) throw new IOException("Invalid update checksum");
    }

    private static int copy(InputStream in, OutputStream out, int limit, MessageDigest hash) throws IOException {
        int count = 0, n;
        byte[] buffer = new byte[16384];
        while ((n = in.read(buffer)) != -1) {
            if (Thread.currentThread().isInterrupted() || count > limit - n) throw new IOException("Transfer interrupted");
            out.write(buffer, 0, n);
            if (hash != null) hash.update(buffer, 0, n);
            count += n;
        }
        return count;
    }
}
