package com.iooi.dash.caldav;

import com.iooi.dash.crypto.CryptoService;
import com.iooi.dash.error.CalDavException;
import com.iooi.dash.ics.IcsService;
import com.iooi.dash.store.Repo;
import com.iooi.dash.store.Repo.CalendarRow;
import com.iooi.dash.store.Repo.EventRow;
import com.iooi.dash.store.Repo.TodoRow;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.net.http.HttpTimeoutException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;

@Service
public class SyncService {

    private static final Logger log = LoggerFactory.getLogger(SyncService.class);

    private final Repo repo;
    private final CryptoService crypto;
    private final IcsService ics;
    private final String defaultBaseUrl;
    private final AtomicBoolean running = new AtomicBoolean(false);
    private final ExecutorService pool = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "dash-sync");
        t.setDaemon(true);
        return t;
    });

    public SyncService(Repo repo, CryptoService crypto, IcsService ics,
                       @Value("${dash.caldav-default-base:https://caldav.icloud.com/}") String defaultBaseUrl) {
        this.repo = repo;
        this.crypto = crypto;
        this.ics = ics;
        this.defaultBaseUrl = defaultBaseUrl;
    }

    public boolean connected() {
        return repo.get("icloud.apple_id") != null && repo.get("icloud.password") != null;
    }

    public CalDavClient client() {
        String appleId = repo.get("icloud.apple_id");
        String password = crypto.decrypt(repo.get("icloud.password"));
        String base = repo.get("icloud.base_url");
        return new CalDavClient(appleId, password, base == null ? defaultBaseUrl : base);
    }

    public boolean todoConnected() {
        return repo.get("todo.base_url") != null && repo.get("todo.username") != null
                && repo.get("todo.password") != null;
    }

    public CalDavClient todoClient() {
        String username = repo.get("todo.username");
        String password = crypto.decrypt(repo.get("todo.password"));
        String base = repo.get("todo.base_url");
        return new CalDavClient(username, password, base);
    }

    public synchronized Map<String, Object> connectTodo(String server, String username, String password) throws Exception {
        String base = server == null ? "" : server.trim();
        String user = username == null ? "" : username.trim();
        String pw = password == null ? "" : password.trim();
        if (base.isEmpty() || user.isEmpty() || pw.isEmpty()) {
            throw new CalDavException(400, "请填写服务器地址、用户名和密码");
        }
        CalDavClient c = new CalDavClient(user, pw, base);
        CalDavClient.Discovery d = c.discover();
        List<CalDavClient.RemoteCalendar> todoCals = d.calendars().stream()
                .filter(rc -> "todo".equals(rc.kind())).toList();
        if (todoCals.isEmpty()) {
            throw new CalDavException(400, "该服务器下没有可用的提醒列表");
        }
        repo.put("todo.base_url", d.baseUrl());
        repo.put("todo.username", user);
        repo.put("todo.password", crypto.encrypt(pw));
        repo.put("todo.principal", d.principalUrl());
        repo.put("todo.home", d.homeUrl());
        repo.remove("todo.last_error");
        mergeTodoCalendars(todoCals);
        triggerAsync();
        return status();
    }

    public synchronized void disconnectTodo() {
        repo.remove("todo.base_url");
        repo.remove("todo.username");
        repo.remove("todo.password");
        repo.remove("todo.principal");
        repo.remove("todo.home");
        repo.remove("todo.last_error");
        for (CalendarRow cal : repo.calendarsByAccount("todo")) {
            repo.deleteTodosByCalendar(cal.id());
            repo.deleteCalendar(cal.id());
        }
    }

    private void mergeTodoCalendars(List<CalDavClient.RemoteCalendar> remote) {
        remote = remote.stream().filter(rc -> "todo".equals(rc.kind())).toList();
        Set<String> remoteHrefs = new HashSet<>();
        int order = 1000;
        for (CalDavClient.RemoteCalendar rc : remote) {
            remoteHrefs.add(rc.href());
            var existing = repo.calendarByHref(rc.href());
            if (existing.isPresent()) {
                repo.updateCalendarMeta(existing.get().id(), rc.name(), rc.color(), "todo");
                if (!"todo".equals(existing.get().kind()) || !"todo".equals(existing.get().account())) {
                    repo.resetCalendarState(existing.get().id());
                }
            } else {
                repo.insertCalendar(rc.href(), rc.name(), rc.color(), order, "todo", "todo");
            }
            order++;
        }
        for (CalendarRow cal : repo.calendarsByAccount("todo")) {
            if (!remoteHrefs.contains(cal.href())) {
                repo.deleteTodosByCalendar(cal.id());
                repo.deleteCalendar(cal.id());
            }
        }
    }

    public synchronized Map<String, Object> connect(String appleId, String appPassword) throws Exception {
        String id = appleId == null ? "" : appleId.trim();
        String pw = appPassword == null ? "" : appPassword.replaceAll("\\s+", "");
        if (id.isEmpty() || pw.isEmpty()) {
            throw new CalDavException(400, "请填写 Apple ID 和 App 专用密码");
        }
        CalDavClient c = new CalDavClient(id, pw, defaultBaseUrl);
        CalDavClient.Discovery d = c.discover();
        List<CalDavClient.RemoteCalendar> eventCals = d.calendars().stream()
                .filter(rc -> rc.kind() == null || "event".equals(rc.kind())).toList();
        if (eventCals.isEmpty()) {
            throw new CalDavException(400, "该 iCloud 账号下没有可用日历");
        }
        repo.put("icloud.apple_id", id);
        repo.put("icloud.password", crypto.encrypt(pw));
        repo.put("icloud.base_url", d.baseUrl());
        repo.put("icloud.principal", d.principalUrl());
        repo.put("icloud.home", d.homeUrl());
        repo.remove("icloud.last_error");

        mergeCalendars(eventCals);
        triggerAsync();
        return status();
    }

    private void mergeCalendars(List<CalDavClient.RemoteCalendar> remote) {
        Set<String> remoteHrefs = new HashSet<>();
        int order = 0;
        for (CalDavClient.RemoteCalendar rc : remote) {
            remoteHrefs.add(rc.href());
            var existing = repo.calendarByHref(rc.href());
            if (existing.isPresent()) {
                repo.updateCalendarMeta(existing.get().id(), rc.name(), rc.color(), "event");
                if (!"event".equals(existing.get().kind()) || !"icloud".equals(existing.get().account())) {
                    repo.resetCalendarState(existing.get().id());
                }
            } else {
                repo.insertCalendar(rc.href(), rc.name(), rc.color(), order, "event", "icloud");
            }
            order++;
        }
        for (CalendarRow cal : repo.calendarsByAccount("icloud")) {
            if (!remoteHrefs.contains(cal.href())) {
                repo.deleteEventsByCalendar(cal.id());
                repo.deleteTodosByCalendar(cal.id());
                repo.deleteCalendar(cal.id());
                repo.detachTasksFromCalendar(cal.id());
            }
        }
    }

    public synchronized Map<String, Object> createCalendar(String rawName, String rawColor, String rawKind) throws Exception {
        String name = rawName == null ? "" : rawName.trim();
        if (name.isEmpty()) {
            throw new CalDavException(400, "请输入列表名称");
        }
        if (name.length() > 100) {
            name = name.substring(0, 100);
        }
        String color = rawColor != null && rawColor.matches("#[0-9a-fA-F]{6}")
                ? rawColor.toUpperCase() : "#3B6EF5";
        boolean todo = "todo".equalsIgnoreCase(rawKind);
        if (todo) {
            if (!todoConnected()) {
                throw new CalDavException(400, "尚未连接提醒服务器");
            }
            String home = repo.get("todo.home");
            if (home == null || home.isBlank()) {
                throw new CalDavException(400, "请重新连接提醒服务器");
            }
            String base = home.endsWith("/") ? home : home + "/";
            String href = base + java.util.UUID.randomUUID().toString().toUpperCase() + "/";
            CalDavClient c = todoClient();
            c.mkcalendar(href, name, color, "VTODO");
            mergeTodoCalendars(c.discover().calendars());
            triggerAsync();
            return status();
        }
        if (!connected()) {
            throw new CalDavException(400, "尚未连接 iCloud 日历");
        }
        String home = repo.get("icloud.home");
        if (home == null || home.isBlank()) {
            throw new CalDavException(400, "请重新连接 iCloud 日历");
        }
        String base = home.endsWith("/") ? home : home + "/";
        String href = base + java.util.UUID.randomUUID().toString().toUpperCase() + "/";
        CalDavClient c = client();
        c.mkcalendar(href, name, color);
        CalDavClient.Discovery d = c.discover();
        mergeCalendars(d.calendars());
        triggerAsync();
        return status();
    }

    public synchronized Map<String, Object> updateCalendar(long id, String rawName, String rawColor) throws Exception {
        CalendarRow cal = repo.calendar(id).orElseThrow(() -> new CalDavException(404, "列表不存在"));
        String name = rawName == null ? "" : rawName.trim();
        if (name.isEmpty()) {
            throw new CalDavException(400, "请输入列表名称");
        }
        if (name.length() > 100) {
            name = name.substring(0, 100);
        }
        String color = rawColor != null && rawColor.matches("#[0-9a-fA-F]{6}")
                ? rawColor.toUpperCase() : (cal.color() == null ? "#3B6EF5" : cal.color());
        boolean todo = "todo".equals(cal.account());
        if (todo) {
            if (!todoConnected()) {
                throw new CalDavException(400, "尚未连接提醒服务器");
            }
            todoClient().proppatch(cal.href(), name, color);
        } else {
            if (!connected()) {
                throw new CalDavException(400, "尚未连接 iCloud 日历");
            }
            client().proppatch(cal.href(), name, color);
        }
        repo.updateCalendarMeta(cal.id(), name, color, cal.kind());
        triggerAsync();
        return status();
    }

    public synchronized Map<String, Object> deleteCalendar(long id) throws Exception {
        CalendarRow cal = repo.calendar(id).orElseThrow(() -> new CalDavException(404, "列表不存在"));
        boolean todo = "todo".equals(cal.account());
        if (todo) {
            if (!todoConnected()) {
                throw new CalDavException(400, "尚未连接提醒服务器");
            }
            if (repo.calendarsByAccount("todo").size() <= 1) {
                throw new CalDavException(400, "至少保留一个提醒列表");
            }
            todoClient().deleteCollection(cal.href());
            repo.deleteTodosByCalendar(id);
            repo.deleteCalendar(id);
            triggerAsync();
            return status();
        }
        if (!connected()) {
            throw new CalDavException(400, "尚未连接 iCloud 日历");
        }
        if (repo.calendarsByAccount("icloud").size() <= 1) {
            throw new CalDavException(400, "至少保留一个日历");
        }
        client().deleteCollection(cal.href());
        repo.deleteEventsByCalendar(id);
        repo.deleteTodosByCalendar(id);
        repo.deleteCalendar(id);
        repo.detachTasksFromCalendar(id);
        return status();
    }

    public synchronized void disconnect() {
        repo.remove("icloud.apple_id");
        repo.remove("icloud.password");
        repo.remove("icloud.base_url");
        repo.remove("icloud.principal");
        repo.remove("icloud.home");
        repo.remove("icloud.last_error");
        repo.remove("icloud.last_sync_at");
        for (CalendarRow cal : repo.calendarsByAccount("icloud")) {
            repo.deleteEventsByCalendar(cal.id());
            repo.deleteTodosByCalendar(cal.id());
            repo.deleteCalendar(cal.id());
        }
    }

    public Map<String, Object> status() {
        Map<String, Object> m = new LinkedHashMap<>();
        boolean conn = connected();
        m.put("connected", conn);
        if (conn) {
            m.put("appleId", repo.get("icloud.apple_id"));
        }
        m.put("syncing", running.get());
        Long last = parseLong(repo.get("icloud.last_sync_at"));
        if (last != null) {
            m.put("lastSyncAt", last);
        }
        String err = repo.get("icloud.last_error");
        if (err != null && !err.isBlank()) {
            m.put("lastError", err);
        }
        List<Map<String, Object>> cals = new ArrayList<>();
        List<Map<String, Object>> todoCals = new ArrayList<>();
        for (CalendarRow c : repo.calendars()) {
            Map<String, Object> cm = new LinkedHashMap<>();
            cm.put("id", c.id());
            cm.put("name", c.name());
            cm.put("color", c.color() == null ? "#3B6EF5" : c.color());
            cm.put("visible", c.visible());
            if ("todo".equals(c.kind()) && "todo".equals(c.account())) {
                todoCals.add(cm);
            } else if ("icloud".equals(c.account())) {
                cals.add(cm);
            }
        }
        m.put("calendars", cals);
        m.put("todoCalendars", todoCals);
        boolean tConn = todoConnected();
        m.put("todoConnected", tConn);
        if (tConn) {
            m.put("todoServer", repo.get("todo.base_url"));
            m.put("todoUser", repo.get("todo.username"));
        }
        String tErr = repo.get("todo.last_error");
        if (tErr != null && !tErr.isBlank()) {
            m.put("todoLastError", tErr);
        }
        return m;
    }

    public void triggerAsync() {
        if (!connected() && !todoConnected()) {
            return;
        }
        try {
            pool.submit(this::syncNow);
        } catch (Exception e) {
            log.warn("submit sync failed", e);
        }
    }

    @Scheduled(fixedDelayString = "${dash.sync-interval:60000}", initialDelay = 8000)
    public void scheduled() {
        if (connected() || todoConnected()) {
            pool.submit(this::syncNow);
        }
    }

    public void syncNow() {
        if (!connected() && !todoConnected()) {
            return;
        }
        if (!running.compareAndSet(false, true)) {
            return;
        }
        try {
            Exception iCloudError = null;
            Exception todoError = null;

            if (connected()) {
                try {
                    CalDavClient c = client();
                    List<CalDavClient.RemoteCalendar> eventCals = c.discover().calendars().stream()
                            .filter(rc -> rc.kind() == null || "event".equals(rc.kind())).toList();
                    mergeCalendars(eventCals);
                    for (CalendarRow cal : repo.calendarsByAccount("icloud")) {
                        try {
                            syncCalendar(c, cal);
                        } catch (Exception e) {
                            if (iCloudError == null) {
                                iCloudError = e;
                            }
                            log.warn("sync calendar {} failed: {}", cal.name(), e.toString());
                        }
                    }
                } catch (Exception e) {
                    iCloudError = e;
                    log.warn("icloud sync failed: {}", e.toString());
                }
            }

            if (todoConnected()) {
                try {
                    CalDavClient tc = todoClient();
                    mergeTodoCalendars(tc.discover().calendars());
                    for (CalendarRow cal : repo.calendarsByAccount("todo")) {
                        try {
                            syncTodoCalendar(tc, cal);
                        } catch (Exception e) {
                            if (todoError == null) {
                                todoError = e;
                            }
                            log.warn("sync todo list {} failed: {}", cal.name(), e.toString());
                        }
                    }
                } catch (Exception e) {
                    todoError = e;
                    log.warn("todo sync failed: {}", e.toString());
                }
            }

            if (connected()) {
                if (iCloudError != null) {
                    repo.put("icloud.last_error", friendly(iCloudError));
                } else {
                    repo.remove("icloud.last_error");
                }
                repo.put("icloud.last_sync_at", String.valueOf(System.currentTimeMillis()));
            }
            if (todoConnected()) {
                if (todoError != null) {
                    repo.put("todo.last_error", friendly(todoError));
                } else {
                    repo.remove("todo.last_error");
                }
            }
        } finally {
            running.set(false);
        }
    }

    private void syncTodoCalendar(CalDavClient c, CalendarRow cal) throws Exception {
        if (cal.syncToken() == null || cal.syncToken().isBlank()) {
            fullSyncTodo(c, cal);
            return;
        }
        CalDavClient.SyncResult sr;
        try {
            sr = c.sync(cal.href(), cal.syncToken());
        } catch (CalDavException e) {
            int st = e.status();
            if (st == 400 || st == 403 || st == 404 || st == 409 || st == 412 || st == 501) {
                fullSyncTodo(c, cal);
                return;
            }
            throw e;
        }
        for (String href : sr.deleted()) {
            repo.markTodoDeletedByHref(cal.id(), href);
        }
        List<String> todo = new ArrayList<>();
        for (CalDavClient.Change ch : sr.changes()) {
            var local = repo.todoByHref(cal.id(), ch.href());
            if (local.isPresent() && !local.get().deleted() && Objects.equals(local.get().etag(), ch.etag())) {
                continue;
            }
            todo.add(ch.href());
        }
        for (int i = 0; i < todo.size(); i += 40) {
            List<String> batch = todo.subList(i, Math.min(todo.size(), i + 40));
            List<CalDavClient.RemoteResource> resources = c.multiget(cal.href(), new ArrayList<>(batch));
            for (CalDavClient.RemoteResource rr : resources) {
                saveRemoteTodo(cal.id(), rr);
            }
        }
        long now = System.currentTimeMillis();
        repo.updateCalendarState(cal.id(), cal.ctag(),
                sr.token() == null || sr.token().isBlank() ? null : sr.token(), now);
    }

    private void fullSyncTodo(CalDavClient c, CalendarRow cal) throws Exception {
        CalDavClient.CalState st = c.getState(cal.href());
        if (cal.ctag() != null && st.ctag() != null && cal.ctag().equals(st.ctag())) {
            repo.updateCalendarState(cal.id(), st.ctag(),
                    st.syncToken() == null ? cal.syncToken() : st.syncToken(), System.currentTimeMillis());
            return;
        }
        List<CalDavClient.RemoteResource> resources = c.calendarQueryAll(cal.href(), "VTODO");
        Set<String> seen = new HashSet<>();
        for (CalDavClient.RemoteResource rr : resources) {
            saveRemoteTodo(cal.id(), rr);
            seen.add(rr.href());
        }
        for (TodoRow td : repo.todosByCalendar(cal.id())) {
            if (!td.deleted() && !seen.contains(td.href())) {
                repo.markTodoDeleted(td.id());
            }
        }
        repo.updateCalendarState(cal.id(), st.ctag(),
                st.syncToken() == null || st.syncToken().isBlank() ? null : st.syncToken(),
                System.currentTimeMillis());
    }

    private void saveRemoteTodo(long calendarId, CalDavClient.RemoteResource rr) {
        long now = System.currentTimeMillis();
        try {
            IcsService.TodoInfo ti = ics.summarizeTodo(rr.ics());
            repo.upsertTodo(calendarId, rr.href(), ti.uid(), rr.etag(), rr.ics(),
                    ti.summary(), ti.description(), ti.location(), ti.dueDate(), ti.dueTime(),
                    ti.priority(), ti.done(), now);
        } catch (Exception e) {
            log.warn("cannot parse todo at {}: {}", rr.href(), e.getMessage());
            repo.upsertTodo(calendarId, rr.href(), null, rr.etag(), rr.ics(),
                    "（无法解析的提醒）", null, null, null, null, 0, false, now);
        }
    }

    private void syncCalendar(CalDavClient c, CalendarRow cal) throws Exception {
        if (cal.syncToken() == null || cal.syncToken().isBlank()) {
            fullSync(c, cal);
            return;
        }
        CalDavClient.SyncResult sr;
        try {
            sr = c.sync(cal.href(), cal.syncToken());
        } catch (CalDavException e) {
            int st = e.status();
            if (st == 400 || st == 403 || st == 404 || st == 409 || st == 412 || st == 501) {
                fullSync(c, cal);
                return;
            }
            throw e;
        }
        for (String href : sr.deleted()) {
            repo.markEventDeletedByHref(cal.id(), href);
        }
        List<String> todo = new ArrayList<>();
        for (CalDavClient.Change ch : sr.changes()) {
            var local = repo.eventByHref(cal.id(), ch.href());
            if (local.isPresent() && !local.get().deleted() && Objects.equals(local.get().etag(), ch.etag())) {
                continue;
            }
            todo.add(ch.href());
        }
        for (int i = 0; i < todo.size(); i += 40) {
            List<String> batch = todo.subList(i, Math.min(todo.size(), i + 40));
            List<CalDavClient.RemoteResource> resources = c.multiget(cal.href(), new ArrayList<>(batch));
            for (CalDavClient.RemoteResource rr : resources) {
                saveRemote(cal.id(), rr);
            }
        }
        long now = System.currentTimeMillis();
        repo.updateCalendarState(cal.id(), cal.ctag(),
                sr.token() == null || sr.token().isBlank() ? null : sr.token(), now);
    }

    private void fullSync(CalDavClient c, CalendarRow cal) throws Exception {
        CalDavClient.CalState st = c.getState(cal.href());
        if (cal.ctag() != null && st.ctag() != null && cal.ctag().equals(st.ctag())) {
            repo.updateCalendarState(cal.id(), st.ctag(),
                    st.syncToken() == null ? cal.syncToken() : st.syncToken(), System.currentTimeMillis());
            return;
        }
        List<CalDavClient.RemoteResource> resources = c.calendarQueryAll(cal.href());
        Set<String> seen = new HashSet<>();
        for (CalDavClient.RemoteResource rr : resources) {
            saveRemote(cal.id(), rr);
            seen.add(rr.href());
        }
        for (EventRow ev : repo.eventsByCalendar(cal.id())) {
            if (!ev.deleted() && !seen.contains(ev.href())) {
                repo.markEventDeleted(ev.id());
            }
        }
        repo.updateCalendarState(cal.id(), st.ctag(),
                st.syncToken() == null || st.syncToken().isBlank() ? null : st.syncToken(),
                System.currentTimeMillis());
    }

    private void saveRemote(long calendarId, CalDavClient.RemoteResource rr) {
        long now = System.currentTimeMillis();
        try {
            IcsService.SummaryInfo si = ics.summarize(rr.ics());
            repo.upsertEvent(calendarId, rr.href(), si.uid(), rr.etag(), rr.ics(),
                    si.summary(), si.location(), si.description(), si.allDay(),
                    si.start(), si.end(), si.allDayStart(), si.allDayEnd(), si.recurring(), now);
        } catch (Exception e) {
            log.warn("cannot parse ics at {}: {}", rr.href(), e.getMessage());
            repo.upsertEvent(calendarId, rr.href(), null, rr.etag(), rr.ics(),
                    "（无法解析的日程）", null, null, false, null, null, null, null, false, now);
        }
    }

    private Long parseLong(String s) {
        if (s == null || s.isBlank()) {
            return null;
        }
        try {
            return Long.parseLong(s.trim());
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private String friendly(Exception e) {
        if (e instanceof CalDavException ce) {
            return ce.getMessage();
        }
        if (e instanceof HttpTimeoutException) {
            return "连接 iCloud 超时，请稍后重试";
        }
        if (e instanceof IOException) {
            return "无法连接 iCloud，请检查服务器网络";
        }
        String msg = e.getMessage();
        return msg == null || msg.isBlank() ? "同步失败" : msg;
    }
}