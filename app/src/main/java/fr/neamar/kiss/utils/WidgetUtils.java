package fr.neamar.kiss.utils;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Pure helpers for widget sizing, placement and persistence.
 *
 * <p>The original KISS widget preference stored one full-width widget per line
 * (for example {@code 12-3;13-2}). The grid uses a versioned format so existing
 * installations keep their widgets without requiring a manual migration:</p>
 *
 * <pre>v2;12,0,0,4,3;13,0,3,2,2</pre>
 *
 * <p>Each entry contains id, column, row, column span and row span. This class
 * deliberately has no Android dependencies so the format and collision rules
 * can be tested on a normal JVM.</p>
 */
public final class WidgetUtils {
    public static final int WIDGET_CONFIG_VERSION = 2;
    public static final int DEFAULT_WIDGET_COLUMNS = 4;
    public static final int MIN_WIDGET_COLUMNS = 2;
    public static final int MAX_WIDGET_COLUMNS = 8;
    public static final int MAX_WIDGET_ROWS = 512;

    private static final String CONFIG_PREFIX = "v" + WIDGET_CONFIG_VERSION + ";";

    private WidgetUtils() {
    }

    /** A widget's position and size in grid cells. */
    public static final class WidgetState {
        public final int id;
        public final int column;
        public final int row;
        public final int columnSpan;
        public final int rowSpan;

        public WidgetState(int id, int column, int row, int columnSpan, int rowSpan) {
            this.id = id;
            this.column = column;
            this.row = row;
            this.columnSpan = columnSpan;
            this.rowSpan = rowSpan;
        }

        public WidgetState withPosition(int newColumn, int newRow) {
            return new WidgetState(id, newColumn, newRow, columnSpan, rowSpan);
        }

        public WidgetState withSize(int newColumnSpan, int newRowSpan) {
            return new WidgetState(id, column, row, newColumnSpan, newRowSpan);
        }
    }

    /**
     * Convert a pixel height into a number of layout lines, rounding up.
     *
     * @param heightPx     height in pixels
     * @param lineHeightPx height of a single line in pixels
     * @return number of lines, always at least 1
     */
    public static int getLineSize(int heightPx, float lineHeightPx) {
        if (lineHeightPx <= 0) {
            return 1;
        }
        return Math.max(1, (int) Math.ceil(Math.max(0, heightPx) / lineHeightPx));
    }

    /**
     * Effective minimum height of a widget, snapped to whole lines.
     *
     * @param minHeightPx          {@link android.appwidget.AppWidgetProviderInfo#minHeight}
     * @param targetCellHeightCells {@link android.appwidget.AppWidgetProviderInfo#targetCellHeight} (0 if unsupported)
     * @param lineHeightPx         height of a single line in pixels
     * @return minimum height in pixels
     */
    public static int getMinHeight(int minHeightPx, int targetCellHeightCells, float lineHeightPx) {
        if (targetCellHeightCells > 0) {
            return (int) (targetCellHeightCells * Math.max(1, lineHeightPx));
        } else if (minHeightPx <= 0) {
            return 0;
        } else {
            return (int) (getLineSize(minHeightPx, lineHeightPx) * Math.max(1, lineHeightPx));
        }
    }

    /** Clamp a column count to the range supported by the editor. */
    public static int clampColumns(int columns) {
        return Math.max(MIN_WIDGET_COLUMNS, Math.min(MAX_WIDGET_COLUMNS, columns));
    }

    /**
     * Return a state with all values constrained to the current grid.
     * Invalid values are repaired rather than allowed to reach Android views.
     */
    public static WidgetState normalizeWidgetState(WidgetState state, int columns) {
        int safeColumns = clampColumns(columns);
        int columnSpan = Math.max(1, Math.min(safeColumns, state.columnSpan));
        int column = Math.max(0, Math.min(safeColumns - columnSpan, state.column));
        int row = Math.max(0, Math.min(MAX_WIDGET_ROWS - 1, state.row));
        int rowSpan = Math.max(1, Math.min(MAX_WIDGET_ROWS - row, state.rowSpan));
        return new WidgetState(state.id, column, row, columnSpan, rowSpan);
    }

    /** Whether two rectangular widget areas overlap. Touching edges do not overlap. */
    public static boolean overlaps(WidgetState first, WidgetState second) {
        return (long) first.column < (long) second.column + second.columnSpan
                && (long) second.column < (long) first.column + first.columnSpan
                && (long) first.row < (long) second.row + second.rowSpan
                && (long) second.row < (long) first.row + first.rowSpan;
    }

    /** Whether a candidate overlaps any occupied widget. */
    public static boolean overlapsAny(WidgetState candidate, List<WidgetState> occupied) {
        for (WidgetState other : occupied) {
            if (overlaps(candidate, other)) {
                return true;
            }
        }
        return false;
    }

    /**
     * Find the nearest free position for a widget, searching downwards and then
     * across the row. The original position is returned when it is already free.
     */
    public static WidgetState findFreePosition(WidgetState desired, List<WidgetState> occupied, int columns) {
        WidgetState normalized = normalizeWidgetState(desired, columns);
        if (!overlapsAny(normalized, occupied)) {
            return normalized;
        }

        int safeColumns = clampColumns(columns);
        // First search at and below the requested position, then wrap around
        // to earlier rows. The second pass matters when preferences contain
        // large row numbers or widgets have been rearranged repeatedly.
        for (int pass = 0; pass < 2; pass++) {
            int startRow = pass == 0 ? normalized.row : 0;
            int endRow = pass == 0 ? MAX_WIDGET_ROWS : normalized.row;
            for (int row = startRow; row < endRow; row++) {
                for (int column = 0; column <= safeColumns - normalized.columnSpan; column++) {
                    WidgetState candidate = normalized.withPosition(column, row);
                    if (!overlapsAny(candidate, occupied)) {
                        return candidate;
                    }
                }
            }
        }

        // Only a completely full bounded grid reaches this fallback. Keep the
        // view valid and let the caller decide whether to reject the edit.
        return normalized;
    }

    /**
     * Parse both the current grid format and KISS's legacy line format.
     * Bad entries are skipped individually, so one corrupt value cannot prevent
     * all the remaining widgets from being restored.
     */
    public static List<WidgetState> parseWidgetStates(String config, int columns) {
        List<WidgetState> states = new ArrayList<>();
        if (config == null || config.trim().isEmpty()) {
            return states;
        }
        config = config.trim();

        int safeColumns = clampColumns(columns);
        boolean gridFormat = config.startsWith(CONFIG_PREFIX);
        String body = gridFormat ? config.substring(CONFIG_PREFIX.length()) : config;
        String[] entries = body.split(";", -1);
        Set<Integer> ids = new HashSet<>();
        int legacyRow = 0;

        for (String entry : entries) {
            if (entry == null || entry.trim().isEmpty()) {
                continue;
            }
            try {
                WidgetState state;
                if (gridFormat) {
                    String[] values = entry.split(",", -1);
                    if (values.length != 5) {
                        continue;
                    }
                    state = new WidgetState(
                            Integer.parseInt(values[0].trim()),
                            Integer.parseInt(values[1].trim()),
                            Integer.parseInt(values[2].trim()),
                            Integer.parseInt(values[3].trim()),
                            Integer.parseInt(values[4].trim()));
                } else {
                    String[] values = entry.split("-", -1);
                    if (values.length != 2) {
                        continue;
                    }
                    int id = Integer.parseInt(values[0].trim());
                    int rowSpan = Integer.parseInt(values[1].trim());
                    state = new WidgetState(id, 0, legacyRow, safeColumns, rowSpan);
                    legacyRow = Math.min(MAX_WIDGET_ROWS - 1, legacyRow + Math.max(1, rowSpan));
                }

                if (state.id <= 0 || !ids.add(state.id)) {
                    continue;
                }
                states.add(normalizeWidgetState(state, safeColumns));
            } catch (NumberFormatException | IndexOutOfBoundsException ignored) {
                // Ignore only this entry. Other widgets remain restorable.
            }
        }
        return states;
    }

    /** Serialize grid states in the versioned, backwards-compatible format. */
    public static String serializeWidgetStates(List<WidgetState> states) {
        if (states == null || states.isEmpty()) {
            return "";
        }
        StringBuilder builder = new StringBuilder(CONFIG_PREFIX);
        for (int i = 0; i < states.size(); i++) {
            WidgetState state = states.get(i);
            if (i > 0) {
                builder.append(';');
            }
            builder.append(state.id).append(',')
                    .append(state.column).append(',')
                    .append(state.row).append(',')
                    .append(state.columnSpan).append(',')
                    .append(state.rowSpan);
        }
        return builder.toString();
    }
}
