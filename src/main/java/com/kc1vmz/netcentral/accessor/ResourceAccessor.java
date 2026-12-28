package com.kc1vmz.netcentral.accessor;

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
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.kc1vmz.netcentral.communication.*;
import com.kc1vmz.netcentral.operations.*;

import static com.kc1vmz.netcentral.operations.OperationsStore.*;

import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.*;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class ResourceAccessor {
    private final OperationsStore store;
    private final RoutingService routing;
    private final RadioDispatch radio;
    private final RadioPolicy policy;
    private final FederationDiscovery discovery;

    public ResourceAccessor(OperationsStore store, RoutingService routing, RadioDispatch radio, RadioPolicy policy, FederationDiscovery discovery) {
        this.store = store;
        this.routing = routing;
        this.radio = radio;
        this.policy = policy;
        this.discovery = discovery;
    }

    public List<OperationsStore.Entry> list() {
        store.authenticated();
        var all = new ArrayList<>(store.list("OBJECT"));
        all.addAll(store.list("OBSERVED_OBJECT"));
        return all;
    }

    public OperationsStore.Entry get(String id) {
        store.authenticated();
        var e = store.find("OBJECT", id);
        return e == null ? store.require("OBSERVED_OBJECT", id) : e;
    }

    public RoutingService.Route route(String id) {
        get(id);
        return routing.load("OBJECT:" + id);
    }

    @Transactional
    public OperationsStore.Entry save(String id, JsonNode input, Long version) {
        store.authenticated();
        store.lock();
        boolean creating = id == null;
        String name = NetAccessor.callsign(field(input, "callsign", 9, true));
        if (store.jdbc().queryForObject("SELECT COUNT(*) FROM managed_net WHERE active_callsign=?", Integer.class,
                name) > 0)
            throw bad("Callsign belongs to an active net");
        if (creating) {
            id = name;
            if (store.find("OBJECT", id) != null)
                throw bad("Object callsign already exists");
        } else {
            var old = store.require("OBJECT", id);
            store.manage(old);
            store.version(version, old);
            if (!id.equals(name))
                throw bad("Object callsign cannot change");
        }
        if (!input.path("lat").isNumber() || !input.path("lon").isNumber()
                || !Double.isFinite(input.path("lat").asDouble()) || !Double.isFinite(input.path("lon").asDouble())
                || Math.abs(input.path("lat").asDouble()) > 90 || Math.abs(input.path("lon").asDouble()) > 180)
            throw bad("Valid decimal latitude and longitude required");
        String type = field(input, "type", 30, true);
        if (!Set.of("RESOURCE", "SHELTER", "EOC", "MEDICAL", "NETMGR", "OBJECT", "LIFELINE").contains(type))
            throw bad("Unknown object type");
        ObjectNode data = store.mapper().createObjectNode();
        data.put("callsign", name);
        data.put("type", type);
        data.put("lat", input.path("lat").asDouble());
        data.put("lon", input.path("lon").asDouble());
        data.put("comment", field(input, "comment", 80, false));
        data.put("alive", !input.has("alive") || input.path("alive").asBoolean());
        String table = input.path("symbolTableId").asText("/"), code = input.path("symbolTableCode").asText(";");
        if (!table.matches("[/\\\\A-Z0-9]") || code.length() != 1 || code.charAt(0) < 33 || code.charAt(0) > 126)
            throw bad("Invalid APRS symbol");
        data.put("symbolTableId", table);
        data.put("symbolTableCode", code);
        var old = store.find("OBJECT", id);
        DigiPath.read(old != null && !input.has("digiPathMode") ? old.data() : input).save(data);
        if (old != null && old.data().has("keyValues"))
            data.set("keyValues", old.data().get("keyValues"));
        if (old != null && !type.equals(old.data().path("type").asText())
                && (type.equals("LIFELINE") || old.data().path("type").asText().equals("LIFELINE")))
            throw bad("Lifeline objects must be created as new objects; their type cannot change");
        if (type.equals("LIFELINE")) {
            Map<String,String> values = Lifelines.values(data.path("keyValues"));
            if (input.has("keyValues")) {
                if (!input.path("keyValues").isObject()) throw bad("keyValues must be an object");
                values.putAll(Lifelines.values(input.path("keyValues")));
            }
            if (creating) { values.putIfAbsent("status", "GY"); values.putIfAbsent("ETAG", ""); }
            data.set("keyValues", store.mapper().valueToTree(Lifelines.validate(type, values)));
            if (!input.has("symbolTableId") && !input.has("symbolTableCode")) {
                String symbol = old == null ? Lifelines.symbol(values)
                    : old.data().path("symbolTableId").asText("/") + old.data().path("symbolTableCode").asText(";");
                data.put("symbolTableId", symbol.substring(0,1)); data.put("symbolTableCode", symbol.substring(1));
            }
        } else if (Lifelines.derived(type) && input.has("keyValues")) {
            Lifelines.validate(type, Lifelines.values(input.path("keyValues")));
        }
        data.set("types", store.mapper().valueToTree(policy.classifyObject(data)));
        var saved = store.saveInternal("OBJECT", id, creating ? store.accounts().current().id() : old.ownerId(), data);
        if (creating || input.has("communicationMode")) {
            var defaults = routing.load("DEFAULT");
            Set<String> selected = new HashSet<>();
            input.path("communicationInstanceIds").forEach(v -> selected.add(v.asText()));
            routing.saveInternal("OBJECT:" + id,
                    new RoutingService.Route("OBJECT:" + id, creating ? -1 : input.path("routingVersion").asLong(-2),
                            input.path("communicationMode").asText(defaults.mode()),
                            input.has("communicationMode") ? selected : defaults.instanceIds()));
        }
        store.jdbc().update("DELETE FROM domain_record WHERE kind='OBSERVED_OBJECT' AND record_key=?", id);
        beacon(saved);
        store.activity(store.accounts().current().id(), "Saved object " + id);
        return saved;
    }

    @Transactional
    public void delete(String id, long version) {
        store.lock();
        var old = store.require("OBJECT", id);
        store.manage(old);
        store.version(version, old);
        ObjectNode data = old.data().deepCopy();
        data.put("alive", false);
        boolean manager = old.data().path("configuredNetManager").asBoolean()
                || (old.data().path("type").asText().equals("NETMGR") && id.equals(store.setting("netManagerCallsign")));
        radio.withdraw("OBJECT:" + id, packet(new OperationsStore.Entry(id,"OBJECT",old.ownerId(),old.version(),old.updatedAt(),data)));
        store.jdbc().update("DELETE FROM resource_history WHERE object_id=?",id);
        store.jdbc().update("DELETE FROM operational_report WHERE callsign=?",id);
        for (var rule : store.list("ACL"))
            if (rule.data().path("callsignTarget").asText().equals(id))
                store.jdbc().update("DELETE FROM domain_record WHERE kind='ACL' AND record_key=?",rule.id());
        store.jdbc().update("DELETE FROM communication_route WHERE owner_key=?","OBJECT:"+id);
        store.jdbc().update("DELETE FROM domain_record WHERE kind IN ('OBJECT','OBSERVED_OBJECT','FEDERATION_QUERY') AND record_key=?",id);
        if (manager) {
            // Do not emit SettingsChanged: its object synchronizer would issue another withdrawal.
            store.jdbc().update("UPDATE application_settings SET setting_value='false' WHERE setting_key='operations.netManagerEnabled'");
        }
        store.activity(store.accounts().current().id(),"Withdrew and deleted object " + id);
    }

    @Transactional
    public OperationsStore.Entry values(String id, Map<String, String> values, long version) {
        store.lock();
        var old = store.require("OBJECT", id);
        store.manage(old);
        store.version(version, old);
        return valuesInternal(old, values);
    }

    public OperationsStore.Entry valuesInternal(OperationsStore.Entry old, Map<String, String> values) {
        values = Lifelines.validate(old.data().path("type").asText(), values);
        if (values.size() > 100)
            throw bad("At most 100 resource values");
        // Validate the complete update before recording history, including radio error replies.
        values.forEach((k,v) -> { text(k, 80, true); text(v, 1000, false); });
        ObjectNode data = old.data().deepCopy(), fields = store.mapper().createObjectNode();
        values.forEach((k, v) -> {
            String key = text(k, 80, true), value = text(v, 1000, false);
            fields.put(key, value);
            if (!old.data().path("keyValues").path(key).asText("").equals(value))
                store.jdbc().update(
                        "INSERT INTO resource_history(object_id,field_name,field_value,recorded_at) VALUES(?,?,?,?)",
                        old.id(), key, value, now());
        });
        old.data().path("keyValues").fieldNames().forEachRemaining(k -> {
            if (!fields.has(k))
                store.jdbc().update(
                        "INSERT INTO resource_history(object_id,field_name,field_value,recorded_at) VALUES(?,?,?,?)",
                        old.id(), k, "[removed]", now());
        });
        data.set("keyValues", fields);
        var saved = store.saveInternal("OBJECT", old.id(), old.ownerId(), data);
        if (data.path("type").asText().equals("LIFELINE") && data.path("alive").asBoolean()) beacon(saved);
        return saved;
    }

    public List<Map<String, Object>> history(String id) {
        get(id);
        return store.jdbc().queryForList("SELECT * FROM resource_history WHERE object_id=? ORDER BY id", id);
    }

    public Packet packet(OperationsStore.Entry object) {
        JsonNode d = object.data();
        String stamp = DateTimeFormatter.ofPattern("ddHHmm'z'").withZone(ZoneOffset.UTC).format(Instant.now());
        String position = coordinate(d.path("lat").asDouble(), true) + d.path("symbolTableId").asText()
                + coordinate(d.path("lon").asDouble(), false) + d.path("symbolTableCode").asText();
        return new Packet(object.id(), "APANC1", List.of(), ";" + String.format("%-9s", object.id())
                + (d.path("alive").asBoolean() ? "*" : "_") + stamp + position + Lifelines.comment(d));
    }

    public static String coordinate(double v, boolean latitude) {
        long hundredths = Math.round(Math.abs(v) * 6000);
        long deg = hundredths / 6000;
        double minutes = (hundredths % 6000) / 100.0;
        return String.format(Locale.ROOT, latitude ? "%02d%05.2f%c" : "%03d%05.2f%c", deg, minutes,
                latitude ? (v < 0 ? 'S' : 'N') : (v < 0 ? 'W' : 'E'));
    }

    public void beacon(OperationsStore.Entry object) {
        radio.broadcast("OBJECT:" + object.id(), packet(object), object.version());
        announceLifeline(object);
    }

    private void announceLifeline(OperationsStore.Entry object) {
        if (object.data().path("type").asText().equals("LIFELINE"))
            Lifelines.view(object.id(), object.data()).forEach((key,value) -> radio.federate("OBJECT:" + object.id(),
                new com.kc1vmz.netcentral.aprsobject.object.reports.APRSNetCentralLifelineReport(object.id(), key, value), object.version()));
    }

    @Transactional
    public void beacons() {
        announceObjects(true);
    }

    @Transactional
    public void periodicBeacons(Map<String, Long> routes) {
        store.lock();
        for (var object : store.list("OBJECT"))
            if (object.data().path("alive").asBoolean())
                radio.periodicBeacon("OBJECT:" + object.id(), packet(object), object.version(), routes);
    }

    @Transactional
    public void federationAnnouncements() {
        announceObjects(false);
    }

    private void announceObjects(boolean includeBeacons) {
        store.lock();
        for (var object : store.list("OBJECT"))
            if (object.data().path("alive").asBoolean()) {
                if (includeBeacons) beacon(object);
                else announceLifeline(object);
                if (store.enabled("federationEnabled") && !object.data().path("type").asText().equals("OBJECT")) {
                    var type = com.kc1vmz.netcentral.aprsobject.enums.ObjectType
                            .valueOf(object.data().path("type").asText());
                    var report = new com.kc1vmz.netcentral.aprsobject.object.reports.APRSNetCentralObjectAnnounceReport(
                            object.id(), switch (type) { case EOC -> "EO"; case SHELTER -> "SH"; case MEDICAL -> "MC"; case RESOURCE -> "GN"; case LIFELINE -> "LF"; case NETMGR -> "NM"; default -> "UK"; }, object.id(),
                            object.data().path("comment").asText().replace(':', ' '), type);
                    radio.federate("OBJECT:" + object.id(), report, object.version());
                }
            }
    }

    @EventListener
    @Transactional
    public void receive(PacketHub.UniquePacket event) {
        var p = event.received().packet();
        if (policy.ignored(p.source()))
            return;
        var decoded = PacketDecoder.decode(p);
        if (decoded instanceof com.kc1vmz.netcentral.aprsobject.object.APRSObject
                || decoded instanceof com.kc1vmz.netcentral.aprsobject.object.APRSItem) {
            String id = decoded.getCallsignTo();
            if (id == null || id.isBlank())
                return;
            store.lock();
            if (store.find("OBJECT", id) != null)
                return;
            var existing = store.find("OBSERVED_OBJECT", id);
            ObjectNode data = store.mapper().valueToTree(decoded);
            if (existing != null) {
                for (String field : List.of("type", "keyValues"))
                    if (existing.data().has(field)) data.set(field, existing.data().get(field));
            }
            data.remove(List.of("header", "data"));
            data.put("callsign", id);
            data.put("destination", p.destination());
            data.put("remote", true);
            data.put("lastHeard", event.received().time().toString());
            var pos = PacketDecoder.coordinate(data.path("lat").asText(null), data.path("lon").asText(null));
            if (pos != null) {
                pos.apply(data);
            }
            // LOOK HERE
            data.set("types", store.mapper().valueToTree(policy.classifyObject(data)));
            store.saveInternal("OBSERVED_OBJECT", id, "", data);
            discovery.observed(id, data.path("alive").asBoolean(true), event);
        }
        String info = p.information();
        if (info.length() < 11 || info.charAt(0) != ':' || info.charAt(10) != ':')
            return;
        String target = info.substring(1, 10).strip();
        var object = store.find("OBJECT", target);
        if (object == null || !object.data().path("alive").asBoolean()
                || !routing.permits("OBJECT:" + target, event.received().instanceId()))
            return;
        String raw = info.substring(11);
        String message = raw.split("\\{", 2)[0].strip();
        if (object.data().path("type").asText().equals("NETMGR") && !message.startsWith("?")) return;
        if (p.source().equalsIgnoreCase(target) || message.matches("(?i)(ack|rej)[A-Za-z0-9]{1,5}"))
            return;
        String number = AprsMessageProtocol.parse(raw).number();
        if (number != null)
            reply(target, p.source(), "ack" + number, event);
        if (message.isEmpty()) return;
        String query = message.toUpperCase(Locale.ROOT);
        String type = object.data().path("type").asText();
        if (message.startsWith("?")) {
            String commands = type.equals("NETMGR") ? "CMD:?+(CMD,INFO,APRSP,NCOT,H,L,C,CP,S)" : Set.of("RESOURCE", "LIFELINE").contains(type)
                    ? "CMD:?+(CMD,INFO,APRSP,NCOT,NCGRI,NCGRV)"
                    : type.equals("EOC") ? "CMD:?+(CMD,INFO,APRSP,NCOT,NCPI,NCPES,NCPEM)"
                    : type.equals("SHELTER") ? "CMD:?+(CMD,INFO,APRSP,NCOT,NCPI,NCPSS,NCPSC,NCPSF,NCPSM,NCPSW)"
                    : "CMD:?+(CMD,INFO,APRSP,NCOT,NCPI)";
            if (Lifelines.supported(type)) commands = commands.replace(")", ",LIFELINE)");
            switch (query) {
                case "?LIFELINE" -> {
                    var fields = Lifelines.view(target, object.data());
                    if (fields.isEmpty()) reply(target, p.source(), "No lifeline information", event);
                    else fields.forEach((k,v) -> reply(target, p.source(), "LIFELINE:" + k + "=" + v, event));
                }
                case "?CMD" -> reply(target, p.source(), commands, event);
                case "?INFO" -> {
                    reply(target, p.source(), commands, event);
                    reply(target, p.source(), (Set.of("RESOURCE", "LIFELINE").contains(type) ? "NCGRI:" : "NCPI:")
                            + target + "," + object.data().path("comment").asText(), event);
                }
                case "?NCOT" -> reply(target, p.source(), "NCOT:" + type, event);
                case "?NCGRI", "?NCPI" -> reply(target, p.source(), query.substring(1) + ":" + target
                        + "," + object.data().path("comment").asText(), event);
                case "?APRSP", "?APRSO" -> beacon(object);
                case "?NCGRV", "?NGTV" -> valuesReply(object, p.source(), "NCGRV:", event);
                default -> {
                    String kind = switch (query) {
                        case "?NCPES" -> "contacts";
                        case "?NCPEM" -> "mobilizations";
                        case "?NCPSS" -> "status";
                        case "?NCPSC" -> "census";
                        case "?NCPSF" -> "operationalFoods";
                        case "?NCPSM" -> "operationalMateriels";
                        case "?NCPSW" -> "workers";
                        default -> null;
                    };
                    boolean eoc = Set.of("contacts", "mobilizations").contains(kind == null ? "" : kind);
                    if (kind != null && (eoc ? type.equals("EOC") : type.equals("SHELTER")))
                        reportReply(target, p.source(), kind, query.substring(1), event);
                    else reply(target, p.source(), "Bad or unauthorized message.", event);
                }
            }
        } else if (query.equals("R")) {
            valuesReply(object, p.source(), "", event);
        } else if (message.contains("=")) {
            // Legacy general resources are writable when no object security rules exist.
            // Once rules exist, only matching allowed stations may update values.
            if (!policy.permits(target, p.source(), Set.of("RESOURCE", "LIFELINE").contains(type))) {
                reply(target, p.source(), "Bad or unauthorized message.", event);
                return;
            }
            store.lock();
            object = store.require("OBJECT", target);
            if (!object.data().path("alive").asBoolean() || store.duplicateRadio(target, p.source(), raw)) return;
            String[] pair = message.split("=", 2);
            if (pair[0].isBlank()) {
                reply(target, p.source(), "Bad or unauthorized message.", event);
                return;
            }
            Map<String, String> values = new TreeMap<>();
            object.data().path("keyValues").properties().forEach(e -> values.put(e.getKey(), e.getValue().asText()));
            String key = Lifelines.supported(type) ? Lifelines.key(pair[0]) : pair[0].strip();
            if ((type.equals("LIFELINE") && Set.of("name", "type", "component").contains(key))
                    || (Lifelines.derived(type) && Lifelines.reserved(key))) {
                reply(target, p.source(), "Lifeline " + key + " is read-only by radio", event);
                return;
            }
            if (pair[1].isBlank() && !(type.equals("LIFELINE") && key.equals("ETAG"))) values.remove(key);
            else values.put(key, pair[1].strip());
            try { valuesInternal(object, values); }
            catch (org.springframework.web.server.ResponseStatusException invalid) {
                reply(target, p.source(), invalid.getReason(), event);
                return;
            }
            reply(target, p.source(), "Update message accepted", event);
        } else if (Set.of("RESOURCE", "LIFELINE").contains(type)) {
            var value = object.data().path("keyValues").get(type.equals("LIFELINE") ? Lifelines.key(message) : message);
            reply(target, p.source(), value == null ? message + " not found" : message + "=" + value.asText(), event);
        }
        // Priority report submissions are processed by ReportAccessor.
    }

    private void reply(String target, String to, String text, PacketHub.UniquePacket event) {
        radio.message("OBJECT:" + target, target, to, text, event.received().instanceId());
    }

    private void valuesReply(OperationsStore.Entry object, String to, String prefix, PacketHub.UniquePacket event) {
        var values = object.data().path("keyValues");
        if (values.isEmpty()) reply(object.id(), to, "No values found", event);
        else values.properties().forEach(e -> reply(object.id(), to, prefix + e.getKey() + "=" + e.getValue().asText(), event));
    }

    private void reportReply(String target, String to, String kind, String query, PacketHub.UniquePacket event) {
        var reports = store.jdbc().query("SELECT payload FROM operational_report WHERE callsign=? AND kind=? ORDER BY recorded_at DESC,id",
                (r, n) -> store.json(r.getString(1)), target, kind);
        Set<Integer> sent = new HashSet<>();
        boolean grouped = Set.of("workers", "operationalFoods", "operationalMateriels").contains(kind);
        for (var report : reports) {
            int group = grouped ? report.path(kind.equals("workers") ? "shift" : "infoType").asInt() : 0;
            if (grouped && (group < 1 || group > 3)) continue;
            if (!sent.add(group)) continue;
            String prefix = !grouped ? target + ":" : query + ":" + (kind.equals("workers")
                    ? Integer.toString(group) : List.of("", "OnHand", "Req", "Used").get(group)) + ":";
            reply(target, to, prefix + report.path("reportData").asText(), event);
            if (!grouped) break;
        }
        if (sent.isEmpty()) reply(target, to, "No report for " + target, event);
    }
}
