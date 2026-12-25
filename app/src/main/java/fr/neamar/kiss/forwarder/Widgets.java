package fr.neamar.kiss.forwarder;

import static android.appwidget.AppWidgetProviderInfo.WIDGET_FEATURE_CONFIGURATION_OPTIONAL;
import static android.appwidget.AppWidgetProviderInfo.WIDGET_FEATURE_RECONFIGURABLE;

import android.app.Activity;
import android.app.ActivityOptions;
import android.appwidget.AppWidgetHost;
import android.appwidget.AppWidgetHostView;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProviderInfo;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.res.Configuration;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.UserHandle;
import android.view.ContextMenu;
import android.view.MenuItem;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ArrayAdapter;
import android.widget.Toast;

import androidx.activity.result.ActivityResult;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.StringRes;

import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import fr.neamar.kiss.MainActivity;
import fr.neamar.kiss.PickAppWidgetActivity;
import fr.neamar.kiss.R;
import fr.neamar.kiss.ui.ListPopup;
import fr.neamar.kiss.ui.WidgetGridLayout;
import fr.neamar.kiss.ui.WidgetHost;
import fr.neamar.kiss.ui.WidgetScrollView;
import fr.neamar.kiss.utils.DrawableUtils;
import fr.neamar.kiss.utils.Log;
import fr.neamar.kiss.utils.WidgetUtils;
import fr.neamar.kiss.utils.WidgetUtils.WidgetState;

class Widgets extends Forwarder {
    private static final String TAG = Widgets.class.getSimpleName();
    private static final int REQUEST_APPWIDGET_CONFIGURED = 5;
    private static final int REQUEST_APPWIDGET_RECONFIGURED = 13;

    private static final int APPWIDGET_HOST_ID = 442;

    private static final String WIDGET_PREF_KEY = "widgets-conf";
    private static final String PREF_WIDGET_SPACING = "widget-spacing";
    private static final String PREF_WIDGET_COLUMNS = "widget-grid-columns";
    private static final String PREF_WIDGET_CELL_HEIGHT = "widget-cell-height";

    private static final int INITIAL_WIDGET_LINE_SIZE = 2;

    private AppWidgetManager mAppWidgetManager;
    private AppWidgetHost mAppWidgetHost;

    /** Collision-aware grid containing the widget host views. */
    private WidgetGridLayout widgetArea;
    /** Scrollable container around {@link #widgetArea}. */
    private WidgetScrollView widgetScroll;

    /** Id of the widget currently being added, to delete it if configuration is cancelled. */
    private int pendingAppWidgetId = AppWidgetManager.INVALID_APPWIDGET_ID;
    /** All MainActivity instances share a host id; only the latest may stop listening. */
    private static WeakReference<Widgets> listeningInstance = new WeakReference<>(null);
    private ActivityResultLauncher<Intent> requestAppWidgetPicked;
    private ActivityResultLauncher<Intent> requestAppWidgetBound;
    private boolean restoring;
    private boolean restoreSafeToSerialize;

    Widgets(MainActivity mainActivity) {
        super(mainActivity);
    }

    void onCreate() {
        mAppWidgetManager = AppWidgetManager.getInstance(mainActivity);
        mAppWidgetHost = new WidgetHost(mainActivity, APPWIDGET_HOST_ID, this::onAppWidgetRemoved);
        widgetArea = mainActivity.findViewById(R.id.widgetLayout);
        widgetScroll = mainActivity.findViewById(R.id.widgetScroll);
        widgetArea.setOnLayoutChangedListener(this::serializeState);

        requestAppWidgetPicked = mainActivity.registerForActivityResult(new ActivityResultContracts.StartActivityForResult(), this::appWidgetPicked);
        requestAppWidgetBound = mainActivity.registerForActivityResult(new ActivityResultContracts.StartActivityForResult(), this::appWidgetBound);

        configureWidgetGrid();
        restoreWidgets();
    }

    /** Forward gestures performed on empty areas of the widget scroll area. */
    void setEmptyAreaTouchListener(View.OnTouchListener listener) {
        widgetScroll.setEmptyAreaTouchListener(listener);
    }

    private int getIntPreference(@NonNull String key, int defaultValue, int minValue, int maxValue) {
        Object value = prefs.getAll().get(key);
        int result = defaultValue;
        if (value instanceof Number) {
            result = ((Number) value).intValue();
        } else if (value != null) {
            try {
                result = Integer.parseInt(value.toString());
            } catch (NumberFormatException ignored) {
                // Use the default for malformed imported values.
            }
        }
        return Math.max(minValue, Math.min(maxValue, result));
    }

    private int getWidgetColumns() {
        return WidgetUtils.clampColumns(getIntPreference(
                PREF_WIDGET_COLUMNS, WidgetUtils.DEFAULT_WIDGET_COLUMNS,
                WidgetUtils.MIN_WIDGET_COLUMNS, WidgetUtils.MAX_WIDGET_COLUMNS));
    }

    private int getWidgetCellHeightPx() {
        return DrawableUtils.dpToPx(mainActivity, getIntPreference(PREF_WIDGET_CELL_HEIGHT, 50, 30, 120));
    }

    /** Effective spacing between widget cells in pixels. */
    private int getWidgetSpacingPx() {
        return DrawableUtils.dpToPx(mainActivity, getIntPreference(PREF_WIDGET_SPACING, 0, 0, 300));
    }

    private boolean configureWidgetGrid() {
        if (widgetArea == null) {
            return false;
        }
        return widgetArea.setGridConfiguration(getWidgetColumns(), getWidgetCellHeightPx(), getWidgetSpacingPx());
    }

    private void onAppWidgetRemoved() {
        if (restoring || !prefs.getBoolean("history-hide", false)) {
            // In non-minimal mode the widget area is intentionally empty;
            // never overwrite the saved layout with that empty state.
            return;
        }
        restoreWidgets();
        if (restoreSafeToSerialize) {
            serializeState();
        }
    }

    public void onActivityResult(int requestCode, int resultCode, @Nullable Intent data) {
        if (requestCode == REQUEST_APPWIDGET_CONFIGURED) {
            if (resultCode == Activity.RESULT_CANCELED) {
                removePendingWidget();
            } else {
                pendingAppWidgetId = AppWidgetManager.INVALID_APPWIDGET_ID;
            }
        }
    }

    private void appWidgetPicked(ActivityResult result) {
        Intent data = result.getData();
        if (result.getResultCode() != Activity.RESULT_OK || data == null) {
            return;
        }
        ComponentName provider = data.getParcelableExtra(AppWidgetManager.EXTRA_APPWIDGET_PROVIDER);
        UserHandle profile = data.getParcelableExtra(AppWidgetManager.EXTRA_APPWIDGET_PROVIDER_PROFILE);
        try {
            // Allocate the id only once a widget is picked: an id without a
            // provider breaks accessibility services on Android 10.
            pendingAppWidgetId = mAppWidgetHost.allocateAppWidgetId();
            data.putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, pendingAppWidgetId);
            if (mAppWidgetManager.bindAppWidgetIdIfAllowed(pendingAppWidgetId, profile, provider, null)) {
                addAppWidget(data);
            } else {
                Log.w(TAG, "Widget bind not allowed");
                requestBindWidget(data);
            }
        } catch (RuntimeException e) {
            Log.w(TAG, "Unable to pick widget", e);
            removePendingWidget();
        }
    }

    private void appWidgetBound(ActivityResult result) {
        Intent data = result.getData();
        if (result.getResultCode() == Activity.RESULT_OK && data != null) {
            try {
                addAppWidget(data);
            } catch (RuntimeException e) {
                Log.w(TAG, "Unable to bind widget", e);
                removePendingWidget();
            }
        } else {
            removePendingWidget();
        }
    }

    /** Delete the widget currently being added, and its view if it was displayed. */
    private void removePendingWidget() {
        if (pendingAppWidgetId == AppWidgetManager.INVALID_APPWIDGET_ID) {
            return;
        }
        if (widgetArea != null) {
            for (int i = widgetArea.getChildCount() - 1; i >= 0; i--) {
                View child = widgetArea.getChildAt(i);
                if (child instanceof AppWidgetHostView
                        && ((AppWidgetHostView) child).getAppWidgetId() == pendingAppWidgetId) {
                    widgetArea.removeViewAt(i);
                    break;
                }
            }
        }
        try {
            mAppWidgetHost.deleteAppWidgetId(pendingAppWidgetId);
        } catch (RuntimeException e) {
            Log.w(TAG, "Unable to delete pending widget", e);
        }
        pendingAppWidgetId = AppWidgetManager.INVALID_APPWIDGET_ID;
        serializeState();
    }

    boolean onOptionsItemSelected(MenuItem item) {
        if (item.getItemId() == R.id.add_widget) {
            requestAppWidgetPicked.launch(new Intent(mainActivity, PickAppWidgetActivity.class));
            return true;
        }
        return false;
    }

    void onCreateContextMenu(ContextMenu menu) {
        MenuItem addWidget = menu.findItem(R.id.add_widget);
        if (addWidget != null && !prefs.getBoolean("history-hide", false)) {
            addWidget.setVisible(false);
        }
    }

    void onDataSetChanged() {
        if (widgetArea != null && widgetArea.getChildCount() > 0 && mainActivity.adapter.isEmpty()) {
            // A widget must remain touchable when the result list is empty.
            mainActivity.emptyListView.setVisibility(View.GONE);
        }
    }

    /** Persist grid coordinates rather than pixel heights. */
    private void serializeState() {
        if (widgetArea == null || restoring) {
            return;
        }
        List<WidgetState> states = new ArrayList<>(widgetArea.getChildCount());
        for (int i = 0; i < widgetArea.getChildCount(); i++) {
            View child = widgetArea.getChildAt(i);
            if (child instanceof AppWidgetHostView && child.getLayoutParams() instanceof WidgetGridLayout.LayoutParams) {
                AppWidgetHostView view = (AppWidgetHostView) child;
                states.add(widgetArea.getWidgetState(view, view.getAppWidgetId()));
            }
        }
        prefs.edit().putString(WIDGET_PREF_KEY, WidgetUtils.serializeWidgetStates(states)).apply();
    }

    /** Display all widgets based on saved state, migrating the legacy format when needed. */
    private void restoreWidgets() {
        if (widgetArea == null || mAppWidgetHost == null) {
            restoreSafeToSerialize = false;
            return;
        }
        restoring = true;
        restoreSafeToSerialize = false;
        boolean migrate = false;
        boolean restoreCompleted = false;
        boolean allWidgetsRestored = true;
        try {
            mAppWidgetHost.stopListening();
            widgetArea.cancelEdit();
            widgetArea.removeAllViews();

            if (!prefs.getBoolean("history-hide", false)) {
                return;
            }

            // Remove the empty list view when using widgets; it would block touches.
            mainActivity.emptyListView.setVisibility(View.GONE);
            Object configured = prefs.getAll().get(WIDGET_PREF_KEY);
            String widgetsConfString = configured == null ? "" : configured.toString();
            migrate = !widgetsConfString.trim().startsWith("v2;") && !widgetsConfString.trim().isEmpty();
            List<WidgetState> states = WidgetUtils.parseWidgetStates(widgetsConfString, getWidgetColumns());
            Set<Integer> idsUsed = new HashSet<>();
            for (WidgetState state : states) {
                // Keep the id even if its provider is temporarily unavailable;
                // this avoids deleting a valid host id during a package reload.
                idsUsed.add(state.id);
                try {
                    if (addWidget(state) == null) {
                        allWidgetsRestored = false;
                    }
                } catch (RuntimeException e) {
                    // Isolate provider failures so one widget cannot prevent
                    // the remaining widgets from being restored.
                    allWidgetsRestored = false;
                    Log.w(TAG, "Unable to restore widget " + state.id, e);
                }
            }

            // Kill zombie widgets left by removed providers or old layouts.
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                int[] hostWidgetIds = mAppWidgetHost.getAppWidgetIds();
                for (int hostWidgetId : hostWidgetIds) {
                    if (!idsUsed.contains(hostWidgetId)) {
                        try {
                            mAppWidgetHost.deleteAppWidgetId(hostWidgetId);
                        } catch (RuntimeException e) {
                            Log.w(TAG, "Unable to delete stale widget " + hostWidgetId, e);
                        }
                    }
                }
            }

            mAppWidgetHost.startListening();
            listeningInstance = new WeakReference<>(this);
            restoreCompleted = true;
            restoreSafeToSerialize = allWidgetsRestored;
        } catch (RuntimeException e) {
            // A broken third-party widget must not prevent the launcher opening.
            Log.w(TAG, "Unable to restore widgets", e);
        } finally {
            restoring = false;
        }
        if (migrate && restoreCompleted && allWidgetsRestored && prefs.getBoolean("history-hide", false)) {
            serializeState();
        }
    }

    /** Retrieve a view for a saved widget state and attach its context menu. */
    @Nullable
    private AppWidgetHostView addWidget(@NonNull WidgetState state) {
        AppWidgetProviderInfo appWidgetInfo;
        try {
            appWidgetInfo = mAppWidgetManager.getAppWidgetInfo(state.id);
        } catch (RuntimeException e) {
            Log.w(TAG, "Unable to inspect widget " + state.id, e);
            return null;
        }
        if (appWidgetInfo == null) {
            Log.w(TAG, "Unable to retrieve widget by id " + state.id);
            return null;
        }

        try {
            AppWidgetHostView hostView = mAppWidgetHost.createView(mainActivity.getApplicationContext(), state.id, appWidgetInfo);
            hostView.setMinimumWidth(getMinWidth(appWidgetInfo));
            hostView.setMinimumHeight(getMinHeightForResize(appWidgetInfo));
            hostView.setLongClickable(true);
            hostView.setOnLongClickListener(v -> {
                showWidgetPopup((AppWidgetHostView) v);
                return true;
            });
            widgetArea.addWidget(hostView, state);
            return hostView;
        } catch (RuntimeException e) {
            // Some providers throw while being updated or uninstalled.
            Log.w(TAG, "Unable to create widget " + state.id, e);
            return null;
        }
    }

    private void showWidgetPopup(@NonNull AppWidgetHostView widget) {
        AppWidgetProviderInfo info;
        try {
            info = mAppWidgetManager.getAppWidgetInfo(widget.getAppWidgetId());
        } catch (RuntimeException e) {
            Log.w(TAG, "Unable to inspect widget menu", e);
            return;
        }
        if (info == null || widget.getParent() == null) {
            return;
        }
        ArrayAdapter<ListPopup.Item> popupMenuAdapter = new ArrayAdapter<>(mainActivity, R.layout.popup_list_item);
        buildPopupMenu(mainActivity, popupMenuAdapter, info, widget);
        ListPopup popupMenu = new ListPopup(mainActivity);
        popupMenu.setAdapter(popupMenuAdapter);
        popupMenu.setOnItemClickListener((adapter, view, position) -> {
            @StringRes int stringId = ((ListPopup.Item) adapter.getItem(position)).stringId;
            popupMenuClickHandler(stringId, widget);
        });
        mainActivity.registerPopup(popupMenu);
        popupMenu.show(widget);
    }

    private void buildPopupMenu(Context context, ArrayAdapter<ListPopup.Item> adapter,
                                AppWidgetProviderInfo info, AppWidgetHostView widget) {
        if (!(widget.getLayoutParams() instanceof WidgetGridLayout.LayoutParams)) {
            return;
        }
        WidgetGridLayout.LayoutParams params = (WidgetGridLayout.LayoutParams) widget.getLayoutParams();
        if (isReconfigurable(info)) {
            adapter.add(new ListPopup.Item(context, R.string.menu_widget_settings));
        }
        adapter.add(new ListPopup.Item(context, R.string.menu_widget_move));
        adapter.add(new ListPopup.Item(context, R.string.menu_widget_resize));

        int rowSpan = params.rowSpan;
        if (canGrowTo(rowSpan + 1, info)) {
            adapter.add(new ListPopup.Item(context, R.string.menu_size_up));
        }
        if (canShrinkTo(rowSpan - 1, info)) {
            adapter.add(new ListPopup.Item(context, R.string.menu_size_down));
        }
        if (params.row > 0) {
            adapter.add(new ListPopup.Item(context, R.string.menu_widget_move_up));
        }
        if (params.row + params.rowSpan < WidgetUtils.MAX_WIDGET_ROWS) {
            adapter.add(new ListPopup.Item(context, R.string.menu_widget_move_down));
        }
        adapter.add(new ListPopup.Item(context, R.string.menu_widget_remove));
    }

    private void popupMenuClickHandler(@StringRes int stringId, AppWidgetHostView widget) {
        ViewGroup parent = (ViewGroup) widget.getParent();
        if (parent == null || !(widget.getLayoutParams() instanceof WidgetGridLayout.LayoutParams)) {
            // The widget was detached between long-press and menu-item click.
            return;
        }
        WidgetGridLayout.LayoutParams params = (WidgetGridLayout.LayoutParams) widget.getLayoutParams();
        if (stringId == R.string.menu_widget_settings) {
            reConfigureAppWidget(widget.getAppWidgetId());
        } else if (stringId == R.string.menu_widget_move) {
            if (widgetArea.startMove(widget)) {
                Toast.makeText(mainActivity, R.string.widget_move_hint, Toast.LENGTH_SHORT).show();
            }
        } else if (stringId == R.string.menu_widget_resize) {
            if (widgetArea.startResize(widget)) {
                Toast.makeText(mainActivity, R.string.widget_resize_hint, Toast.LENGTH_SHORT).show();
            }
        } else if (stringId == R.string.menu_widget_remove) {
            int id = widget.getAppWidgetId();
            widgetArea.removeView(widget);
            try {
                mAppWidgetHost.deleteAppWidgetId(id);
            } catch (RuntimeException e) {
                Log.w(TAG, "Unable to delete widget " + id, e);
            }
            serializeState();
        } else if (stringId == R.string.menu_size_up || stringId == R.string.menu_size_down) {
            int newRowSpan = params.rowSpan + (stringId == R.string.menu_size_up ? 1 : -1);
            if (widgetArea.resizeWidget(widget, params.columnSpan, newRowSpan)) {
                serializeState();
            }
        } else if (stringId == R.string.menu_widget_move_up || stringId == R.string.menu_widget_move_down) {
            int newRow = params.row + (stringId == R.string.menu_widget_move_up ? -1 : 1);
            if (widgetArea.moveWidget(widget, params.column, newRow)) {
                serializeState();
            }
        }
    }

    /** Scroll the given widget into view, centered vertically. */
    private void scrollIntoView(View view) {
        if (view == null || widgetScroll == null) {
            return;
        }
        if (view.getHeight() > 0 && view.isAttachedToWindow()) {
            widgetScroll.smoothScrollTo(0, view.getBottom() - (widgetScroll.getHeight() - view.getHeight()) / 2);
            return;
        }
        // A layout listener guarantees that the child has been measured before
        // computing the scroll target; getBottom() is stale before layout.
        view.addOnLayoutChangeListener(new View.OnLayoutChangeListener() {
            @Override
            public void onLayoutChange(View v, int left, int top, int right, int bottom,
                                       int oldLeft, int oldTop, int oldRight, int oldBottom) {
                v.removeOnLayoutChangeListener(this);
                widgetScroll.smoothScrollTo(0, v.getBottom() - (widgetScroll.getHeight() - v.getHeight()) / 2);
            }
        });
    }

    private void requestBindWidget(@NonNull Intent data) {
        final int appWidgetId = data.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID);
        final ComponentName provider = data.getParcelableExtra(AppWidgetManager.EXTRA_APPWIDGET_PROVIDER);
        final UserHandle profile = data.getParcelableExtra(AppWidgetManager.EXTRA_APPWIDGET_PROVIDER_PROFILE);
        if (appWidgetId == AppWidgetManager.INVALID_APPWIDGET_ID || provider == null) {
            removePendingWidget();
            return;
        }

        new Handler(Looper.getMainLooper()).postDelayed(() -> {
            if (mainActivity.isFinishing() || mainActivity.isDestroyed()) {
                removePendingWidget();
                return;
            }
            Log.d(TAG, "asking for permission");
            Intent intent = new Intent(AppWidgetManager.ACTION_APPWIDGET_BIND);
            intent.putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, appWidgetId);
            intent.putExtra(AppWidgetManager.EXTRA_APPWIDGET_PROVIDER, provider);
            intent.putExtra(AppWidgetManager.EXTRA_APPWIDGET_PROVIDER_PROFILE, profile);
            requestAppWidgetBound.launch(intent);
        }, 500);
    }

    /** Add a newly picked widget and persist it before showing its configuration. */
    private void addAppWidget(Intent data) {
        int appWidgetId = data.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID);
        AppWidgetProviderInfo appWidgetInfo = mAppWidgetManager.getAppWidgetInfo(appWidgetId);
        if (appWidgetInfo == null) {
            Log.w(TAG, "Add widget not possible");
            removePendingWidget();
            return;
        }

        int rowSpan = Math.max(INITIAL_WIDGET_LINE_SIZE, getLineSize(getMinHeight(appWidgetInfo)));
        int columnSpan = getInitialColumnSpan(appWidgetInfo);
        AppWidgetHostView view = addWidget(new WidgetState(appWidgetId, 0, 0, columnSpan, rowSpan));
        if (view == null) {
            removePendingWidget();
            return;
        }
        serializeState();
        scrollIntoView(view);

        if (!isConfigurationOptional(appWidgetInfo)) {
            configureAppWidget(appWidgetId, appWidgetInfo, REQUEST_APPWIDGET_CONFIGURED);
        } else {
            pendingAppWidgetId = AppWidgetManager.INVALID_APPWIDGET_ID;
        }
    }

    private int getInitialColumnSpan(AppWidgetProviderInfo info) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && info.targetCellWidth > 0) {
            return Math.max(1, Math.min(getWidgetColumns(), info.targetCellWidth));
        }
        if (info.minWidth <= 0) {
            return getWidgetColumns();
        }
        int availableWidth = widgetArea.getWidth();
        if (availableWidth <= 0) {
            availableWidth = mainActivity.getResources().getDisplayMetrics().widthPixels - DrawableUtils.dpToPx(mainActivity, 20);
        }
        availableWidth -= widgetArea.getPaddingLeft() + widgetArea.getPaddingRight();
        int cellWidth = Math.max(1, (availableWidth - getWidgetSpacingPx() * (getWidgetColumns() - 1)) / getWidgetColumns());
        return Math.max(1, Math.min(getWidgetColumns(), (int) Math.ceil(info.minWidth / (float) cellWidth)));
    }

    private void reConfigureAppWidget(int appWidgetId) {
        try {
            AppWidgetProviderInfo appWidgetInfo = mAppWidgetManager.getAppWidgetInfo(appWidgetId);
            if (appWidgetInfo != null) {
                configureAppWidget(appWidgetId, appWidgetInfo, REQUEST_APPWIDGET_RECONFIGURED);
            }
        } catch (RuntimeException e) {
            Log.w(TAG, "Unable to reconfigure widget " + appWidgetId, e);
        }
    }

    private void configureAppWidget(int appWidgetId, AppWidgetProviderInfo appWidgetInfo, int requestCode) {
        if (appWidgetInfo.configure == null) {
            if (requestCode == REQUEST_APPWIDGET_CONFIGURED) {
                pendingAppWidgetId = AppWidgetManager.INVALID_APPWIDGET_ID;
            }
            return;
        }
        try {
            Bundle options = null;
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                // The configure activity is started through a system PendingIntent.
                options = ActivityOptions.makeBasic()
                        .setPendingIntentBackgroundActivityStartMode(ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED)
                        .toBundle();
            }
            mAppWidgetHost.startAppWidgetConfigureActivityForResult(mainActivity, appWidgetId, 0, requestCode, options);
        } catch (RuntimeException e) {
            Log.w(TAG, "Unable to configure widget " + appWidgetId, e);
            if (requestCode == REQUEST_APPWIDGET_CONFIGURED) {
                removePendingWidget();
            }
        }
    }

    /** A widget's configuration is optional only when it can be reconfigured later. */
    private boolean isConfigurationOptional(@NonNull AppWidgetProviderInfo appWidgetInfo) {
        return isReconfigurable(appWidgetInfo) && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
                && (appWidgetInfo.widgetFeatures & WIDGET_FEATURE_CONFIGURATION_OPTIONAL) != 0;
    }

    private boolean isReconfigurable(@NonNull AppWidgetProviderInfo appWidgetInfo) {
        if (appWidgetInfo.configure != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            return (appWidgetInfo.widgetFeatures & WIDGET_FEATURE_RECONFIGURABLE) != 0;
        }
        return false;
    }

    private int getLineSize(int height) {
        return WidgetUtils.getLineSize(height, getLineHeight());
    }

    private float getLineHeight() {
        return widgetArea == null ? DrawableUtils.dpToPx(mainActivity, 50) : widgetArea.getCellHeightPx();
    }

    private int getMinHeight(AppWidgetProviderInfo appWidgetInfo) {
        int targetCellHeight = 0;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            targetCellHeight = appWidgetInfo.targetCellHeight;
        }
        return WidgetUtils.getMinHeight(appWidgetInfo.minHeight, targetCellHeight, getLineHeight());
    }

    private int getMinWidth(AppWidgetProviderInfo appWidgetInfo) {
        if (appWidgetInfo.minResizeWidth > 0) {
            return appWidgetInfo.minWidth > 0
                    ? Math.min(appWidgetInfo.minWidth, appWidgetInfo.minResizeWidth)
                    : appWidgetInfo.minResizeWidth;
        }
        return appWidgetInfo.minWidth;
    }

    private int getMinHeightForResize(AppWidgetProviderInfo appWidgetInfo) {
        int minHeight = getMinHeight(appWidgetInfo);
        if (appWidgetInfo.minResizeHeight > 0) {
            return minHeight > 0 ? Math.min(minHeight, appWidgetInfo.minResizeHeight) : appWidgetInfo.minResizeHeight;
        }
        return minHeight;
    }

    private boolean canShrinkTo(int rowSpan, AppWidgetProviderInfo appWidgetInfo) {
        return rowSpan > 0 && appWidgetInfo != null
                && rowSpan * getLineHeight() >= getMinHeightForResize(appWidgetInfo);
    }

    private boolean canGrowTo(int rowSpan, AppWidgetProviderInfo appWidgetInfo) {
        if (appWidgetInfo == null) {
            return false;
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            return appWidgetInfo.maxResizeHeight < appWidgetInfo.minHeight
                    || rowSpan <= getLineSize(appWidgetInfo.maxResizeHeight);
        }
        return true;
    }

    void onResume() {
        // Apply grid preference changes without recreating widget host views.
        if (configureWidgetGrid() && widgetArea.getChildCount() > 0) {
            serializeState();
        }
    }

    void onPause() {
        if (widgetArea != null) {
            widgetArea.cancelEdit();
        }
    }

    boolean isEditing() {
        return widgetArea != null && widgetArea.isEditing();
    }

    boolean onBackPressed() {
        if (isEditing()) {
            widgetArea.cancelEdit();
            return true;
        }
        return false;
    }

    public void onDestroy() {
        if (widgetArea != null) {
            widgetArea.cancelEdit();
        }
        if (mAppWidgetHost != null && listeningInstance.get() == this) {
            listeningInstance.clear();
            mAppWidgetHost.stopListening();
        }
    }

    public void onConfigurationChanged(Configuration newConfig) {
        // Re-flow on every API level, not only Android Q: cell width depends on
        // the new window size and saved grid coordinates must be normalized.
        restoreWidgets();
    }
}
