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

import com.kc1vmz.netcentral.communication.DigiPath;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.util.List;

/**
 * Same settings for a running net and the template copied into scheduled
 * occurrences.
 */
public final class NetOptions {
    private NetOptions() {
    }

    public static final String DEFAULT_BULLETIN = "BLN0";
    private static final String BULLETIN = "BLN(?:[0-9][A-Z0-9]{0,5}|[A-Z])";

    public static boolean isStopBulletin(String information, String callsign) {
        return information.length() >= 11 && information.startsWith(":")
                && information.substring(1, 10).stripTrailing().matches(BULLETIN)
                && information.substring(10).equals(":Net " + callsign + " stopped");
    }

    public static ObjectNode validate(JsonNode values) {
        ObjectNode clean = JsonNodeFactory.instance.objectNode();
        for (String field : List.of("participantInviteAllowed", "checkinReminder", "questionReminder", "announce")) {
            if (values.has(field) && !values.get(field).isBoolean())
                throw OperationsStore.bad("Use boolean net options");
            clean.put(field, values.path(field).asBoolean(false));
        }
        String bulletinId = values.path("bulletinId").asText(DEFAULT_BULLETIN).strip().toUpperCase(java.util.Locale.ROOT);
        if (!bulletinId.matches(BULLETIN))
            throw OperationsStore.bad("Use a bulletin ID such as BLN0, BLNA or BLN1NET");
        clean.put("bulletinId", bulletinId);
        DigiPath.read(values).save(clean);
        clean.put("checkinMessage",
                OperationsStore.text(values.path("checkinMessage").asText("Check in with CI"), 67, false));
        if (values.hasNonNull("lat") || values.hasNonNull("lon")) {
            double lat = values.path("lat").asDouble(Double.NaN), lon = values.path("lon").asDouble(Double.NaN);
            if (!Double.isFinite(lat) || !Double.isFinite(lon) || Math.abs(lat) > 90 || Math.abs(lon) > 180)
                throw OperationsStore.bad("Valid net latitude and longitude required");
            clean.put("lat", lat);
            clean.put("lon", lon);
        }
        String table = values.path("symbolTableId").asText("/"), code = values.path("symbolTableCode").asText("n");
        if (table.length() != 1 || !(table.equals("/") || table.equals("\\") || table.matches("[A-Z0-9]"))
                || code.length() != 1 || code.charAt(0) < '!' || code.charAt(0) > '~')
            throw OperationsStore.bad("Valid APRS symbol table and code required");
        clean.put("symbolTableId", table);
        clean.put("symbolTableCode", code);
        return clean;
    }
}
