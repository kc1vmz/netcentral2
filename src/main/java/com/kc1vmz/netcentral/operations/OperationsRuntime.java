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

import jakarta.annotation.PreDestroy;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import com.kc1vmz.netcentral.communication.CommunicationRepository;
import java.util.concurrent.*;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

import com.kc1vmz.netcentral.accessor.*;

@Component
@ConditionalOnProperty(name = "netcentral.workflow.start", matchIfMissing = true)
public class OperationsRuntime {
    private final OperationsStore store;
    private final StationAccessor stations;
    private final ResourceAccessor objects;
    private final NetAccessor nets;
    private final ToolsAccessor tools;
    private final ScheduledExecutorService timer = Executors
            .newSingleThreadScheduledExecutor(r -> Thread.ofPlatform().daemon().name("operations-timers").unstarted(r));
    private final CommunicationRepository communications;
    private final Map<String, Long> lastBeacon;
    private long nextAnnouncement, nextReminder;

    public OperationsRuntime(OperationsStore store, StationAccessor stations, ResourceAccessor objects,
            NetAccessor nets, ToolsAccessor tools, CommunicationRepository communications) {
        this.store = store;
        this.stations = stations;
        this.objects = objects;
        this.nets = nets;
        this.tools = tools;
        this.communications = communications;
        this.lastBeacon = new HashMap<>();
    }

    @EventListener(ApplicationReadyEvent.class)
    public void start() {
        // No missed timer replay after downtime. New intervals begin at startup.
        long now = System.nanoTime();
        nextAnnouncement = now + TimeUnit.SECONDS.toNanos(5);
        nextReminder = now + TimeUnit.SECONDS.toNanos(store.seconds("reminderSeconds"));
        timer.scheduleWithFixedDelay(() -> {
            try {
                stations.cleanup();
                tools.cleanup();
                long time = System.nanoTime();
                var due = dueBeaconRoutes(time);
                if (!due.isEmpty()) {
                    objects.periodicBeacons(due);
                    nets.periodicBeacons(due);
                }
                if (time >= nextAnnouncement) {
                    nextAnnouncement = time + TimeUnit.SECONDS.toNanos(store.seconds("beaconSeconds"));
                    objects.federationAnnouncements();
                    nets.federationAnnouncements();
                }
                if (time >= nextReminder) {
                    nextReminder = time + TimeUnit.SECONDS.toNanos(store.seconds("reminderSeconds"));
                    nets.reminders();
                }
            } catch (RuntimeException failure) {
                org.slf4j.LoggerFactory.getLogger(getClass()).warn("Operations timer failed ({})",
                        failure.getClass().getSimpleName());
            }
        }, 5, 5, TimeUnit.SECONDS);
    }

    Map<String, Long> dueBeaconRoutes(long now) {
        var active = new HashSet<String>();
        var due = new HashMap<String, Long>();
        for (var route : communications.all()) {
            if (!route.enabled() || !route.transmitEnabled() || route.objectBeaconIntervalMinutes() == 0)
                continue;
            active.add(route.id());
            Long previous = lastBeacon.get(route.id());
            if (previous == null || now - previous >= TimeUnit.MINUTES.toNanos(route.objectBeaconIntervalMinutes())) {
                due.put(route.id(), route.version());
                lastBeacon.put(route.id(), now);
            }
        }
        lastBeacon.keySet().retainAll(active);
        return due;
    }

    @PreDestroy
    public void stop() {
        timer.shutdownNow();
    }
}
