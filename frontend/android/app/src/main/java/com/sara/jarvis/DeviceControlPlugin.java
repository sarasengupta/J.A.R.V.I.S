package com.sara.jarvis;

import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.hardware.camera2.CameraCharacteristics;
import android.hardware.camera2.CameraManager;
import android.media.AudioManager;
import android.net.Uri;
import android.provider.AlarmClock;
import android.provider.Settings;

import com.getcapacitor.JSObject;
import com.getcapacitor.Plugin;
import com.getcapacitor.PluginCall;
import com.getcapacitor.PluginMethod;
import com.getcapacitor.annotation.CapacitorPlugin;

import java.util.List;
import java.util.Locale;

@CapacitorPlugin(name = "DeviceControl")
public class DeviceControlPlugin extends Plugin {

    @PluginMethod
    public void openApp(PluginCall call) {
        String query = call.getString("app", "").trim().toLowerCase(Locale.ROOT);
        if (query.isEmpty()) {
            call.reject("Missing app name");
            return;
        }

        PackageManager pm = getContext().getPackageManager();
        Intent mainIntent = new Intent(Intent.ACTION_MAIN, null);
        mainIntent.addCategory(Intent.CATEGORY_LAUNCHER);
        List<ResolveInfo> apps = pm.queryIntentActivities(mainIntent, 0);

        String matchedPackage = null;
        String matchedLabel = null;

        for (ResolveInfo info : apps) {
            String label = info.loadLabel(pm).toString();
            String lowerLabel = label.toLowerCase(Locale.ROOT);
            String pkg = info.activityInfo.packageName.toLowerCase(Locale.ROOT);
            if (lowerLabel.equals(query) || lowerLabel.contains(query) || pkg.contains(query)) {
                matchedPackage = info.activityInfo.packageName;
                matchedLabel = label;
                if (lowerLabel.equals(query)) {
                    break;
                }
            }
        }

        if (matchedPackage != null) {
            Intent launchIntent = pm.getLaunchIntentForPackage(matchedPackage);
            if (launchIntent != null) {
                launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                getContext().startActivity(launchIntent);
                JSObject ret = new JSObject();
                ret.put("success", true);
                ret.put("message", "Opened " + matchedLabel + " on device.");
                call.resolve(ret);
                return;
            }
        }

        JSObject ret = new JSObject();
        ret.put("success", false);
        ret.put("message", "Could not find app '" + query + "' on this device.");
        call.resolve(ret);
    }

    @PluginMethod
    public void openUrl(PluginCall call) {
        String url = call.getString("url", "").trim();
        if (url.isEmpty()) {
            call.reject("Missing url");
            return;
        }
        if (!url.startsWith("http://") && !url.startsWith("https://")) {
            url = "https://" + url;
        }
        Intent intent = new Intent(Intent.ACTION_VIEW, Uri.parse(url));
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        getContext().startActivity(intent);
        JSObject ret = new JSObject();
        ret.put("success", true);
        ret.put("message", "Opened " + url);
        call.resolve(ret);
    }

    @PluginMethod
    public void dial(PluginCall call) {
        String number = call.getString("number", "").trim();
        Intent intent = new Intent(Intent.ACTION_DIAL);
        if (!number.isEmpty()) {
            intent.setData(Uri.parse("tel:" + Uri.encode(number)));
        }
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        getContext().startActivity(intent);
        JSObject ret = new JSObject();
        ret.put("success", true);
        ret.put("message", number.isEmpty() ? "Opened phone dialer." : "Dialing " + number);
        call.resolve(ret);
    }

    @PluginMethod
    public void openSettings(PluginCall call) {
        String section = call.getString("section", "").trim().toLowerCase(Locale.ROOT);
        String action = Settings.ACTION_SETTINGS;
        if (section.contains("wifi") || section.contains("wi-fi")) {
            action = Settings.ACTION_WIFI_SETTINGS;
        } else if (section.contains("bluetooth")) {
            action = Settings.ACTION_BLUETOOTH_SETTINGS;
        } else if (section.contains("sound") || section.contains("volume")) {
            action = Settings.ACTION_SOUND_SETTINGS;
        } else if (section.contains("display") || section.contains("brightness")) {
            action = Settings.ACTION_DISPLAY_SETTINGS;
        } else if (section.contains("battery")) {
            action = Settings.ACTION_BATTERY_SAVER_SETTINGS;
        }
        Intent intent = new Intent(action);
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        getContext().startActivity(intent);
        JSObject ret = new JSObject();
        ret.put("success", true);
        ret.put("message", "Opened device settings.");
        call.resolve(ret);
    }

    @PluginMethod
    public void setVolume(PluginCall call) {
        String direction = call.getString("direction", "").trim().toLowerCase(Locale.ROOT);
        AudioManager audio = (AudioManager) getContext().getSystemService(Context.AUDIO_SERVICE);
        if (audio == null) {
            call.reject("AudioManager unavailable");
            return;
        }
        if (direction.contains("mute")) {
            audio.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_MUTE, 0);
        } else if (direction.contains("unmute")) {
            audio.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_UNMUTE, 0);
        } else if (direction.contains("up") || direction.contains("raise") || direction.contains("increase")) {
            audio.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_RAISE, AudioManager.FLAG_SHOW_UI);
        } else if (direction.contains("down") || direction.contains("lower") || direction.contains("decrease")) {
            audio.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_LOWER, AudioManager.FLAG_SHOW_UI);
        } else if (call.hasOption("level")) {
            int level = call.getInt("level", 50);
            int max = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC);
            int target = Math.max(0, Math.min(max, Math.round((level / 100f) * max)));
            audio.setStreamVolume(AudioManager.STREAM_MUSIC, target, AudioManager.FLAG_SHOW_UI);
        }
        JSObject ret = new JSObject();
        ret.put("success", true);
        ret.put("message", "Updated device media volume.");
        call.resolve(ret);
    }

    @PluginMethod
    public void toggleFlashlight(PluginCall call) {
        boolean on = call.getBoolean("on", true);
        try {
            CameraManager cm = (CameraManager) getContext().getSystemService(Context.CAMERA_SERVICE);
            if (cm != null) {
                for (String id : cm.getCameraIdList()) {
                    Boolean hasFlash = cm.getCameraCharacteristics(id).get(CameraCharacteristics.FLASH_INFO_AVAILABLE);
                    if (Boolean.TRUE.equals(hasFlash)) {
                        cm.setTorchMode(id, on);
                        JSObject ret = new JSObject();
                        ret.put("success", true);
                        ret.put("message", "Flashlight turned " + (on ? "on" : "off") + ".");
                        call.resolve(ret);
                        return;
                    }
                }
            }
            JSObject ret = new JSObject();
            ret.put("success", false);
            ret.put("message", "No camera flash found on this device.");
            call.resolve(ret);
        } catch (Exception e) {
            JSObject ret = new JSObject();
            ret.put("success", false);
            ret.put("message", "Flashlight error: " + e.getMessage());
            call.resolve(ret);
        }
    }

    @PluginMethod
    public void setAlarm(PluginCall call) {
        int hour = call.getInt("hour", 8);
        int minute = call.getInt("minute", 0);
        String label = call.getString("label", "J.A.R.V.I.S. Alarm");
        Intent intent = new Intent(AlarmClock.ACTION_SET_ALARM)
                .putExtra(AlarmClock.EXTRA_HOUR, hour)
                .putExtra(AlarmClock.EXTRA_MINUTES, minute)
                .putExtra(AlarmClock.EXTRA_MESSAGE, label)
                .putExtra(AlarmClock.EXTRA_SKIP_UI, false);
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        getContext().startActivity(intent);
        JSObject ret = new JSObject();
        ret.put("success", true);
        ret.put("message", String.format(Locale.ROOT, "Set alarm for %02d:%02d.", hour, minute));
        call.resolve(ret);
    }
}
