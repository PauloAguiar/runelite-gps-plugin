package gps;

import java.util.ResourceBundle;

/** Player-facing travel settings, scan messages and method status descriptions. */
public final class TravelText {
    private static final ResourceBundle TEXT = ResourceBundle.getBundle("gps.travel-options");

    private TravelText() { }

    static boolean has(String key) { return TEXT.containsKey(key); }

    public static String get(String key) { return TEXT.getString(key); }
}
