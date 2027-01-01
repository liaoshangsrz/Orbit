package com.iooi.dash.api;

import com.iooi.dash.caldav.SyncService;
import com.iooi.dash.ics.EventInput;
import com.iooi.dash.store.Repo;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api")
public class ApiController {

    private final Repo repo;
    private final SyncService sync;
    private final EventService events;
    private final BoardService board;
    private final TodoService todos;

    public ApiController(Repo repo, SyncService sync, EventService events, BoardService board, TodoService todos) {
        this.repo = repo;
        this.sync = sync;
        this.events = events;
        this.board = board;
        this.todos = todos;
    }

    @GetMapping("/health")
    public Map<String, Object> health() {
        return Map.of("ok", true);
    }

    @GetMapping("/caldav/status")
    public Map<String, Object> status() {
        return sync.status();
    }

    public record ConnectReq(String appleId, String appPassword) {
    }

    @PostMapping("/caldav/connect")
    public Map<String, Object> connect(@RequestBody ConnectReq req) throws Exception {
        return sync.connect(req.appleId(), req.appPassword());
    }

    @PostMapping("/caldav/disconnect")
    public Map<String, Object> disconnect() {
        sync.disconnect();
        return sync.status();
    }

    public record ConnectTodoReq(String server, String username, String password) {
    }

    @PostMapping("/caldav/todo/connect")
    public Map<String, Object> connectTodo(@RequestBody ConnectTodoReq req) throws Exception {
        return sync.connectTodo(req.server(), req.username(), req.password());
    }

    @PostMapping("/caldav/todo/disconnect")
    public Map<String, Object> disconnectTodo() {
        sync.disconnectTodo();
        return sync.status();
    }

    public record VisibleReq(boolean visible) {
    }

    @PostMapping("/caldav/calendars/{id}/visible")
    public Map<String, Object> visible(@PathVariable long id, @RequestBody VisibleReq req) {
        repo.updateCalendarVisible(id, req.visible());
        return sync.status();
    }

    public record OrderReq(List<Long> ids) {
    }

    @PostMapping("/caldav/calendars/order")
    public Map<String, Object> reorder(@RequestBody OrderReq req) {
        if (req.ids() != null) {
            int i = 0;
            for (Long id : req.ids()) {
                if (id != null) {
                    repo.updateCalendarSortOrder(id, i++);
                }
            }
        }
        return sync.status();
    }

    public record CalendarReq(String name, String color, String kind) {
    }

    @PostMapping("/caldav/calendars")
    public Map<String, Object> createCalendar(@RequestBody CalendarReq req) throws Exception {
        return sync.createCalendar(req.name(), req.color(), req.kind());
    }

    @PatchMapping("/caldav/calendars/{id}")
    public Map<String, Object> updateCalendar(@PathVariable long id, @RequestBody CalendarReq req) throws Exception {
        return sync.updateCalendar(id, req.name(), req.color());
    }

    @DeleteMapping("/caldav/calendars/{id}")
    public Map<String, Object> deleteCalendar(@PathVariable long id) throws Exception {
        return sync.deleteCalendar(id);
    }

    @PostMapping("/sync")
    public Map<String, Object> syncNow() {
        sync.triggerAsync();
        return sync.status();
    }

    @GetMapping("/events")
    public List<Map<String, Object>> events(@RequestParam long from, @RequestParam long to) {
        return events.list(from, to);
    }

    @PostMapping("/events")
    public Map<String, Object> create(@RequestBody EventInput in) throws Exception {
        return events.create(in);
    }

    @PutMapping("/events/{id}")
    public Map<String, Object> update(@PathVariable long id, @RequestBody EventInput in) throws Exception {
        return events.update(id, in);
    }

    @DeleteMapping("/events/{id}")
    public Map<String, Object> delete(@PathVariable long id) throws Exception {
        events.delete(id);
        return Map.of("ok", true);
    }

    @GetMapping("/board")
    public List<Map<String, Object>> board() {
        return board.list();
    }

    @GetMapping("/todos")
    public List<Map<String, Object>> todos() {
        return todos.list();
    }

    @PostMapping("/todos")
    public Map<String, Object> createTodo(@RequestBody TodoService.TodoInput in) throws Exception {
        return todos.create(in);
    }

    @PutMapping("/todos/{id}")
    public Map<String, Object> updateTodo(@PathVariable long id, @RequestBody TodoService.TodoInput in) throws Exception {
        return todos.update(id, in);
    }

    public record TodoCompletionReq(Boolean done) { }

    @PatchMapping("/todos/{id}/completion")
    public Map<String, Object> completeTodo(@PathVariable long id, @RequestBody TodoCompletionReq in) throws Exception {
        if (in == null || in.done() == null) {
            throw new com.iooi.dash.error.ApiException(400, "缺少完成状态");
        }
        return todos.setDone(id, in.done());
    }

    @DeleteMapping("/todos/{id}")
    public Map<String, Object> deleteTodo(@PathVariable long id) throws Exception {
        todos.delete(id);
        return Map.of("ok", true);
    }

    @PostMapping("/board/tasks")
    public Map<String, Object> createTask(@RequestBody BoardService.TaskInput in) {
        return board.create(in);
    }

    @PutMapping("/board/tasks/{id}")
    public Map<String, Object> updateTask(@PathVariable long id, @RequestBody BoardService.TaskInput in) {
        return board.update(id, in);
    }

    @PostMapping("/board/tasks/{id}/move")
    public Map<String, Object> moveTask(@PathVariable long id, @RequestBody BoardService.MoveReq req) {
        return board.move(id, req);
    }

    @DeleteMapping("/board/tasks/{id}")
    public Map<String, Object> deleteTask(@PathVariable long id) {
        board.delete(id);
        return Map.of("ok", true);
    }
}
