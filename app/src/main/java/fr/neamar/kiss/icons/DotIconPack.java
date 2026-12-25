package fr.neamar.kiss.icons;

import android.content.ComponentName;
import android.content.Context;
import android.graphics.Color;
import android.graphics.drawable.Drawable;

import androidx.annotation.ColorInt;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.Map;
import java.util.Set;

import fr.neamar.kiss.utils.DrawableUtils;
import fr.neamar.kiss.utils.IconShape;
import fr.neamar.kiss.utils.UserHandle;

/**
 * Built-in, lightweight dot pack. Original application artwork is retained inside
 * a circular, deterministically colored dot; no external icon-pack APK is needed.
 */
public final class DotIconPack implements IconPack {
    public static final String PACKAGE_NAME = "fr.neamar.kiss.dot";

    private static final int[] DOT_COLORS = {
            0xFF5C6BC0, 0xFF26A69A, 0xFFEF6C00, 0xFFC2185B,
            0xFF7E57C2, 0xFF00897B, 0xFFF9A825, 0xFF1E88E5
    };

    private final SystemIconPack systemPack;

    public DotIconPack(@NonNull Context context) {
        systemPack = new SystemIconPack(context);
    }

    @NonNull
    @Override
    public String getPackPackageName() {
        return PACKAGE_NAME;
    }

    @Nullable
    @Override
    public Drawable getComponentDrawable(@NonNull Context ctx, @NonNull ComponentName componentName,
                                         @NonNull UserHandle userHandle) {
        // Returning null makes IconsHandler use the system artwork and then apply
        // this pack's circular treatment in one place.
        return null;
    }

    @NonNull
    @Override
    public Drawable applyBackgroundAndMask(@NonNull Context ctx, @NonNull Drawable icon,
                                           boolean fitInside, @ColorInt int backgroundColor) {
        int color = backgroundColor;
        if (color == Color.TRANSPARENT) {
            color = DOT_COLORS[(icon.hashCode() & 0x7fffffff) % DOT_COLORS.length];
        }
        return DrawableUtils.applyIconMaskShape(ctx, icon, IconShape.SHAPE_CIRCLE, true, color);
    }

    @Override
    public void loadDrawables(@NonNull Context ctx) {
        systemPack.loadDrawables(ctx);
    }

    @Nullable
    @Override
    public Map<ComponentName, Set<DrawableInfo>> getDrawablesByComponent() {
        // Reuse the system picker so custom-icon selection still has useful entries.
        return systemPack.getDrawablesByComponent();
    }

    @Nullable
    @Override
    public Drawable getDrawable(@NonNull Context context, @NonNull DrawableInfo drawableInfo) {
        return systemPack.getDrawable(context, drawableInfo);
    }

    @Override
    public boolean hasDynamicIcon(@NonNull ComponentName componentName) {
        return systemPack.hasDynamicIcon(componentName);
    }

    @Override
    public boolean allowForCustomIcons() {
        return true;
    }

    @Override
    public boolean isSystemIconPack() {
        return false;
    }

    @Override
    public boolean isLoaded() {
        return true;
    }

    @Override
    public boolean hasMask() {
        return true;
    }
}
