package fr.neamar.kiss.forwarder;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.ActivityInfo;
import android.os.Build;
import android.provider.Settings;
import android.text.InputType;
import android.text.TextUtils;
import android.view.GestureDetector;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;
import android.widget.ImageView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;


import java.util.Locale;

import fr.neamar.kiss.KissApplication;
import fr.neamar.kiss.MainActivity;
import fr.neamar.kiss.R;
import fr.neamar.kiss.pojo.Pojo;
import fr.neamar.kiss.result.Result;
import fr.neamar.kiss.searcher.Searcher;
import fr.neamar.kiss.ui.KeyboardManager;
import fr.neamar.kiss.utils.Log;

// Deals with any settings in the "User Experience" setting sub-screen
public class ExperienceTweaks extends Forwarder {
    /**
     * InputType that behaves as if the consuming IME is a standard-obeying
     * soft-keyboard
     * <p>
     * *Auto Complete* means "we're handling auto-completion ourselves". Then
     * we ignore whatever the IME thinks we should display.
     */
    private final static int INPUT_TYPE_STANDARD = InputType.TYPE_CLASS_TEXT
            | InputType.TYPE_TEXT_FLAG_AUTO_COMPLETE
            | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS;
    /**
     * InputType that behaves as if the consuming IME is SwiftKey
     * <p>
     * *Visible Password* fields will break many non-Latin IMEs and may show
     * unexpected behaviour in numerous ways. (#454, #517)
     */
    private final static int INPUT_TYPE_WORKAROUND = InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD
            | InputType.TYPE_TEXT_FLAG_AUTO_CORRECT;
    private static final String TAG = ExperienceTweaks.class.getSimpleName();

    private View mainEmptyView;
    private final GestureDetector gd;
    private final KeyboardManager keyboardManager;

    ExperienceTweaks(final MainActivity mainActivity) {
        super(mainActivity);

        // Lock launcher into portrait mode
        // Do it here (before initializing the view in onCreate) to make the transition as smooth as possible
        setRequestedOrientation(mainActivity, prefs);

        gd = new GestureDetector(mainActivity, new GestureDetector.SimpleOnGestureListener() {
            @Override
            public boolean onSingleTapUp(@NonNull MotionEvent e) {
                if (prefs.getBoolean("history-onclick", false)) {
                    doAction("single-tap", "display-history");
                } else if (isMinimalisticModeEnabledForFavorites()) {
                    doAction("single-tap", "display-favorites");
                }
                return super.onSingleTapUp(e);
            }

            @Override
            public void onLongPress(@NonNull MotionEvent e) {
                doAction("gesture-long-press", prefs.getString("gesture-long-press", "display-apps"));

                super.onLongPress(e);
            }

        });

        keyboardManager = new KeyboardManager();
    }

    /** Run a gesture action from the activity-level, scroll-aware gesture recognizer. */
    public void performGesture(String source) {
        String defaultAction = "gesture-down".equals(source) ? "display-search" : "display-apps";
        doAction(source, prefs.getString(source, defaultAction));
    }

    private void doAction(String source, String action) {
        switch (action) {
            case "display-notifications":
                displayNotificationDrawer();
                break;
            case "display-quicksettings":
                displayQuickSettings();
                break;
            case "display-keyboard":
                mainActivity.showKeyboard();
                break;
            case "display-search":
                // A downward swipe always returns to search, including from the alphabet drawer.
                mainActivity.showSearch();
                mainActivity.showKeyboard();
                break;
            case "hide-keyboard":
                mainActivity.hideKeyboard();
                break;
            case "display-apps":
                if (mainActivity.isViewingSearchResults()) {
                    mainActivity.displayKissBar(true);
                }
                break;
            case "display-history":
                if (isMinimalisticModeEnabled()
                        && mainActivity.isViewingSearchResults()
                        && TextUtils.isEmpty(mainActivity.searchEditText.getText())
                        && (mainActivity.adapter == null || mainActivity.adapter.isEmpty())) {
                    mainActivity.showHistory();
                }
                if (isMinimalisticModeEnabledForFavorites()) {
                    mainActivity.setFavoritesBarVisible(true);
                }
                break;
            case "display-favorites":
                mainActivity.setFavoritesBarVisible(true);
                break;
            case "display-menu":
                mainActivity.openContextMenu(mainActivity.menuButton);
                break;
            case "go-to-homescreen":
                Intent home = new Intent(Intent.ACTION_MAIN);
                home.addCategory(Intent.CATEGORY_HOME);
                home.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                mainActivity.startActivity(home);
                break;
            case "launch-pojo": {
                String launchId = prefs.getString(source + "-launch-id", "");
                Pojo item = KissApplication.getApplication(mainActivity).getDataHandler().getItemById(launchId);
                if (item != null) {
                    Result<?> result = Result.fromPojo(mainActivity, item);
                    result.fastLaunch(mainActivity, mainEmptyView);
                }
                break;
            }
        }
    }

    void onCreate() {
        mainEmptyView = mainActivity.findViewById(R.id.main_empty);
    }

    void onResume() {
        keyboardManager.registerKeyboardListener(
                mainActivity.findViewById(android.R.id.content),
                shouldShowKeyboard(),
                mainActivity::onKeyboardVisibilityChanged);

        adjustInputType();

        // set matching softInputMode for main window of activity depending on settings
        // see https://developer.android.com/develop/ui/views/touch-and-input/keyboard-input/visibility#ShowOnStart
        if (shouldShowKeyboard()) {
            // Display keyboard by default for main window of activity
            mainActivity.getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE | WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
            // Display keyboard
            mainActivity.showKeyboard();
        } else {
            // Hide keyboard by default for main window of activity
            mainActivity.getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN | WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
            // Not used (thanks windowSoftInputMode)
            // unless coming back from KISS settings
            mainActivity.hideKeyboard();
        }

        if (isMinimalisticModeEnabled()) {
            mainEmptyView.setVisibility(View.GONE);

            mainActivity.list.setVerticalScrollBarEnabled(false);
            mainActivity.searchEditText.setHint("");
        }
        if (prefs.getBoolean("pref-hide-circle", false)) {
            ((ImageView) mainActivity.launcherButton).setImageBitmap(null);
            mainActivity.menuButton.setImageBitmap(null);
        }
    }

    void onTouch(MotionEvent event) {
        // Forward touch events to the gesture detector
        gd.onTouchEvent(event);
    }

    void onDisplayKissBar(boolean display) {
        setFavoritesBarVisible(mainActivity.searchEditText.getText());
    }

    private boolean isExternalFavoriteBarEnabled() {
        return prefs.getBoolean("enable-favorites-bar", true);
    }

    void updateSearchRecords(String query) {
        if (mainActivity.isViewingAllApps()) {
            mainActivity.search(Searcher.Type.APPLICATION, query, false);
        } else if (TextUtils.isEmpty(query)) {
            if (isMinimalisticModeEnabled()) {
                mainActivity.search(Searcher.Type.NULL, query, false);
                // By default, help text is displayed -- not in minimalistic mode.
                mainEmptyView.setVisibility(View.GONE);
            } else {
                mainActivity.showHistory();
            }
        }

        setFavoritesBarVisible(query);
    }

    private void setFavoritesBarVisible(CharSequence query) {
        if (isExternalFavoriteBarEnabled()) {
            mainActivity.setFavoritesBarVisible(!mainActivity.isViewingAllApps() && TextUtils.isEmpty(query) && !isMinimalisticModeEnabledForFavorites());
        } else {
            mainActivity.setFavoritesBarVisible(mainActivity.isViewingAllApps());
        }
    }

    // Ensure the keyboard uses the right input method
    private void adjustInputType() {
        int currentInputType = mainActivity.searchEditText.getInputType();
        int requiredInputType;

        if (isSuggestionsEnabled()) {
            requiredInputType = InputType.TYPE_CLASS_TEXT;
        } else {
            if (isNonCompliantKeyboard()) {
                requiredInputType = INPUT_TYPE_WORKAROUND;
            } else {
                requiredInputType = INPUT_TYPE_STANDARD;
            }
        }
        if (currentInputType != requiredInputType) {
            mainActivity.searchEditText.setInputType(requiredInputType);
        }
    }

    // Super hacky code to display notification drawer
    // Can (and will) break in any Android release.
    protected void displayNotificationDrawer() {
        try {
            @SuppressLint("WrongConstant")
            Object sbservice = mainActivity.getSystemService("statusbar");
            Class.forName("android.app.StatusBarManager")
                    .getMethod("expandNotificationsPanel")
                    .invoke(sbservice);
        } catch (Exception e) {
            Log.e(TAG, "Unable to display notification drawer", e);
        }
    }

    protected void displayQuickSettings() {
        try {
            @SuppressLint("WrongConstant")
            Object sbservice = mainActivity.getSystemService("statusbar");
            Class.forName("android.app.StatusBarManager")
                    .getMethod("expandSettingsPanel")
                    .invoke(sbservice);
        } catch (Exception e) {
            Log.e(TAG, "Unable to display quick settings", e);
        }
    }

    protected boolean isMinimalisticModeEnabled() {
        return prefs.getBoolean("history-hide", false);
    }

    protected boolean isMinimalisticModeEnabledForFavorites() {
        return isMinimalisticModeEnabled() && prefs.getBoolean("favorites-hide", false) && prefs.getBoolean("enable-favorites-bar", true);
    }

    /**
     * Should we force the keyboard not to display suggestions?
     * (swiftkey is broken, see <a href="https://github.com/Neamar/KISS/issues/44">https://github.com/Neamar/KISS/issues/44</a>)
     * (same for flesky: <a href="https://github.com/Neamar/KISS/issues/1263">https://github.com/Neamar/KISS/issues/1263</a>)
     */
    private boolean isNonCompliantKeyboard() {
        String currentKeyboard = Settings.Secure.getString(mainActivity.getContentResolver(), Settings.Secure.DEFAULT_INPUT_METHOD).toLowerCase(Locale.ROOT);
        return currentKeyboard.contains("swiftkey") || currentKeyboard.contains("flesky");
    }

    /**
     * Should the keyboard be displayed by default?
     */
    private boolean isKeyboardOnStartEnabled() {
        return prefs.getBoolean("display-keyboard", false);
    }

    /**
     * Should the keyboard be displayed?
     */
    protected boolean shouldShowKeyboard() {
        boolean isAssistant = "android.intent.action.ASSIST".equalsIgnoreCase(mainActivity.getIntent().getAction());
        return (isAssistant || isKeyboardOnStartEnabled());
    }

    /**
     * Should the keyboard autocomplete and suggest options
     */
    private boolean isSuggestionsEnabled() {
        return prefs.getBoolean("enable-suggestions-keyboard", false);
    }

    @SuppressLint("SourceLockedOrientationActivity")
    public static void setRequestedOrientation(Activity activity, SharedPreferences prefs) {
        if (prefs.getBoolean("force-portrait", true)) {
            activity.setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_USER_PORTRAIT);
        } else {
            activity.setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_USER);
        }
    }

    public void onPause() {
        keyboardManager.unregisterKeyboardListener();
    }

    public void onFavoriteChange() {
        setFavoritesBarVisible(mainActivity.searchEditText.getText());
    }
}
