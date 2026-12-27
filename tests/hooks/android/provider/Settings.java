package android.provider;
public class Settings {
    public static final class Global {
        public static RuntimeException failure;
        public static String getString(android.content.ContentResolver resolver, String key) {
            if (failure != null) throw failure;
            return "available";
        }
        public static int getInt(android.content.ContentResolver resolver, String key, int defaultValue) {
            if (failure != null) throw failure;
            return 42;
        }
    }
    public static final String ACTION_BLUETOOTH_SETTINGS = "android.settings.BLUETOOTH_SETTINGS";
    public static final String ACTION_SETTINGS = "android.settings.SETTINGS";
}
