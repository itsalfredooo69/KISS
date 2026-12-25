package fr.neamar.kiss.androidTest;

import static androidx.test.espresso.Espresso.onView;
import static androidx.test.espresso.action.ViewActions.click;
import static androidx.test.espresso.assertion.ViewAssertions.matches;
import static androidx.test.espresso.matcher.ViewMatchers.hasChildCount;
import static androidx.test.espresso.matcher.ViewMatchers.isDisplayed;
import static androidx.test.espresso.matcher.ViewMatchers.withId;
import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.is;

import android.content.Context;

import androidx.test.core.app.ApplicationProvider;
import androidx.test.filters.LargeTest;

import org.junit.Test;

import fr.neamar.kiss.KissApplication;
import fr.neamar.kiss.R;
import fr.neamar.kiss.db.DBHelper;
import fr.neamar.kiss.pojo.AppPojo;
import fr.neamar.kiss.pojo.ContactsPojo;
import fr.neamar.kiss.pojo.Pojo;
import fr.neamar.kiss.pojo.ShortcutPojo;

@LargeTest
public class SearchSourcesTest extends AbstractMainActivityTest {
    private final Context context = ApplicationProvider.getApplicationContext();

    private void assertOnlyAllowedResults() {
        scenario.onActivity(activity -> {
            for (int i = 0; i < activity.adapter.getCount(); i++) {
                Pojo pojo = activity.adapter.getItem(i).getPojo();
                assertThat(pojo instanceof AppPojo || pojo instanceof ContactsPojo || pojo instanceof ShortcutPojo, is(true));
            }
        });
    }

    @Test
    public void testTextSearchExcludesObsoleteSources() {
        // These queries used to produce calculator, timer, phone, web, or settings rows.
        String[] queries = {"2+2", "5m", "0123456789", "batter", "blahblah"};
        for (int i = 0; i < queries.length; i++) {
            if (i > 0) {
                onView(withId(R.id.clearButton)).perform(click());
                waitForSearch();
            }
            search(queries[i]);
            assertOnlyAllowedResults();
        }
    }

    @Test
    public void testAppSearchStillWorks() {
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
        assertOnlyAllowedResults();
        scenario.onActivity(activity -> {
            boolean found = false;
            for (int i = 0; i < activity.adapter.getCount(); i++) {
                Pojo pojo = activity.adapter.getItem(i).getPojo();
                found |= pojo instanceof AppPojo && app.id.equals(pojo.id);
            }
            assertThat(found, is(true));
        });
    }

    @Test
    public void testHelpTextDisplayedWithoutResults() {
        search("zzzqqq");
        assertOnlyAllowedResults();
        onView(withId(android.R.id.empty)).check(matches(isDisplayed()));
    }

    @Test
    public void testMaxSearchResults() {
        for (String phone : new String[]{"0123456781", "0123456782", "0123456783"}) {
            DBHelper.insertHistory(context, "", "phone://" + phone);
        }
        scenario.onActivity(activity -> activity.prefs.edit().putString("number-of-search-results", "2").commit());
        scenario.recreate();
        waitForSearch();
        // History is not impacted by the text-result limit.
        onView(withId(android.R.id.list)).check(matches(hasChildCount(3)));

        search("e");
        scenario.onActivity(activity -> assertThat(activity.adapter.getCount() <= 2, is(true)));
    }
}
