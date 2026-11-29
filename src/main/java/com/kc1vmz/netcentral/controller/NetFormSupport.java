package com.kc1vmz.netcentral.controller;

/*
    Net Central
    Copyright (c) 2025, 2026 John Rokicki KC1VMZ

    This program is free software: you can redistribute it and/or modify
    it under the terms of the GNU General Public License as published by
    the Free Software Foundation, either version 3 of the License, or
    (at your option) any later version.

    This program is distributed in the hope that it will be useful,
    but WITHOUT ANY WARRANTY; without even the implied warranty of
    MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
    GNU General Public License for more details.

    You should have received a copy of the GNU General Public License
    along with this program.  If not, see <https://www.gnu.org/licenses/>.

    http://www.kc1vmz.com
*/

import com.kc1vmz.netcentral.accessor.NetSchedulerAccessor;
import com.kc1vmz.netcentral.net.ScheduleModels.Schedule;
import com.kc1vmz.netcentral.net.ScheduleModels.Type;
import java.time.DayOfWeek;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.TreeSet;
import org.springframework.ui.Model;

final class NetFormSupport {
    private NetFormSupport() {}
    static void scheduleFields(Model model, NetSchedulerAccessor schedules) {
        model.addAttribute("defaultTimezone", schedules.defaultTimezone());
        var timezones = new TreeSet<>(ZoneId.getAvailableZoneIds());
        timezones.add(schedules.defaultTimezone());
        if (model.getAttribute("schedule") instanceof Schedule schedule)
            timezones.add(schedule.timezone());
        model.addAttribute("timezones", timezones);
        Schedule schedule = (Schedule) model.getAttribute("schedule");
        var anchor = schedule == null ? LocalDateTime.now(ZoneId.of(schedules.defaultTimezone())) : schedule.firstStart();
        model.addAttribute("startTime", anchor.toLocalTime().withSecond(0).withNano(0).toString());
        model.addAttribute("weekday", anchor.getDayOfWeek().getValue());
        model.addAttribute("monthDay", schedule != null && schedule.type() == Type.MONTHLY_DAY && schedule.ordinal() == 6 ? "LAST" : Integer.toString(anchor.getDayOfMonth()));
        model.addAttribute("weekdays", List.of(DayOfWeek.SUNDAY, DayOfWeek.MONDAY, DayOfWeek.TUESDAY,
                DayOfWeek.WEDNESDAY, DayOfWeek.THURSDAY, DayOfWeek.FRIDAY, DayOfWeek.SATURDAY));
    }
}
