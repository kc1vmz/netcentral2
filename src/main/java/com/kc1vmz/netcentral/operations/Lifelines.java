package com.kc1vmz.netcentral.operations;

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

import com.fasterxml.jackson.databind.JsonNode;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.ResolverStyle;
import java.util.*;

/** Shared web/radio contract. FEMA Community Lifelines Toolkit 2.1, component catalog (page 13).
 * https://www.fema.gov/sites/default/files/documents/fema_lifelines-toolkit-v2.1_2023.pdf
 * APRS symbol suggestions are Net Central choices, not FEMA symbol assignments. */
public final class Lifelines {
    private Lifelines() {}
    public record Component(String name, String symbol) {}
    public record Lifeline(String name, List<Component> components) {}
    private static Lifeline line(String name, String symbol, String... components) {
        return new Lifeline(name, Arrays.stream(components).map(c -> new Component(c, switch(c) {
            case "Fire Service" -> "/d";
            case "Medical Care" -> "/h";
            case "Shelter" -> "\\z";
            case "Fuel" -> "\\9";
            case "Food" -> "\\R";
            case "Hydration" -> "/w";
            case "Agriculture" -> "/F";
            case "Finance" -> "\\$";
            case "Mass Transit" -> "/U";
            case "Aviation" -> "/^";
            case "Maritime" -> "/s";
            case "Railway" -> "/=";
            default -> symbol;
        })).toList());
    }
    public static final List<Lifeline> CATALOG = List.of(
        line("Safety and Security", "/!", "Law Enforcement/Security", "Fire Service", "Search and Rescue", "Government Service", "Community Safety"),
        line("Food, Hydration, Shelter", "/;", "Food", "Hydration", "Shelter", "Agriculture"),
        line("Health and Medical", "/h", "Medical Care", "Public Health", "Patient Movement", "Medical Supply Chain", "Fatality Management"),
        line("Energy", "\\%", "Power Grid", "Fuel"),
        line("Communications", "/r", "Infrastructure", "Responder Communications", "Alerts, Warnings, and Messages", "Finance", "911 and Dispatch"),
        line("Transportation", "/>", "Highway/Roadway/Motor Vehicle", "Mass Transit", "Railway", "Aviation", "Maritime"),
        line("Hazardous Materials", "\\H", "Facilities", "HAZMAT, Pollutants, Contaminants"),
        line("Water Systems", "/w", "Potable Water Infrastructure", "Wastewater Management"));
    public static final Map<String,String> STATUSES = statuses();
    private static Map<String,String> statuses() {
        Map<String,String> labels = Map.of(
        "RD", "Red — Significant impact", "YL", "Yellow — Moderate impact", "GN", "Green — Minimal impact",
        "BL", "Blue — Administrative", "GY", "Gray — Unknown");
        Map<String,String> ordered = new LinkedHashMap<>();
        for (String key : List.of("RD", "YL", "GN", "BL", "GY")) ordered.put(key, labels.get(key));
        return Collections.unmodifiableMap(ordered);
    }
    public static final List<String> KEYS = List.of("name", "status", "type", "component", "ETAG");
    public static boolean derived(String type) { return Set.of("SHELTER", "EOC", "MEDICAL").contains(type); }
    public static boolean supported(String type) { return "LIFELINE".equals(type) || derived(type); }
    public static String key(String key) {
        String clean = key.strip();
        return KEYS.stream().filter(k -> k.equalsIgnoreCase(clean)).findFirst().orElse(clean);
    }
    public static boolean reserved(String key) { return KEYS.contains(key(key)); }
    public static Map<String,String> values(JsonNode node) {
        Map<String,String> result = new LinkedHashMap<>();
        node.properties().forEach(e -> {
            if (!e.getValue().isTextual()) throw OperationsStore.bad("Resource values must be text");
            String canonical = key(e.getKey());
            if (result.containsKey(canonical)) throw OperationsStore.bad("Duplicate resource key: " + canonical);
            result.put(canonical, e.getValue().asText());
        });
        return result;
    }
    public static Map<String,String> validate(String objectType, Map<String,String> input) {
        if (!supported(objectType)) return input;
        if (input.size() > 100) throw OperationsStore.bad("At most 100 resource values");
        Map<String,String> values = new LinkedHashMap<>();
        input.forEach((k,v) -> {
            String canonical = key(OperationsStore.text(k, 80, true));
            if (values.containsKey(canonical)) throw OperationsStore.bad("Duplicate resource key: " + canonical);
            if (derived(objectType) && reserved(canonical)) throw OperationsStore.bad("Derived lifeline fields are read-only");
            values.put(canonical, OperationsStore.text(v, 1000, false));
        });
        if (derived(objectType)) return values;
        for (String k : KEYS) if (!values.containsKey(k)) throw OperationsStore.bad("Lifeline key cannot be removed: " + k);
        String name = values.get("name");
        if (name.isBlank() || name.length() > 40 || name.chars().anyMatch(c -> c < 32 || c > 126 || c == '{' || c == '|' || c == '~'))
            throw OperationsStore.bad("Name requires 1–40 printable APRS characters (no { | ~)");
        values.put("status", values.get("status").toUpperCase(Locale.ROOT));
        if (!STATUSES.containsKey(values.get("status"))) throw OperationsStore.bad("Status must be RD, YL, GN, BL or GY");
        if (CATALOG.stream().noneMatch(l -> l.name().equals(values.get("type")) && l.components().stream().anyMatch(c -> c.name().equals(values.get("component")))))
            throw OperationsStore.bad("Choose a valid FEMA lifeline and component");
        String eta = values.get("ETAG");
        if (!eta.isEmpty()) {
            try {
                if (!eta.matches("[0-9]{8} [0-9]{2}:[0-9]{2}")) throw new IllegalArgumentException();
                LocalDateTime.parse(eta, DateTimeFormatter.ofPattern("uuuuMMdd HH:mm").withResolverStyle(ResolverStyle.STRICT));
            } catch (RuntimeException invalid) { throw OperationsStore.bad("ETAG must be blank or a valid YYYYMMDD HH:MM local time"); }
        }
        return values;
    }
    public static Map<String,String> view(String callsign, JsonNode data) {
        String type = data.path("type").asText();
        if (!supported(type)) return Map.of();
        Map<String,String> view = new LinkedHashMap<>();
        if (type.equals("LIFELINE")) {
            for (String key : KEYS) view.put(key, data.path("keyValues").path(key).asText());
        } else {
            view.put("name", data.path("name").asText(callsign));
            view.put("status", "GY");
            view.put("type", switch(type) { case "EOC" -> "Safety and Security"; case "MEDICAL" -> "Health and Medical"; default -> "Food, Hydration, Shelter"; });
            view.put("component", switch(type) { case "EOC" -> "Community Safety"; case "MEDICAL" -> "Medical Care"; default -> "Shelter"; });
            view.put("ETAG", "");
        }
        return view;
    }
    public static String symbol(Map<String,String> values) {
        return CATALOG.stream().filter(l -> l.name().equals(values.get("type"))).flatMap(l -> l.components().stream())
            .filter(c -> c.name().equals(values.get("component"))).map(Component::symbol).findFirst().orElse("/;");
    }
    public static String comment(JsonNode data) {
        if (!data.path("type").asText().equals("LIFELINE")) return data.path("comment").asText();
        JsonNode v = data.path("keyValues");
        String status = v.path("status").asText();
        return v.path("name").asText() + " " + status
            + (Set.of("RD", "YL").contains(status) && !v.path("ETAG").asText().isBlank() ? " ETAG=" + v.path("ETAG").asText() : "");
    }
}
