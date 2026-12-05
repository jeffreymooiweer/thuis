package nl.thuis.launcher;

/** Documented client handoffs. These open details; the client owns playback and resume. */
final class MediaLink {
    static String emby(String server, String item) {
        if (!server.matches("[A-Za-z0-9-]{1,160}") || !MediaData.id(item)) return "";
        return "emby://items/" + server + "/" + item;
    }
    static String jellyfin(String item) {
        String hex = item.replace("-", "");
        if (!hex.matches("[a-fA-F0-9]{32}")) return "";
        return hex.substring(0,8)+"-"+hex.substring(8,12)+"-"+hex.substring(12,16)+"-"+hex.substring(16,20)+"-"+hex.substring(20);
    }
}
