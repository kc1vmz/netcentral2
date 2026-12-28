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

import com.kc1vmz.netcentral.communication.DigiPath;
import jakarta.servlet.http.HttpServletResponse;
import java.time.LocalDateTime;
import java.util.*;
import java.util.stream.Collectors;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import com.kc1vmz.netcentral.accessor.NetSchedulerAccessor;
import com.kc1vmz.netcentral.communication.CommunicationService;
import com.kc1vmz.netcentral.net.ScheduleModels.*;

@Controller
public class SchedulePageController {
    private final NetSchedulerAccessor schedules;
    private final CommunicationService communications;
    private final com.kc1vmz.netcentral.accessor.NetAccessor nets;

    public SchedulePageController(NetSchedulerAccessor schedules, CommunicationService communications, com.kc1vmz.netcentral.accessor.NetAccessor nets) {
        this.nets = nets;
        this.schedules = schedules;
        this.communications = communications;
    }

    @GetMapping("/schedules")
    public String list(Model model) {
        return "redirect:/nets";
    }

    @GetMapping("/schedules/new")
    public String create(Model model) {
        model.addAttribute("net", null);
        model.addAttribute("snapshot", null);
        model.addAttribute("editorMode", "CREATE");
        model.addAttribute("detail", null);
        model.addAttribute("schedule", null);
        model.addAttribute("options", com.fasterxml.jackson.databind.node.JsonNodeFactory.instance.objectNode());
        configure(model);
        return "net-edit";
    }

    private void configure(Model model) {
        model.addAttribute("mapSettings", nets.map());
        model.addAttribute("instances", communications.routeChoices());
        NetFormSupport.scheduleFields(model, schedules);
    }

    @GetMapping("/schedules/{id}")
    public String detail(@PathVariable String id, Model model) {
        model.addAttribute("detail", schedules.detail(id));
        NetMonitorNavigation.populate(model, nets, schedules, "/schedules/" + id);
        return "schedule";
    }

    @GetMapping("/schedules/{id}/edit")
    public String edit(@PathVariable String id, Model model) {
        var detail = schedules.detail(id);
        if (!detail.canManage())
            throw new AccessDeniedException("Schedule owner required");
        model.addAttribute("detail", detail);
        model.addAttribute("schedule", detail.schedule());
        model.addAttribute("net", detail.schedule());
        model.addAttribute("snapshot", detail);
        model.addAttribute("editorMode", "SCHEDULE");
        model.addAttribute("options", schedules.options(id));
        configure(model);
        return "net-edit";
    }

    @GetMapping("/schedules/{id}/options")
    public String options(@PathVariable String id, Model model) {
        var detail = schedules.detail(id);
        if (!detail.canManage())
            throw new AccessDeniedException("Schedule owner required");
        model.addAttribute("net", detail.schedule());
        model.addAttribute("options", schedules.options(id));
        model.addAttribute("scheduleOptions", true);
        return "net-options";
    }

    @PostMapping("/schedules/{id}/options")
    public String options(@PathVariable String id, @RequestParam long version,
            @RequestParam Map<String, String> values) {
        var data = com.fasterxml.jackson.databind.node.JsonNodeFactory.instance.objectNode();
        for (String field : List.of("announce", "checkinReminder", "questionReminder", "participantInviteAllowed"))
            data.put(field, values.containsKey(field));
        DigiPath.form(values, data);
        if (values.containsKey("bulletinId")) data.put("bulletinId", values.get("bulletinId"));
        data.put("checkinMessage", values.getOrDefault("checkinMessage", "Check in with CI"));
        data.put("symbolTableId", values.getOrDefault("symbolTableId", "/"));
        data.put("symbolTableCode", values.getOrDefault("symbolTableCode", "n"));
        if (!values.getOrDefault("lat", "").isBlank() || !values.getOrDefault("lon", "").isBlank()) {
            data.put("lat", Double.parseDouble(values.get("lat")));
            data.put("lon", Double.parseDouble(values.get("lon")));
        }
        schedules.options(id, data, version);
        return "redirect:/schedules/" + id;
    }

    @PostMapping("/schedules/save")
    public String save(@RequestParam(defaultValue = "") String id, @RequestParam String callsign,
            @RequestParam String name, @RequestParam(defaultValue = "") String description,
            @RequestParam(defaultValue = "") String voiceFrequency,
            @RequestParam(defaultValue = "false") boolean open,
            @RequestParam(defaultValue = "false") boolean privateNet,
            @RequestParam Type type, @RequestParam String timezone, @RequestParam(required = false) LocalDateTime firstStart,
            @RequestParam int durationHours,
            @RequestParam(defaultValue = "1") int ordinal, @RequestParam(defaultValue = "false") boolean enabled,
            @RequestParam(defaultValue = "-1") Long version, @RequestParam String communicationMode,
            @RequestParam(required = false) Set<String> communicationInstanceIds,
            @RequestParam(defaultValue = "-1") Long routingVersion,
            @RequestParam(defaultValue = "") String expectedParticipants,
            @RequestParam Map<String, String> values, @RequestParam double lat, @RequestParam double lon) {
        if (durationHours < 1 || durationHours > 168)
            throw com.kc1vmz.netcentral.operations.OperationsStore.bad("Choose a whole number of hours from 1 to 168");
        int duration = durationHours * 60;
        boolean recurrenceControls = type != Type.ONE_TIME_ONLY && values.containsKey("startTime");
        if (recurrenceControls) {
            try {
                var time = java.time.LocalTime.parse(values.get("startTime"));
                var zone = java.time.ZoneId.of(timezone);
                Schedule previous = id.isBlank() ? null : schedules.detail(id).schedule();
                int day = type == Type.MONTHLY_DAY ? ("LAST".equals(values.get("monthDay")) ? 31 : Integer.parseInt(values.get("monthDay"))) : 1;
                if (day < 1 || day > 31) throw new IllegalArgumentException();
                int weekday = type == Type.WEEKLY || type == Type.MONTHLY_RELATIVE ? Integer.parseInt(values.get("weekday")) : 1;
                var weekDay = java.time.DayOfWeek.of(weekday);
                if (type == Type.MONTHLY_DAY) ordinal = "LAST".equals(values.get("monthDay")) ? 6 : 1;
                // January represents every numbered month day, including 29–31.
                var date = java.time.LocalDate.now(zone).withDayOfYear(1);
                if (type == Type.MONTHLY_DAY) date = date.withDayOfMonth(day);
                if (type == Type.WEEKLY || type == Type.MONTHLY_RELATIVE)
                    date = date.with(java.time.temporal.TemporalAdjusters.nextOrSame(weekDay));
                firstStart = date.atTime(time);
                // Retain the existing anchor/cursor when only unrelated fields change.
                if (previous != null && previous.type() == type && previous.timezone().equals(timezone)
                        && previous.firstStart().toLocalTime().equals(time) && previous.ordinal() == ordinal
                        && (type != Type.MONTHLY_DAY || previous.firstStart().getDayOfMonth() == day)
                        && (!(type == Type.WEEKLY || type == Type.MONTHLY_RELATIVE) || previous.firstStart().getDayOfWeek() == weekDay))
                    firstStart = previous.firstStart();
            } catch (java.time.DateTimeException | IllegalArgumentException invalid) {
                throw com.kc1vmz.netcentral.operations.OperationsStore.bad("Choose a valid schedule day, time, and time zone");
            }
        }
        var expected = Arrays.stream(expectedParticipants.split("[,\\s]+")).filter(s -> !s.isBlank())
                .collect(Collectors.toSet());
        Edit edit = new Edit(callsign, name, description, voiceFrequency, open, privateNet, type, timezone, firstStart,
                duration, ordinal, enabled, version,
                communicationMode, communicationInstanceIds == null ? Set.of() : communicationInstanceIds,
                routingVersion, expected);
        var options = com.fasterxml.jackson.databind.node.JsonNodeFactory.instance.objectNode();
        options.put("lat", lat).put("lon", lon);
        for (String field : List.of("announce", "checkinReminder", "questionReminder", "participantInviteAllowed"))
            options.put(field, Boolean.parseBoolean(values.getOrDefault(field, "false")));
        DigiPath.form(values, options);
        if (values.containsKey("bulletinId")) options.put("bulletinId", values.get("bulletinId"));
        options.put("checkinMessage", values.getOrDefault("checkinMessage", ""));
        options.put("symbolTableId", values.getOrDefault("symbolTableId", "/"));
        options.put("symbolTableCode", values.getOrDefault("symbolTableCode", "n"));
        Schedule saved = schedules.saveConfigured(id, edit, options, recurrenceControls);
        return id.isBlank() ? "redirect:/nets" : "redirect:/schedules/" + saved.id();
    }

    @PostMapping("/schedules/{id}/delete")
    public String delete(@PathVariable String id, @RequestParam long version) {
        String next = NetMonitorNavigation.afterDeletion(nets, schedules, "/schedules/" + id);
        schedules.delete(id, version);
        return "redirect:" + next;
    }

    @ExceptionHandler(ResponseStatusException.class)
    public String invalid(ResponseStatusException e, HttpServletResponse response, Model model) {
        response.setStatus(e.getStatusCode().value());
        model.addAttribute("message", e.getReason());
        return "account-error";
    }

    @ExceptionHandler(AccessDeniedException.class)
    public String denied(HttpServletResponse response, Model model) {
        response.setStatus(403);
        model.addAttribute("message", "Schedule owner or administrator access required");
        return "account-error";
    }
}
