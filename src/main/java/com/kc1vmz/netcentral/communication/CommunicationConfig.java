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

import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.databind.annotation.JsonDeserialize;

public record CommunicationConfig(String id, long version, String name, String type, boolean enabled,
        boolean transmitEnabled, String host, Integer port, String username,
        @JsonProperty(access = JsonProperty.Access.WRITE_ONLY) String passcode, String filter,
        String serialDevice, Integer baudRate, String initCommand1, String initCommand2,
        String digiPath, Integer kissPort, @JsonDeserialize(using = TransmitSpacingDeserializer.class) Integer transmitSpacingMs, String serverUrl, String sourceId,
        @JsonProperty(access = JsonProperty.Access.WRITE_ONLY) String apiKey,
        @JsonDeserialize(using = TransmitSpacingDeserializer.class) Integer objectBeaconIntervalMinutes) {
    public CommunicationConfig(String id, long version, String name, String type, boolean enabled,
            boolean transmitEnabled, String host, Integer port, String username, String passcode, String filter,
            String serialDevice, Integer baudRate, String initCommand1, String initCommand2,
            String digiPath, Integer kissPort) {
        this(id, version, name, type, enabled, transmitEnabled, host, port, username, passcode, filter,
                serialDevice, baudRate, initCommand1, initCommand2, digiPath, kissPort, 1000);
    }
    public CommunicationConfig(String id, long version, String name, String type, boolean enabled,
            boolean transmitEnabled, String host, Integer port, String username, String passcode, String filter,
            String serialDevice, Integer baudRate, String initCommand1, String initCommand2,
            String digiPath, Integer kissPort, Integer transmitSpacingMs) {
        this(id, version, name, type, enabled, transmitEnabled, host, port, username, passcode, filter,
                serialDevice, baudRate, initCommand1, initCommand2, digiPath, kissPort, transmitSpacingMs, null, null, null, 10);
    }

    public CommunicationConfig {
        if (objectBeaconIntervalMinutes == null) objectBeaconIntervalMinutes = 10;
        if (objectBeaconIntervalMinutes < 0)
            throw new IllegalArgumentException("Object beacon interval must be nonnegative");
        if (transmitSpacingMs == null) transmitSpacingMs = 1000;
        if (transmitSpacingMs < 0) throw new IllegalArgumentException("Transmit spacing must be nonnegative");
        // Keep the API's name property, but derive it for both new and stored configurations.
        name = type == null ? "" : switch (type) {
            case "NDJSON" -> "NDJSON: " + serverUrl + " (" + sourceId + ")";
            case "APRS_IS" -> "APRS-IS: " + host + ":" + port + " (" + username + ")";
            case "KISS_TCP" -> "KISS TCP: " + host + ":" + port;
            case "TNC2_TCP" -> "TNC2_TCP: " + host + ":" + port;
            case "TNC2_SERIAL" -> "TNC2_SERIAL: " + serialDevice + " (" + baudRate + ")";
            case "KENWOOD_SERIAL" -> "Kenwood Serial: " + serialDevice + " (" + baudRate + ", " + username + ")";
            case "KISS_SERIAL" -> "KISS Serial: " + serialDevice + " (" + baudRate + ")";
            default -> type;
        };
    }

    public boolean serial() {
        return "KISS_SERIAL".equals(type) || "TNC2_SERIAL".equals(type) || "KENWOOD_SERIAL".equals(type);
    }

    public CommunicationConfig device(String resolvedDevice) {
        return new CommunicationConfig(id, version, name, type, enabled, transmitEnabled, host, port, username,
                passcode, filter, resolvedDevice, baudRate, initCommand1, initCommand2, digiPath, kissPort, transmitSpacingMs, serverUrl, sourceId, apiKey, objectBeaconIntervalMinutes);
    }

    public CommunicationConfig identity(String id, long version, String secret) {
        return new CommunicationConfig(id, version, name, type, enabled, transmitEnabled, host, port, username,
                secret, filter, serialDevice, baudRate, initCommand1, initCommand2, digiPath, kissPort, transmitSpacingMs, serverUrl, sourceId, apiKey, objectBeaconIntervalMinutes);
    }

    public CommunicationConfig credentials(String passcode, String apiKey) {
        return new CommunicationConfig(id, version, name, type, enabled, transmitEnabled, host, port, username,
                passcode, filter, serialDevice, baudRate, initCommand1, initCommand2, digiPath, kissPort,
                transmitSpacingMs, serverUrl, sourceId, apiKey, objectBeaconIntervalMinutes);
    }

    @Override
    public String toString() {
        return "CommunicationConfig[" + id + ", " + type + "]";
    }
}
