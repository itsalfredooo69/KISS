package fr.neamar.kiss.utils;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.equalTo;

import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.List;

import fr.neamar.kiss.utils.WidgetUtils.WidgetState;

/**
 * Unit tests for widget sizing helpers.
 *
 * Widgets are laid out in "lines" of a fixed pixel height
 * ({@code Widgets#getLineHeight()}); these tests verify the pure
 * line-arithmetic used to size newly added widgets.
 */
class WidgetUtilsTest {
    private static final float LINE_HEIGHT_PX = 150f; // 50dp @ 3x density

    @Test
    void zeroHeightSnapsToOneLine() {
        assertThat(WidgetUtils.getLineSize(0, LINE_HEIGHT_PX), equalTo(1));
    }

    @Test
    void partialLineRoundsUp() {
        assertThat(WidgetUtils.getLineSize(1, LINE_HEIGHT_PX), equalTo(1));
        assertThat(WidgetUtils.getLineSize(151, LINE_HEIGHT_PX), equalTo(2));
        assertThat(WidgetUtils.getLineSize(299, LINE_HEIGHT_PX), equalTo(2));
    }

    @Test
    void exactMultipleOfLineHeight() {
        assertThat(WidgetUtils.getLineSize(300, LINE_HEIGHT_PX), equalTo(2));
        assertThat(WidgetUtils.getLineSize(600, LINE_HEIGHT_PX), equalTo(4));
    }

    @Test
    void minHeightFromTargetCellHeight() {
        // API S+ widgets declare their preferred size in cells
        assertThat(WidgetUtils.getMinHeight(1000, 3, LINE_HEIGHT_PX), equalTo(450));
    }

    @Test
    void minHeightZeroStaysZero() {
        assertThat(WidgetUtils.getMinHeight(0, 0, LINE_HEIGHT_PX), equalTo(0));
    }

    @Test
    void minHeightSnapsToWholeLines() {
        // minHeight of 1.4 lines snaps to 2 lines
        assertThat(WidgetUtils.getMinHeight(210, 0, LINE_HEIGHT_PX), equalTo(300));
    }

    @Test
    void invalidLineHeightIsSafe() {
        assertThat(WidgetUtils.getLineSize(100, 0), equalTo(1));
        assertThat(WidgetUtils.getLineSize(100, -1), equalTo(1));
    }

    @Test
    void legacyLinesMigrateToFullWidthRows() {
        List<WidgetState> states = WidgetUtils.parseWidgetStates("7-2;8-1", 4);

        assertThat(states.size(), equalTo(2));
        assertThat(states.get(0).id, equalTo(7));
        assertThat(states.get(0).row, equalTo(0));
        assertThat(states.get(0).columnSpan, equalTo(4));
        assertThat(states.get(0).rowSpan, equalTo(2));
        assertThat(states.get(1).row, equalTo(2));
        assertThat(states.get(1).rowSpan, equalTo(1));
    }

    @Test
    void gridConfigurationRoundTrips() {
        List<WidgetState> original = Arrays.asList(
                new WidgetState(7, 1, 2, 2, 3),
                new WidgetState(8, 0, 5, 1, 1));
        List<WidgetState> restored = WidgetUtils.parseWidgetStates(
                WidgetUtils.serializeWidgetStates(original), 4);

        assertThat(restored.size(), equalTo(2));
        assertThat(restored.get(0).id, equalTo(7));
        assertThat(restored.get(0).column, equalTo(1));
        assertThat(restored.get(0).row, equalTo(2));
        assertThat(restored.get(0).columnSpan, equalTo(2));
        assertThat(restored.get(0).rowSpan, equalTo(3));
        assertThat(restored.get(1).row, equalTo(5));
    }

    @Test
    void malformedEntriesDoNotDiscardValidWidgets() {
        List<WidgetState> states = WidgetUtils.parseWidgetStates(
                "v2;not-a-widget;9,0,0,2,2;also-bad;10,0,2,1,1", 4);

        assertThat(states.size(), equalTo(2));
        assertThat(states.get(0).id, equalTo(9));
        assertThat(states.get(1).id, equalTo(10));
    }

    @Test
    void corruptGeometryIsClamped() {
        List<WidgetState> states = WidgetUtils.parseWidgetStates(
                "v2;11,99,-4,20,0", 4);

        assertThat(states.size(), equalTo(1));
        WidgetState state = states.get(0);
        assertThat(state.column, equalTo(0));
        assertThat(state.row, equalTo(0));
        assertThat(state.columnSpan, equalTo(4));
        assertThat(state.rowSpan, equalTo(1));
    }

    @Test
    void touchingEdgesDoNotOverlap() {
        WidgetState first = new WidgetState(1, 0, 0, 2, 2);
        WidgetState beside = new WidgetState(2, 2, 0, 2, 2);
        WidgetState below = new WidgetState(3, 0, 2, 2, 2);
        WidgetState inside = new WidgetState(4, 1, 1, 1, 1);

        assertThat(WidgetUtils.overlaps(first, beside), equalTo(false));
        assertThat(WidgetUtils.overlaps(first, below), equalTo(false));
        assertThat(WidgetUtils.overlaps(first, inside), equalTo(true));
    }

    @Test
    void freePositionAvoidsOccupiedCells() {
        WidgetState occupied = new WidgetState(1, 0, 0, 4, 1);
        WidgetState desired = new WidgetState(2, 0, 0, 2, 1);
        WidgetState placed = WidgetUtils.findFreePosition(desired, Arrays.asList(occupied), 4);

        assertThat(placed.row, equalTo(1));
        assertThat(WidgetUtils.overlaps(placed, occupied), equalTo(false));
    }
}
