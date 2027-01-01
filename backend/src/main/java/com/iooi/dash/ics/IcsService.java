package com.iooi.dash.ics;

import net.fortuna.ical4j.data.CalendarBuilder;
import net.fortuna.ical4j.model.Calendar;
import net.fortuna.ical4j.model.Component;
import net.fortuna.ical4j.model.DateTime;
import net.fortuna.ical4j.model.Date;
import net.fortuna.ical4j.model.Period;
import net.fortuna.ical4j.model.PeriodList;
import net.fortuna.ical4j.model.Property;
import net.fortuna.ical4j.model.PropertyList;
import net.fortuna.ical4j.model.component.VEvent;
import net.fortuna.ical4j.model.component.VToDo;
import net.fortuna.ical4j.model.property.Completed;
import net.fortuna.ical4j.model.property.DtStamp;
import net.fortuna.ical4j.model.property.Due;
import net.fortuna.ical4j.model.property.PercentComplete;
import net.fortuna.ical4j.model.property.Priority;
import net.fortuna.ical4j.model.property.Status;
import net.fortuna.ical4j.model.property.CalScale;
import net.fortuna.ical4j.model.property.Description;
import net.fortuna.ical4j.model.property.DtEnd;
import net.fortuna.ical4j.model.property.DtStart;
import net.fortuna.ical4j.model.property.Location;
import net.fortuna.ical4j.model.property.ProdId;
import net.fortuna.ical4j.model.property.RRule;
import net.fortuna.ical4j.model.property.RecurrenceId;
import net.fortuna.ical4j.model.property.Summary;
import net.fortuna.ical4j.model.property.Uid;
import net.fortuna.ical4j.model.property.Version;
import org.springframework.stereotype.Service;

import java.io.StringReader;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

@Service
public class IcsService {

    private static final DateTimeFormatter BASIC_DATE = DateTimeFormatter.ofPattern("yyyyMMdd");

    public record SummaryInfo(String uid, String summary, String location, String description, boolean allDay,
                              long start, long end, String allDayStart, String allDayEnd,
                              boolean recurring, Long recurrenceId) {
    }

    public record Occurrence(long start, long end, boolean allDay, String allDayStart, String allDayEnd,
                             boolean recurring, Long recurrenceId) {
    }

    public record TodoInfo(String uid, String summary, String description, String location, String dueDate,
                           String dueTime, int priority, boolean done) {
    }

    public record TodoData(String title, String notes, String location, String dueDate, String dueTime,
                           int priority, boolean done) {
    }

    private record TimeInfo(boolean allDay, long start, long end) {
    }

    public SummaryInfo summarize(String rawIcs) {
        try {
            Calendar calendar = new CalendarBuilder().build(new StringReader(stripValarms(rawIcs)));
            VEvent master = null;
            VEvent first = null;
            for (Component c : calendar.getComponents(Component.VEVENT)) {
                VEvent ve = (VEvent) c;
                if (first == null) {
                    first = ve;
                }
                if (ve.getRecurrenceId() == null) {
                    master = ve;
                    break;
                }
            }
            VEvent ve = master != null ? master : first;
            if (ve == null) {
                throw new IllegalStateException("没有 VEVENT");
            }
            TimeInfo t = timeOf(ve);
            boolean recurring = !ve.getProperties(Property.RRULE).isEmpty()
                    || !ve.getProperties(Property.RDATE).isEmpty();
            RecurrenceId rid = ve.getRecurrenceId();
            Long ridMs = rid == null ? null : rid.getDate().getTime();
            return new SummaryInfo(
                    text(ve.getUid()),
                    text(ve.getSummary()),
                    text(ve.getLocation()),
                    text(ve.getDescription()),
                    t.allDay,
                    t.start,
                    t.end,
                    t.allDay ? toLocalDate(t.start).toString() : null,
                    t.allDay ? toLocalDate(t.end).toString() : null,
                    recurring,
                    ridMs
            );
        } catch (Exception e) {
            throw new IllegalStateException("解析 ICS 失败: " + e.getMessage(), e);
        }
    }

    public TodoInfo summarizeTodo(String rawIcs) {
        try {
            Calendar calendar = new CalendarBuilder().build(new StringReader(stripValarms(rawIcs)));
            VToDo todo = firstTodo(calendar);
            if (todo == null) {
                throw new IllegalStateException("没有 VTODO");
            }
            String dueDate = null;
            String dueTime = null;
            Due due = todo.getDue();
            if (due != null && due.getDate() != null) {
                Date dd = due.getDate();
                if (dd instanceof DateTime) {
                    java.time.ZonedDateTime z = Instant.ofEpochMilli(dd.getTime()).atZone(ZoneId.systemDefault());
                    dueDate = z.toLocalDate().toString();
                    dueTime = String.format("%02d:%02d", z.getHour(), z.getMinute());
                } else {
                    dueDate = toLocalDate(dd.getTime()).toString();
                }
            }
            boolean done = todo.getDateCompleted() != null
                    || (todo.getStatus() != null && "COMPLETED".equalsIgnoreCase(todo.getStatus().getValue()))
                    || (todo.getPercentComplete() != null && todo.getPercentComplete().getPercentage() >= 100);
            int priority = 0;
            if (todo.getPriority() != null) {
                priority = todo.getPriority().getLevel();
            }
            String location = text(todo.getLocation());
            if ((location == null || location.isBlank())) {
                location = alarmLocation(rawIcs);
            }
            return new TodoInfo(text(todo.getUid()), text(todo.getSummary()), text(todo.getDescription()),
                    location, dueDate, dueTime, priority, done);
        } catch (Exception e) {
            throw new IllegalStateException("解析提醒失败: " + e.getMessage(), e);
        }
    }

    public String buildTodo(String uid, TodoData data) {
        Calendar calendar = new Calendar();
        calendar.getProperties().add(new ProdId("-//Bam Orbit//Todo//CN"));
        calendar.getProperties().add(Version.VERSION_2_0);
        calendar.getProperties().add(CalScale.GREGORIAN);
        VToDo todo = new VToDo();
        todo.getProperties().add(new Uid(uid));
        if (todo.getDateStamp() == null) {
            todo.getProperties().add(new DtStamp());
        }
        applyTodoFields(todo, data);
        calendar.getComponents().add(todo);
        return calendar.toString();
    }

    public String applyTodoUpdate(String rawIcs, TodoData data) {
        try {
            String alarm = extractValarm(rawIcs);
            Calendar calendar = new CalendarBuilder().build(new StringReader(stripValarms(rawIcs)));
            VToDo todo = firstTodo(calendar);
            if (todo == null) {
                throw new IllegalStateException("没有 VTODO");
            }
            removePropsByNames(todo, "SUMMARY", "DESCRIPTION", "LOCATION", "DUE", "STATUS", "COMPLETED",
                    "PERCENT-COMPLETE", "LAST-MODIFIED", "PRIORITY");
            applyTodoFields(todo, data);
            String out = calendar.toString();
            if (alarm != null) {
                out = out.replaceFirst("END:VTODO", java.util.regex.Matcher.quoteReplacement(alarm + "END:VTODO"));
            }
            return out;
        } catch (Exception e) {
            throw new IllegalStateException("更新提醒失败: " + e.getMessage(), e);
        }
    }

    public String applyTodoCompletion(String rawIcs, boolean done) {
        try {
            java.util.regex.Matcher alarms = VALARM_PATTERN.matcher(rawIcs);
            StringBuilder restored = new StringBuilder();
            while (alarms.find()) restored.append(alarms.group());
            Calendar calendar = new CalendarBuilder().build(new StringReader(stripValarms(rawIcs)));
            VToDo todo = firstTodo(calendar);
            if (todo == null) {
                throw new IllegalStateException("没有 VTODO");
            }
            removePropsByNames(todo, "STATUS", "COMPLETED", "PERCENT-COMPLETE", "LAST-MODIFIED");
            applyTodoStatus(todo, done);
            String out = calendar.toString();
            if (restored.length() > 0) {
                out = out.replaceFirst("END:VTODO", java.util.regex.Matcher.quoteReplacement(restored + "END:VTODO"));
            }
            return out;
        } catch (Exception e) {
            throw new IllegalStateException("更新提醒完成状态失败: " + e.getMessage(), e);
        }
    }

    private static final java.util.regex.Pattern VALARM_PATTERN =
            java.util.regex.Pattern.compile("(?s)BEGIN:VALARM.*?END:VALARM(\\r\\n|\\r|\\n)?");

    private static String stripValarms(String rawIcs) {
        if (rawIcs == null) {
            return null;
        }
        return VALARM_PATTERN.matcher(rawIcs).replaceAll("");
    }

    private static String extractValarm(String rawIcs) {
        if (rawIcs == null) {
            return null;
        }
        java.util.regex.Matcher m = VALARM_PATTERN.matcher(rawIcs);
        return m.find() ? m.group() : null;
    }

    private static String alarmLocation(String rawIcs) {
        if (rawIcs == null) {
            return null;
        }
        String unfolded = rawIcs.replaceAll("\\r?\\n[ \\t]", "");
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("X-TITLE=([^:;\\r\\n]+)").matcher(unfolded);
        if (m.find()) {
            String v = m.group(1).trim();
            if (!v.isEmpty()) {
                return v;
            }
        }
        return null;
    }

    private VToDo firstTodo(Calendar calendar) {
        for (Component c : calendar.getComponents(Component.VTODO)) {
            return (VToDo) c;
        }
        return null;
    }

    private void applyTodoFields(VToDo todo, TodoData data) {
        String title = data.title() == null ? "" : data.title().trim();
        if (!title.isEmpty()) {
            todo.getProperties().add(new Summary(title));
        }
        if (data.notes() != null && !data.notes().isBlank()) {
            todo.getProperties().add(new Description(data.notes().trim()));
        }
        if (data.location() != null && !data.location().isBlank()) {
            todo.getProperties().add(new Location(data.location().trim()));
        }
        if (data.dueDate() != null && !data.dueDate().isBlank()) {
            try {
                LocalDate d = LocalDate.parse(data.dueDate());
                if (data.dueTime() != null && !data.dueTime().isBlank()) {
                    LocalTime t = LocalTime.parse(data.dueTime());
                    LocalDateTime ldt = LocalDateTime.of(d, t);
                    DateTime dt = new DateTime(ldt.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli());
                    dt.setUtc(true);
                    todo.getProperties().add(new Due(dt));
                } else {
                    todo.getProperties().add(new Due(new Date(d.format(BASIC_DATE))));
                }
            } catch (Exception e) {
                throw new IllegalStateException("提醒日期不正确", e);
            }
        }
        int prio = data.priority();
        if (prio < 0 || prio > 9) {
            prio = 0;
        }
        if (prio > 0) {
            todo.getProperties().add(new Priority(prio));
        }
        applyTodoStatus(todo, data.done());
    }

    private void applyTodoStatus(VToDo todo, boolean done) {
        if (done) {
            todo.getProperties().add(new Status(Status.VALUE_COMPLETED));
            todo.getProperties().add(new PercentComplete(100));
            DateTime now = new DateTime(System.currentTimeMillis());
            now.setUtc(true);
            todo.getProperties().add(new Completed(now));
        } else {
            todo.getProperties().add(new Status(Status.VALUE_NEEDS_ACTION));
            todo.getProperties().add(new PercentComplete(0));
        }
    }

    private void removePropsByNames(VToDo todo, String... names) {
        for (String n : names) {
            PropertyList<? extends Property> ps = todo.getProperties(n);
            for (Property p : new ArrayList<>(ps)) {
                todo.getProperties().remove(p);
            }
        }
    }

    public List<Occurrence> expand(String rawIcs, long from, long to) {
        List<Occurrence> out = new ArrayList<>();
        try {
            Calendar calendar = new CalendarBuilder().build(new StringReader(stripValarms(rawIcs)));
            List<VEvent> masters = new ArrayList<>();
            List<VEvent> overrides = new ArrayList<>();
            Set<Long> excludedStarts = new HashSet<>();
            for (Component c : calendar.getComponents(Component.VEVENT)) {
                VEvent ve = (VEvent) c;
                if (ve.getRecurrenceId() != null) {
                    overrides.add(ve);
                    excludedStarts.add(ve.getRecurrenceId().getDate().getTime());
                } else {
                    masters.add(ve);
                }
            }
            for (VEvent ve : masters) {
                TimeInfo t = timeOf(ve);
                boolean recurring = !ve.getProperties(Property.RRULE).isEmpty()
                        || !ve.getProperties(Property.RDATE).isEmpty();
                if (!recurring) {
                    if (overlaps(t.start, t.end, from, to)) {
                        out.add(occurrence(t.start, t.end, t.allDay, false, null));
                    }
                    continue;
                }
                DateTime pStart = new DateTime(from);
                pStart.setUtc(true);
                DateTime pEnd = new DateTime(to);
                pEnd.setUtc(true);
                PeriodList periods = ve.calculateRecurrenceSet(new Period(pStart, pEnd));
                for (Period p : periods) {
                    long s = p.getStart().getTime();
                    long e = p.getEnd().getTime();
                    if (excludedStarts.contains(s)) {
                        continue;
                    }
                    if (!overlaps(s, e, from, to)) {
                        continue;
                    }
                    out.add(occurrence(s, e, t.allDay, true, null));
                }
            }
            for (VEvent ve : overrides) {
                TimeInfo t = timeOf(ve);
                if (overlaps(t.start, t.end, from, to)) {
                    out.add(occurrence(t.start, t.end, t.allDay, true, ve.getRecurrenceId().getDate().getTime()));
                }
            }
        } catch (Exception e) {
            // 无法解析的资源直接跳过
        }
        return out;
    }

    public String buildNew(String uid, EventInput in) {
        Calendar calendar = new Calendar();
        calendar.getProperties().add(new ProdId("-//Bam Orbit//Calendar//CN"));
        calendar.getProperties().add(Version.VERSION_2_0);
        calendar.getProperties().add(CalScale.GREGORIAN);
        VEvent ve = new VEvent();
        ve.getProperties().add(new Uid(uid));
        applyFields(ve, in);
        calendar.getComponents().add(ve);
        return calendar.toString();
    }

    public String applyUpdate(String rawIcs, EventInput in) {
        try {
            Calendar calendar = new CalendarBuilder().build(new StringReader(stripValarms(rawIcs)));
            VEvent target = null;
            for (Component c : calendar.getComponents(Component.VEVENT)) {
                VEvent ve = (VEvent) c;
                if (ve.getRecurrenceId() == null) {
                    target = ve;
                    break;
                }
                if (target == null) {
                    target = ve;
                }
            }
            if (target == null) {
                throw new IllegalStateException("没有 VEVENT");
            }
            removeProps(target, Property.DTSTART, Property.DTEND, Property.DURATION,
                    Property.SUMMARY, Property.LOCATION, Property.DESCRIPTION);
            applyFields(target, in);
            return restoreEventAlarms(rawIcs, calendar.toString());
        } catch (Exception e) {
            throw new IllegalStateException("更新日程失败: " + e.getMessage(), e);
        }
    }


    // The parser strips Apple-specific VALARM blocks; restore each event's
    // original alarms to that same event, including recurrence overrides.
    private static String restoreEventAlarms(String original, String serialized) {
        if (!VALARM_PATTERN.matcher(original).find()) return serialized;
        java.util.regex.Pattern eventPattern =
                java.util.regex.Pattern.compile("(?ms)^BEGIN:VEVENT\\r?\\n.*?^END:VEVENT(?=\\r?$)");
        java.util.List<String> alarmsByEvent = new java.util.ArrayList<>();
        java.util.regex.Matcher originalEvents = eventPattern.matcher(original);
        while (originalEvents.find()) {
            java.util.regex.Matcher alarms = VALARM_PATTERN.matcher(originalEvents.group());
            StringBuilder blocks = new StringBuilder();
            while (alarms.find()) blocks.append(alarms.group());
            alarmsByEvent.add(blocks.toString());
        }
        java.util.regex.Matcher newEvents = eventPattern.matcher(serialized);
        StringBuffer result = new StringBuffer();
        int index = 0;
        while (newEvents.find()) {
            if (index >= alarmsByEvent.size()) throw new IllegalStateException("Event count changed");
            String event = newEvents.group();
            String alarms = alarmsByEvent.get(index++);
            int end = event.lastIndexOf("END:VEVENT");
            newEvents.appendReplacement(result, java.util.regex.Matcher.quoteReplacement(
                    event.substring(0, end) + alarms + event.substring(end)));
        }
        if (index != alarmsByEvent.size() || index == 0) throw new IllegalStateException("Event count changed");
        newEvents.appendTail(result);
        return result.toString();
    }

    private void applyFields(VEvent ve, EventInput in) {
        String summary = in.summary() == null ? "" : in.summary().trim();
        if (!summary.isEmpty()) {
            ve.getProperties().add(new Summary(summary));
        }
        if (in.location() != null && !in.location().isBlank()) {
            ve.getProperties().add(new Location(in.location().trim()));
        }
        if (in.description() != null && !in.description().isBlank()) {
            ve.getProperties().add(new Description(in.description().trim()));
        }
        if (Boolean.TRUE.equals(in.allDay())) {
            LocalDate s = LocalDate.parse(in.allDayStart());
            LocalDate e = in.allDayEnd() == null || in.allDayEnd().isBlank()
                    ? s.plusDays(1) : LocalDate.parse(in.allDayEnd());
            if (!e.isAfter(s)) {
                e = s.plusDays(1);
            }
            try {
                ve.getProperties().add(new DtStart(new Date(s.format(BASIC_DATE))));
                ve.getProperties().add(new DtEnd(new Date(e.format(BASIC_DATE))));
            } catch (java.text.ParseException pe) {
                throw new IllegalStateException(pe);
            }
        } else {
            ve.getProperties().add(new DtStart(utc(in.start())));
            ve.getProperties().add(new DtEnd(utc(in.end())));
        }
    }

    private void removeProps(VEvent ve, String... names) {
        for (String n : names) {
            PropertyList<? extends Property> ps = ve.getProperties(n);
            for (Property p : new ArrayList<>(ps)) {
                ve.getProperties().remove(p);
            }
        }
    }

    private DateTime utc(long millis) {
        DateTime dt = new DateTime(millis);
        dt.setUtc(true);
        return dt;
    }

    private TimeInfo timeOf(VEvent ve) {
        DtStart startProp = ve.getStartDate();
        if (startProp == null) {
            throw new IllegalStateException("缺少 DTSTART");
        }
        Date startDate = startProp.getDate();
        boolean allDay = !(startDate instanceof DateTime);
        long start = startDate.getTime();
        long end;
        DtEnd endProp = ve.getEndDate();
        if (endProp != null) {
            end = endProp.getDate().getTime();
        } else {
            net.fortuna.ical4j.model.property.Duration dur = ve.getDuration();
            if (dur != null && dur.getDuration() != null) {
                end = start + dur.getDuration().get(java.time.temporal.ChronoUnit.MILLIS);
            } else {
                end = allDay ? start + 86400000L : start;
            }
        }
        if (allDay && end <= start) {
            end = start + 86400000L;
        }
        return new TimeInfo(allDay, start, end);
    }

    private Occurrence occurrence(long s, long e, boolean allDay, boolean recurring, Long rid) {
        if (allDay) {
            LocalDate sd = toLocalDate(s);
            LocalDate ed = toLocalDate(e);
            if (!ed.isAfter(sd)) {
                ed = sd.plusDays(1);
            }
            if (e > s && ed.equals(sd)) {
                ed = sd.plusDays(1);
            }
            return new Occurrence(s, e, true, sd.toString(), ed.toString(), recurring, rid);
        }
        return new Occurrence(s, e, false, null, null, recurring, rid);
    }

    private String text(Property p) {
        return p == null ? null : p.getValue();
    }

    private LocalDate toLocalDate(long ms) {
        return Instant.ofEpochMilli(ms).atZone(ZoneId.systemDefault()).toLocalDate();
    }

    private static boolean overlaps(long s, long e, long from, long to) {
        if (e <= s) {
            return s >= from && s < to;
        }
        return s < to && e > from;
    }
}
