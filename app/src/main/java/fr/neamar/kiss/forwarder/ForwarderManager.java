package fr.neamar.kiss.forwarder;

import android.content.Intent;
import android.content.res.Configuration;
import android.view.ContextMenu;
import android.view.MenuItem;
import android.view.MotionEvent;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import fr.neamar.kiss.MainActivity;

/** Coordinates the retained launcher behaviors. */
public class ForwarderManager extends Forwarder {
    private final InterfaceTweaks interfaceTweaks;
    private final ExperienceTweaks experienceTweaks;
    private final Favorites favoritesForwarder;
    private final OreoShortcuts shortcutsForwarder;
    private final TagsMenu tagsMenu;

    public ForwarderManager(MainActivity mainActivity) {
        super(mainActivity);
        this.interfaceTweaks = new InterfaceTweaks(mainActivity);
        this.experienceTweaks = new ExperienceTweaks(mainActivity);
        this.favoritesForwarder = new Favorites(mainActivity);
        this.shortcutsForwarder = new OreoShortcuts(mainActivity);
        this.tagsMenu = new TagsMenu(mainActivity);
    }

    public void onCreate() {
        favoritesForwarder.onCreate();
        interfaceTweaks.onCreate();
        experienceTweaks.onCreate();
        shortcutsForwarder.onCreate();
        tagsMenu.onCreate();
    }

    public void onStart() {
    }

    public void onResume() {
        interfaceTweaks.onResume();
        experienceTweaks.onResume();
        tagsMenu.onResume();
    }

    public void onPause() {
        experienceTweaks.onPause();
    }

    public void onStop() {
    }

    public void onDestroy() {
    }

    public boolean onBackPressed() {
        return false;
    }

    public void performGesture(String source) {
        experienceTweaks.performGesture(source);
    }

    public void onActivityResult(int requestCode, int resultCode, @Nullable Intent data) {
    }

    public boolean onOptionsItemSelected(MenuItem item) {
        return false;
    }

    public void onCreateContextMenu(ContextMenu menu) {
    }

    public boolean onTouch(View view, MotionEvent event) {
        experienceTweaks.onTouch(event);
        return false;
    }

    public void onDataSetChanged() {
    }

    public void updateSearchRecords(String query) {
        experienceTweaks.updateSearchRecords(query);
    }

    public void onFavoriteChange() {
        favoritesForwarder.onFavoriteChange();
        experienceTweaks.onFavoriteChange();
    }

    public void onDisplayKissBar(boolean display) {
        experienceTweaks.onDisplayKissBar(display);
    }

    public boolean onMenuButtonClicked(View menuButton) {
        return tagsMenu.onMenuButtonClicked(menuButton);
    }

    public void onConfigurationChanged(@NonNull Configuration newConfig) {
        interfaceTweaks.onConfigurationChanged(newConfig);
        favoritesForwarder.onConfigurationChanged(newConfig);
    }
}
