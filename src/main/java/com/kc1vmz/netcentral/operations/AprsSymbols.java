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
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.io.IOException;

/** Offline display descriptions; never changes station classifications or transmitted symbols. */
public final class AprsSymbols {
    private static final JsonNode TABLES = load();

    private AprsSymbols() { }

    private static JsonNode load() {
        try (var input = AprsSymbols.class.getResourceAsStream("/aprs/symbol-descriptions.json")) {
            if (input == null) throw new IllegalStateException("Missing APRS symbol descriptions");
            return new ObjectMapper().readTree(input);
        } catch (IOException failure) {
            throw new IllegalStateException("Cannot load APRS symbol descriptions", failure);
        }
    }

    public static String code(JsonNode data) {
        String combined = data.path("symbol").asText("");
        if (!combined.isEmpty()) return combined;
        return data.path("symbolTableId").asText("") + data.path("symbolTableCode").asText("");
    }

    public static String describe(String code) {
        if (code == null || code.isBlank()) return "Not specified";
        if (code.length() != 2 || code.charAt(1) < '!' || code.charAt(1) > '~')
            return "Unknown APRS symbol";
        char table = code.charAt(0);
        if (table == '/' || table == '\\')
            return TABLES.path("primaryAndAlternate").path(code).asText("Unknown APRS symbol");
        // Lowercase overlays can be ambiguous without packet-format context. Preserve them literally.
        if (!((table >= '0' && table <= '9') || (table >= 'A' && table <= 'Z')
                || (table >= 'a' && table <= 'z'))) return "Unknown APRS symbol";
        String specific = TABLES.path("overlays").path(code).asText("");
        if (!specific.isEmpty()) return specific + " (overlay " + table + ")";
        String base = TABLES.path("primaryAndAlternate").path("\\" + code.charAt(1)).asText("Unknown APRS symbol");
        return base + " (overlay " + table + ")";
    }

    /** Call only on display copies, not persisted payloads. */
    public static void decorate(ObjectNode data) {
        String code = code(data);
        data.put("symbol", code);
        data.put("symbolDescription", describe(code));
    }
}
