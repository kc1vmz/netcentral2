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

import com.fasterxml.jackson.databind.ObjectMapper;

import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.assertThat;

class CommunicationConfigTest {
    @Test
    void namesMatchWelcomeCenterAndIgnoreProvidedNames() throws Exception {
        ObjectMapper mapper = new ObjectMapper();
        String[][] cases = {
            {"APRS_IS", "APRS-IS: localhost:8001 (N0CALL)"},
            {"KISS_TCP", "KISS TCP: localhost:8001"},
            {"TNC2_TCP", "TNC2_TCP: localhost:8001"},
            {"KISS_SERIAL", "KISS Serial: COM9 (9600)"},
            {"TNC2_SERIAL", "TNC2_SERIAL: COM9 (9600)"},
            {"KENWOOD_SERIAL", "Kenwood Serial: COM9 (9600, N0CALL)"}
        };
        for (String[] example : cases) {
            CommunicationConfig config = new CommunicationConfig("id", 0, "Old custom name", example[0], false,
                    false, "localhost", 8001, "N0CALL", "-1", null, "COM9", 9600, null, null, null, 0);
            assertThat(config.name()).isEqualTo(example[1]);
            String stored = mapper.writeValueAsString(config).replace(example[1], "Old custom name");
            assertThat(mapper.readValue(stored, CommunicationConfig.class).name()).isEqualTo(example[1]);
            assertThat(mapper.readTree(mapper.writeValueAsString(config)).get("name").asText()).isEqualTo(example[1]);
        }
        CommunicationConfig serial = new CommunicationConfig("id", 0, null, "TNC2_SERIAL", false,
                false, null, null, null, null, null, "COM9", 9600, null, null, null, null);
        assertThat(serial.device("COM10").name()).isEqualTo("TNC2_SERIAL: COM10 (9600)");
    }
}
