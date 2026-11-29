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

import com.zaxxer.hikari.HikariDataSource;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

class RoutingServiceTest {
    @Test
    void routeAssignmentsLoadWithOnlyOneDatabaseConnection() {
        try (var pool = new HikariDataSource()) {
            pool.setJdbcUrl("jdbc:h2:mem:route-single-connection");
            pool.setMaximumPoolSize(1);
            pool.setConnectionTimeout(500);
            var jdbc = new JdbcTemplate(pool);
            jdbc.execute("CREATE TABLE communication_route(owner_key VARCHAR PRIMARY KEY, version BIGINT, mode VARCHAR)");
            jdbc.execute("CREATE TABLE communication_route_instance(owner_key VARCHAR, instance_id VARCHAR)");
            jdbc.update("INSERT INTO communication_route VALUES('DEFAULT',0,'SELECTED')");
            jdbc.update("INSERT INTO communication_route_instance VALUES('DEFAULT','radio-1')");
            var routing = new RoutingService(jdbc,mock(CommunicationRepository.class),mock(CommunicationService.class),
                mock(org.springframework.context.ApplicationEventPublisher.class));
            assertThat(routing.load("DEFAULT").instanceIds()).containsExactly("radio-1");
            assertThat(routing.load("OBJECT:EXAMPLE").instanceIds()).containsExactly("radio-1");
        }
    }
}
