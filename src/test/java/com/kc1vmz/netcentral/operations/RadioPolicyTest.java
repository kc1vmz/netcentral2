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
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;

class RadioPolicyTest {
    @ParameterizedTest
    @CsvSource({"CONTAINS, Local bBs service, BbS", "EQUALS, bBs, BbS",
            "STARTS_WITH, bBs service, BbS", "ENDS_WITH, Local bBs, BbS"})
    void matchesMixedCaseStationAndStoredRuleValues(String comparison, String actual, String expected) {
        var mapper = new ObjectMapper();
        var store = mock(OperationsStore.class);
        var rule = mapper.createObjectNode().put("ruleTarget", "STATUS").put("ruleType", comparison)
                .put("value", expected).put("trackedStationType", "BBS");
        when(store.list("CLASSIFY")).thenReturn(List.of(
                new OperationsStore.Entry("rule", "CLASSIFY", "owner", 1, Instant.now(), rule)));
        var policy = new RadioPolicy(store);
        assertThat(policy.classify(mapper.createObjectNode().put("status", actual))).contains("BBS");
        assertThat(policy.classify(mapper.createObjectNode().put("status", "Unrelated"))).doesNotContain("BBS");
        rule.put("ruleTarget", "DESTINATION");
        var packet = mapper.createObjectNode().put("destination", actual);
        assertThat(policy.classify(packet)).contains("BBS");
        assertThat(policy.classifyObject(packet)).contains("BBS");
    }
}
