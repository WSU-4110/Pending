package com.pending.ui;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import com.pending.model.PendingItem;
import java.util.Arrays;
import java.util.Calendar;
import java.util.Collections;
import java.util.Date;
import java.util.List;
import java.util.TimeZone;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;

public class ReneePendingTaskPresentationTest {
    private static final int FILTER_ALL = 0;
    private static final int FILTER_OPEN = 1;
    private static final int FILTER_COMPLETED = 2;
    private static final TimeZone UTC = TimeZone.getTimeZone("UTC");
    private static final Date THURSDAY = utcDateAtNoon(2026, Calendar.NOVEMBER, 19);

    private TimeZone originalTimeZone;

    @Before
    public void useUtcForDeviceLocalDates() {
        originalTimeZone = TimeZone.getDefault();
        TimeZone.setDefault(UTC);
    }

    @After
    public void restoreDeviceTimeZone() {
        TimeZone.setDefault(originalTimeZone);
    }

    private static Date utcDateAtNoon(int year, int calendarMonth, int dayOfMonth) {
        Calendar calendar = Calendar.getInstance(UTC);
        calendar.clear();
        calendar.set(year, calendarMonth, dayOfMonth, 12, 0);
        return calendar.getTime();
    }

    private PendingItem task(String title, String dueDate, Integer status) {
        PendingItem item = new PendingItem();
        item.setTitle(title);
        item.setExpectedResponseDate(dueDate);
        item.setStatus(status);
        return item;
    }

    private PendingItem deletedTask(String title) {
        PendingItem item = task(title, "2026-11-19", 1);
        item.setDeletedAt("2026-11-19T12:00:00Z");
        return item;
    }

    private PendingItem resolvedTask(String dueDate, String resolvedAt) {
        PendingItem item = task("Finished report", dueDate, 3);
        item.setResolvedAt(resolvedAt);
        return item;
    }

    @Test
    public void completedReturnsFalseForNullItem() {
        assertFalse(PendingTaskPresentation.completed(null));
    }

    @Test
    public void completedReturnsFalseForMissingOpenAndInvalidStatuses() {
        for (Integer status : Arrays.asList(null, 0, 1, 2, -1, 4)) {
            PendingItem item = task("Homework", null, status);
            assertFalse("Status " + status, PendingTaskPresentation.completed(item));
            item.setResolvedAt("2026-11-19T12:00:00Z");
            assertFalse("Status " + status + " with resolvedAt", PendingTaskPresentation.completed(item));
        }
    }

    @Test
    public void completedRecognizesStatusThreeWithOrWithoutResolutionTimestamp() {
        PendingItem item = task("Homework", null, 3);

        assertTrue(PendingTaskPresentation.completed(item));
        assertEquals("", PendingTaskPresentation.completionDate(item));

        item.setResolvedAt("2026-11-19T12:00:00Z");
        assertTrue(PendingTaskPresentation.completed(item));
        assertEquals("2026-11-19", PendingTaskPresentation.completionDate(item));
    }

    @Test
    public void activeReturnsTrueForMissingAndBlankDeletionTimestamps() {
        PendingItem item = task("Meeting", null, 1);
        for (String deletedAt : Arrays.asList(null, "", "   ", " \t\n ")) {
            item.setDeletedAt(deletedAt);
            assertTrue(PendingTaskPresentation.active(item));
        }
    }

    @Test
    public void activeReturnsFalseForSoftDeletedTaskAndNullItem() {
        assertFalse(PendingTaskPresentation.active(deletedTask("Removed meeting")));
        assertFalse(PendingTaskPresentation.active(null));
    }

    @Test
    public void dueReturnsDateFromIsoTimestamp() {
        assertEquals("2026-11-21", PendingTaskPresentation.due(
                task("Assignment", "2026-11-21T15:00:00Z", 1)));
    }

    @Test
    public void dueReturnsEmptyForMissingShortMalformedOrInvalidDates() {
        for (String dueDate : Arrays.asList(
                null, "", "     ", "2026-11", "11/21/2026", "2026-01- 1", "2026-02-30")) {
            assertEquals("Due date: " + dueDate, "",
                    PendingTaskPresentation.due(task("Assignment", dueDate, 1)));
        }
    }

    @Test
    public void dueLabelDistinguishesTodayTomorrowFutureAndOverdue() {
        assertEquals("Due today", PendingTaskPresentation.dueLabel(
                task("Today", "2026-11-19", 1), THURSDAY));
        assertEquals("Due tomorrow", PendingTaskPresentation.dueLabel(
                task("Tomorrow", "2026-11-20", 1), THURSDAY));
        assertEquals("Due 2026-11-21", PendingTaskPresentation.dueLabel(
                task("Future", "2026-11-21", 1), THURSDAY));
        assertEquals("Overdue · 2026-11-18", PendingTaskPresentation.dueLabel(
                task("Overdue", "2026-11-18", 1), THURSDAY));
    }

    @Test
    public void dueLabelReportsNoDueDateForMissingAndInvalidDates() {
        assertEquals("No due date", PendingTaskPresentation.dueLabel(
                task("Undated", null, 1), THURSDAY));
        assertEquals("No due date", PendingTaskPresentation.dueLabel(
                task("Invalid date", "2026-02-30", 1), THURSDAY));
    }

    @Test
    public void dueLabelDescribesOriginalDueDateForCompletedTask() {
        PendingItem item = resolvedTask("2026-11-18", "2026-11-19T12:00:00Z");

        // The task row displays a separate completion label.
        assertEquals("Overdue · 2026-11-18", PendingTaskPresentation.dueLabel(item, THURSDAY));
    }

    @Test
    public void filterMatchesWaitingOnIgnoringCaseAndSurroundingWhitespace() {
        PendingItem matching = task("Call supplier", "2026-11-20", 1);
        matching.setWaitingOn("Vendor");
        PendingItem other = task("Send invoice", "2026-11-19", 1);

        List<PendingItem> results = PendingTaskPresentation.filter(
                Arrays.asList(other, matching), "  vEnDoR  ", null, FILTER_ALL);

        assertEquals(1, results.size());
        assertSame(matching, results.get(0));
    }

    @Test
    public void filterOpenReturnsOnlyActiveOpenTasks() {
        PendingItem open = task("Call supplier", "2026-11-20", 1);
        PendingItem completed = task("Finished report", "2026-11-19", 3);

        List<PendingItem> results = PendingTaskPresentation.filter(
                Arrays.asList(deletedTask("Removed task"), completed, open), "", null, FILTER_OPEN);

        assertEquals(1, results.size());
        assertSame(open, results.get(0));
    }

    @Test
    public void filterCompletedReturnsOnlyActiveCompletedTasks() {
        PendingItem open = task("Call supplier", "2026-11-20", 1);
        PendingItem completed = task("Finished report", "2026-11-19", 3);
        PendingItem deleted = deletedTask("Removed report");
        deleted.setStatus(3);

        List<PendingItem> results = PendingTaskPresentation.filter(
                Arrays.asList(deleted, open, completed), "", null, FILTER_COMPLETED);

        assertEquals(1, results.size());
        assertSame(completed, results.get(0));
    }

    @Test
    public void filterByDueDateReturnsTheTaskDueThatDay() {
        PendingItem matching = task("Call supplier", "2026-11-20T15:00:00Z", 1);
        PendingItem other = task("Finished report", "2026-11-19", 3);

        List<PendingItem> results = PendingTaskPresentation.filter(
                Arrays.asList(other, matching), "", "2026-11-20", FILTER_ALL);

        assertEquals(1, results.size());
        assertSame(matching, results.get(0));
    }

    @Test
    public void filterAllWithoutDueDateIncludesActiveOpenAndCompletedTasks() {
        PendingItem open = task("Call supplier", "2026-11-20", 1);
        open.setDeletedAt("   ");
        PendingItem completed = task("Finished report", "2026-11-19", 3);

        List<PendingItem> results = PendingTaskPresentation.filter(
                Arrays.asList(deletedTask("Removed report"), open, null, completed),
                "", null, FILTER_ALL);

        assertEquals(2, results.size());
        assertSame(completed, results.get(0));
        assertSame(open, results.get(1));
    }

    @Test
    public void filterSortsUnspecifiedPriorityLastWithinTheSameDueDate() {
        PendingItem unspecified = task("Unspecified priority", "2026-11-20", 1);
        PendingItem low = task("Low priority", "2026-11-20", 1);
        low.setPriority(0);
        PendingItem high = task("High priority", "2026-11-20", 1);
        high.setPriority(2);

        List<PendingItem> results = PendingTaskPresentation.filter(
                Arrays.asList(unspecified, low, high), "", null, FILTER_ALL);

        assertEquals(3, results.size());
        assertSame(high, results.get(0));
        assertSame(low, results.get(1));
        assertSame(unspecified, results.get(2));
    }

    @Test
    public void filterReturnsEmptyForNullList() {
        assertTrue(PendingTaskPresentation.filter(null, "", null, FILTER_ALL).isEmpty());
    }

    @Test
    public void filterTreatsNullQueryAsUnrestricted() {
        PendingItem item = task("Call supplier", "2026-11-20", 1);

        List<PendingItem> results = PendingTaskPresentation.filter(
                Collections.singletonList(item), null, null, FILTER_ALL);

        assertEquals(1, results.size());
        assertSame(item, results.get(0));
    }

    @Test
    public void filterTreatsWhitespaceQueryAsUnrestricted() {
        PendingItem item = task("Call supplier", "2026-11-20", 1);

        List<PendingItem> results = PendingTaskPresentation.filter(
                Collections.singletonList(item), " \t\n ", null, FILTER_ALL);

        assertEquals(1, results.size());
        assertSame(item, results.get(0));
    }

    @Test
    public void filterReturnsEmptyWhenTheQueryMatchesNothing() {
        PendingItem item = task("Call supplier", "2026-11-20", 1);

        assertTrue(PendingTaskPresentation.filter(
                Collections.singletonList(item), "unmatched", null, FILTER_ALL).isEmpty());
    }

    @Test
    public void weeklyCountsActiveTasksByResolutionOrDueDate() {
        PendingItem resolved = resolvedTask("2026-11-01", "2026-11-18T17:30:00Z");
        PendingItem open = task("Upcoming", "2026-11-20", 1);
        PendingItem old = task("Old task", "2026-11-10", 1);

        assertArrayEquals(new int[]{1, 2}, PendingTaskPresentation.weekly(
                Arrays.asList(resolved, open, old, deletedTask("Removed"), null), THURSDAY));
    }

    @Test
    public void weeklyReturnsZeroCountsForNullList() {
        assertArrayEquals(new int[]{0, 0}, PendingTaskPresentation.weekly(null, THURSDAY));
    }

    @Test
    public void weeklyReturnsZeroCountsForEmptyList() {
        assertArrayEquals(new int[]{0, 0},
                PendingTaskPresentation.weekly(Collections.emptyList(), THURSDAY));
    }

    @Test
    public void weeklyIgnoresEarlierResolutionsEvenWhenDueThisWeek() {
        PendingItem resolved = resolvedTask("2026-11-19", "2026-11-15T23:59:59Z");

        assertArrayEquals(new int[]{0, 0},
                PendingTaskPresentation.weekly(Collections.singletonList(resolved), THURSDAY));
    }

    @Test
    public void weeklyIgnoresCompletionsWithMissingResolutionDateEvenWhenDueThisWeek() {
        PendingItem resolved = resolvedTask("2026-11-19", null);

        assertArrayEquals(new int[]{0, 0},
                PendingTaskPresentation.weekly(Collections.singletonList(resolved), THURSDAY));
    }

    @Test
    public void weeklyIncludesMondayAtTheStartOfTheWeek() {
        PendingItem resolved = resolvedTask(null, "2026-11-16T00:00:00Z");
        PendingItem open = task("Due Monday", "2026-11-16", 1);

        assertArrayEquals(new int[]{1, 2},
                PendingTaskPresentation.weekly(Arrays.asList(resolved, open), THURSDAY));
    }

    @Test
    public void weeklyIncludesSundayAtTheEndOfTheWeek() {
        PendingItem resolved = resolvedTask(null, "2026-11-22T23:59:59Z");
        PendingItem open = task("Due Sunday", "2026-11-22", 1);

        assertArrayEquals(new int[]{1, 2},
                PendingTaskPresentation.weekly(Arrays.asList(resolved, open), THURSDAY));
    }

    @Test
    public void weeklyExcludesTheStartOfNextWeek() {
        PendingItem resolved = resolvedTask(null, "2026-11-23T00:00:00Z");
        PendingItem open = task("Due next Monday", "2026-11-23", 1);

        assertArrayEquals(new int[]{0, 0},
                PendingTaskPresentation.weekly(Arrays.asList(resolved, open), THURSDAY));
    }
}
