package fr.neamar.kiss.ui;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.util.AttributeSet;
import android.util.TypedValue;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.widget.AbsListView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import fr.neamar.kiss.R;
import fr.neamar.kiss.UIColors;
import fr.neamar.kiss.adapter.RecordAdapter;

/**
 * A compact A-Z index for the all-apps list.
 *
 * <p>The adapter already owns section positions, so this view does not sort or cache apps itself.
 * Labels are shown in adapter order and digits/symbols share a single {@code #} entry.</p>
 */
public class AlphabetIndexView extends View {
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final List<String> labels = new ArrayList<>();
    private final List<Integer> positions = new ArrayList<>();

    @Nullable
    private AbsListView list;
    @Nullable
    private RecordAdapter adapter;
    private int active = -1;

    public AlphabetIndexView(Context context) {
        super(context);
        initialize();
    }

    public AlphabetIndexView(Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
        initialize();
    }

    public AlphabetIndexView(Context context, @Nullable AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
        initialize();
    }

    private void initialize() {
        paint.setTextAlign(Paint.Align.CENTER);
        paint.setTextSize(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, 10, getResources().getDisplayMetrics()));
        setContentDescription(getContext().getString(R.string.alphabet_index_description));
        setFocusable(false);
    }

    public void setList(@NonNull AbsListView list, @NonNull RecordAdapter adapter) {
        this.list = list;
        this.adapter = adapter;
        refresh();
    }

    /** Clear stale sections while a new all-apps query is loading. */
    public void clear() {
        labels.clear();
        positions.clear();
        active = -1;
        invalidate();
    }

    public boolean hasSections() {
        return !labels.isEmpty();
    }

    /** Rebuild the index from the adapter's current, sorted results. */
    public void refresh() {
        clear();
        if (adapter == null) {
            setVisibility(GONE);
            return;
        }

        Object[] sections = adapter.getSections();
        for (int i = 0; i < sections.length; i++) {
            String label = normalizeSection(String.valueOf(sections[i]));
            if (label == null || labels.contains(label)) {
                continue;
            }
            labels.add(label);
            positions.add(adapter.getPositionForSection(i));
        }
        setVisibility(labels.isEmpty() ? GONE : VISIBLE);
        invalidate();
    }

    @Nullable
    private static String normalizeSection(@NonNull String section) {
        if (section.isEmpty()) {
            return null;
        }
        int codePoint = section.codePointAt(0);
        String upper = new String(Character.toChars(codePoint)).toUpperCase(Locale.ROOT);
        if (upper.length() == 1 && upper.charAt(0) >= 'A' && upper.charAt(0) <= 'Z') {
            return upper;
        }
        // Keep the rail compact and give every non-Latin/digit/symbol section a destination.
        return "#";
    }

    private float rowHeight() {
        float maximum = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, 22, getResources().getDisplayMetrics());
        return Math.min(maximum, getHeight() / (float) Math.max(1, labels.size()));
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        if (labels.isEmpty() || getHeight() == 0) {
            return;
        }
        float step = rowHeight();
        float top = (getHeight() - step * labels.size()) / 2f;
        int idleColor = UIColors.getResultColor(getContext());
        int activeColor = UIColors.getPrimaryColor(getContext());
        for (int i = 0; i < labels.size(); i++) {
            paint.setColor(i == active ? activeColor : idleColor);
            paint.setAlpha(i == active ? 255 : 150);
            paint.setFakeBoldText(i == active);
            float baseline = top + step * i + step / 2f - (paint.ascent() + paint.descent()) / 2f;
            canvas.drawText(labels.get(i), getWidth() / 2f, baseline, paint);
        }
    }

    private void select(float y) {
        if (labels.isEmpty()) {
            return;
        }
        float step = rowHeight();
        float top = (getHeight() - step * labels.size()) / 2f;
        int index = Math.max(0, Math.min(labels.size() - 1, (int) ((y - top) / step)));
        if (index == active) {
            return;
        }
        active = index;
        invalidate();
        performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
        if (list != null && index < positions.size()) {
            try {
                // Immediate scrolling is intentional: the index should feel like a scrubber,
                // not a sequence of animated list transitions.
                list.setSelectionFromTop(positions.get(index), 0);
            } catch (IndexOutOfBoundsException ignored) {
                // The adapter may have changed between drawing and this touch.
                refresh();
            }
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    @Override
    public boolean onTouchEvent(MotionEvent event) {
        if (labels.isEmpty()) {
            return false;
        }
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                if (getParent() != null) {
                    getParent().requestDisallowInterceptTouchEvent(true);
                }
                select(event.getY());
                return true;
            case MotionEvent.ACTION_MOVE:
                select(event.getY());
                return true;
            case MotionEvent.ACTION_UP:
                select(event.getY());
                performClick();
                active = -1;
                invalidate();
                if (getParent() != null) {
                    getParent().requestDisallowInterceptTouchEvent(false);
                }
                return true;
            case MotionEvent.ACTION_CANCEL:
                active = -1;
                invalidate();
                if (getParent() != null) {
                    getParent().requestDisallowInterceptTouchEvent(false);
                }
                return true;
            default:
                return true;
        }
    }

    @Override
    public boolean performClick() {
        super.performClick();
        return true;
    }
}
