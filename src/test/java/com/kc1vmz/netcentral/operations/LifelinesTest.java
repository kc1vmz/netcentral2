package com.kc1vmz.netcentral.operations;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.kc1vmz.netcentral.aprsobject.enums.ObjectType;
import com.kc1vmz.netcentral.aprsobject.object.reports.APRSNetCentralObjectAnnounceReport;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.springframework.web.server.ResponseStatusException;
import static org.assertj.core.api.Assertions.*;

class LifelinesTest {
    private Map<String,String> values() {
        return new LinkedHashMap<>(Map.of("name","Town Water", "status","GY", "type","Water Systems",
            "component","Wastewater Management", "ETAG",""));
    }
    @Test void validatesRequiredFieldsAndDatesWithoutGuessing() {
        for (String field : Lifelines.KEYS) {
            var v=values(); v.remove(field);
            assertThatThrownBy(() -> Lifelines.validate("LIFELINE",v)).isInstanceOf(ResponseStatusException.class);
        }
        for (String invalid : List.of("20260229 12:00","20261201 24:00","2026-12-01 12:00","20261201 1:30","20261301 12:00")) {
            var v=values();v.put("ETAG",invalid);
            assertThatThrownBy(() -> Lifelines.validate("LIFELINE",v)).isInstanceOf(ResponseStatusException.class);
        }
        var v=values();v.put("ETAG","20280229 23:59");v.remove("status");v.put("STATUS","yl");
        assertThat(Lifelines.validate("LIFELINE",v)).containsEntry("status","YL").doesNotContainKey("STATUS");
        v.put("status","RD");
        assertThatThrownBy(() -> Lifelines.validate("LIFELINE",v)).isInstanceOf(ResponseStatusException.class);
        var mismatched=values();mismatched.put("component","Medical Care");
        assertThatThrownBy(() -> Lifelines.validate("LIFELINE",mismatched)).isInstanceOf(ResponseStatusException.class);
    }
    @Test void suggestionsAreRealCatalogSymbolsAndAllComponentsValidate() throws Exception {
        var mapper=new ObjectMapper();
        var symbols=mapper.readTree(getClass().getResourceAsStream("/static/aprs-symbols.json")).path("symbols");
        Set<String> known=new HashSet<>();symbols.forEach(s->known.add(s.path("table").asText()+s.path("code").asText()));
        for(var lifeline:Lifelines.CATALOG)for(var component:lifeline.components()) {
            var values=values();values.put("type",lifeline.name());values.put("component",component.name());
            assertThat(Lifelines.validate("LIFELINE",values)).containsEntry("component",component.name());
            assertThat(known).contains(Lifelines.symbol(values));
        }
        var report=new APRSNetCentralObjectAnnounceReport("LIFE01","LF","LIFE01","Test",ObjectType.LIFELINE);
        assertThat(APRSNetCentralObjectAnnounceReport.isValid("LIFE01",report.getFullReportData()).getObjectType()).isEqualTo(ObjectType.LIFELINE);
    }
    @Test void derivedViewsDoNotInferOperationalImpactFromOrdinaryStatus() {
        var data=new ObjectMapper().createObjectNode().put("type","SHELTER").put("status","Active");
        data.putObject("keyValues").put("status","RD");
        assertThat(Lifelines.view("SHEL01",data)).containsEntry("name","SHEL01").containsEntry("status","GY").containsEntry("ETAG","");
        for(String type:List.of("EOC","MEDICAL","SHELTER"))for(String key:Lifelines.KEYS)
            assertThatThrownBy(()->Lifelines.validate(type,Map.of(key.toUpperCase(Locale.ROOT),"test")))
                .isInstanceOf(ResponseStatusException.class);
    }
}
