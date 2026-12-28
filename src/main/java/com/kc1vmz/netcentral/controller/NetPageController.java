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
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.kc1vmz.netcentral.accessor.AccountAccessor;
import com.kc1vmz.netcentral.accessor.NetAccessor;
import com.kc1vmz.netcentral.communication.CommunicationService;
import com.kc1vmz.netcentral.net.NetModels.*;

import jakarta.servlet.http.HttpServletResponse;
import java.util.Arrays;
import java.util.Set;
import java.util.Map;
import java.util.stream.Collectors;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

@Controller
public class NetPageController {
    private final NetAccessor nets;
    private final CommunicationService communications;
    private final AccountAccessor accounts;
    private final com.kc1vmz.netcentral.accessor.NetSchedulerAccessor schedules;

    public NetPageController(NetAccessor nets, CommunicationService communications, AccountAccessor accounts,
            com.kc1vmz.netcentral.accessor.NetSchedulerAccessor schedules) {
        this.nets = nets;
        this.communications = communications;
        this.accounts = accounts;
        this.schedules = schedules;
    }

    @GetMapping("/strip-library")
    public String stripLibrary() { return "redirect:/setup/strip-library"; }

    @GetMapping("/nets")
    public String list(Model model) {
        var entries = NetMonitorNavigation.entries(nets, schedules);
        return entries.isEmpty() ? "net-monitor-empty" : "redirect:" + entries.getFirst().url();
    }

    @GetMapping("/archives")
    public String archives(@RequestParam(required=false) String net, Model model) {
        if (net != null) {
            var selected = nets.get(net);
            if (selected.endTime() == null)
                throw new ResponseStatusException(org.springframework.http.HttpStatus.NOT_FOUND, "Archive not found");
            model.addAttribute("selectedArchive", selected.id());
        }
        return "archives";
    }

    @GetMapping("/nets/new")
    public String create(Model model) {
        model.addAttribute("schedule", null);
        model.addAttribute("editorMode", "CREATE");
        NetFormSupport.scheduleFields(model, schedules);
        model.addAttribute("net", null);
        model.addAttribute("snapshot", null);
        model.addAttribute("options", JsonNodeFactory.instance.objectNode());
        model.addAttribute("mapSettings", nets.map());
        model.addAttribute("instances", communications.routeChoices());
        return "net-edit";
    }

    @GetMapping("/nets/{id}")
    public String monitor(@PathVariable String id, Model model) {
        var snapshot = nets.snapshot(id);
        if (snapshot.net().endTime() != null) return "redirect:/archives?net=" + snapshot.net().id();
        model.addAttribute("snapshot", snapshot);
        NetMonitorNavigation.populate(model, nets, schedules, "/nets/" + id);
        return "net-monitor";
    }

    @GetMapping("/nets/{id}/edit")
    public String edit(@PathVariable String id, Model model) {
        var snapshot = nets.snapshot(id);
        if (!snapshot.canManage())
            throw new AccessDeniedException("Net owner required");
        model.addAttribute("schedule", null);
        model.addAttribute("editorMode", "NET");
        NetFormSupport.scheduleFields(model, schedules);
        model.addAttribute("net", snapshot.net());
        model.addAttribute("snapshot", snapshot);
        model.addAttribute("options", nets.options(id));
        model.addAttribute("mapSettings", nets.map());
        model.addAttribute("instances", communications.routeChoices());
        return "net-edit";
    }

    @PostMapping("/nets/save")
    public String save(@RequestParam(defaultValue = "") String id, @RequestParam String callsign,
            @RequestParam String name, @RequestParam(defaultValue = "") String description,
            @RequestParam(defaultValue = "") String voiceFrequency,
            @RequestParam(defaultValue = "false") boolean open,
            @RequestParam(required = false) Boolean privateNet,
            @RequestParam(defaultValue = "-1") Long version, @RequestParam String communicationMode,
            @RequestParam(required = false) Set<String> communicationInstanceIds,
            @RequestParam(defaultValue = "-1") Long routingVersion,
            @RequestParam(defaultValue = "") String expectedParticipants,
            @RequestParam Map<String, String> values, @RequestParam double lat, @RequestParam double lon) {
        if (!"NOW".equals(values.getOrDefault("type", "NOW")))
            throw new ResponseStatusException(org.springframework.http.HttpStatus.BAD_REQUEST, "An active net must use Now; save schedules through the schedule form");
        Set<String> expected = Arrays.stream(expectedParticipants.split("[,\\s]+")).filter(s -> !s.isBlank())
                .collect(Collectors.toSet());
        NetEdit edit = new NetEdit(callsign, name, description, voiceFrequency, open, privateNet, version,
                communicationMode,
                communicationInstanceIds == null ? Set.of() : communicationInstanceIds, routingVersion, expected);
        ObjectNode options = JsonNodeFactory.instance.objectNode();
        options.put("lat", lat).put("lon", lon);
        options.put("checkinMessage", values.getOrDefault("checkinMessage", ""));
        DigiPath.form(values, options);
        if (values.containsKey("bulletinId")) options.put("bulletinId", values.get("bulletinId"));
        options.put("announce", Boolean.parseBoolean(values.getOrDefault("announce", "false")));
        options.put("checkinReminder", Boolean.parseBoolean(values.getOrDefault("checkinReminder", "false")));
        options.put("questionReminder", Boolean.parseBoolean(values.getOrDefault("questionReminder", "false")));
        options.put("participantInviteAllowed", Boolean.parseBoolean(values.getOrDefault("participantInviteAllowed", "false")));
        options.put("symbolTableId", values.getOrDefault("symbolTableId", "/"));
        options.put("symbolTableCode", values.getOrDefault("symbolTableCode", "n"));
        Net net = nets.saveConfigured(id, edit, options);
        return "redirect:/nets/" + net.id();
    }

    @GetMapping("/setup/map-cache")
    public String map(Model model) {
        if (!accounts.administrator())
            throw new AccessDeniedException("Administrator required");
        model.addAttribute("settings", nets.map());
        return "map-settings";
    }

    @PostMapping("/setup/map-cache")
    public String map(@RequestParam String tileUrl, @RequestParam String attribution) {
        nets.map(new MapSettings(tileUrl, attribution));
        return "redirect:/setup/map-cache?saved";
    }

    @ExceptionHandler(ResponseStatusException.class)
    public String invalid(ResponseStatusException error, HttpServletResponse response, Model model) {
        response.setStatus(error.getStatusCode().value());
        model.addAttribute("message", error.getReason());
        return "account-error";
    }

    @ExceptionHandler(AccessDeniedException.class)
    public String denied(HttpServletResponse response, Model model) {
        response.setStatus(403);
        model.addAttribute("message", "You do not have access to manage this net or setting.");
        return "account-error";
    }
}
