package com.iooi.dash.api;

import com.iooi.dash.caldav.SyncService;
import com.iooi.dash.error.ApiException;
import com.iooi.dash.ics.EventInput;
import com.iooi.dash.store.Repo;
import com.iooi.dash.store.Repo.CalendarRow;
import com.iooi.dash.store.Repo.TaskRow;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

@Service
public class BoardService {

    private static final Logger log = LoggerFactory.getLogger(BoardService.class);
    private static final Set<String> STATUSES = Set.of("todo", "doing", "done");

    public record TaskInput(String title, String notes, String status, String dueDate, String dueTime, Long calendarId) {
    }

    public record MoveReq(String status, Integer index) {
    }

    private final Repo repo;
    private final EventService events;
    private final SyncService sync;

    public BoardService(Repo repo, EventService events, SyncService sync) {
        this.repo = repo;
        this.events = events;
        this.sync = sync;
    }

    public List<Map<String, Object>> list() {
        Map<Long, CalendarRow> cals = new HashMap<>();
        for (CalendarRow c : repo.calendars()) {
            if (!"todo".equals(c.kind())) {
                cals.put(c.id(), c);
            }
        }
        List<Map<String, Object>> out = new ArrayList<>();
        for (TaskRow t : repo.tasks()) {
            out.add(view(t, cals));
        }
        return out;
    }

    public Map<String, Object> create(TaskInput raw) {
        TaskInput in = validate(raw);
        long pos = repo.minTaskPosition(in.status()) - 1;
        long id = repo.insertTask(in.title(), in.notes(), in.status(), in.dueDate(), in.dueTime(), in.calendarId(),
                null, pos, System.currentTimeMillis());
        TaskRow t = repo.task(id).orElseThrow(() -> new ApiException(500, "创建失败"));
        Long eventId = mirrorCreate(t);
        if (eventId != null) {
            repo.updateTaskEvent(id, eventId);
            t = repo.task(id).orElse(t);
        }
        return view(t, calendarMap());
    }

    public Map<String, Object> update(long id, TaskInput raw) {
        TaskRow old = repo.task(id).orElseThrow(() -> new ApiException(404, "任务不存在"));
        TaskInput in = validate(raw);
        Long eventId = old.eventId();
        boolean calChanged = !java.util.Objects.equals(old.calendarId(), in.calendarId());
        boolean contentChanged = !old.title().equals(in.title())
                || !java.util.Objects.equals(old.notes(), in.notes())
                || !java.util.Objects.equals(old.dueTime(), in.dueTime());

        if (in.dueDate() == null || in.calendarId() == null) {
            if (eventId != null) {
                mirrorDelete(eventId);
            }
            eventId = null;
        } else if (eventId == null || calChanged) {
            if (eventId != null) {
                mirrorDelete(eventId);
            }
            eventId = mirrorCreate(new TaskRow(old.id(), in.title(), in.notes(), in.status(),
                    in.dueDate(), in.dueTime(), in.calendarId(), null, old.position()));
        } else if (contentChanged || !in.dueDate().equals(old.dueDate())) {
            eventId = mirrorUpdate(eventId, new TaskRow(old.id(), in.title(), in.notes(), in.status(),
                    in.dueDate(), in.dueTime(), in.calendarId(), eventId, old.position()));
        }

        repo.updateTask(id, in.title(), in.notes(), in.status(), in.dueDate(), in.dueTime(), in.calendarId(),
                eventId, System.currentTimeMillis());
        TaskRow t = repo.task(id).orElse(old);
        return view(t, calendarMap());
    }

    public Map<String, Object> move(long id, MoveReq req) {
        TaskRow moved = repo.task(id).orElseThrow(() -> new ApiException(404, "任务不存在"));
        String status = req == null || req.status() == null ? moved.status() : req.status();
        if (!STATUSES.contains(status)) {
            throw new ApiException(400, "状态不正确");
        }
        List<TaskRow> dest = new ArrayList<>();
        for (TaskRow t : repo.tasks()) {
            if (t.status().equals(status) && t.id() != id) {
                dest.add(t);
            }
        }
        int idx = req == null || req.index() == null ? dest.size() : req.index();
        if (idx < 0) idx = 0;
        if (idx > dest.size()) idx = dest.size();
        dest.add(idx, moved);
        for (int i = 0; i < dest.size(); i++) {
            repo.updateTaskPosition(dest.get(i).id(), i);
        }
        repo.updateTask(moved.id(), moved.title(), moved.notes(), status, moved.dueDate(), moved.dueTime(),
                moved.calendarId(), moved.eventId(), System.currentTimeMillis());
        TaskRow t = repo.task(id).orElse(moved);
        return view(t, calendarMap());
    }

    public void delete(long id) {
        TaskRow t = repo.task(id).orElseThrow(() -> new ApiException(404, "任务不存在"));
        if (t.eventId() != null) {
            mirrorDelete(t.eventId());
        }
        repo.deleteTask(id);
    }

    private Long mirrorCreate(TaskRow t) {
        if (t.dueDate() == null || t.calendarId() == null || !sync.connected()) {
            return null;
        }
        try {
            Map<String, Object> ev = events.create(eventInput(t));
            return ((Number) ev.get("eventId")).longValue();
        } catch (Exception e) {
            log.warn("board mirror create failed: {}", e.toString());
            return null;
        }
    }

    private Long mirrorUpdate(long eventId, TaskRow t) {
        try {
            events.update(eventId, eventInput(t));
            return eventId;
        } catch (ApiException e) {
            if (e.status() == 404 || e.status() == 409) {
                mirrorDelete(eventId);
                return mirrorCreate(t);
            }
            throw e;
        } catch (Exception e) {
            throw new ApiException(400, "无法连接 iCloud，请稍后重试");
        }
    }

    private void mirrorDelete(long eventId) {
        try {
            events.delete(eventId);
        } catch (Exception e) {
            log.warn("board mirror delete failed: {}", e.toString());
        }
    }

    private EventInput eventInput(TaskRow t) {
        if (t.dueTime() != null) {
            ZoneId zone = ZoneId.systemDefault();
            LocalDateTime startAt = LocalDateTime.of(LocalDate.parse(t.dueDate()), LocalTime.parse(t.dueTime()));
            long start = startAt.atZone(zone).toInstant().toEpochMilli();
            long end = startAt.plusHours(1).atZone(zone).toInstant().toEpochMilli();
            return new EventInput(t.calendarId(), t.title(), start, end, false, null, null, null, t.notes());
        }
        String end = LocalDate.parse(t.dueDate()).plusDays(1).toString();
        return new EventInput(t.calendarId(), t.title(), null, null, true, t.dueDate(), end, null, t.notes());
    }

    private TaskInput validate(TaskInput in) {
        if (in == null) {
            throw new ApiException(400, "请求为空");
        }
        String title = in.title() == null ? "" : in.title().trim();
        if (title.isEmpty()) {
            throw new ApiException(400, "请输入任务标题");
        }
        if (title.length() > 200) {
            title = title.substring(0, 200);
        }
        String notes = in.notes() == null || in.notes().isBlank() ? null : in.notes().trim();
        if (notes != null && notes.length() > 2000) {
            notes = notes.substring(0, 2000);
        }
        String status = in.status() == null || in.status().isBlank() ? "todo" : in.status();
        if (!STATUSES.contains(status)) {
            throw new ApiException(400, "状态不正确");
        }
        String dueDate = in.dueDate() == null || in.dueDate().isBlank() ? null : in.dueDate().trim();
        if (dueDate != null) {
            try {
                dueDate = LocalDate.parse(dueDate).toString();
            } catch (Exception e) {
                throw new ApiException(400, "日期格式不正确");
            }
        }
        String dueTime = in.dueTime() == null || in.dueTime().isBlank() ? null : in.dueTime().trim();
        if (dueTime != null) {
            if (dueDate == null) {
                dueTime = null;
            } else {
                try {
                    dueTime = LocalTime.parse(dueTime, DateTimeFormatter.ofPattern("H:mm")).format(DateTimeFormatter.ofPattern("HH:mm"));
                } catch (Exception e) {
                    throw new ApiException(400, "时间格式不正确");
                }
            }
        }
        Long calId = in.calendarId();
        if (calId != null) {
            CalendarRow cal = repo.calendar(calId).orElseThrow(() -> new ApiException(400, "日历不存在"));
            if ("todo".equals(cal.kind())) {
                throw new ApiException(400, "不能选择提醒列表");
            }
        }
        return new TaskInput(title, notes, status, dueDate, dueTime, calId);
    }

    private Map<Long, CalendarRow> calendarMap() {
        Map<Long, CalendarRow> cals = new HashMap<>();
        for (CalendarRow c : repo.calendars()) {
            if (!"todo".equals(c.kind())) {
                cals.put(c.id(), c);
            }
        }
        return cals;
    }

    private Map<String, Object> view(TaskRow t, Map<Long, CalendarRow> cals) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", t.id());
        m.put("title", t.title());
        if (t.notes() != null && !t.notes().isBlank()) {
            m.put("notes", t.notes());
        }
        m.put("status", t.status());
        if (t.dueDate() != null) {
            m.put("dueDate", t.dueDate());
        }
        if (t.dueTime() != null) {
            m.put("dueTime", t.dueTime());
        }
        if (t.calendarId() != null) {
            m.put("calendarId", t.calendarId());
            CalendarRow c = cals.get(t.calendarId());
            if (c != null) {
                m.put("calendarName", c.name());
                m.put("color", c.color() == null ? "#3B6EF5" : c.color());
            }
        }
        if (t.eventId() != null) {
            m.put("eventId", t.eventId());
        }
        m.put("position", t.position());
        return m;
    }
}