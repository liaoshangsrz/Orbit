package com.iooi.dash.api;

import com.iooi.dash.caldav.CalDavClient;
import com.iooi.dash.caldav.SyncService;
import com.iooi.dash.error.ApiException;
import com.iooi.dash.ics.EventInput;
import com.iooi.dash.ics.IcsService;
import com.iooi.dash.store.Repo;
import com.iooi.dash.store.Repo.CalendarRow;
import com.iooi.dash.store.Repo.EventRow;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

@Service
public class EventService {

    private final Repo repo;
    private final IcsService ics;
    private final SyncService sync;

    public EventService(Repo repo, IcsService ics, SyncService sync) {
        this.repo = repo;
        this.ics = ics;
        this.sync = sync;
    }

    private record ParsedEvent(EventRow row, IcsService.SummaryInfo info) {
    }

    public List<Map<String, Object>> list(long from, long to) {
        List<Map<String, Object>> out = new ArrayList<>();
        Map<Long, CalendarRow> visible = new HashMap<>();
        for (CalendarRow c : repo.calendars()) {
            if (c.visible() && !"todo".equals(c.kind())) {
                visible.put(c.id(), c);
            }
        }
        if (visible.isEmpty()) {
            return out;
        }
        List<ParsedEvent> items = new ArrayList<>();
        Map<String, Set<Long>> overrides = new HashMap<>();
        Set<String> seenUids = new HashSet<>();
        for (EventRow row : repo.activeEvents()) {
            if (!visible.containsKey(row.calendarId()) || row.rawIcs() == null) {
                continue;
            }
            try {
                IcsService.SummaryInfo info = ics.summarize(row.rawIcs());
                if (info.uid() != null && !info.uid().isBlank()
                        && !seenUids.add(row.calendarId() + "|" + info.uid())) {
                    continue;
                }
                items.add(new ParsedEvent(row, info));
                if (info.recurrenceId() != null && info.uid() != null) {
                    overrides.computeIfAbsent(info.uid(), k -> new HashSet<>()).add(info.recurrenceId());
                }
            } catch (Exception ignored) {
            }
        }
        for (ParsedEvent pe : items) {
            EventRow row = pe.row();
            CalendarRow cal = visible.get(row.calendarId());
            IcsService.SummaryInfo info = pe.info();
            if (info.recurrenceId() != null) {
                if (overlaps(info.start(), info.end(), from, to)) {
                    out.add(base(row, info, cal, info.start(), info.end(), info.allDay(),
                            info.allDayStart(), info.allDayEnd(), true, info.recurrenceId()));
                }
            } else if (info.recurring()) {
                Set<Long> skip = info.uid() == null ? null : overrides.get(info.uid());
                for (IcsService.Occurrence o : ics.expand(row.rawIcs(), from, to)) {
                    if (o.recurrenceId() == null && skip != null && skip.contains(o.start())) {
                        continue;
                    }
                    out.add(base(row, info, cal, o.start(), o.end(), o.allDay(),
                            o.allDayStart(), o.allDayEnd(), o.recurring(), o.recurrenceId()));
                }
            } else if (overlaps(info.start(), info.end(), from, to)) {
                out.add(base(row, info, cal, info.start(), info.end(), info.allDay(),
                        info.allDayStart(), info.allDayEnd(), false, null));
            }
        }
        out.sort(Comparator.<Map<String, Object>>comparingLong(m -> ((Number) m.get("start")).longValue())
                .thenComparing(m -> String.valueOf(m.getOrDefault("summary", ""))));
        return out;
    }

    public Map<String, Object> create(EventInput rawIn) throws Exception {
        EventInput in = validate(rawIn);
        CalendarRow cal = repo.calendar(in.calendarId() == null ? -1L : in.calendarId())
                .orElseThrow(() -> new ApiException(400, "请选择日历"));
        if (!sync.connected()) {
            throw new ApiException(400, "尚未连接 iCloud 日历");
        }
        String uid = UUID.randomUUID().toString().replace("-", "").toUpperCase() + "-dash";
        String baseHref = cal.href().endsWith("/") ? cal.href() : cal.href() + "/";
        String href = baseHref + canonicalHref(uid) + ".ics";
        String icsStr = ics.buildNew(uid, in);
        CalDavClient c = sync.client();
        CalDavClient.PutResult pr = c.put(href, icsStr, null, "*");
        if (pr.status() == 412) {
            throw new ApiException(409, "日程已存在，请重试");
        }
        String etag = pr.etag() != null && !pr.etag().isBlank() ? pr.etag() : c.getEtag(href);
        IcsService.SummaryInfo info = ics.summarize(icsStr);
        repo.upsertEvent(cal.id(), href, uid, etag, icsStr, info.summary(), info.location(), info.description(),
                info.allDay(), info.start(), info.end(), info.allDayStart(), info.allDayEnd(), info.recurring(),
                System.currentTimeMillis());
        EventRow row = repo.eventByHref(cal.id(), href).orElseThrow();
        return base(row, info, cal, info.start(), info.end(), info.allDay(),
                info.allDayStart(), info.allDayEnd(), false, null);
    }

    public Map<String, Object> update(long id, EventInput rawIn) throws Exception {
        EventRow row = repo.event(id).orElseThrow(() -> new ApiException(404, "日程不存在"));
        if (row.deleted()) {
            throw new ApiException(404, "日程已被删除");
        }
        CalendarRow cal = repo.calendar(row.calendarId()).orElseThrow(() -> new ApiException(404, "日历不存在"));
        EventInput in = validate(rawIn);
        if (in.calendarId() != null && in.calendarId() != row.calendarId()) {
            throw new ApiException(400, "暂不支持移动日历");
        }
        if (!sync.connected()) {
            throw new ApiException(400, "尚未连接 iCloud 日历");
        }
        String icsStr = ics.applyUpdate(row.rawIcs(), in);
        CalDavClient c = sync.client();
        String href = canonicalHref(row.href());
        CalDavClient.PutResult pr = c.put(href, icsStr, row.etag(), null);
        if (pr.status() == 412) {
            sync.triggerAsync();
            throw new ApiException(409, "日程已在其他设备修改，已刷新，请重试");
        }
        if (pr.status() == 404) {
            repo.markEventDeleted(row.id());
            throw new ApiException(404, "日程已在其他设备删除");
        }
        String etag = pr.etag() != null && !pr.etag().isBlank() ? pr.etag() : c.getEtag(href);
        IcsService.SummaryInfo info = ics.summarize(icsStr);
        repo.upsertEvent(cal.id(), href, row.uid() != null ? row.uid() : info.uid(), etag, icsStr,
                info.summary(), info.location(), info.description(), info.allDay(),
                info.start(), info.end(), info.allDayStart(), info.allDayEnd(), info.recurring(),
                System.currentTimeMillis());
        EventRow nr = repo.eventByHref(cal.id(), href).orElseThrow();
        return base(nr, info, cal, info.start(), info.end(), info.allDay(),
                info.allDayStart(), info.allDayEnd(), info.recurring(), info.recurrenceId());
    }

    public void delete(long id) throws Exception {
        EventRow row = repo.event(id).orElseThrow(() -> new ApiException(404, "日程不存在"));
        if (row.deleted()) {
            return;
        }
        if (!sync.connected()) {
            throw new ApiException(400, "尚未连接 iCloud 日历");
        }
        CalDavClient c = sync.client();
        int st = c.delete(canonicalHref(row.href()), row.etag());
        if (st == 412) {
            sync.triggerAsync();
            throw new ApiException(409, "日程已在其他设备修改，已刷新，请重试");
        }
        repo.hardDeleteEvent(row.id());
    }

    private static String canonicalHref(String href) {
        return href == null ? null : href.replace("@", "%40");
    }

    private EventInput validate(EventInput in) {
        if (in == null) {
            throw new ApiException(400, "请求为空");
        }
        String summary = in.summary() == null ? "" : in.summary().trim();
        if (summary.isEmpty()) {
            throw new ApiException(400, "请输入日程标题");
        }
        if (summary.length() > 500) {
            summary = summary.substring(0, 500);
        }
        String location = in.location() == null || in.location().isBlank() ? null : in.location().trim();
        String description = in.description() == null || in.description().isBlank() ? null : in.description().trim();
        if (location != null && location.length() > 500) {
            location = location.substring(0, 500);
        }
        if (description != null && description.length() > 5000) {
            description = description.substring(0, 5000);
        }
        boolean allDay = Boolean.TRUE.equals(in.allDay());
        if (allDay) {
            if (in.allDayStart() == null || in.allDayStart().isBlank()) {
                throw new ApiException(400, "请选择日期");
            }
            LocalDate s;
            LocalDate e;
            try {
                s = LocalDate.parse(in.allDayStart());
                e = in.allDayEnd() == null || in.allDayEnd().isBlank() ? s.plusDays(1) : LocalDate.parse(in.allDayEnd());
            } catch (Exception ex) {
                throw new ApiException(400, "日期格式不正确");
            }
            if (!e.isAfter(s)) {
                e = s.plusDays(1);
            }
            return new EventInput(in.calendarId(), summary, null, null, true,
                    s.toString(), e.toString(), location, description);
        }
        if (in.start() == null || in.end() == null) {
            throw new ApiException(400, "请选择时间");
        }
        if (in.end() <= in.start()) {
            throw new ApiException(400, "结束时间需晚于开始时间");
        }
        return new EventInput(in.calendarId(), summary, in.start(), in.end(), false,
                null, null, location, description);
    }

    private Map<String, Object> base(EventRow row, IcsService.SummaryInfo info, CalendarRow cal,
                                     long start, long end, boolean allDay, String allDayStart, String allDayEnd,
                                     boolean recurring, Long recurrenceId) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("eventId", row.id());
        m.put("calendarId", cal.id());
        m.put("calendarName", cal.name());
        m.put("color", cal.color() == null ? "#3B6EF5" : cal.color());
        m.put("summary", info.summary() == null ? "" : info.summary());
        if (info.location() != null && !info.location().isBlank()) {
            m.put("location", info.location());
        }
        if (info.description() != null && !info.description().isBlank()) {
            m.put("description", info.description());
        }
        m.put("start", start);
        m.put("end", end);
        m.put("allDay", allDay);
        if (allDay) {
            String ads = allDayStart;
            String ade = allDayEnd;
            if (ads == null || ade == null) {
                LocalDate sd = toLocalDate(start);
                LocalDate ed = toLocalDate(end);
                if (!ed.isAfter(sd)) {
                    ed = sd.plusDays(1);
                }
                ads = sd.toString();
                ade = ed.toString();
            }
            m.put("allDayStart", ads);
            m.put("allDayEnd", ade);
        }
        m.put("recurring", recurring);
        if (recurrenceId != null) {
            m.put("recurrenceId", recurrenceId);
        }
        return m;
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