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

import com.fasterxml.jackson.databind.ObjectMapper;

import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.assertThat;

class AprsSymbolsTest {
    @Test void distinguishesTablesAndOverlaysAndHandlesInvalidCodes() {
        assertThat(AprsSymbols.describe("/>" )).isEqualTo("Car");
        assertThat(AprsSymbols.describe("\\>" )).isEqualTo("Vehicle");
        assertThat(AprsSymbols.describe("I&")).isEqualTo("IGate (overlay I)");
        assertThat(AprsSymbols.describe("D^")).isEqualTo("Drone (overlay D)");
        assertThat(AprsSymbols.describe("Zz")).isEqualTo("Shelter (overlay Z)");
        assertThat(AprsSymbols.describe("/o")).isEqualTo("Emergency operations center");
        assertThat(AprsSymbols.describe("/O")).isNotEqualTo(AprsSymbols.describe("/o"));
        assertThat(AprsSymbols.describe(null)).isEqualTo("Not specified");
        assertThat(AprsSymbols.describe("")).isEqualTo("Not specified");
        for (String invalid : new String[]{"/", "/>>", "?z", "/ "})
            assertThat(AprsSymbols.describe(invalid)).isEqualTo("Unknown APRS symbol");
        for (char code='!';code<='~';code++) {
            assertThat(AprsSymbols.describe("/"+code)).isNotEqualTo("Unknown APRS symbol");
            assertThat(AprsSymbols.describe("\\"+code)).isNotEqualTo("Unknown APRS symbol");
        }
    }
    @Test void acceptsSplitObjectSymbolsAndDecoratesOnlyDisplayCopy() {
        var data = new ObjectMapper().createObjectNode().put("symbolTableId", "\\").put("symbolTableCode", "z");
        var copy=data.deepCopy();
        AprsSymbols.decorate(copy);
        assertThat(copy.path("symbol").asText()).isEqualTo("\\z");
        assertThat(copy.path("symbolDescription").asText()).isEqualTo("Shelter");
        assertThat(data.has("symbolDescription")).isFalse();
    }
}
