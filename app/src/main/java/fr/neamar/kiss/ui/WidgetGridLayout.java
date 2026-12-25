package fr.neamar.kiss.ui;

import android.annotation.SuppressLint;
import android.content.Context;
import android.util.AttributeSet;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.ArrayList;
import java.util.List;

import fr.neamar.kiss.utils.WidgetUtils;
import fr.neamar.kiss.utils.WidgetUtils.WidgetState;

/**
 * A collision-aware grid for app widgets.
 *
 * <p>Widgets keep their normal touch behavior. To rearrange one, the user chooses
 * Move or Resize from its long-press menu; the next drag is then consumed by this
 * container. This avoids stealing touches from scrollable or editable widget
 * content during normal use.</p>
 */
public class WidgetGridLayout extends ViewGroup {
    private static final int MODE_NONE = 0;
    private static final int MODE_MOVE = 1;
    private static final int MODE_RESIZE = 2;

    public interface OnLayoutChangedListener {
        void onWidgetLayoutChanged();
    }

    public interface OnEditModeChangedListener {
        void onEditModeChanged(boolean editing);
    }

    /** Layout parameters stored independently of pixel dimensions. */
    public static class LayoutParams extends ViewGroup.MarginLayoutParams {
        public int column;
        public int row;
        public int columnSpan;
        public int rowSpan;

        public LayoutParams(int columnSpan, int rowSpan) {
            super(MATCH_PARENT, WRAP_CONTENT);
            this.column = 0;
            this.row = 0;
            this.columnSpan = Math.max(1, columnSpan);
            this.rowSpan = Math.max(1, rowSpan);
        }

        public LayoutParams(Context context, AttributeSet attrs) {
            super(context, attrs);
            this.columnSpan = 1;
            this.rowSpan = 1;
        }

        public LayoutParams(ViewGroup.LayoutParams source) {
            super(source);
            if (source instanceof LayoutParams) {
                LayoutParams gridSource = (LayoutParams) source;
                this.column = gridSource.column;
                this.row = gridSource.row;
                this.columnSpan = gridSource.columnSpan;
                this.rowSpan = gridSource.rowSpan;
            } else {
                this.columnSpan = 1;
                this.rowSpan = 1;
            }
        }
    }

    private int columns = WidgetUtils.DEFAULT_WIDGET_COLUMNS;
    private int cellHeightPx;
    private int spacingPx;
    private int measuredCellWidth;

    @Nullable
    private OnLayoutChangedListener layoutChangedListener;
    @Nullable
    private OnEditModeChangedListener editModeChangedListener;

    @Nullable
    private View editingView;
    private int editMode = MODE_NONE;
    private float editingViewAlpha = 1f;
    private boolean editTouchActive;
    private float gestureStartX;
    private float gestureStartY;
    private boolean gestureChanged;
    @Nullable
    private WidgetState gestureOriginalState;

    public WidgetGridLayout(Context context) {
        this(context, null);
    }

    public WidgetGridLayout(Context context, AttributeSet attrs) {
        super(context, attrs);
        cellHeightPx = dpToPx(50);
        spacingPx = 0;
    }

    private int dpToPx(int dp) {
        return Math.round(dp * getResources().getDisplayMetrics().density);
    }

    public void setOnLayoutChangedListener(@Nullable OnLayoutChangedListener listener) {
        layoutChangedListener = listener;
    }

    public void setOnEditModeChangedListener(@Nullable OnEditModeChangedListener listener) {
        editModeChangedListener = listener;
    }

    /**
     * Apply grid preferences. Returns true when a layout-affecting value changed.
     */
    public boolean setGridConfiguration(int newColumns, int newCellHeightPx, int newSpacingPx) {
        int safeColumns = WidgetUtils.clampColumns(newColumns);
        int safeCellHeight = Math.max(1, newCellHeightPx);
        int safeSpacing = Math.max(0, newSpacingPx);
        boolean changed = columns != safeColumns || cellHeightPx != safeCellHeight || spacingPx != safeSpacing;
        columns = safeColumns;
        cellHeightPx = safeCellHeight;
        spacingPx = safeSpacing;
        if (changed) {
            measuredCellWidth = 0;
        }

        if (changed && getChildCount() > 0) {
            // A column-count change can make an old span invalid. Re-flow all
            // children through the same collision checks used by the editor.
            List<WidgetState> occupied = new ArrayList<>();
            for (int i = 0; i < getChildCount(); i++) {
                View child = getChildAt(i);
                WidgetState state = WidgetUtils.normalizeWidgetState(getWidgetState(child, 0), columns);
                WidgetState placed = WidgetUtils.findFreePosition(state, occupied, columns);
                applyState(child, placed);
                occupied.add(new WidgetState(0, placed.column, placed.row, placed.columnSpan, placed.rowSpan));
            }
        }
        requestLayout();
        return changed;
    }

    public int getColumns() {
        return columns;
    }

    public int getCellHeightPx() {
        return cellHeightPx;
    }

    public int getSpacingPx() {
        return spacingPx;
    }

    /** Add a widget at the nearest free position to the requested state. */
    @NonNull
    public LayoutParams addWidget(@NonNull View view, @NonNull WidgetState desired) {
        List<WidgetState> occupied = getOccupiedStates(view);
        WidgetState placed = WidgetUtils.findFreePosition(desired, occupied, columns);
        if (WidgetUtils.overlapsAny(placed, occupied)) {
            throw new IllegalArgumentException("No free grid area for widget");
        }
        if (view.getParent() instanceof ViewGroup) {
            ((ViewGroup) view.getParent()).removeView(view);
        }
        LayoutParams params = new LayoutParams(placed.columnSpan, placed.rowSpan);
        params.column = placed.column;
        params.row = placed.row;
        addView(view, params);
        requestLayout();
        return params;
    }

    /** Move a widget, choosing a nearby free cell if the requested area is occupied. */
    public boolean moveWidget(@NonNull View view, int column, int row) {
        WidgetState current = getWidgetState(view, 0);
        WidgetState desired = current.withPosition(column, row);
        List<WidgetState> occupied = getOccupiedStates(view);
        WidgetState placed = WidgetUtils.findFreePosition(desired, occupied, columns);
        if (WidgetUtils.overlapsAny(placed, occupied)) {
            return false;
        }
        if (samePosition(current, placed)) {
            return false;
        }
        applyState(view, placed);
        requestLayout();
        return true;
    }

    /** Resize a widget only when the new area does not overlap another widget. */
    public boolean resizeWidget(@NonNull View view, int columnSpan, int rowSpan) {
        WidgetState current = getWidgetState(view, 0);
        int minColumnSpan = getMinSpan(view.getMinimumWidth(), getCellWidth(), spacingPx, columns);
        int minRowSpan = getMinSpan(view.getMinimumHeight(), cellHeightPx, spacingPx, WidgetUtils.MAX_WIDGET_ROWS);
        WidgetState desired = WidgetUtils.normalizeWidgetState(
                current.withSize(Math.max(columnSpan, minColumnSpan), Math.max(rowSpan, minRowSpan)), columns);
        if (WidgetUtils.overlapsAny(desired, getOccupiedStates(view))) {
            return false;
        }
        if (sameSize(current, desired)) {
            return false;
        }
        applyState(view, desired);
        requestLayout();
        return true;
    }

    /** Restore a previously saved state, used when a drag is cancelled. */
    public void restoreWidgetState(@NonNull View view, @NonNull WidgetState state) {
        applyState(view, state);
        requestLayout();
    }

    @NonNull
    public WidgetState getWidgetState(@NonNull View view, int id) {
        ViewGroup.LayoutParams rawParams = view.getLayoutParams();
        if (rawParams instanceof LayoutParams) {
            LayoutParams params = (LayoutParams) rawParams;
            return new WidgetState(id, params.column, params.row, params.columnSpan, params.rowSpan);
        }
        return new WidgetState(id, 0, 0, 1, 1);
    }

    private List<WidgetState> getOccupiedStates(@Nullable View ignored) {
        List<WidgetState> occupied = new ArrayList<>();
        for (int i = 0; i < getChildCount(); i++) {
            View child = getChildAt(i);
            if (child != ignored && child.getVisibility() != GONE) {
                occupied.add(getWidgetState(child, 0));
            }
        }
        return occupied;
    }

    private void applyState(@NonNull View view, @NonNull WidgetState state) {
        LayoutParams params;
        ViewGroup.LayoutParams rawParams = view.getLayoutParams();
        if (rawParams instanceof LayoutParams) {
            params = (LayoutParams) rawParams;
        } else {
            params = new LayoutParams(state.columnSpan, state.rowSpan);
        }
        params.column = state.column;
        params.row = state.row;
        params.columnSpan = state.columnSpan;
        params.rowSpan = state.rowSpan;
        view.setLayoutParams(params);
    }

    private static boolean samePosition(WidgetState first, WidgetState second) {
        return first.column == second.column && first.row == second.row
                && first.columnSpan == second.columnSpan && first.rowSpan == second.rowSpan;
    }

    private static boolean sameSize(WidgetState first, WidgetState second) {
        return first.columnSpan == second.columnSpan && first.rowSpan == second.rowSpan;
    }

    private int getRowCount() {
        int rows = 0;
        for (int i = 0; i < getChildCount(); i++) {
            View child = getChildAt(i);
            if (child.getVisibility() != GONE && child.getLayoutParams() instanceof LayoutParams) {
                LayoutParams params = (LayoutParams) child.getLayoutParams();
                rows = Math.max(rows, params.row + params.rowSpan);
            }
        }
        return rows;
    }

    private int getCellWidth(int availableWidth) {
        int gaps = spacingPx * Math.max(0, columns - 1);
        return Math.max(1, (availableWidth - gaps) / columns);
    }

    private int getCellWidth() {
        if (measuredCellWidth > 0) {
            return measuredCellWidth;
        }
        int availableWidth = getWidth() - getPaddingLeft() - getPaddingRight();
        if (availableWidth <= 0) {
            availableWidth = getMeasuredWidth() - getPaddingLeft() - getPaddingRight();
        }
        if (availableWidth <= 0) {
            availableWidth = dpToPx(320);
        }
        return getCellWidth(availableWidth);
    }

    private int getMinSpan(int minimumPx, int cellPx, int spacing, int maxSpan) {
        if (minimumPx <= 0) {
            return 1;
        }
        int span = (int) Math.ceil((minimumPx + (float) spacing) / Math.max(1, cellPx + spacing));
        return Math.max(1, Math.min(maxSpan, span));
    }

    private int getChildWidth(@NonNull LayoutParams params, int cellWidth) {
        return params.columnSpan * cellWidth + (params.columnSpan - 1) * spacingPx;
    }

    private int getChildHeight(@NonNull LayoutParams params) {
        return params.rowSpan * cellHeightPx + (params.rowSpan - 1) * spacingPx;
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        int widthMode = MeasureSpec.getMode(widthMeasureSpec);
        int widthSize = MeasureSpec.getSize(widthMeasureSpec);
        int availableWidth = widthSize - getPaddingLeft() - getPaddingRight();
        if (availableWidth <= 0) {
            availableWidth = dpToPx(320);
        }
        int cellWidth = getCellWidth(availableWidth);
        measuredCellWidth = cellWidth;

        for (int i = 0; i < getChildCount(); i++) {
            View child = getChildAt(i);
            if (child.getVisibility() == GONE) {
                continue;
            }
            LayoutParams params = child.getLayoutParams() instanceof LayoutParams
                    ? (LayoutParams) child.getLayoutParams()
                    : new LayoutParams(1, 1);
            int childWidth = getChildWidth(params, cellWidth);
            int childHeight = getChildHeight(params);
            child.measure(
                    MeasureSpec.makeMeasureSpec(childWidth, MeasureSpec.EXACTLY),
                    MeasureSpec.makeMeasureSpec(childHeight, MeasureSpec.EXACTLY));
        }

        int rows = getRowCount();
        int contentHeight = rows == 0 ? 0 : rows * cellHeightPx + (rows - 1) * spacingPx;
        int desiredHeight = contentHeight + getPaddingTop() + getPaddingBottom();
        int desiredWidth = availableWidth + getPaddingLeft() + getPaddingRight();
        int measuredWidth = widthMode == MeasureSpec.UNSPECIFIED
                ? Math.max(getSuggestedMinimumWidth(), desiredWidth)
                : resolveSizeAndState(desiredWidth, widthMeasureSpec, 0);
        int measuredHeight = resolveSizeAndState(
                Math.max(getSuggestedMinimumHeight(), desiredHeight), heightMeasureSpec, 0);
        setMeasuredDimension(measuredWidth, measuredHeight);
    }

    @Override
    protected void onLayout(boolean changed, int left, int top, int right, int bottom) {
        int cellWidth = getCellWidth();
        boolean rtl = getLayoutDirection() == LAYOUT_DIRECTION_RTL;
        for (int i = 0; i < getChildCount(); i++) {
            View child = getChildAt(i);
            if (child.getVisibility() == GONE || !(child.getLayoutParams() instanceof LayoutParams)) {
                continue;
            }
            LayoutParams params = (LayoutParams) child.getLayoutParams();
            int childWidth = getChildWidth(params, cellWidth);
            int childHeight = getChildHeight(params);
            int childLeft;
            if (rtl) {
                int groupRight = getWidth() - getPaddingRight() - params.column * (cellWidth + spacingPx);
                childLeft = groupRight - childWidth;
            } else {
                childLeft = getPaddingLeft() + params.column * (cellWidth + spacingPx);
            }
            int childTop = getPaddingTop() + params.row * (cellHeightPx + spacingPx);
            child.layout(childLeft, childTop, childLeft + childWidth, childTop + childHeight);
        }
    }

    /** Start a free move gesture for the given widget. */
    public boolean startMove(@NonNull View view) {
        return startEdit(view, MODE_MOVE);
    }

    /** Start a free resize gesture for the given widget. */
    public boolean startResize(@NonNull View view) {
        return startEdit(view, MODE_RESIZE);
    }

    private boolean startEdit(@NonNull View view, int mode) {
        if (view.getParent() != this) {
            return false;
        }
        cancelEdit();
        editingView = view;
        editingViewAlpha = view.getAlpha();
        editMode = mode;
        editTouchActive = false;
        gestureOriginalState = null;
        gestureChanged = false;
        view.setAlpha(0.85f);
        if (editModeChangedListener != null) {
            editModeChangedListener.onEditModeChanged(true);
        }
        return true;
    }

    public boolean isEditing() {
        return editMode != MODE_NONE;
    }

    /** Cancel the current edit and restore the widget's original geometry. */
    public void cancelEdit() {
        finishEdit(true);
    }

    private void finishEdit(boolean restoreOriginal) {
        if (editMode == MODE_NONE) {
            return;
        }
        if (restoreOriginal && editTouchActive && editingView != null && gestureOriginalState != null) {
            restoreWidgetState(editingView, gestureOriginalState);
        }
        if (editingView != null) {
            editingView.setAlpha(editingViewAlpha);
            if (editingView.getParent() instanceof ViewGroup) {
                ((ViewGroup) editingView.getParent()).requestDisallowInterceptTouchEvent(false);
            }
        }
        editingView = null;
        editMode = MODE_NONE;
        editTouchActive = false;
        gestureOriginalState = null;
        gestureChanged = false;
        if (editModeChangedListener != null) {
            editModeChangedListener.onEditModeChanged(false);
        }
    }

    @Override
    public boolean onInterceptTouchEvent(MotionEvent event) {
        if (editMode == MODE_NONE) {
            return false;
        }
        int action = event.getActionMasked();
        if (action == MotionEvent.ACTION_DOWN) {
            if (editingView != null && isInside(editingView, event.getX(), event.getY())) {
                beginEditGesture(event);
                return true;
            }
            // Tapping empty space leaves edit mode without consuming the tap.
            cancelEdit();
            return false;
        }
        return editTouchActive;
    }

    private boolean isInside(@NonNull View view, float x, float y) {
        return x >= view.getLeft() && x < view.getRight()
                && y >= view.getTop() && y < view.getBottom();
    }

    private void beginEditGesture(@NonNull MotionEvent event) {
        if (editingView == null) {
            return;
        }
        editTouchActive = true;
        gestureStartX = event.getX();
        gestureStartY = event.getY();
        gestureOriginalState = getWidgetState(editingView, 0);
        gestureChanged = false;
        if (editingView.getParent() instanceof ViewGroup) {
            ((ViewGroup) editingView.getParent()).requestDisallowInterceptTouchEvent(true);
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    @Override
    public boolean onTouchEvent(MotionEvent event) {
        if (editMode == MODE_NONE) {
            return super.onTouchEvent(event);
        }
        int action = event.getActionMasked();
        if (action == MotionEvent.ACTION_DOWN && !editTouchActive && editingView != null
                && isInside(editingView, event.getX(), event.getY())) {
            beginEditGesture(event);
        }
        if (!editTouchActive || editingView == null || gestureOriginalState == null) {
            return true;
        }

        if (action == MotionEvent.ACTION_MOVE) {
            updateEditGesture(event);
        } else if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
            boolean cancelled = action == MotionEvent.ACTION_CANCEL;
            boolean changed = gestureChanged && !cancelled;
            finishEdit(cancelled);
            if (changed && layoutChangedListener != null) {
                layoutChangedListener.onWidgetLayoutChanged();
            }
        }
        return true;
    }

    private void updateEditGesture(@NonNull MotionEvent event) {
        if (editingView == null || gestureOriginalState == null) {
            return;
        }
        int cellWidth = getCellWidth();
        int horizontalUnit = Math.max(1, cellWidth + spacingPx);
        int verticalUnit = Math.max(1, cellHeightPx + spacingPx);
        int deltaColumn = Math.round((event.getX() - gestureStartX) / horizontalUnit);
        int deltaRow = Math.round((event.getY() - gestureStartY) / verticalUnit);

        WidgetState before = getWidgetState(editingView, 0);
        if (editMode == MODE_MOVE) {
            moveWidget(editingView,
                    gestureOriginalState.column + deltaColumn,
                    gestureOriginalState.row + deltaRow);
        } else {
            resizeWidget(editingView,
                    gestureOriginalState.columnSpan + deltaColumn,
                    gestureOriginalState.rowSpan + deltaRow);
        }
        WidgetState after = getWidgetState(editingView, 0);
        if (!samePosition(before, after)) {
            gestureChanged = true;
        }
    }

    @Override
    public boolean performClick() {
        return super.performClick();
    }

    @Override
    public void removeView(View view) {
        if (view == editingView) {
            cancelEdit();
        }
        super.removeView(view);
    }

    @Override
    public void removeViewAt(int index) {
        View view = getChildAt(index);
        if (view == editingView) {
            cancelEdit();
        }
        super.removeViewAt(index);
    }

    @Override
    public void removeAllViews() {
        cancelEdit();
        super.removeAllViews();
    }

    @Override
    protected void onDetachedFromWindow() {
        cancelEdit();
        super.onDetachedFromWindow();
    }

    @Override
    protected LayoutParams generateDefaultLayoutParams() {
        return new LayoutParams(1, 1);
    }

    @Override
    public LayoutParams generateLayoutParams(AttributeSet attrs) {
        return new LayoutParams(getContext(), attrs);
    }

    @Override
    protected LayoutParams generateLayoutParams(ViewGroup.LayoutParams params) {
        return new LayoutParams(params);
    }

    @Override
    protected boolean checkLayoutParams(ViewGroup.LayoutParams params) {
        return params instanceof LayoutParams;
    }
}
