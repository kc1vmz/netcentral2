package com.kc1vmz.netcentral.communication;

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

import com.kc1vmz.netcentral.operations.OperationsStore;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Locale;
import java.util.concurrent.CompletableFuture;
import java.util.function.BooleanSupplier;
import java.util.function.Predicate;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.event.TransactionalEventListener;

@Service
public class TransmissionRouter {
    private final RoutingService routing;
    private final CommunicationRepository instances;
    private final CommunicationManager manager;
    private final PacketHub received;
    private final JdbcTemplate jdbc;
    private final OperationsStore store;
    private final Map<String, Packet> beacons = new LinkedHashMap<>();

    public TransmissionRouter(RoutingService routing, CommunicationRepository instances, CommunicationManager manager,
            PacketHub received, JdbcTemplate jdbc, OperationsStore store) {
        this.store = store;
        this.routing = routing;
        this.instances = instances;
        this.manager = manager;
        this.received = received;
        this.jdbc = jdbc;
    }

    private DigiPath path(String kind, String id) {
        var entry = store.find(kind, id);
        return entry == null ? new DigiPath("DEFAULT", "") : DigiPath.read(entry.data());
    }

    public Packet ownerPath(String owner, Packet packet) {
        if (owner != null && owner.startsWith("NET:")) return path("NET_OPTIONS", owner.substring(4)).apply(packet);
        if (owner != null && owner.startsWith("OBJECT:")) return path("OBJECT", owner.substring(7)).apply(packet);
        return packet;
    }

    public Map<String, CompletableFuture<ManagedConnection.Outcome>> broadcast(String owner, Packet packet) {
        return broadcast(owner, packet, () -> true);
    }

    public Map<String, CompletableFuture<ManagedConnection.Outcome>> broadcast(String owner, Packet packet,
            BooleanSupplier eligible) {
        return broadcast(owner, packet, eligible, null);
    }

    public Map<String, CompletableFuture<ManagedConnection.Outcome>> broadcast(String owner, Packet packet,
            BooleanSupplier eligible, Map<String, Long> periodicRoutes) {
        Map<String, CompletableFuture<ManagedConnection.Outcome>> results = new LinkedHashMap<>();
        packet = ownerPath(owner, packet);
        for (CommunicationConfig c : instances.all()) {
            if (c.enabled() && c.transmitEnabled() && periodicAllowed(c, periodicRoutes)
                    && routing.permits(owner, c.id()))
                results.put(c.id(), manager.send(c.id(), List.of(packet),
                        () -> (periodicRoutes == null || periodicAllowed(instances.find(c.id()), periodicRoutes))
                                && routing.permits(owner, c.id()) && eligible.getAsBoolean()));
        }
        return results;
    }

    private boolean periodicAllowed(CommunicationConfig config, Map<String, Long> routes) {
        return routes == null || (config != null && config.objectBeaconIntervalMinutes() > 0
                && Long.valueOf(config.version()).equals(routes.get(config.id())));
    }

    public List<String> withdrawalInstances(String owner) {
        return instances.all().stream().filter(c -> routing.permits(owner,c.id()) && c.enabled() && c.transmitEnabled())
            .map(CommunicationConfig::id).toList();
    }

    public void withdrawDeletedObject(String owner, Packet packet, List<String> selected) {
        rememberObject(owner, packet);
        for (String id : selected) manager.send(id,List.of(packet), () ->
            jdbc.queryForObject("SELECT COUNT(*) FROM domain_record WHERE kind='OBJECT' AND record_key=?",
                Integer.class,owner.substring(7)) == 0);
    }

    public Map<String, CompletableFuture<ManagedConnection.Outcome>> directed(String owner, String destination,
            String receivingInstance, List<Packet> packets) {
        return directed(owner, destination, receivingInstance, packets, () -> true);
    }

    public Map<String, CompletableFuture<ManagedConnection.Outcome>> directed(String owner, String destination,
            String receivingInstance, List<Packet> packets, BooleanSupplier eligible) {
        return directed(owner, destination, receivingInstance, packets, eligible, null);
    }

    public Map<String, CompletableFuture<ManagedConnection.Outcome>> directed(String owner, String destination,
            String receivingInstance, List<Packet> packets, BooleanSupplier eligible, String messageId) {
        var override = path("STATION", AprsCallsign.normalize(destination));
        var outgoing = packets.stream().map(override::apply).toList();
        String id = directedInstance(owner, destination, receivingInstance,
                config -> CommunicationManager.supports(config, outgoing));
        if (id == null)
            return Map.of();
        return Map.of(id, messageId == null
                ? manager.send(id, outgoing, () -> routing.permits(owner, id) && eligible.getAsBoolean())
                : manager.send(id, outgoing, () -> routing.permits(owner, id) && eligible.getAsBoolean(), messageId));
    }

    public boolean canDirect(String owner, String source, String destination) {
        var probe = path("STATION", AprsCallsign.normalize(destination)).apply(new Packet(source, "APANC1", List.of(), ">"));
        return directedInstance(owner, destination, null,
                config -> AprsCallsign.supports(config.type(), probe)) != null;
    }

    private String directedInstance(String owner, String destination, String receivingInstance,
            Predicate<CommunicationConfig> compatible) {
        List<String> candidates = new ArrayList<>();
        if (receivingInstance != null)
            candidates.add(receivingInstance);
        candidates.addAll(received.recent(AprsCallsign.normalize(destination)));
        for (String id : candidates) {
            CommunicationConfig config = instances.find(id);
            if (config != null && config.enabled() && config.transmitEnabled()
                    && manager.available(id) && routing.permits(owner, id) && compatible.test(config))
                return id;
        }
        return null; // Never silently flood instances without a recently heard route.
    }

    public Packet message(String from, String to, String content, boolean acknowledgementRequested) {
        if (!AprsCallsign.isTextAddress(to) || content == null || content.isBlank()
                || content.length() > 67
                || content.chars().anyMatch(ch -> ch < 32 || ch > 126)
                || content.contains("{") || content.contains("|") || content.contains("~"))
            throw new IllegalArgumentException("Invalid APRS message");
        String suffix = "";
        if (acknowledgementRequested) {
            long counter = jdbc.queryForObject("SELECT NEXT VALUE FOR aprs_message_number", Long.class);
            suffix = "{" + Long.toString(counter % 60466176, 36).toUpperCase(Locale.ROOT);
        }
        return new Packet(from, "APANC1", List.of(),
                ":" + String.format("%-9s", AprsCallsign.normalize(to)) + ":" + content + suffix);
    }

    public Packet acknowledgement(String from, String to, String number) {
        if (number == null || !number.matches("[A-Za-z0-9]{1,5}"))
            throw new IllegalArgumentException("Invalid acknowledgment number");
        return message(from, to, "ack" + number, false);
    }

    public Packet query(String from, String to, String query) {
        if (query == null || !query.matches("[A-Z0-9]{1,12}"))
            throw new IllegalArgumentException("Invalid APRS query");
        return message(from, to, "?" + String.format("%-5s", query), false);
    }

    /**
     * Net Central's existing user-defined report prefix; domain serializers supply
     * the body.
     */
    public Packet report(String from, String body) {
        return new Packet(from, "APANC1", List.of(), "{ZN" + body);
    }

    public Map<String, CompletableFuture<ManagedConnection.Outcome>> sendMessage(String owner, String from, String to,
            String content, boolean ack, String receivingInstance) {
        var packets = List.of(message(from, to, content, ack));
        var result = directed(owner, to, receivingInstance, packets);
        if (!result.isEmpty() || !("WHO-IS".equalsIgnoreCase(to) || "WHO-15".equalsIgnoreCase(to))) return result;
        // Identity resolver discovery explicitly falls back to all usable instances, irrespective
        // of the default selection. Other directed messages retain their route policy.
        Map<String, CompletableFuture<ManagedConnection.Outcome>> fallback = new LinkedHashMap<>();
        var outgoing = packets.stream().map(path("STATION", AprsCallsign.normalize(to))::apply).toList();
        for (CommunicationConfig config : instances.all()) {
            if (config.enabled() && config.transmitEnabled() && manager.available(config.id()))
                fallback.put(config.id(), manager.send(config.id(), outgoing, () -> {
                    var current = instances.find(config.id());
                    return current != null && current.enabled() && current.transmitEnabled();
                }));
        }
        return fallback;
    }

    public Map<String, CompletableFuture<ManagedConnection.Outcome>> sendGroup(String owner, String from, String to,
            List<String> messages, boolean ack, String receivingInstance) {
        if (messages == null || messages.isEmpty() || messages.size() > 50)
            throw new IllegalArgumentException("Use 1 to 50 messages");
        return directed(owner, to, receivingInstance,
                messages.stream().map(value -> message(from, to, value, ack)).toList());
    }

    public Map<String, CompletableFuture<ManagedConnection.Outcome>> bulletin(String owner, String from,
            String bulletinId, String text) {
        return broadcast(owner, message(from, bulletinId, text, false));
    }

    public synchronized Map<String, CompletableFuture<ManagedConnection.Outcome>> object(String owner, Packet beacon) {
        rememberObject(owner, beacon);
        return broadcast(owner, beacon);
    }

    public synchronized void rememberObject(String owner, Packet beacon) {
        if (owner == null || !owner.startsWith("OBJECT:"))
            throw new IllegalArgumentException("Object owner is required");
        if (beacon.information().length() < 11 || !beacon.information().startsWith(";"))
            throw new IllegalArgumentException("Invalid object beacon");
        if (beacon.information().charAt(10) == '*') {
            beacons.put(owner, ownerPath(owner, beacon));
            if (beacons.size() > 1000)
                beacons.remove(beacons.keySet().iterator().next());
        } else if (beacon.information().charAt(10) == '_')
            beacons.remove(owner);
        else
            throw new IllegalArgumentException("Invalid object state");
    }

    @TransactionalEventListener
    public synchronized void removed(RoutingService.RemovedRoutes event) {
        for (var entry : beacons.entrySet()) {
            String owner = entry.getKey();
            boolean inherited = event.owner().equals("DEFAULT") && routing.load(owner).owner().equals("DEFAULT");
            if (!owner.equals(event.owner()) && !inherited)
                continue;
            Packet withdrawal = entry.getValue().withdrawal();
            for (String id : event.removed()) {
                manager.send(id, List.of(withdrawal), () -> !routing.permits(owner, id));
            }
        }
    }
}
