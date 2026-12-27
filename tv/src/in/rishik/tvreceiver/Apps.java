package in.rishik.tvreceiver;

import android.content.*;
import android.content.pm.*;
import android.graphics.*;
import android.graphics.drawable.Drawable;
import android.util.Base64;
import java.io.ByteArrayOutputStream;
import java.util.*;

/**
 * The apps on this TV, for the drawer in the phone app.
 * Figma analogy: a component library, where the phone shows an Instance of each app.
 */
class Apps {
    /** Many TV apps don't say what kind they are, so well-known names help. */
    private static final String[] FUN = { "youtube", "netflix", "hotstar", "amazonvideo", "avod", "primevideo", "disney", "jiocinema", "jiotv", "jio.media",
        "sonyliv", "zee5", "graymatrix", "spotify", "plex", "kodi", "xbmc", "videolan", "twitch", "appletv", "apple.atve", "hulu", "hbo", "wbd.stream", "crunchyroll",
        "mxtech", "mxplay", "sunnxt", "voot", "xstream", "tubi", "pluto", "peacock", "paramount", "cbs.", "discovery", "iptv", "music", "video", "movie", "cinema",
        "radio", "gaana", "saavn", "wynk", "stremio", "jellyfin", "emby", "tivimate", "smarttube", "mubi", "lionsgate", "erosnow", "altbalaji", "shemaroo",
        "hoichoi", "ted.android", "vimeo", "dailymotion", "deezer", "tidal", "soundcloud", "bbc.iplayer", "dazn", "espn", "fancode", "sports", "game", "steamlink" };

    private static boolean fun(ApplicationInfo a) {
        try {   // Android 8 and later; the build tools for the full version only know Android 6
            int c = ApplicationInfo.class.getField("category").getInt(a);
            if (c >= 0 && c <= 2) return true;          // game, audio, video
        } catch (ReflectiveOperationException ignored) {}
        if ((a.flags & 0x2000000) != 0) return true;    // the older way to say "game"
        String p = a.packageName.toLowerCase(Locale.ROOT);
        for (String f : FUN) if (p.contains(f)) return true;
        return false;
    }

    /** Everything that can be opened, by package name: made for TVs first, then phone apps that play something. */
    private static Map<String, ResolveInfo> find(Context c) {
        PackageManager pm = c.getPackageManager();
        Map<String, ResolveInfo> all = new LinkedHashMap<String, ResolveInfo>();
        for (String kind : new String[]{Intent.CATEGORY_LEANBACK_LAUNCHER, Intent.CATEGORY_LAUNCHER})
            for (ResolveInfo r : pm.queryIntentActivities(new Intent(Intent.ACTION_MAIN).addCategory(kind), 0)) {
                String p = r.activityInfo.packageName;
                if (p.equals(c.getPackageName()) || all.containsKey(p)) continue;
                if (kind.equals(Intent.CATEGORY_LEANBACK_LAUNCHER) || fun(r.activityInfo.applicationInfo)) all.put(p, r);
            }
        return all;
    }

    /** "L", then for each app: package, name, 1 for entertainment or 0 */
    static String list(Context c) {
        final PackageManager pm = c.getPackageManager();
        List<String[]> l = new ArrayList<String[]>();
        for (Map.Entry<String, ResolveInfo> e : find(c).entrySet()) {
            ApplicationInfo a = e.getValue().activityInfo.applicationInfo;
            l.add(new String[]{e.getKey(), String.valueOf(a.loadLabel(pm)).replaceAll("\\s+", " ").trim(), fun(a) ? "1" : "0"});
        }
        final java.text.Collator by = java.text.Collator.getInstance();
        Collections.sort(l, new Comparator<String[]>() { @Override public int compare(String[] a, String[] b) { return by.compare(a[1], b[1]); } });
        StringBuilder b = new StringBuilder("L");
        for (String[] a : l) if (b.length() < 18000) b.append('\t').append(a[0]).append('\t').append(a[1]).append('\t').append(a[2]);
        return b.toString();
    }

    static Set<String> names(Context c) { return find(c).keySet(); }

    /** "I", package, picture. Null if there is none. */
    static String picture(Context c, String p) {
        try {
            Drawable d = c.getPackageManager().getApplicationIcon(p);
            for (int side = 144; side >= 72; side /= 2) {
                Bitmap b = Bitmap.createBitmap(side, side, Bitmap.Config.ARGB_8888);
                int w = Math.max(1, d.getIntrinsicWidth()), h = Math.max(1, d.getIntrinsicHeight()), most = Math.max(w, h);
                w = w * side / most; h = h * side / most;
                d.setBounds((side - w) / 2, (side - h) / 2, (side + w) / 2, (side + h) / 2);
                d.draw(new Canvas(b));
                ByteArrayOutputStream o = new ByteArrayOutputStream();
                b.compress(Bitmap.CompressFormat.PNG, 100, o);
                b.recycle();
                if (o.size() < 44000) return "I\t" + p + "\t" + Base64.encodeToString(o.toByteArray(), Base64.NO_WRAP);
            }
        } catch (Exception ignored) {}      // uninstalled a moment ago, or a broken picture
        return null;
    }

    /** Only opens apps from the list, whatever the phone sends. */
    static boolean open(Context c, String p) {
        ResolveInfo r = find(c).get(p);
        if (r == null) return false;
        PackageManager pm = c.getPackageManager();
        Intent i = pm.getLeanbackLaunchIntentForPackage(p);
        if (i == null) i = pm.getLaunchIntentForPackage(p);
        if (i == null) return false;
        c.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        return true;
    }
}
