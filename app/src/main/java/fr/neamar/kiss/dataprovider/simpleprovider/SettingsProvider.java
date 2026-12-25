package fr.neamar.kiss.dataprovider.simpleprovider;

import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.os.Build;
import android.provider.Settings;

import androidx.annotation.DrawableRes;
import androidx.preference.PreferenceManager;

import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

import fr.neamar.kiss.R;
import fr.neamar.kiss.dataprovider.ReloadFilter;
import fr.neamar.kiss.pojo.SettingPojo;
import fr.neamar.kiss.searcher.Searcher;

public class SettingsProvider extends SimpleProvider<SettingPojo> {
    private final static String SCHEME = "setting://";
    private final List<SettingPojo> pojos = new ArrayList<>();
    private final WeakReference<Context> contextReference;

    public SettingsProvider(Context context) {
        this.contextReference = new WeakReference<>(context);

        reload();
    }

    @Override
    public void reload(ReloadFilter filter) {
        pojos.clear();

        Context context = contextReference.get();
        if (context == null) {
            return;
        }

        SharedPreferences prefs = PreferenceManager.getDefaultSharedPreferences(context);
        if (!prefs.getBoolean("enable-settings", true)) {
            return;
        }

        PackageManager pm = context.getPackageManager();
        pojos.add(createPojo(context.getString(R.string.settings_airplane),
                Settings.ACTION_AIRPLANE_MODE_SETTINGS, R.drawable.setting_airplane));
        pojos.add(createPojo(context.getString(R.string.settings_device_info),
                Settings.ACTION_DEVICE_INFO_SETTINGS, R.drawable.setting_info));
        pojos.add(createPojo(context.getString(R.string.settings_applications),
                Settings.ACTION_MANAGE_APPLICATIONS_SETTINGS, R.drawable.setting_apps));
        pojos.add(createPojo(context.getString(R.string.settings_connectivity),
                Settings.ACTION_WIRELESS_SETTINGS, R.drawable.setting_connectivity));
        // Many ROMs don't ship these screens, only list them when something can open them
        if (pm.hasSystemFeature(PackageManager.FEATURE_WIFI)) {
            addIfResolvable(pm, context.getString(R.string.settings_wifi),
                    Settings.ACTION_WIFI_SETTINGS, R.drawable.setting_wifi);
        }
        if (pm.hasSystemFeature(PackageManager.FEATURE_BLUETOOTH)) {
            addIfResolvable(pm, context.getString(R.string.settings_bluetooth),
                    Settings.ACTION_BLUETOOTH_SETTINGS, R.drawable.setting_bluetooth);
        }
        addIfResolvable(pm, context.getString(R.string.settings_cast),
                Settings.ACTION_CAST_SETTINGS, R.drawable.setting_cast);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP_MR1) {
            addIfResolvable(pm, context.getString(R.string.settings_battery_saver),
                    Settings.ACTION_BATTERY_SAVER_SETTINGS, R.drawable.setting_battery_saver);
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            addIfResolvable(pm, context.getString(R.string.settings_vpn),
                    Settings.ACTION_VPN_SETTINGS, R.drawable.setting_vpn);
        }
        pojos.add(createPojo(context.getString(R.string.settings_storage),
                Settings.ACTION_INTERNAL_STORAGE_SETTINGS, R.drawable.setting_storage));
        pojos.add(createPojo(context.getString(R.string.settings_accessibility),
                Settings.ACTION_ACCESSIBILITY_SETTINGS, R.drawable.setting_accessibility));
        pojos.add(createPojo(context.getString(R.string.settings_battery),
                Intent.ACTION_POWER_USAGE_SUMMARY, R.drawable.setting_battery));
        pojos.add(createPojo(context.getString(R.string.settings_tethering), "com.android.settings",
                "com.android.settings.TetherSettings", R.drawable.setting_tethering));
        pojos.add(createPojo(context.getString(R.string.settings_sound),
                Settings.ACTION_SOUND_SETTINGS, R.drawable.setting_volume));
        pojos.add(createPojo(context.getString(R.string.settings_display),
                Settings.ACTION_DISPLAY_SETTINGS, R.drawable.setting_display));
        if (pm.hasSystemFeature(PackageManager.FEATURE_NFC)) {
            pojos.add(createPojo(context.getString(R.string.settings_nfc),
                    Settings.ACTION_NFC_SETTINGS, R.drawable.setting_nfc));
        }
        pojos.add(createPojo(context.getString(R.string.settings_dev),
                Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS, R.drawable.setting_dev));
    }

    private void addIfResolvable(PackageManager pm, String name, String settingName, @DrawableRes int resId) {
        if (new Intent(settingName).resolveActivity(pm) != null) {
            pojos.add(createPojo(name, settingName, resId));
        }
    }

    private void assignName(SettingPojo pojo, String name) {
        pojo.setName(name);
    }

    private String getId(String settingName) {
        return SCHEME + settingName.toLowerCase(Locale.ENGLISH);
    }

    private SettingPojo createPojo(String name, String packageName, String settingName,
                                   @DrawableRes int resId) {
        SettingPojo pojo = new SettingPojo(getId(settingName), settingName, packageName, resId);
        assignName(pojo, name);
        return pojo;
    }

    private SettingPojo createPojo(String name, String settingName, @DrawableRes int resId) {
        SettingPojo pojo = new SettingPojo(getId(settingName), settingName, resId);
        assignName(pojo, name);
        return pojo;
    }

    @Override
    public void requestResults(String query, Searcher searcher) {
        // Settings are resolved by ID for history and favorites only, never text search.
    }


    /**
     * {@inheritDoc}
     */
    @Override
    public boolean mayFindById(String id) {
        return id.startsWith(SCHEME);
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public List<SettingPojo> getPojos() {
        return Collections.unmodifiableList(pojos);
    }
}
