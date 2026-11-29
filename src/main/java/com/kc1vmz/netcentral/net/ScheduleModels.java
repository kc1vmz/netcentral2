package com.kc1vmz.netcentral.net;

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

import java.time.Instant;
import java.time.LocalDateTime;
import java.util.Set;

import com.kc1vmz.netcentral.communication.RoutingService;

public final class ScheduleModels {
        private ScheduleModels() {
        }

        public enum Type {
                ONE_TIME_ONLY, DAILY, WEEKLY, MONTHLY_DAY, MONTHLY_RELATIVE
        }

        public record Schedule(String id, String callsign, String name, String description, String voiceFrequency,
                        String ownerId, String creatorName, boolean open, boolean privateNet, Type type,
                        String timezone,
                        LocalDateTime firstStart, int duration, int ordinal, boolean enabled, Instant nextStartTime,
                        long version) {
        }

        public record Edit(String callsign, String name, String description, String voiceFrequency,
                        Boolean open, Boolean privateNet, Type type, String timezone, LocalDateTime firstStart,
                        Integer duration, Integer ordinal, Boolean enabled, Long version, String communicationMode,
                        Set<String> communicationInstanceIds, Long routingVersion, Set<String> expectedParticipants) {
        }

        public record Detail(Schedule schedule, RoutingService.Route routing, Set<String> expectedParticipants,
                        boolean canManage) {
        }

        public record Occurrence(String id, String scheduleId, Instant plannedStart, Instant plannedEnd,
                        Instant activatedAt, Instant finalizedAt, String netId, String state) {
        }
}
