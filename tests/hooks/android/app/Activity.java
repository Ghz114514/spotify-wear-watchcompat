package android.app;

import android.content.Intent;
import android.os.Bundle;

public class Activity {
    public static final int RESULT_CANCELED = 0;
    public boolean finishing, destroyed;
    public boolean isFinishing() { return finishing; }
    public boolean isDestroyed() { return destroyed; }
    public void startActivityForResult(Intent request, int code) {
        startActivityForResult(request, code, null);
    }
    public void startActivityForResult(Intent request, int code, Bundle options) {}
    protected void onActivityResult(int code, int result, Intent data) {}
}
