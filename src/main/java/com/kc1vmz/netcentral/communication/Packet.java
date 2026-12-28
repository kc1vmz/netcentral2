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

import java.util.List;
import java.util.Locale;

/**
 * TNC2 packet shared by transports. No AX.25 FCS is included in KISS frames.
 */
public record Packet(String source, String destination, List<String> path, String information,
        @com.fasterxml.jackson.annotation.JsonIgnore boolean overridePath) {
    public Packet(String source, String destination, List<String> path, String information) {
        this(source, destination, path, information, false);
    }

    Packet forTransport(CommunicationConfig config) {
        if ("APRS_IS".equals(config.type()))
            return new Packet(source, destination, List.of("TCPIP*"), information);
        if (overridePath) return this;
        if (config.digiPath() == null || config.digiPath().isBlank())
            return "NDJSON".equals(config.type()) || path.isEmpty() ? this : new Packet(source, destination, List.of(), information);
        return new Packet(source, destination, List.of(config.digiPath().split(",")), information);
    }

    public Packet {
        if (source == null || destination == null || information == null || path == null)
            throw new IllegalArgumentException("Incomplete packet");
        if (information.length() >= 11 && information.charAt(0) == ':' && information.charAt(10) == ':')
            information = AprsMessageProtocol.normalize(information);
        source = source.toUpperCase(Locale.ROOT);
        destination = destination.toUpperCase(Locale.ROOT);
        path = List.copyOf(path);
        if (!source.matches("[A-Z0-9-]{1,10}") || !destination.matches("[A-Z0-9-]{1,10}")
                || information.isEmpty() || information.length() > 256
                || information.chars().anyMatch(ch -> ch == '\r' || ch == '\n' || ch > 255)
                || path.size() > 8 || path.stream().anyMatch(p -> !p.matches("[A-Za-z0-9*-]{1,16}"))) {
            throw new IllegalArgumentException("Invalid APRS packet");
        }
        source = AprsCallsign.normalize(source);
        destination = AprsCallsign.normalize(destination);
    }

    public String line() {
        return source + ">" + destination + (path.isEmpty() ? "" : "," + String.join(",", path)) + ":" + information;
    }

    public static Packet parse(String line) {
        int separator = line.indexOf('>');
        int colon = line.indexOf(':', separator + 1);
        if (separator < 1 || colon < 0)
            throw new IllegalArgumentException("Invalid TNC2 packet");
        String[] addresses = line.substring(separator + 1, colon).split(",");
        return new Packet(line.substring(0, separator), addresses[0], List.of(addresses).subList(1, addresses.length),
                line.substring(colon + 1));
    }

    public String duplicateKey() {
        return source + ">" + destination + ":" + information;
    }

    public Packet withdrawal() {
        if (!information.startsWith(";") || information.length() < 11 || information.charAt(10) != '*') {
            throw new IllegalArgumentException("An active object beacon is required");
        }
        return new Packet(source, destination, path, information.substring(0, 10) + "_" + information.substring(11), overridePath);
    }
}
