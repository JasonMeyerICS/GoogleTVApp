package local.videoloop;

import android.app.Activity;
import android.content.Context;
import android.content.pm.PackageInfo;
import android.media.AudioDeviceInfo;
import android.media.AudioFormat;
import android.media.AudioManager;
import android.net.ConnectivityManager;
import android.net.LinkAddress;
import android.net.LinkProperties;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.os.Build;
import android.os.StatFs;
import android.os.SystemClock;
import android.view.Display;

import java.io.File;
import java.net.Inet4Address;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/** The "App & device info" page: version, device, video/audio output, content and network. */
final class AboutInfo {
    private AboutInfo() {}

    static void build(Activity a, MenuPanel.Page p) {
        SimpleDateFormat dateTime = new SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US);

        p.header("App");
        PackageInfo pi = MenuSections.packageInfo(a);
        if (pi != null) {
            p.info("Version", pi.versionName + "  (build " + pi.getLongVersionCode() + ")");
            p.info("Installed", dateTime.format(new Date(pi.lastUpdateTime)));
        }
        p.info("Package", a.getPackageName());

        p.header("Device");
        p.info("Model", Build.MANUFACTURER + " " + Build.MODEL);
        p.info("Android", Build.VERSION.RELEASE + "  (API " + Build.VERSION.SDK_INT + ")");
        p.info("Clock", dateTime.format(new Date()));
        p.info("Up time", duration(SystemClock.elapsedRealtime()));

        p.header("Video output");
        addDisplay(a, p);

        p.header("HDMI audio");
        addAudio(a, p);

        p.header("Content");
        p.info("Videos", Util.scanVideos(a).size() + " files");
        p.info("Test images", Util.scanImages(a).size() + " files");
        File dir = Util.videoDirs(a).get(0);
        try {
            StatFs fs = new StatFs(dir.getPath());
            p.info("Free space", String.format(Locale.US, "%.1f GB of %.1f GB",
                    fs.getAvailableBytes() / 1e9, fs.getTotalBytes() / 1e9));
        } catch (IllegalArgumentException ignored) {
        }
        p.info("Video folder", dir.getAbsolutePath());

        p.header("Network");
        addNetwork(a, p);
    }

    @SuppressWarnings("deprecation")
    private static void addDisplay(Activity a, MenuPanel.Page p) {
        Display d = a.getWindowManager().getDefaultDisplay();
        Display.Mode m = d.getMode();
        p.info("Resolution", String.format(Locale.US, "%dx%d @ %.2f Hz",
                m.getPhysicalWidth(), m.getPhysicalHeight(), m.getRefreshRate()));
        List<String> hdr = new ArrayList<>();
        Display.HdrCapabilities caps = d.getHdrCapabilities();
        if (caps != null) {
            for (int t : caps.getSupportedHdrTypes()) {
                switch (t) {
                    case Display.HdrCapabilities.HDR_TYPE_DOLBY_VISION: hdr.add("Dolby Vision"); break;
                    case Display.HdrCapabilities.HDR_TYPE_HDR10: hdr.add("HDR10"); break;
                    case Display.HdrCapabilities.HDR_TYPE_HLG: hdr.add("HLG"); break;
                    case Display.HdrCapabilities.HDR_TYPE_HDR10_PLUS: hdr.add("HDR10+"); break;
                    default: break;
                }
            }
        }
        p.info("HDR", hdr.isEmpty() ? "None" : String.join(", ", hdr));
    }

    private static void addAudio(Context c, MenuPanel.Page p) {
        AudioManager am = (AudioManager) c.getSystemService(Context.AUDIO_SERVICE);
        AudioDeviceInfo hdmi = null;
        for (AudioDeviceInfo dev : am.getDevices(AudioManager.GET_DEVICES_OUTPUTS)) {
            int t = dev.getType();
            if (t == AudioDeviceInfo.TYPE_HDMI || t == AudioDeviceInfo.TYPE_HDMI_ARC
                    || t == AudioDeviceInfo.TYPE_HDMI_EARC) {
                hdmi = dev;
                break;
            }
        }
        if (hdmi == null) {
            p.info("Output", "No HDMI audio device");
            return;
        }
        List<String> names = new ArrayList<>();
        boolean pcm = false;
        for (int e : hdmi.getEncodings()) {
            String n = encodingName(e);
            if (n == null) continue;
            if (n.equals("PCM")) { pcm = true; continue; }
            if (!names.contains(n)) names.add(n);
        }
        if (pcm || names.isEmpty()) names.add(0, "PCM");
        p.info("TV accepts", String.join(", ", names));
        int maxCh = 0;
        for (int ch : hdmi.getChannelCounts()) maxCh = Math.max(maxCh, ch);
        p.info("Max channels", maxCh > 0 ? String.valueOf(maxCh) : "Not reported");
        if (names.size() == 1) p.info("Dolby / DTS", "Decoded by the app (TV is PCM only)");
    }

    private static String encodingName(int e) {
        switch (e) {
            case AudioFormat.ENCODING_PCM_16BIT:
            case AudioFormat.ENCODING_PCM_8BIT:
            case AudioFormat.ENCODING_PCM_FLOAT:
            case AudioFormat.ENCODING_PCM_24BIT_PACKED:
            case AudioFormat.ENCODING_PCM_32BIT:
                return "PCM";
            case AudioFormat.ENCODING_AC3: return "Dolby Digital";
            case AudioFormat.ENCODING_E_AC3: return "Dolby Digital Plus";
            case AudioFormat.ENCODING_E_AC3_JOC: return "Dolby Atmos (DD+)";
            case AudioFormat.ENCODING_DOLBY_TRUEHD: return "Dolby TrueHD";
            case AudioFormat.ENCODING_AC4: return "Dolby AC-4";
            case AudioFormat.ENCODING_DTS: return "DTS";
            case AudioFormat.ENCODING_DTS_HD: return "DTS-HD";
            default: return null;
        }
    }

    private static void addNetwork(Context c, MenuPanel.Page p) {
        ConnectivityManager cm = (ConnectivityManager) c.getSystemService(Context.CONNECTIVITY_SERVICE);
        Network net = cm == null ? null : cm.getActiveNetwork();
        if (net == null) {
            p.info("Connection", "Offline");
            return;
        }
        NetworkCapabilities nc = cm.getNetworkCapabilities(net);
        String kind = "Connected";
        if (nc != null) {
            if (nc.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)) kind = "Ethernet";
            else if (nc.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)) kind = "Wi-Fi";
            if (!nc.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)) kind += " (no internet)";
        }
        p.info("Connection", kind);
        LinkProperties lp = cm.getLinkProperties(net);
        if (lp != null) {
            List<String> ips = new ArrayList<>();
            for (LinkAddress la : lp.getLinkAddresses()) {
                if (la.getAddress() instanceof Inet4Address) ips.add(la.getAddress().getHostAddress());
            }
            if (!ips.isEmpty()) p.info("IP address", String.join(", ", ips));
        }
    }

    private static String duration(long ms) {
        long min = ms / 60_000;
        long days = min / (24 * 60), hours = (min / 60) % 24, mins = min % 60;
        return days > 0 ? String.format(Locale.US, "%d d %d h %d min", days, hours, mins)
                : String.format(Locale.US, "%d h %d min", hours, mins);
    }
}
