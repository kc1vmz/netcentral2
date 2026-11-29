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

import jakarta.annotation.PreDestroy;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.event.ApplicationStartedEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

import com.kc1vmz.netcentral.accessor.NetAccessor;
import com.kc1vmz.netcentral.accessor.NetSchedulerAccessor;

@Component
@ConditionalOnProperty(name = "netcentral.workflow.start", matchIfMissing = true)
public class NetRuntime {
    private final NetAccessor nets;
    private final NetSchedulerAccessor schedules;
    private final ScheduledExecutorService timer = Executors
            .newSingleThreadScheduledExecutor(r -> Thread.ofPlatform().daemon().name("net-retention").unstarted(r));

    public NetRuntime(NetAccessor nets, NetSchedulerAccessor schedules) {
        this.nets = nets;
        this.schedules = schedules;
    }

    @EventListener(ApplicationStartedEvent.class)
    public void start() {
        nets.recover();
        schedules.reconcile(java.time.Instant.now());
        timer.scheduleWithFixedDelay(() -> {
            try {
                schedules.reconcile(java.time.Instant.now());
            } catch (RuntimeException failure) {
                LoggerFactory.getLogger(getClass()).warn("Schedule reconciliation failed ({})",
                        failure.getClass().getSimpleName());
            }
        }, 1, 1, TimeUnit.SECONDS);
        timer.scheduleWithFixedDelay(() -> {
            try {
                nets.expirePositions();
            } catch (RuntimeException failure) {
                LoggerFactory.getLogger(getClass()).warn("Net cleanup failed ({})", failure.getClass().getSimpleName());
            }
        }, 5, 5, TimeUnit.SECONDS);
    }

    @PreDestroy
    public void stop() {
        timer.shutdownNow();
    }
}
