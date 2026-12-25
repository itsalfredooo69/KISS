package fr.neamar.kiss.androidTest;

import static androidx.test.espresso.Espresso.onData;
import static androidx.test.espresso.Espresso.onView;
import static androidx.test.espresso.Espresso.pressBack;
import static androidx.test.espresso.action.ViewActions.click;
import static androidx.test.espresso.action.ViewActions.longClick;
import static androidx.test.espresso.action.ViewActions.pressImeActionButton;
import static androidx.test.espresso.action.ViewActions.typeText;
import static androidx.test.espresso.assertion.ViewAssertions.doesNotExist;
import static androidx.test.espresso.assertion.ViewAssertions.matches;
import static androidx.test.espresso.matcher.RootMatchers.isPlatformPopup;
import static androidx.test.espresso.matcher.ViewMatchers.isDisplayed;
import static androidx.test.espresso.matcher.ViewMatchers.withHint;
import static androidx.test.espresso.matcher.ViewMatchers.withId;
import static androidx.test.espresso.matcher.ViewMatchers.withText;
import static org.hamcrest.Matchers.allOf;
import static org.hamcrest.Matchers.anything;
import static org.hamcrest.Matchers.not;
import static org.junit.Assume.assumeTrue;

import android.content.Context;
import android.content.Intent;
import android.content.pm.LauncherApps;
import android.content.pm.ShortcutInfo;
import android.content.pm.ShortcutManager;
import android.os.Build;
import android.os.Process;

import androidx.lifecycle.Lifecycle;
import androidx.preference.PreferenceManager;
import androidx.test.core.app.ApplicationProvider;
import androidx.test.filters.LargeTest;
import androidx.test.platform.app.InstrumentationRegistry;

import org.junit.Test;

import java.util.Collections;
import java.util.concurrent.atomic.AtomicReference;

import fr.neamar.kiss.CustomIconDialog;
import fr.neamar.kiss.KissApplication;
import fr.neamar.kiss.MainActivity;
import fr.neamar.kiss.R;
import fr.neamar.kiss.dataprovider.ProviderName;
import fr.neamar.kiss.db.DBHelper;
import fr.neamar.kiss.pojo.AppPojo;

@LargeTest
public class MainActivityTest extends AbstractMainActivityTest {
    @Test
    public void testHintDisplayed() {
        onView(withId(R.id.searchEditText)).check(matches(withHint(R.string.ui_search_hint)));
    }

    @Test
    public void testCanTypeTextIntoSearchBox() {
        search("Test");
        onView(withId(R.id.searchEditText)).check(matches(withText("Test")));
    }

    @Test
    public void testSearchBoxTrimming() {
        // Spaces on the left are not recorded
        onView(withId(R.id.searchEditText)).perform(typeText(" "));
        onView(withId(R.id.searchEditText)).check(matches(withText("")));
    }

    @Test
    public void testMenuAndClearButtonsDisplayed() {
        // menu by default, no X
        onView(withId(R.id.menuButton)).check(matches(isDisplayed()));
        onView(withId(R.id.clearButton)).check(matches(not(isDisplayed())));

        // X when search isn't empty, no menu
        search("Test");

        onView(withId(R.id.menuButton)).check(matches(not(isDisplayed())));
        onView(withId(R.id.clearButton)).check(matches(isDisplayed()));

        // when X touched, query reset and menu displayed again
        onView(withId(R.id.clearButton)).perform(click());

        onView(withId(R.id.menuButton)).check(matches(isDisplayed()));
        onView(withId(R.id.clearButton)).check(matches(not(isDisplayed())));
        onView(withId(R.id.searchEditText)).check(matches(withText("")));
    }

    @Test
    public void testSearchWithoutMatchShowsEmptyState() {
        search("blahblah");
        onView(withId(android.R.id.empty)).check(matches(isDisplayed()));
    }

    @Test
    public void testCalculatorIsNotASearchResult() {
        search("1 + 1");
        onView(withText("1+1 = 2")).check(doesNotExist());
    }

    @Test
    public void testShortcutsInAppMenu() {
        assumeTrue(Build.VERSION.SDK_INT >= Build.VERSION_CODES.O);
        // Publish a shortcut on KISS itself, so the test doesn't depend on the apps of the image
        Context context = ApplicationProvider.getApplicationContext();
        ShortcutManager shortcutManager = context.getSystemService(ShortcutManager.class);
        shortcutManager.setDynamicShortcuts(Collections.singletonList(new ShortcutInfo.Builder(context, "test")
                .setShortLabel("Test shortcut")
                .setIntent(new Intent(Intent.ACTION_MAIN, null, context, MainActivity.class))
                .build()));
        // KISS excludes itself by default
        PreferenceManager.getDefaultSharedPreferences(context).edit().putStringSet("excluded-apps", Collections.emptySet()).commit();
        try {
            // Don't wait for the system callback, the idling resource then waits for this reload
            scenario.onActivity(activity -> KissApplication.getApplication(activity).getDataHandler().reload(ProviderName.APPS, ProviderName.SHORTCUTS));
            String appName = context.getString(R.string.app_name);
            search(appName);
            // Unpinned shortcuts are not searchable, they are listed in the menu of their app
            onView(withText("Test shortcut")).check(doesNotExist());
            // Long press shows the shortcuts, with the usual app menu behind "App options"
            onView(allOf(withId(R.id.item_app_name), withText(appName))).perform(longClick());
            onView(withText("Test shortcut")).inRoot(isPlatformPopup()).check(matches(isDisplayed()));
            onView(withText(R.string.menu_app_options)).inRoot(isPlatformPopup()).perform(click());
            onView(withText(R.string.menu_app_details)).inRoot(isPlatformPopup()).check(matches(isDisplayed()));
        } finally {
            // Providers outlive the test: don't leave KISS and its shortcut in them
            shortcutManager.removeAllDynamicShortcuts();
            PreferenceManager.getDefaultSharedPreferences(context).edit().remove("excluded-apps").commit();
            scenario.onActivity(activity -> KissApplication.getApplication(activity).getDataHandler().reload(ProviderName.APPS, ProviderName.SHORTCUTS));
        }
    }

    @Test
    public void testPinnedShortcutShowsAppName() {
        assumeTrue(Build.VERSION.SDK_INT >= Build.VERSION_CODES.O);
        Context context = ApplicationProvider.getApplicationContext();
        ShortcutManager shortcutManager = context.getSystemService(ShortcutManager.class);
        LauncherApps launcherApps = context.getSystemService(LauncherApps.class);
        shortcutManager.setDynamicShortcuts(Collections.singletonList(new ShortcutInfo.Builder(context, "test")
                .setShortLabel("Qwz")
                .setLongLabel("Test long label")
                .setIntent(new Intent(Intent.ACTION_MAIN, null, context, MainActivity.class))
                .build()));
        // KISS is the default launcher in tests, it can pin
        launcherApps.pinShortcuts(context.getPackageName(), Collections.singletonList("test"), Process.myUserHandle());
        PreferenceManager.getDefaultSharedPreferences(context).edit().putStringSet("excluded-apps", Collections.emptySet()).commit();
        try {
            scenario.onActivity(activity -> KissApplication.getApplication(activity).getDataHandler().reload(ProviderName.APPS, ProviderName.SHORTCUTS));
            String appName = context.getString(R.string.app_name);
            // Search results show the app name and the short label
            search("Qwz");
            onView(allOf(withId(R.id.item_app_name), withText(appName + ": Qwz"))).check(matches(isDisplayed()));
            // Searching for the app finds its pinned shortcuts
            onView(withId(R.id.clearButton)).perform(click());
            search(appName);
            onView(allOf(withId(R.id.item_app_name), withText(appName + ": Qwz"))).check(matches(isDisplayed()));
            // The menu of the app shows the short label alone
            onView(allOf(withId(R.id.item_app_name), withText(appName))).perform(longClick());
            onView(withText("Qwz")).inRoot(isPlatformPopup()).check(matches(isDisplayed()));
            pressBack();
        } finally {
            launcherApps.pinShortcuts(context.getPackageName(), Collections.emptyList(), Process.myUserHandle());
            shortcutManager.removeAllDynamicShortcuts();
            PreferenceManager.getDefaultSharedPreferences(context).edit().remove("excluded-apps").commit();
            scenario.onActivity(activity -> KissApplication.getApplication(activity).getDataHandler().reload(ProviderName.APPS, ProviderName.SHORTCUTS));
        }
    }

    @Test
    public void testSettingsAreNotTextSearchResults() {
        search("batter");
        onView(withId(R.id.item_setting_name)).check(doesNotExist());
    }

    @Test
    public void testEnterLaunchesFirstResult() {
        Context context = ApplicationProvider.getApplicationContext();
        if (KissApplication.getApplication(context).getDataHandler().getApplications() == null) {
            throw new AssertionError("Applications are not loaded");
        }
        AppPojo app = KissApplication.getApplication(context).getDataHandler().getApplications().stream()
                .filter(candidate -> !candidate.isExcluded()
                        && !candidate.isExcludedFromAppList()
                        && !context.getPackageName().equals(candidate.packageName)
                        && !KissApplication.getApplication(context).getDataHandler().getFavoriteIds().contains(candidate.getFavoriteId()))
                .findFirst()
                .orElseThrow(AssertionError::new);
        search(app.getName());
        onView(withId(R.id.searchEditText)).perform(pressImeActionButton());
        waitForLaunchOccurred();
        onView(withId(R.id.searchEditText)).check(matches(withText("")));
    }

    @Test
    public void testKissBarDisplayed() {
        // Sanity check
        onView(withId(R.id.mainKissbar)).check(matches(not(isDisplayed())));
        onView(withId(R.id.item_app_name)).check(doesNotExist());

        onView(withId(R.id.launcherButton)).perform(click());
        onView(withId(R.id.mainKissbar)).check(matches(isDisplayed()));
        // Installed apps differ between images, so only check the list starts with an app
        onData(anything()).inAdapterView(withId(android.R.id.list)).atPosition(0)
                .onChildView(withId(R.id.item_app_name)).check(matches(isDisplayed()));
    }

    @Test
    public void testHistoryDisplayedWhenSearchIsEmpty() {
        DBHelper.insertHistory(ApplicationProvider.getApplicationContext(), "", "phone://0123456789");
        scenario.recreate();
        waitForSearch();
        onView(withId(R.id.item_phone_text)).check(matches(isDisplayed()));

        search("blahblah");
        onView(withId(R.id.item_phone_text)).check(doesNotExist());

        onView(withId(R.id.clearButton)).perform(click());
        waitForSearch();
        onView(withId(R.id.item_phone_text)).check(matches(isDisplayed()));
    }

    @Test
    public void testMenuOpensAndBackDismissesIt() {
        onView(withId(R.id.menuButton)).perform(click());
        onView(withText(R.string.menu_settings)).check(matches(isDisplayed()));

        pressBack();
        onView(withText(R.string.menu_settings)).check(doesNotExist());
        onView(withId(R.id.menuButton)).check(matches(isDisplayed()));
    }

    @Test
    public void testMenuOpensOnLongClick() {
        onView(withId(R.id.menuButton)).perform(longClick());
        onView(withText(R.string.menu_settings)).check(matches(isDisplayed()));
    }

    @Test
    public void testResultLongClickDisplaysContextMenu() {
        Context context = ApplicationProvider.getApplicationContext();
        if (KissApplication.getApplication(context).getDataHandler().getApplications() == null) {
            throw new AssertionError("Applications are not loaded");
        }
        AppPojo app = KissApplication.getApplication(context).getDataHandler().getApplications().stream()
                .filter(candidate -> !candidate.isExcluded()
                        && !candidate.isExcludedFromAppList()
                        && !context.getPackageName().equals(candidate.packageName))
                .findFirst()
                .orElseThrow(AssertionError::new);
        search(app.getName());
        onView(allOf(withId(R.id.item_app_name), withText(app.getName()))).perform(longClick());
        onView(withText(R.string.menu_app_options)).inRoot(isPlatformPopup()).check(matches(isDisplayed()));
    }

    @Test
    public void testKissBarHidden() {
        onView(withId(R.id.launcherButton)).perform(click());

        onView(withId(R.id.mainKissbar)).check(matches(isDisplayed()));

        onView(withId(R.id.whiteLauncherButton)).perform(click());
        onView(withId(R.id.mainKissbar)).check(matches(not(isDisplayed())));
    }


    // Searching for something, then displaying and hiding the search bar, should empty query
    @Test
    public void testKissBarEmptiesSearch() {
        // Sanity check
        search("Test");
        onView(withId(R.id.searchEditText)).check(matches(withText("Test")));

        onView(withId(R.id.launcherButton)).perform(click());

        onView(withId(R.id.mainKissbar)).check(matches(isDisplayed()));

        onView(withId(R.id.whiteLauncherButton)).perform(click());

        onView(withId(R.id.searchEditText)).check(matches(withText("")));
    }

    // A popup click can be handled after the activity was destroyed (#2863)
    @Test
    public void testCustomIconDialogAfterDestroyDoesNotCrash() {
        AtomicReference<MainActivity> destroyed = new AtomicReference<>();
        scenario.onActivity(destroyed::set);
        scenario.moveToState(Lifecycle.State.DESTROYED);
        InstrumentationRegistry.getInstrumentation().runOnMainSync(() -> destroyed.get().showDialog(new CustomIconDialog()));
    }
}
