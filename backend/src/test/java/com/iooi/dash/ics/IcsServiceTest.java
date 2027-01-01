package com.iooi.dash.ics;

import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class IcsServiceTest {

    private final IcsService svc = new IcsService();

    private static long ms(String iso) {
        return Instant.parse(iso).toEpochMilli();
    }

    @Test
    void completionPreservesOtherTodoFields() {
        String raw = svc.buildTodo("completion-test", new IcsService.TodoData(
                "模拟队列", "保留备注", "图书馆", "2027-01-03", "09:30", 1, false));
        String completed = svc.applyTodoCompletion(raw, true);
        var parsed = svc.summarizeTodo(completed);
        assertTrue(parsed.done());
        assertEquals("模拟队列", parsed.summary());
        assertEquals("保留备注", parsed.description());
        assertEquals("图书馆", parsed.location());
        assertEquals("2027-01-03", parsed.dueDate());
        assertEquals("09:30", parsed.dueTime());
        assertEquals(1, parsed.priority());
        var reopened = svc.summarizeTodo(svc.applyTodoCompletion(completed, false));
        assertFalse(reopened.done());
        assertEquals("图书馆", reopened.location());
    }

    @Test
    void timedBuildAndParse() {
        EventInput in = new EventInput(1L, "组会", ms("2026-12-17T02:00:00Z"), ms("2026-12-17T03:00:00Z"),
                false, null, null, "实验室", "备注");
        String ics = svc.buildNew("UID1@dash", in);
        System.out.println(ics);
        assertTrue(ics.contains("DTSTART:20261217T020000Z"));
        assertTrue(ics.contains("DTEND:20261217T030000Z"));
        IcsService.SummaryInfo si = svc.summarize(ics);
        assertEquals("组会", si.summary());
        assertEquals("实验室", si.location());
        assertEquals(ms("2026-12-17T02:00:00Z"), si.start());
        assertEquals(ms("2026-12-17T03:00:00Z"), si.end());
        assertFalse(si.allDay());
    }

    @Test
    void allDayBuildAndParse() {
        EventInput in = new EventInput(1L, "考试", null, null, true,
                "2026-12-16", "2026-12-18", "教学楼", null);
        String ics = svc.buildNew("UID2@dash", in);
        System.out.println(ics);
        assertTrue(ics.contains("DTSTART;VALUE=DATE:20261216"));
        assertTrue(ics.contains("DTEND;VALUE=DATE:20261218"));
        IcsService.SummaryInfo si = svc.summarize(ics);
        assertTrue(si.allDay());
        assertEquals("2026-12-16", si.allDayStart());
        assertEquals("2026-12-18", si.allDayEnd());
    }

    @Test
    void expandWeeklyTimed() {
        String ics = "BEGIN:VCALENDAR\r\nVERSION:2.0\r\nPRODID:-//t//EN\r\n" +
                "BEGIN:VEVENT\r\nUID:r1\r\nDTSTAMP:20260101T000000Z\r\n" +
                "DTSTART:20261201T010000Z\r\nDTEND:20261201T020000Z\r\n" +
                "RRULE:FREQ=WEEKLY;BYDAY=TU\r\nSUMMARY:周会\r\nEND:VEVENT\r\nEND:VCALENDAR\r\n";
        List<IcsService.Occurrence> occ = svc.expand(ics, ms("2026-12-01T00:00:00Z"), ms("2026-12-31T00:00:00Z"));
        System.out.println(occ);
        assertEquals(5, occ.size());
        assertEquals(ms("2026-12-01T01:00:00Z"), occ.get(0).start());
        assertEquals(ms("2026-12-29T01:00:00Z"), occ.get(4).start());
    }

    @Test
    void expandMonthlyWithCount() {
        String ics = "BEGIN:VCALENDAR\r\nVERSION:2.0\r\nPRODID:-//t//EN\r\n" +
                "BEGIN:VEVENT\r\nUID:r2\r\nDTSTAMP:20260101T000000Z\r\n" +
                "DTSTART:20261215T100000Z\r\nDTEND:20261215T110000Z\r\n" +
                "RRULE:FREQ=MONTHLY;COUNT=3\r\nSUMMARY:月会\r\nEND:VEVENT\r\nEND:VCALENDAR\r\n";
        List<IcsService.Occurrence> occ = svc.expand(ics, ms("2026-12-01T00:00:00Z"), ms("2027-04-01T00:00:00Z"));
        System.out.println(occ);
        assertEquals(3, occ.size());
        assertEquals(ms("2026-12-15T10:00:00Z"), occ.get(0).start());
        assertEquals(ms("2027-02-15T10:00:00Z"), occ.get(2).start());
    }

    @Test
    void expandAllDayWeekly() {
        String ics = "BEGIN:VCALENDAR\r\nVERSION:2.0\r\nPRODID:-//t//EN\r\n" +
                "BEGIN:VEVENT\r\nUID:r3\r\nDTSTAMP:20260101T000000Z\r\n" +
                "DTSTART;VALUE=DATE:20261202\r\nDTEND;VALUE=DATE:20261203\r\n" +
                "RRULE:FREQ=WEEKLY;COUNT=3\r\nSUMMARY:值日\r\nEND:VEVENT\r\nEND:VCALENDAR\r\n";
        List<IcsService.Occurrence> occ = svc.expand(ics, ms("2026-12-01T00:00:00Z"), ms("2026-12-31T16:00:00Z"));
        System.out.println(occ);
        assertEquals(3, occ.size());
        assertTrue(occ.get(0).allDay());
        assertEquals("2026-12-02", occ.get(0).allDayStart());
        assertEquals("2026-12-03", occ.get(0).allDayEnd());
        assertEquals("2026-12-09", occ.get(1).allDayStart());
        assertEquals("2026-12-16", occ.get(2).allDayStart());
    }

    @Test
    void updateKeepsRecurrenceRule() {
        String ics = "BEGIN:VCALENDAR\r\nVERSION:2.0\r\nPRODID:-//t//EN\r\n" +
                "BEGIN:VEVENT\r\nUID:r4\r\nDTSTAMP:20260101T000000Z\r\n" +
                "DTSTART:20261201T010000Z\r\nDTEND:20261201T020000Z\r\n" +
                "RRULE:FREQ=WEEKLY;BYDAY=TU\r\nSUMMARY:旧标题\r\n" +
                "BEGIN:VALARM\r\nACTION:DISPLAY\r\nTRIGGER:-PT10M\r\nDESCRIPTION:提醒\r\nEND:VALARM\r\n" +
                "END:VEVENT\r\nEND:VCALENDAR\r\n";
        EventInput in = new EventInput(1L, "新标题", ms("2026-12-01T01:30:00Z"), ms("2026-12-01T02:30:00Z"),
                false, null, null, null, null);
        String updated = svc.applyUpdate(ics, in);
        System.out.println(updated);
        assertTrue(updated.contains("RRULE:FREQ=WEEKLY;BYDAY=TU"));
        assertTrue(updated.contains("BEGIN:VALARM"));
        assertTrue(updated.contains("SUMMARY:新标题"));
        IcsService.SummaryInfo si = svc.summarize(updated);
        assertEquals("新标题", si.summary());
        assertEquals(ms("2026-12-01T01:30:00Z"), si.start());
        assertTrue(si.recurring());
    }
}
