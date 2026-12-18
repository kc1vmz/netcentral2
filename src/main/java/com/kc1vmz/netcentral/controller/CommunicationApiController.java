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

import java.util.List;
import java.util.Map;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import com.kc1vmz.netcentral.communication.CommunicationConfig;
import com.kc1vmz.netcentral.communication.NdjsonHttp;
import java.io.IOException;
import com.kc1vmz.netcentral.communication.CommunicationService;
import com.kc1vmz.netcentral.communication.PacketHub;
import com.kc1vmz.netcentral.communication.RoutingService;
import com.kc1vmz.netcentral.communication.SerialPorts;

@RestController
@RequestMapping("/api/v1")
public class CommunicationApiController {
    private final CommunicationService communications;
    private final RoutingService routing;
    private final PacketHub packets;

    public CommunicationApiController(CommunicationService communications, RoutingService routing, PacketHub packets) {
        this.communications = communications;
        this.routing = routing;
        this.packets = packets;
    }

    @GetMapping("/communicationInstances")
    public List<CommunicationService.View> list() {
        return communications.list();
    }

    @GetMapping("/communicationInstances/serialPorts")
    public SerialPorts.Result serialPorts() {
        return SerialPorts.discover(communications.list().stream().map(CommunicationService.View::configuration)
                .filter(CommunicationConfig::serial)
                .map(c -> new SerialPorts.Assignment(c.serialDevice(), c.name(), c.enabled())).toList());
    }

    @PostMapping("/communicationInstances/ndjsonFeeds")
    public List<NdjsonHttp.Feed> ndjsonFeeds(@RequestBody Map<String, String> value) {
        communications.requireAdmin();
        try { return NdjsonHttp.discover(value.get("serverUrl")); }
        catch (IOException failure) { throw new IllegalArgumentException("Cannot discover NDJSON feeds"); }
    }

    @GetMapping("/communicationInstances/{id}")
    public CommunicationService.View get(@PathVariable String id) {
        return communications.get(id);
    }

    @PostMapping("/communicationInstances")
    public CommunicationService.View create(@RequestBody CommunicationConfig config) {
        return communications.save(null, config);
    }

    @PutMapping("/communicationInstances/{id}")
    public CommunicationService.View update(@PathVariable String id, @RequestBody CommunicationConfig config) {
        return communications.save(id, config);
    }

    @DeleteMapping("/communicationInstances/{id}")
    public void delete(@PathVariable String id, @RequestParam long version) {
        communications.delete(id, version);
    }

    @GetMapping("/communicationRoutes")
    public List<RoutingService.Route> routes() {
        return routing.list();
    }

    @PutMapping("/communicationRoutes/{owner}")
    public RoutingService.Route route(@PathVariable String owner, @RequestBody RoutingService.Route route) {
        return routing.save(owner, route);
    }

    @GetMapping("/communicationObservations")
    public List<PacketHub.Received> observations() {
        communications.requireAdmin();
        return packets.observations();
    }

    @ExceptionHandler(ResponseStatusException.class)
    public ResponseEntity<Map<String, String>> invalid(ResponseStatusException error) {
        return ResponseEntity.status(error.getStatusCode()).body(Map.of("message", error.getReason()));
    }

    @ExceptionHandler(IllegalArgumentException.class)
    public ResponseEntity<Map<String, String>> invalidValue() {
        return ResponseEntity.badRequest().body(Map.of("message", "Invalid communication settings"));
    }
}
