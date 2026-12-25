package fr.neamar.kiss.androidTest;

import static androidx.test.espresso.Espresso.onView;
import static androidx.test.espresso.assertion.ViewAssertions.matches;
import static androidx.test.espresso.matcher.ViewMatchers.isDisplayed;
import static androidx.test.espresso.matcher.ViewMatchers.withId;
import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.is;
import static org.junit.Assert.fail;

import android.view.MotionEvent;

import androidx.test.filters.LargeTest;

import org.junit.Test;

import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

import fr.neamar.kiss.R;
import fr.neamar.kiss.ui.AlphabetIndexView;

@LargeTest
public class AlphabetIndexTest extends AbstractMainActivityTest {
    @Test
    public void testHomeAlphabetOpensAndJumpsToSelectedSection() {
        onView(withId(R.id.homeAlphabetIndex)).check(matches(isDisplayed()));
        AtomicReference<String> selected = new AtomicReference<>();

        // Tap the center of the first row, using the same geometry as the rail.
        scenario.onActivity(activity -> {
            AlphabetIndexView index = activity.homeAlphabetIndex;
            List<String> sections = index.getSections();
            assertThat(sections.isEmpty(), is(false));
            selected.set(sections.get(0));
            float density = getResourcesDensity(activity);
            float step = Math.min(22 * density, index.getHeight() / (float) sections.size());
            float top = (index.getHeight() - step * sections.size()) / 2f;
            float y = top + step / 2f;
            long now = android.os.SystemClock.uptimeMillis();
            MotionEvent down = MotionEvent.obtain(now, now, MotionEvent.ACTION_DOWN,
                    index.getWidth() / 2f, y, 0);
            index.onTouchEvent(down);
            down.recycle();
            MotionEvent up = MotionEvent.obtain(now, now + 1, MotionEvent.ACTION_UP,
                    index.getWidth() / 2f, y, 0);
            index.onTouchEvent(up);
            up.recycle();
        });

        waitForSearch();
        onView(withId(R.id.mainKissbar)).check(matches(isDisplayed()));
        onView(withId(android.R.id.list)).check(matches(isDisplayed()));
        scenario.onActivity(activity -> {
            Object[] sections = activity.adapter.getSections();
            for (int i = 0; i < sections.length; i++) {
                String section = AlphabetIndexView.normalizeSection(String.valueOf(sections[i]));
                if (selected.get().equals(section)) {
                    assertThat(activity.list.getFirstVisiblePosition(),
                            is(activity.adapter.getPositionForSection(i)));
                    return;
                }
            }
            fail("The selected app section was not present in the loaded app list");
        });
    }

    @Test
    public void testHomeAlphabetRemainsVisibleInMinimalisticMode() {
        scenario.onActivity(activity -> activity.prefs.edit()
                .putBoolean("history-hide", true).commit());
        scenario.recreate();
        waitForSearch();
        onView(withId(R.id.homeAlphabetIndex)).check(matches(isDisplayed()));
    }

    private static float getResourcesDensity(android.content.Context context) {
        return context.getResources().getDisplayMetrics().density;
    }
}
