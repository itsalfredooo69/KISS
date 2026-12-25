package fr.neamar.kiss.androidTest;

import static androidx.test.espresso.Espresso.onView;
import static androidx.test.espresso.action.ViewActions.click;
import static androidx.test.espresso.assertion.ViewAssertions.doesNotExist;
import static androidx.test.espresso.assertion.ViewAssertions.matches;
import static androidx.test.espresso.intent.Intents.intended;
import static androidx.test.espresso.intent.matcher.IntentMatchers.hasAction;
import static androidx.test.espresso.matcher.ViewMatchers.hasChildCount;
import static androidx.test.espresso.matcher.ViewMatchers.hasMinimumChildCount;
import static androidx.test.espresso.matcher.ViewMatchers.isDisplayed;
import static androidx.test.espresso.matcher.ViewMatchers.withId;
import static androidx.test.espresso.matcher.ViewMatchers.withText;
import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.allOf;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.not;

import android.content.Context;
import android.content.Intent;

import androidx.test.core.app.ApplicationProvider;
import androidx.test.filters.LargeTest;

import org.junit.Test;

import java.util.Collections;
import java.util.Locale;

import fr.neamar.kiss.DataHandler;
import fr.neamar.kiss.KissApplication;
import fr.neamar.kiss.R;
import fr.neamar.kiss.db.DBHelper;
import fr.neamar.kiss.pojo.AppPojo;

@LargeTest
public class HistoryTest extends AbstractMainActivityTest {
    /** Launch a retained settings favorite without launching an app through LauncherApps. */
    private void launchBatterySettingFavorite() {
        Context context = ApplicationProvider.getApplicationContext();
        String settingId = "setting://" + Intent.ACTION_POWER_USAGE_SUMMARY.toLowerCase(Locale.ENGLISH);
        scenario.onActivity(activity -> activity.prefs.edit()
                .putString("favorite-apps-list", settingId + ";")
                .putBoolean("first-run-favorites", false).commit());
        scenario.recreate();
        waitForSearch();
        onView(withId(R.id.favorite)).perform(click());
        waitForLaunchOccurred();
    }

    @Test
    public void testClickedResultIsLaunchedAndAddedToHistory() {
        launchBatterySettingFavorite();
        intended(hasAction(Intent.ACTION_POWER_USAGE_SUMMARY));
        onView(withId(R.id.searchEditText)).check(matches(withText("")));
        assertThat(DBHelper.getHistoryLength(ApplicationProvider.getApplicationContext()), is(1));
    }

    @Test
    public void testFreezeHistory() {
        scenario.onActivity(activity -> activity.prefs.edit().putBoolean("freeze-history", true).commit());
        launchBatterySettingFavorite();
        assertThat(DBHelper.getHistoryLength(ApplicationProvider.getApplicationContext()), is(0));

        scenario.onActivity(activity -> activity.prefs.edit().putBoolean("freeze-history", false).commit());
        launchBatterySettingFavorite();
        assertThat(DBHelper.getHistoryLength(ApplicationProvider.getApplicationContext()), is(1));
    }

    @Test
    public void testMaxHistoryResults() {
        Context context = ApplicationProvider.getApplicationContext();
        for (String phone : new String[]{"0123456781", "0123456782", "0123456783"}) {
            DBHelper.insertHistory(context, "", "phone://" + phone);
        }
        scenario.onActivity(activity -> activity.prefs.edit().putString("number-of-display-elements", "2").commit());
        scenario.recreate();
        waitForSearch();
        onView(withId(android.R.id.list)).check(matches(hasChildCount(2)));

        // Search is not impacted
        search("e");
        onView(withId(android.R.id.list)).check(matches(hasMinimumChildCount(3)));
    }

    @Test
    public void testExcludedAppHiddenFromAppListSearchAndHistory() {
        Context context = ApplicationProvider.getApplicationContext();
        DataHandler dataHandler = KissApplication.getApplication(context).getDataHandler();
        AppPojo settings = dataHandler.getApplications().stream()
                .filter(app -> app.packageName.equals("com.android.settings")).findFirst().get();
        DBHelper.insertHistory(context, "", settings.id);
        // Keeps history non-empty: an empty list is hidden with its stale rows still in place
        DBHelper.insertHistory(context, "", "phone://0123456789");
        scenario.onActivity(activity -> dataHandler.addToExcluded(settings));
        try {
            scenario.recreate();
            waitForSearch();
            onView(withId(R.id.item_phone_text)).check(matches(isDisplayed()));
            onView(allOf(withId(R.id.item_app_name), withText(settings.getName()))).check(doesNotExist());

            onView(withId(R.id.launcherButton)).perform(click());
            waitForSearch();
            scenario.onActivity(activity -> {
                assertThat(activity.adapter.isEmpty(), is(false));
                for (int i = 0; i < activity.adapter.getCount(); i++) {
                    assertThat(activity.adapter.getItem(i).getPojo().id, not(settings.id));
                }
            });
            onView(withId(R.id.whiteLauncherButton)).perform(click());

            search(settings.getName());
            onView(withId(android.R.id.empty)).check(matches(isDisplayed()));
            onView(allOf(withId(R.id.item_app_name), withText(settings.getName()))).check(doesNotExist());
        } finally {
            // The provider outlives the activity, restore it for the next tests
            scenario.onActivity(activity -> dataHandler.removeFromExcluded(settings));
        }
    }

    @Test
    public void testAppExcludedFromAppListStillInSearchAndHistory() {
        Context context = ApplicationProvider.getApplicationContext();
        DataHandler dataHandler = KissApplication.getApplication(context).getDataHandler();
        AppPojo settings = dataHandler.getApplications().stream()
                .filter(app -> app.packageName.equals("com.android.settings")).findFirst().get();
        DBHelper.insertHistory(context, "", settings.id);
        scenario.onActivity(activity -> dataHandler.addToExcludedFromAppList(settings));
        try {
            scenario.recreate();
            waitForSearch();
            onView(allOf(withId(R.id.item_app_name), withText(settings.getName()))).check(matches(isDisplayed()));

            onView(withId(R.id.launcherButton)).perform(click());
            waitForSearch();
            scenario.onActivity(activity -> {
                assertThat(activity.adapter.isEmpty(), is(false));
                for (int i = 0; i < activity.adapter.getCount(); i++) {
                    assertThat(activity.adapter.getItem(i).getPojo().id, not(settings.id));
                }
            });
            onView(withId(R.id.whiteLauncherButton)).perform(click());

            search(settings.getName());
            onView(allOf(withId(R.id.item_app_name), withText(settings.getName()))).check(matches(isDisplayed()));
        } finally {
            // The provider outlives the activity, restore it for the next tests
            scenario.onActivity(activity -> dataHandler.removeFromExcludedFromAppList(settings));
        }
    }

    @Test
    public void testShowExcludedAppsToggleMigratesToAppListExclusion() {
        Context context = ApplicationProvider.getApplicationContext();
        DataHandler dataHandler = KissApplication.getApplication(context).getDataHandler();
        AppPojo settings = dataHandler.getApplications().stream()
                .filter(app -> app.packageName.equals("com.android.settings")).findFirst().get();
        scenario.onActivity(activity -> activity.prefs.edit()
                .putBoolean("enable-excluded-apps", true)
                .putStringSet("excluded-apps", Collections.singleton(settings.getComponentName()))
                .commit());
        try {
            dataHandler.migrateShowExcludedAppsToggle();
            scenario.onActivity(activity -> assertThat(activity.prefs.contains("enable-excluded-apps"), is(false)));
            assertThat(dataHandler.getExcluded(), not(hasItem(settings.getComponentName())));
            assertThat(dataHandler.getExcludedFromAppList(), hasItem(settings.getComponentName()));
        } finally {
            scenario.onActivity(activity -> activity.prefs.edit()
                    .remove("excluded-apps")
                    .remove(DataHandler.PREF_KEY_EXCLUDED_FROM_APP_LIST)
                    .commit());
        }
    }
}
