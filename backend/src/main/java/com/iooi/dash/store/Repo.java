package com.iooi.dash.store;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public class Repo {

    public record CalendarRow(long id, String href, String name, String color, boolean visible,
                              String ctag, String syncToken, Long lastSyncAt, String kind, String account) {
    }

    public record TodoRow(long id, long calendarId, String href, String uid, String etag, String rawIcs,
                          String summary, String description, String location, String dueDate, String dueTime,
                          int priority, boolean done, boolean deleted) {
    }

    public record EventRow(long id, long calendarId, String href, String uid, String etag, String rawIcs,
                           String summary, String location, String description, boolean allDay,
                           Long startAt, Long endAt, String allDayStart, String allDayEnd,
                           boolean recurring, boolean deleted) {
    }

    public record TaskRow(long id, String title, String notes, String status, String dueDate, String dueTime,
                          Long calendarId, Long eventId, long position) {
    }

    private final JdbcTemplate jdbc;

    public Repo(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public String get(String k) {
        List<String> list = jdbc.queryForList("SELECT v FROM setting WHERE k = ?", String.class, k);
        return list.isEmpty() ? null : list.get(0);
    }

    public void put(String k, String v) {
        jdbc.update("MERGE INTO setting (k, v) KEY (k) VALUES (?, ?)", k, v);
    }

    public void remove(String k) {
        jdbc.update("DELETE FROM setting WHERE k = ?", k);
    }

    private static final RowMapper<CalendarRow> CAL_MAP = (rs, i) -> new CalendarRow(
            rs.getLong("id"),
            rs.getString("href"),
            rs.getString("name"),
            rs.getString("color"),
            rs.getBoolean("visible"),
            rs.getString("ctag"),
            rs.getString("sync_token"),
            rs.getObject("last_sync_at") == null ? null : rs.getLong("last_sync_at"),
            rs.getString("kind") == null ? "event" : rs.getString("kind"),
            rs.getString("account") == null ? "icloud" : rs.getString("account")
    );

    public List<CalendarRow> calendars() {
        return jdbc.query("SELECT * FROM calendar ORDER BY sort_order, id", CAL_MAP);
    }

    public Optional<CalendarRow> calendar(long id) {
        return jdbc.query("SELECT * FROM calendar WHERE id = ?", CAL_MAP, id).stream().findFirst();
    }

    public Optional<CalendarRow> calendarByHref(String href) {
        return jdbc.query("SELECT * FROM calendar WHERE href = ?", CAL_MAP, href).stream().findFirst();
    }

    public List<CalendarRow> calendarsByAccount(String account) {
        return jdbc.query("SELECT * FROM calendar WHERE account = ? ORDER BY sort_order, id", CAL_MAP, account);
    }

    public long insertCalendar(String href, String name, String color, int sortOrder, String kind, String account) {
        jdbc.update("INSERT INTO calendar (href, name, color, visible, sort_order, kind, account) " +
                        "VALUES (?, ?, ?, TRUE, ?, ?, ?)",
                href, name, color, sortOrder, kind == null ? "event" : kind,
                account == null ? "icloud" : account);
        return calendarByHref(href).map(CalendarRow::id).orElseThrow();
    }

    public void updateCalendarMeta(long id, String name, String color, String kind) {
        jdbc.update("UPDATE calendar SET name = ?, color = ?, kind = ? WHERE id = ?",
                name, color, kind == null ? "event" : kind, id);
    }

    public void resetCalendarState(long id) {
        jdbc.update("UPDATE calendar SET ctag = NULL, sync_token = NULL WHERE id = ?", id);
    }

    public void updateCalendarSortOrder(long id, int sortOrder) {
        jdbc.update("UPDATE calendar SET sort_order = ? WHERE id = ?", sortOrder, id);
    }

    public void updateCalendarVisible(long id, boolean visible) {
        jdbc.update("UPDATE calendar SET visible = ? WHERE id = ?", visible, id);
    }

    public void updateCalendarState(long id, String ctag, String syncToken, Long lastSyncAt) {
        jdbc.update("UPDATE calendar SET ctag = ?, sync_token = ?, last_sync_at = ? WHERE id = ?",
                ctag, syncToken, lastSyncAt, id);
    }

    public void deleteCalendar(long id) {
        jdbc.update("DELETE FROM calendar WHERE id = ?", id);
    }

    public void deleteEventsByCalendar(long calendarId) {
        jdbc.update("DELETE FROM event WHERE calendar_id = ?", calendarId);
    }

    public void deleteTodosByCalendar(long calendarId) {
        jdbc.update("DELETE FROM todo WHERE calendar_id = ?", calendarId);
    }

    private static final RowMapper<TodoRow> TODO_MAP = (rs, i) -> new TodoRow(
            rs.getLong("id"),
            rs.getLong("calendar_id"),
            rs.getString("href"),
            rs.getString("uid"),
            rs.getString("etag"),
            rs.getString("raw_ics"),
            rs.getString("summary"),
            rs.getString("description"),
            rs.getString("location"),
            rs.getString("due_date"),
            rs.getString("due_time"),
            rs.getInt("priority"),
            rs.getBoolean("done"),
            rs.getBoolean("deleted")
    );

    public List<TodoRow> activeTodos() {
        return jdbc.query("SELECT * FROM todo WHERE deleted = FALSE ORDER BY id", TODO_MAP);
    }

    public List<TodoRow> todosByCalendar(long calendarId) {
        return jdbc.query("SELECT * FROM todo WHERE calendar_id = ? ORDER BY id", TODO_MAP, calendarId);
    }

    public Optional<TodoRow> todo(long id) {
        return jdbc.query("SELECT * FROM todo WHERE id = ?", TODO_MAP, id).stream().findFirst();
    }

    public Optional<TodoRow> todoByHref(long calendarId, String href) {
        return jdbc.query("SELECT * FROM todo WHERE calendar_id = ? AND href = ?", TODO_MAP, calendarId, normHref(href))
                .stream().findFirst();
    }

    private static String normHref(String href) {
        return href == null ? null : href.replace("%40", "@").replace("%2B", "+");
    }

    public void upsertTodo(long calendarId, String href, String uid, String etag, String rawIcs,
                           String summary, String description, String location, String dueDate, String dueTime,
                           int priority, boolean done, long updatedAt) {
        String h = normHref(href);
        jdbc.update("MERGE INTO todo (calendar_id, href, uid, etag, raw_ics, summary, description, location, " +
                        "due_date, due_time, priority, done, deleted, updated_at) KEY (calendar_id, href) " +
                        "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, FALSE, ?)",
                calendarId, h, uid, etag, rawIcs, summary, description, location, dueDate, dueTime,
                priority, done, updatedAt);
    }

    public void markTodoDeleted(long id) {
        jdbc.update("UPDATE todo SET deleted = TRUE, raw_ics = NULL WHERE id = ?", id);
    }

    public void markTodoDeletedByHref(long calendarId, String href) {
        jdbc.update("UPDATE todo SET deleted = TRUE, raw_ics = NULL WHERE calendar_id = ? AND href = ?",
                calendarId, normHref(href));
    }

    public void hardDeleteTodo(long id) {
        jdbc.update("DELETE FROM todo WHERE id = ?", id);
    }

    private static final RowMapper<EventRow> EVENT_MAP = (rs, i) -> new EventRow(
            rs.getLong("id"),
            rs.getLong("calendar_id"),
            rs.getString("href"),
            rs.getString("uid"),
            rs.getString("etag"),
            rs.getString("raw_ics"),
            rs.getString("summary"),
            rs.getString("location"),
            rs.getString("description"),
            rs.getBoolean("all_day"),
            rs.getObject("start_at") == null ? null : rs.getLong("start_at"),
            rs.getObject("end_at") == null ? null : rs.getLong("end_at"),
            rs.getString("all_day_start"),
            rs.getString("all_day_end"),
            rs.getBoolean("recurring"),
            rs.getBoolean("deleted")
    );

    public List<EventRow> activeEvents() {
        return jdbc.query("SELECT * FROM event WHERE deleted = FALSE ORDER BY id", EVENT_MAP);
    }

    public List<EventRow> eventsByCalendar(long calendarId) {
        return jdbc.query("SELECT * FROM event WHERE calendar_id = ? ORDER BY id", EVENT_MAP, calendarId);
    }

    public Optional<EventRow> event(long id) {
        return jdbc.query("SELECT * FROM event WHERE id = ?", EVENT_MAP, id).stream().findFirst();
    }

    public Optional<EventRow> eventByHref(long calendarId, String href) {
        return jdbc.query("SELECT * FROM event WHERE calendar_id = ? AND href = ?", EVENT_MAP, calendarId, href)
                .stream().findFirst();
    }

    public void upsertEvent(long calendarId, String href, String uid, String etag, String rawIcs,
                            String summary, String location, String description, boolean allDay,
                            Long startAt, Long endAt, String allDayStart, String allDayEnd,
                            boolean recurring, long updatedAt) {
        if (uid != null && !uid.isBlank()) {
            List<Long> ids = jdbc.queryForList(
                    "SELECT id FROM event WHERE calendar_id = ? AND uid = ? " +
                            "ORDER BY CASE WHEN href = ? THEN 0 ELSE 1 END, updated_at DESC, id DESC",
                    Long.class, calendarId, uid, href);
            if (!ids.isEmpty()) {
                long keepId = ids.get(0);
                jdbc.update("DELETE FROM event WHERE calendar_id = ? AND uid = ? AND id <> ?",
                        calendarId, uid, keepId);
                jdbc.update("DELETE FROM event WHERE calendar_id = ? AND href = ? AND id <> ?",
                        calendarId, href, keepId);
                jdbc.update("UPDATE event SET href = ?, uid = ?, etag = ?, raw_ics = ?, summary = ?, location = ?, " +
                                "description = ?, all_day = ?, start_at = ?, end_at = ?, all_day_start = ?, " +
                                "all_day_end = ?, recurring = ?, deleted = FALSE, updated_at = ? WHERE id = ?",
                        href, uid, etag, rawIcs, summary, location, description, allDay,
                        startAt, endAt, allDayStart, allDayEnd, recurring, updatedAt, keepId);
                return;
            }
        }
        jdbc.update("MERGE INTO event (calendar_id, href, uid, etag, raw_ics, summary, location, description, " +
                        "all_day, start_at, end_at, all_day_start, all_day_end, recurring, deleted, updated_at) " +
                        "KEY (calendar_id, href) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, FALSE, ?)",
                calendarId, href, uid, etag, rawIcs, summary, location, description, allDay,
                startAt, endAt, allDayStart, allDayEnd, recurring, updatedAt);
    }

    public void markEventDeleted(long id) {
        jdbc.update("UPDATE event SET deleted = TRUE, raw_ics = NULL WHERE id = ?", id);
    }

    public void markEventDeletedByHref(long calendarId, String href) {
        jdbc.update("UPDATE event SET deleted = TRUE, raw_ics = NULL WHERE calendar_id = ? AND href = ?",
                calendarId, href);
    }

    public void hardDeleteEvent(long id) {
        jdbc.update("DELETE FROM event WHERE id = ?", id);
    }

    private static final RowMapper<TaskRow> TASK_MAP = (rs, i) -> new TaskRow(
            rs.getLong("id"),
            rs.getString("title"),
            rs.getString("notes"),
            rs.getString("status"),
            rs.getString("due_date"),
            rs.getString("due_time"),
            rs.getObject("calendar_id") == null ? null : rs.getLong("calendar_id"),
            rs.getObject("event_id") == null ? null : rs.getLong("event_id"),
            rs.getLong("position")
    );

    public List<TaskRow> tasks() {
        return jdbc.query("SELECT * FROM board_task ORDER BY position, id", TASK_MAP);
    }

    public Optional<TaskRow> task(long id) {
        return jdbc.query("SELECT * FROM board_task WHERE id = ?", TASK_MAP, id).stream().findFirst();
    }

    public long minTaskPosition(String status) {
        Long v = jdbc.queryForObject("SELECT MIN(position) FROM board_task WHERE status = ?", Long.class, status);
        return v == null ? 0 : v;
    }

    public long insertTask(String title, String notes, String status, String dueDate, String dueTime, Long calendarId,
                           Long eventId, long position, long now) {
        org.springframework.jdbc.support.GeneratedKeyHolder kh = new org.springframework.jdbc.support.GeneratedKeyHolder();
        jdbc.update(con -> {
            java.sql.PreparedStatement ps = con.prepareStatement(
                    "INSERT INTO board_task (title, notes, status, due_date, due_time, calendar_id, event_id, position, created_at, updated_at) " +
                            "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)", java.sql.Statement.RETURN_GENERATED_KEYS);
            ps.setString(1, title);
            ps.setString(2, notes);
            ps.setString(3, status);
            ps.setString(4, dueDate);
            ps.setString(5, dueTime);
            if (calendarId == null) ps.setNull(6, java.sql.Types.BIGINT); else ps.setLong(6, calendarId);
            if (eventId == null) ps.setNull(7, java.sql.Types.BIGINT); else ps.setLong(7, eventId);
            ps.setLong(8, position);
            ps.setLong(9, now);
            ps.setLong(10, now);
            return ps;
        }, kh);
        return kh.getKey() == null ? -1 : kh.getKey().longValue();
    }

    public void updateTask(long id, String title, String notes, String status, String dueDate, String dueTime,
                           Long calendarId, Long eventId, long now) {
        jdbc.update("UPDATE board_task SET title = ?, notes = ?, status = ?, due_date = ?, due_time = ?, calendar_id = ?, " +
                        "event_id = ?, updated_at = ? WHERE id = ?",
                title, notes, status, dueDate, dueTime, calendarId, eventId, now, id);
    }

    public void updateTaskEvent(long id, Long eventId) {
        jdbc.update("UPDATE board_task SET event_id = ? WHERE id = ?", eventId, id);
    }

    public void updateTaskPosition(long id, long position) {
        jdbc.update("UPDATE board_task SET position = ? WHERE id = ?", position, id);
    }

    public void deleteTask(long id) {
        jdbc.update("DELETE FROM board_task WHERE id = ?", id);
    }

    public void detachTasksFromCalendar(long calendarId) {
        jdbc.update("UPDATE board_task SET calendar_id = NULL, event_id = NULL WHERE calendar_id = ?", calendarId);
    }
}