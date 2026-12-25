package fr.neamar.kiss.ui;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.util.AttributeSet;
import android.util.TypedValue;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.widget.AbsListView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.res.ResourcesCompat;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import fr.neamar.kiss.R;
import fr.neamar.kiss.UIColors;
import fr.neamar.kiss.adapter.RecordAdapter;

/**
 * A compact alphabet index. It can scrub an app list or navigate from the home screen.
 * Sections are supplied by the activity so this view never owns application data.
 */
public class AlphabetIndexView extends View {
    public interface OnSectionSelectedListener {
        void onSectionSelected(@NonNull String section);
    }

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final List<String> labels = new ArrayList<>();
    private final List<Integer> positions = new ArrayList<>();

    @Nullable
    private AbsListView list;
    @Nullable
    private RecordAdapter adapter;
    @Nullable
    private OnSectionSelectedListener navigationListener;
    private boolean homeMode;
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
        paint.setTextSize(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, 11,
                getResources().getDisplayMetrics()));
        Typeface typeface = ResourcesCompat.getFont(getContext(), R.font.source_code_pro_bold);
        if (typeface != null) {
            paint.setTypeface(typeface);
        }
        setContentDescription(getContext().getString(R.string.alphabet_index_description));
        setFocusable(false);
    }

    /** Use this instance as a scrubber for the integrated app list. */
    public void setList(@NonNull AbsListView list, @NonNull RecordAdapter adapter) {
        this.list = list;
        this.adapter = adapter;
        this.homeMode = false;
        this.navigationListener = null;
        refresh();
    }

    /** Use this instance as a home-screen navigation control. */
    public void setHomeSections(@NonNull List<String> sections,
                                @NonNull OnSectionSelectedListener listener) {
        this.homeMode = true;
        this.navigationListener = listener;
        this.list = null;
        this.adapter = null;
        this.labels.clear();
        this.labels.addAll(sections);
        this.positions.clear();
        this.active = -1;
        setVisibility(labels.isEmpty() ? GONE : VISIBLE);
        invalidate();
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

    /** Return a snapshot for accessibility clients and UI tests. */
    @NonNull
    public List<String> getSections() {
        return new ArrayList<>(labels);
    }

    /** Rebuild the scrubber index from the adapter's current sorted results. */
    public void refresh() {
        if (homeMode) {
            setVisibility(labels.isEmpty() ? GONE : VISIBLE);
            invalidate();
            return;
        }
        clear();
        if (adapter == null) {
            setVisibility(GONE);
            return;
        }

        Object[] sections = adapter.getSections();
        for (int i = 0; i < sections.length; i++) {
            String label = normalizeSection(sections[i] == null ? null : String.valueOf(sections[i]));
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
    public static String normalizeSection(@Nullable String section) {
        if (section == null || section.isEmpty()) {
            return null;
        }
        int codePoint = section.codePointAt(0);
        String upper = new String(Character.toChars(codePoint)).toUpperCase(Locale.ROOT);
        if (upper.length() == 1 && upper.charAt(0) >= 'A' && upper.charAt(0) <= 'Z') {
            return upper;
        }
        return "#";
    }

    private float rowHeight() {
        float maximum = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, 22,
                getResources().getDisplayMetrics());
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
            paint.setAlpha(i == active ? 255 : 210);
            paint.setFakeBoldText(i == active);
            float baseline = top + step * i + step / 2f - (paint.ascent() + paint.descent()) / 2f;
            canvas.drawText(labels.get(i), getWidth() / 2f, baseline, paint);
        }
    }

    private int indexAt(float y) {
        if (labels.isEmpty()) {
            return -1;
        }
        float step = rowHeight();
        float top = (getHeight() - step * labels.size()) / 2f;
        return Math.max(0, Math.min(labels.size() - 1, (int) ((y - top) / step)));
    }

    private void select(float y) {
        int index = indexAt(y);
        if (index < 0 || index == active) {
            return;
        }
        active = index;
        invalidate();
        performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
        if (!homeMode && list != null && index < positions.size()) {
            try {
                // Immediate scrolling is intentional: no animated list transition.
                list.setSelectionFromTop(positions.get(index), 0);
            } catch (IndexOutOfBoundsException ignored) {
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
                if (homeMode && active >= 0 && navigationListener != null) {
                    navigationListener.onSectionSelected(labels.get(active));
                }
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
