package android.content;

import java.util.HashMap;

public class Intent {
    private final String action;
    private final HashMap<String,Object> extras = new HashMap<>();
    public Intent(String action) { this.action = action; }
    public String getAction() { return action; }
    public Intent putExtra(String key, Object value) { extras.put(key, value); return this; }
    public boolean hasExtra(String key) { return extras.containsKey(key); }
    public String getStringExtra(String key) { return (String) extras.get(key); }
    public int getIntExtra(String key, int fallback) { return (int) extras.getOrDefault(key, fallback); }
    public boolean getBooleanExtra(String key, boolean fallback) { return (boolean) extras.getOrDefault(key, fallback); }
}
