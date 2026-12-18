package com.kc1vmz.netcentral.communication;

import jakarta.annotation.PreDestroy;
import java.io.IOException;
import java.time.Instant;
import java.sql.Timestamp;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.slf4j.LoggerFactory;

/** Reconcile only work inherited from a previous process; never submit a packet. */
@Component
public class NdjsonRecovery {
    private final JdbcTemplate jdbc;
    private final CommunicationRepository instances;
    private final NdjsonTransmissionStore journal;
    private final TransactionTemplate transactions;
    private final Instant started;
    private final ScheduledExecutorService timer;

    public NdjsonRecovery(JdbcTemplate jdbc, CommunicationRepository instances, NdjsonTransmissionStore journal,
            PlatformTransactionManager manager) {
        this.jdbc = jdbc; this.instances = instances; this.journal = journal;
        this.transactions = new TransactionTemplate(manager);
        this.started = Instant.now();
        this.timer = Executors.newSingleThreadScheduledExecutor(task -> Thread.ofPlatform().daemon().name("ndjson-recovery").unstarted(task));
    }

    @EventListener(ApplicationReadyEvent.class)
    public void start() {
        timer.scheduleWithFixedDelay(() -> {
            try { reconcileBefore(started); journal.cleanup(); }
            catch (RuntimeException error) { LoggerFactory.getLogger(getClass()).warn("NDJSON reconciliation failed ({})", error.getClass().getSimpleName()); }
        }, 0, 5, TimeUnit.SECONDS);
    }

    public void reconcileBefore(Instant before) {
        var rows = jdbc.queryForList("SELECT l.message_id,l.instance_id,l.request_id,l.created_at,m.net_id,t.state,t.endpoint FROM ndjson_net_delivery l JOIN net_message m ON m.id=l.message_id LEFT JOIN ndjson_transmissions t ON t.request_id=l.request_id WHERE m.delivery='PENDING' AND l.created_at<? ORDER BY l.created_at FETCH FIRST 20 ROWS ONLY", Timestamp.from(before));
        for (var row : rows) {
            String request = row.get("REQUEST_ID").toString();
            String state = row.get("STATE") == null ? "DISCARDED" : row.get("STATE").toString();
            if (state.equals("PENDING")) {
                CommunicationConfig config = instances.find(row.get("INSTANCE_ID").toString());
                Instant created = jdbc.queryForObject("SELECT created_at FROM ndjson_net_delivery WHERE message_id=?", (rs,n)->rs.getTimestamp(1).toInstant(), row.get("MESSAGE_ID"));
                if (config == null || !"NDJSON".equals(config.type()) || config.apiKey() == null
                        || !(config.serverUrl() + "api/v1/aprs/tx#" + config.sourceId()).equals(row.get("ENDPOINT"))
                        || Instant.now().isAfter(created.plusSeconds(600))) state = "UNKNOWN";
                else {
                    try {
                        var response = NdjsonHttp.request(NdjsonHttp.serverUri(config.serverUrl()).resolve("api/v1/aprs/tx/" + request), config.apiKey(), null);
                        if (response.status() == 404 || response.status() == 401 || response.status() == 403) state = "UNKNOWN";
                        else if (response.status() != 200) continue;
                        else {
                            NdjsonTransport.validateEnvelope(response.body());
                            if (!"tx_result".equals(response.body().path("event").asText()) || !request.equals(response.body().path("request_id").asText())) state = "UNKNOWN";
                            else state = switch (response.body().path("status").asText()) {
                                case "queued" -> "PENDING";
                                case "sent" -> "SENT";
                                case "rejected" -> "REJECTED";
                                case "failed" -> "FAILED";
                                default -> "UNKNOWN";
                            };
                        }
                    } catch (IOException temporary) { continue; }
                }
            }
            if (state.equals("PENDING")) continue;
            if (state.equals("UNCERTAIN")) state = "UNKNOWN";
            final String outcome = state;
            journal.complete(request, state.equals("UNKNOWN") ? "UNCERTAIN" : state);
            transactions.executeWithoutResult(tx -> {
                jdbc.queryForObject("SELECT id FROM net_lock WHERE id=1 FOR UPDATE", Integer.class);
                if (jdbc.update("UPDATE net_message SET delivery=? WHERE id=? AND delivery='PENDING'", outcome, row.get("MESSAGE_ID")) > 0)
                    jdbc.update("UPDATE managed_net SET version=version+1 WHERE id=?", row.get("NET_ID"));
            });
        }
    }

    @PreDestroy public void stop() { timer.shutdownNow(); }
}
