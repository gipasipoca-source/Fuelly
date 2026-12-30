package it.valori.fuelly;
import android.app.*; import android.content.*; import android.os.*; import android.util.*;
public class HostActivity extends Activity {
    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        new Thread(() -> {
            Log.i("HOST", "stato " + s());
            Car.remindOpen(this); n("prima"); getSystemService(NotificationManager.class).cancel(4); Car.remindOpen(this); n("di nuovo, non deve ripetere");
            UpdateJob.soon(this, 45); UpdateJob.soon(this, 12);
            for (android.app.job.JobInfo j : getSystemService(android.app.job.JobScheduler.class).getAllPendingJobs()) Log.i("HOST", "lavoro " + j.getId() + " " + j.getMinLatencyMillis() / 60000);
            for (String x : new String[]{"b3141c", "zzz", "17181b"}) { Log.i("HOST", x + " " + new Settings(this).set("paint", x) + " " + Car.shown(this).getName() + " " + String.join(",", getFilesDir().list())); }
            Widget.draw(this, () -> Log.i("HOST", "widget ok"));
        }).start();
    }
    String s() { try { return Car.state(this).toString(); } catch (Exception e) { return "" + e; } }
    void n(String w) { SystemClock.sleep(700); for (android.service.notification.StatusBarNotification x : getSystemService(NotificationManager.class).getActiveNotifications()) Log.i("HOST", w + ": " + x.getId() + " " + x.getNotification().extras.get("android.title") + " | " + x.getNotification().extras.get("android.text")); Log.i("HOST", w + " fine"); }
}
