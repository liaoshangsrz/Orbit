package com.iooi.dash.ics;

public record EventInput(Long calendarId, String summary, Long start, Long end, Boolean allDay,
                         String allDayStart, String allDayEnd, String location, String description) {
}