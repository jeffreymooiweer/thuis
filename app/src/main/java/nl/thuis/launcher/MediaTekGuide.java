package nl.thuis.launcher;

import android.media.tv.TvContract;
import android.os.SystemClock;
import android.util.Log;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/** Reads the cable schedule through the firmware library declared in the manifest, on a guide worker. */
final class MediaTekGuide {
    static final String SOURCE = "MediaTek DVB-C";
    private static final String TAG = "ThuisMediaTekGuide";
    private static final int MAX_CHANNELS = 48;
    private static final int MAX_EVENTS = 512;
    private static final long UNKNOWN_START = 2156111265L;
    private static final long UNKNOWN_DURATION = 604065L;

    private static final class Event {
        final String title, description;
        final long start, duration;
        Event(String title, String description, long start, long duration) {
            this.title = title;
            this.description = description;
            this.start = start;
            this.duration = duration;
        }
    }

    private final ClassLoader loader;
    private LibraryReader reader;
    private boolean unavailable;
    private String readWarning = TunerGuide.FAILED;
    private long retryAt;

    MediaTekGuide(ClassLoader loader) { this.loader = loader; }

    /** An unmatched station has an empty list. A null result stops further lookups for this window. */
    private List<Event> read(int[] station, long from, long duration) {
        if (unavailable || SystemClock.elapsedRealtime() < retryAt) return null;
        try {
            if (reader == null) reader = new LibraryReader(loader);
            return reader.read(station[0], station[1], station[2], from, duration);
        } catch (InvocationTargetException e) {
            Throwable cause = e.getCause();
            if (cause instanceof VirtualMachineError) throw (VirtualMachineError) cause;
            if (cause instanceof ThreadDeath) throw (ThreadDeath) cause;
            if (cause instanceof SecurityException || cause instanceof LinkageError) disable(cause);
            else retryLater(cause == null ? e : cause);
        } catch (ReflectiveOperationException | LinkageError | SecurityException | ClassCastException e) {
            disable(e);
        } catch (RuntimeException e) {
            retryLater(e);
        }
        return null;
    }

    private void disable(Throwable cause) {
        unavailable = true;
        if (cause instanceof SecurityException || cause instanceof IllegalAccessException) readWarning = TunerGuide.DENIED;
        Log.i(TAG, "Cable guide unavailable (" + cause.getClass().getSimpleName() + ")");
    }

    private void retryLater(Throwable cause) {
        reader = null;
        retryAt = SystemClock.elapsedRealtime() + 60_000L;
        Log.i(TAG, "Cable guide temporarily unavailable (" + cause.getClass().getSimpleName() + ")");
    }

    synchronized String supplement(JSONArray rows, List<LiveTvData.Channel> channels, long from, long to, int maximum)
            throws JSONException {
        if (from < 0 || from >= to || rows.length() >= maximum) return "";
        long fromSeconds = from / 1000;
        long durationSeconds = (to - 1) / 1000 + 1 - fromSeconds;
        String emptyWarning = "";
        for (LiveTvData.Channel channel : channels.subList(0, Math.min(MAX_CHANNELS, channels.size()))) {
            if (rows.length() >= maximum) break;
            if (!TvContract.Channels.TYPE_DVB_C.equals(channel.tunerType)
                    && !TvContract.Channels.TYPE_DVB_C2.equals(channel.tunerType)) continue;
            int[] station = cableStation(channel.tunerStationKey);
            if (station == null) continue;
            List<JSONObject> schedule = new ArrayList<>();
            for (int i = 0; i < rows.length(); i++) {
                JSONObject entry = rows.optJSONObject(i);
                if (entry != null && channel.id.equals(entry.optString("channel"))) schedule.add(entry);
            }
            if (TunerGuideLinks.covers(schedule, from, to)) continue;
            List<Event> events = read(station, fromSeconds, durationSeconds);
            if (events == null) return readWarning;
            emptyWarning = TunerGuide.EMPTY;
            for (Event event : events) {
                if (rows.length() >= maximum) break;
                if (event.start <= 0 || event.start == UNKNOWN_START || event.duration <= 0
                        || event.duration == UNKNOWN_DURATION || event.start > Long.MAX_VALUE / 1000 - event.duration) continue;
                long start = event.start * 1000, end = (event.start + event.duration) * 1000;
                if (end <= from || start >= to || TunerGuideLinks.conflicts(schedule, start, end)) continue;
                JSONObject row = LiveTvData.program(channel.id, event.title, event.description, start, end);
                if (row.optString("title").isEmpty()) continue;
                row.put("guideSource", SOURCE);
                rows.put(row);
                schedule.add(row);
            }
        }
        return emptyWarning;
    }

    private static int[] cableStation(String key) {
        if (!key.startsWith("dvb:")) return null;
        String[] parts = key.substring(4).split(":", -1);
        if (parts.length != 3) return null;
        int[] values = new int[3];
        try {
            for (int i = 0; i < parts.length; i++) {
                values[i] = Integer.parseInt(parts[i]);
                if (values[i] <= 0 || values[i] > 65535) return null;
            }
        } catch (NumberFormatException e) { return null; }
        return values;
    }

    /** Optional OEM Java APIs vary by firmware. Use only public members on the app's own class path. */
    private static final class LibraryReader {
        private final Object channels, events;
        private final String cableDatabase;
        private final Method findChannel, channelId, schedule, start, duration, title, description;
        private final Class<?> eventType;

        LibraryReader(ClassLoader loader) throws ReflectiveOperationException {
            String pkg = "com.mediatek.twoworlds.tv.";
            Class<?> channelList = loader.loadClass(pkg + "MtkTvChannelList");
            Class<?> channel = loader.loadClass(pkg + "model.MtkTvChannelInfo");
            Class<?> eventList = loader.loadClass(pkg + "MtkTvEvent");
            eventType = loader.loadClass(pkg + "model.MtkTvEventInfo");
            cableDatabase = (String) loader.loadClass(pkg + "common.MtkTvChCommon").getField("DB_CAB").get(null);
            if (cableDatabase == null || cableDatabase.isEmpty()) throw new NoSuchFieldException("DB_CAB");
            findChannel = channelList.getMethod("getChannelInfoByTriplet", String.class, int.class, int.class, int.class);
            channelId = channel.getMethod("getChannelId");
            schedule = eventList.getMethod("getEventListByChannelId", String.class, int.class, long.class, long.class);
            start = eventType.getMethod("getStartTime");
            duration = eventType.getMethod("getDuration");
            title = eventType.getMethod("getEventTitle");
            description = eventType.getMethod("getEventDetail");
            channels = channelList.getConstructor().newInstance();
            events = eventList.getConstructor().newInstance();
        }

        List<Event> read(int network, int transport, int service, long fromSeconds, long durationSeconds)
                throws ReflectiveOperationException {
            Object channel = findChannel.invoke(channels, cableDatabase, network, transport, service);
            if (channel == null) return Collections.emptyList();
            int id = (Integer) channelId.invoke(channel);
            if (id < 0) return Collections.emptyList();
            List<?> entries = (List<?>) schedule.invoke(events, cableDatabase, id, fromSeconds, durationSeconds);
            if (entries == null) return Collections.emptyList();
            List<Event> result = new ArrayList<>(Math.min(entries.size(), MAX_EVENTS));
            for (int i = 0; i < Math.min(entries.size(), MAX_EVENTS); i++) {
                Object event = entries.get(i);
                if (eventType.isInstance(event)) result.add(new Event((String) title.invoke(event),
                        (String) description.invoke(event), (Long) start.invoke(event), (Long) duration.invoke(event)));
            }
            return result;
        }
    }
}
