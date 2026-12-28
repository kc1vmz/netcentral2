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

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.kc1vmz.netcentral.operations.OperationsStore;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** An empty direct path must remain distinct from an inherited instance path. */
public record DigiPath(String mode, String path) {
    public DigiPath {
        if ("DEFAULT".equals(mode) || "DIRECT".equals(mode)) {
            path = "";
        } else {
            if (!"CUSTOM".equals(mode) || path == null || path.chars().anyMatch(ch -> ch < 32 || ch > 126))
                throw OperationsStore.bad("Choose Default, Direct or a custom digipeater path");
            String[] hops = path.toUpperCase(Locale.ROOT).split(",", -1);
            if (hops.length > 8) throw OperationsStore.bad("Use at most eight digipeaters");
            for (int i = 0; i < hops.length; i++) {
                String hop = hops[i].strip();
                if (!AprsCallsign.isTextAddress(hop) || hop.matches("QA[A-Z]|TCPIP|TCPXX"))
                    throw OperationsStore.bad("Use comma-separated digipeaters such as WIDE1-1,WIDE2-1");
                hops[i] = hop;
            }
            path = String.join(",", hops);
        }
    }

    public static DigiPath read(JsonNode data) {
        return new DigiPath(data.path("digiPathMode").asText("DEFAULT"), data.path("digiPath").asText(""));
    }

    public static void form(Map<String, String> values, ObjectNode data) {
        if (values.containsKey("digiPathMode"))
            new DigiPath(values.get("digiPathMode"), values.get("digiPath")).save(data);
    }

    public void save(ObjectNode data) {
        data.put("digiPathMode", mode);
        data.put("digiPath", path);
    }

    Packet apply(Packet packet) {
        if (mode.equals("DEFAULT")) return packet;
        return new Packet(packet.source(), packet.destination(), path.isEmpty() ? List.of() : List.of(path.split(",")),
                packet.information(), true);
    }
}
