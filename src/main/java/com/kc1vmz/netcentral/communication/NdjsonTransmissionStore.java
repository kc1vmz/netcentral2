/*
 *
 * Net Central
 * Copyright (c) 2026 John Rokicki KC1VMZ
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public
 * License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later
 * version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied
 * warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see
 * https://www.gnu.org/licenses/.
 *
 * http://www.kc1vmz.com
 */
package com.kc1vmz.netcentral.communication;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.HexFormat;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** Persist before POST. An existing request is reconciled by GET, never blindly resubmitted. */
@Service
public class NdjsonTransmissionStore {
    private final JdbcTemplate jdbc;

    public NdjsonTransmissionStore(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public record Request(
            String id, String endpoint, String fingerprint, String state, Instant created, boolean fresh) {}

    public synchronized Request prepare(String id, String instance, String endpoint, String packet) {
        var rows = jdbc.query(
                "select * from ndjson_transmissions where request_id=?",
                (rs, n) -> new Request(
                        id,
                        rs.getString("endpoint"),
                        rs.getString("packet_hash"),
                        rs.getString("state"),
                        rs.getTimestamp("created_at").toInstant(),
                        false),
                id);
        if (!rows.isEmpty()) return rows.getFirst();
        Instant now = Instant.now();
        jdbc.update(
                "insert into ndjson_transmissions(request_id,instance_id,endpoint,packet_hash,state,created_at,updated_at) values(?,?,?,?,'PENDING',?,?)",
                id,
                instance,
                endpoint,
                fingerprint(packet),
                Timestamp.from(now),
                Timestamp.from(now));
        return new Request(id, endpoint, fingerprint(packet), "PENDING", now, true);
    }

    public static String fingerprint(String packet) {
        try {
            return HexFormat.of()
                    .formatHex(
                            MessageDigest.getInstance("SHA-256").digest(packet.getBytes(StandardCharsets.ISO_8859_1)));
        } catch (NoSuchAlgorithmException impossible) {
            throw new IllegalStateException(impossible);
        }
    }

    public void cleanup() {
        Instant now = Instant.now();
        jdbc.update(
                "update ndjson_transmissions set state='UNCERTAIN',updated_at=? where state='PENDING' and created_at<?",
                Timestamp.from(now),
                Timestamp.from(now.minusSeconds(600)));
        jdbc.update(
                "delete from ndjson_transmissions where state<>'PENDING' and updated_at<?",
                Timestamp.from(now.minusSeconds(30L * 86400)));
        jdbc.update("DELETE FROM ndjson_net_delivery WHERE created_at<? AND NOT EXISTS(SELECT 1 FROM net_message m WHERE m.id=message_id AND m.delivery='PENDING')", Timestamp.from(now.minusSeconds(30L * 86400)));
    }

    // Net delivery runs after commit; its bound connection must not swallow this durable link.
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void linkMessage(String messageId, String instance, String requestId) {
        jdbc.update("INSERT INTO ndjson_net_delivery(message_id,instance_id,request_id,created_at) SELECT ?,?,?,? WHERE NOT EXISTS(SELECT 1 FROM ndjson_net_delivery WHERE message_id=?)",
                messageId, instance, requestId, Timestamp.from(Instant.now()), messageId);
    }

    public void complete(String id, String state) {
        jdbc.update(
                "update ndjson_transmissions set state=?,updated_at=? where request_id=?",
                state,
                Timestamp.from(Instant.now()),
                id);
    }

    public String warning(String instance) {
        var states = jdbc.queryForList(
                "select state from ndjson_transmissions where instance_id=? order by updated_at desc fetch first 1 row only",
                String.class,
                instance);
        if (states.isEmpty() || "SENT".equals(states.getFirst())) return null;
        return "PENDING".equals(states.getFirst())
                ? "NDJSON transmission awaiting a confirmed server result"
                : new NdjsonSendException(states.getFirst()).getMessage();
    }
}
