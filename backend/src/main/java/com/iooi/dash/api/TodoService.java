package com.iooi.dash.api;

import com.iooi.dash.caldav.CalDavClient;
import com.iooi.dash.caldav.SyncService;
import com.iooi.dash.error.ApiException;
import com.iooi.dash.ics.IcsService;
import com.iooi.dash.store.Repo;
import com.iooi.dash.store.Repo.CalendarRow;
import com.iooi.dash.store.Repo.TodoRow;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Service
public class TodoService {

    public record TodoInput(Long calendarId, String title, String notes, String location, String dueDate,
                            String dueTime, Integer priority, Boolean done) {
    }

    private final Repo repo;
    private final IcsService ics;
    private final SyncService sync;

    public TodoService(Repo repo, IcsService ics, SyncService sync) {
        this.repo = repo;
        this.ics = ics;
        this.sync = sync;
    }

    public List<Map<String, Object>> list() {
        Map<Long, CalendarRow> cals = new HashMap<>();
        for (CalendarRow c : repo.calendars()) {
            if ("todo".equals(c.kind()) && c.visible()) {
                cals.put(c.id(), c);
            }
        }
        List<Map<String, Object>> out = new ArrayList<>();
        if (cals.isEmpty()) {
            return out;
        }
        for (TodoRow t : repo.activeTodos()) {
            CalendarRow cal = cals.get(t.calendarId());
            if (cal == null) {
                continue;
            }
            out.add(view(t, cal));
        }
        out.sort(Comparator.<Map<String, Object>>comparingInt(m -> Boolean.TRUE.equals(m.get("done")) ? 1 : 0)
                .thenComparing(m -> String.valueOf(m.getOrDefault("dueDate", "9999-99-99")))
                .thenComparing(m -> String.valueOf(m.getOrDefault("dueTime", "99:99")))
                .thenComparing(m -> String.valueOf(m.getOrDefault("title", ""))));
        return out;
    }

    public Map<String, Object> create(TodoInput raw) throws Exception {
        TodoInput in = validate(raw);
        CalendarRow cal = todoCalendar(in.calendarId());
        if (!sync.todoConnected()) {
            throw new ApiException(400, "尚未连接提醒服务器");
        }
        String uid = UUID.randomUUID().toString().replace("-", "").toUpperCase() + "-dash";
        String baseHref = cal.href().endsWith("/") ? cal.href() : cal.href() + "/";
        String href = baseHref + uid + ".ics";
        String icsStr = ics.buildTodo(uid, data(in));
        CalDavClient c = sync.todoClient();
        CalDavClient.PutResult pr = c.put(href, icsStr, null, "*");
        if (pr.status() == 412) {
            throw new ApiException(409, "提醒已存在，请重试");
        }
        String etag = pr.etag() != null && !pr.etag().isBlank() ? pr.etag() : c.getEtag(href);
        IcsService.TodoInfo info = ics.summarizeTodo(icsStr);
        repo.upsertTodo(cal.id(), href, uid, etag, icsStr, info.summary(), info.description(), info.location(),
                info.dueDate(), info.dueTime(), info.priority(), info.done(),
                System.currentTimeMillis());
        TodoRow row = repo.todoByHref(cal.id(), href).orElseThrow();
        return view(row, cal);
    }

    public Map<String, Object> update(long id, TodoInput raw) throws Exception {
        TodoRow row = repo.todo(id).orElseThrow(() -> new ApiException(404, "提醒不存在"));
        if (row.deleted()) {
            throw new ApiException(404, "提醒已被删除");
        }
        CalendarRow cal = todoCalendar(row.calendarId());
        TodoInput in = validate(raw);
        if (!sync.todoConnected()) {
            throw new ApiException(400, "尚未连接提醒服务器");
        }
        String icsStr = ics.applyTodoUpdate(row.rawIcs(), data(in));
        CalDavClient c = sync.todoClient();
        if (in.calendarId() != null && in.calendarId() != row.calendarId()) {
            return move(row, cal, todoCalendar(in.calendarId()), icsStr, c);
        }
        return saveUpdate(row, cal, icsStr, c);
    }

    public Map<String, Object> setDone(long id, boolean done) throws Exception {
        TodoRow row = repo.todo(id).orElseThrow(() -> new ApiException(404, "提醒不存在"));
        if (row.deleted()) {
            throw new ApiException(404, "提醒已被删除");
        }
        CalendarRow cal = todoCalendar(row.calendarId());
        if (!sync.todoConnected()) {
            throw new ApiException(400, "尚未连接提醒服务器");
        }
        if (row.done() == done) {
            return view(row, cal);
        }
        // Update completion on the stored ICS, without replacing title, location, due date or priority.
        String updated = ics.applyTodoCompletion(row.rawIcs(), done);
        return saveUpdate(row, cal, updated, sync.todoClient());
    }

    private Map<String, Object> saveUpdate(TodoRow row, CalendarRow cal, String icsStr, CalDavClient c) throws Exception {
        CalDavClient.PutResult pr = c.put(row.href(), icsStr, row.etag(), null);
        if (pr.status() == 412) {
            sync.triggerAsync();
            throw new ApiException(409, "提醒已在其他设备修改，已刷新，请重试");
        }
        if (pr.status() == 404) {
            repo.markTodoDeleted(row.id());
            throw new ApiException(404, "提醒已在其他设备删除");
        }
        String etag = pr.etag() != null && !pr.etag().isBlank() ? pr.etag() : c.getEtag(row.href());
        IcsService.TodoInfo info = ics.summarizeTodo(icsStr);
        repo.upsertTodo(cal.id(), row.href(), row.uid() != null ? row.uid() : info.uid(), etag, icsStr,
                info.summary(), info.description(), info.location(), info.dueDate(), info.dueTime(),
                info.priority(), info.done(), System.currentTimeMillis());
        TodoRow nr = repo.todoByHref(cal.id(), row.href()).orElseThrow();
        return view(nr, cal);
    }

    private Map<String, Object> move(TodoRow row, CalendarRow from, CalendarRow target,
                                     String icsStr, CalDavClient c) throws Exception {
        IcsService.TodoInfo info = ics.summarizeTodo(icsStr);
        String uid = row.uid() != null && !row.uid().isBlank() ? row.uid() : info.uid();
        if (uid == null || uid.isBlank()) {
            uid = UUID.randomUUID().toString().replace("-", "").toUpperCase() + "-dash";
        }
        String baseHref = target.href().endsWith("/") ? target.href() : target.href() + "/";
        String newHref = baseHref + uid + ".ics";
        CalDavClient.PutResult pr = c.put(newHref, icsStr, null, "*");
        if (pr.status() == 412) {
            throw new ApiException(409, "目标列表已存在同一条提醒");
        }
        if (pr.status() < 200 || pr.status() >= 300) {
            throw new ApiException(502, "移动提醒失败");
        }
        int del = c.delete(row.href(), row.etag());
        if (del != 404 && (del < 200 || del >= 300)) {
            try {
                c.delete(newHref, pr.etag());
            } catch (Exception ignored) {
                // ignore cleanup failure
            }
            sync.triggerAsync();
            throw new ApiException(409, "提醒已在其他设备修改，请重试");
        }
        String etag = pr.etag() != null && !pr.etag().isBlank() ? pr.etag() : c.getEtag(newHref);
        repo.hardDeleteTodo(row.id());
        repo.upsertTodo(target.id(), newHref, uid, etag, icsStr, info.summary(), info.description(),
                info.location(), info.dueDate(), info.dueTime(), info.priority(), info.done(), System.currentTimeMillis());
        TodoRow nr = repo.todoByHref(target.id(), newHref).orElseThrow();
        return view(nr, target);
    }

    public void delete(long id) throws Exception {
        TodoRow row = repo.todo(id).orElseThrow(() -> new ApiException(404, "提醒不存在"));
        if (row.deleted()) {
            return;
        }
        if (!sync.todoConnected()) {
            throw new ApiException(400, "尚未连接提醒服务器");
        }
        CalDavClient c = sync.todoClient();
        int st = c.delete(row.href(), row.etag());
        if (st == 412) {
            sync.triggerAsync();
            throw new ApiException(409, "提醒已在其他设备修改，已刷新，请重试");
        }
        repo.hardDeleteTodo(row.id());
    }

    private CalendarRow todoCalendar(Long id) {
        CalendarRow cal = repo.calendar(id == null ? -1L : id)
                .orElseThrow(() -> new ApiException(400, "请选择提醒列表"));
        if (!"todo".equals(cal.kind())) {
            throw new ApiException(400, "请选择提醒列表");
        }
        return cal;
    }

    private TodoInput validate(TodoInput in) {
        if (in == null) {
            throw new ApiException(400, "请求为空");
        }
        String title = in.title() == null ? "" : in.title().trim();
        if (title.isEmpty()) {
            throw new ApiException(400, "请输入提醒标题");
        }
        if (title.length() > 200) {
            title = title.substring(0, 200);
        }
        String notes = in.notes() == null || in.notes().isBlank() ? null : in.notes().trim();
        if (notes != null && notes.length() > 2000) {
            notes = notes.substring(0, 2000);
        }
        String location = in.location() == null || in.location().isBlank() ? null : in.location().trim();
        if (location != null && location.length() > 500) {
            location = location.substring(0, 500);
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
                    dueTime = LocalTime.parse(dueTime, DateTimeFormatter.ofPattern("H:mm"))
                            .format(DateTimeFormatter.ofPattern("HH:mm"));
                } catch (Exception e) {
                    throw new ApiException(400, "时间格式不正确");
                }
            }
        }
        int priority = in.priority() == null ? 0 : in.priority();
        if (priority < 0 || priority > 9) {
            priority = 0;
        }
        return new TodoInput(in.calendarId(), title, notes, location, dueDate, dueTime,
                priority, Boolean.TRUE.equals(in.done()));
    }

    private IcsService.TodoData data(TodoInput in) {
        return new IcsService.TodoData(in.title(), in.notes(), in.location(), in.dueDate(), in.dueTime(),
                in.priority() == null ? 0 : in.priority(), Boolean.TRUE.equals(in.done()));
    }

    private Map<String, Object> view(TodoRow t, CalendarRow cal) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", t.id());
        m.put("calendarId", cal.id());
        m.put("calendarName", cal.name());
        m.put("color", cal.color() == null ? "#3B6EF5" : cal.color());
        m.put("title", t.summary() == null ? "" : t.summary());
        if (t.description() != null && !t.description().isBlank()) {
            m.put("notes", t.description());
        }
        if (t.location() != null && !t.location().isBlank()) {
            m.put("location", t.location());
        }
        if (t.dueDate() != null) {
            m.put("dueDate", t.dueDate());
        }
        if (t.dueTime() != null) {
            m.put("dueTime", t.dueTime());
        }
        m.put("priority", t.priority());
        m.put("done", t.done());
        return m;
    }
}
