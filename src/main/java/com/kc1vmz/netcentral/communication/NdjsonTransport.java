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

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.ByteBuffer;
import java.io.ByteArrayOutputStream;
import java.util.List;
import java.util.concurrent.Flow;
import java.util.concurrent.CompletableFuture;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.Arrays;
import java.util.Base64;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;

/** HTTP receive stream plus server-queued transmission. Only live receptions leave read(). */
public final class NdjsonTransport implements CommunicationTransport {
    public static final class Cursor {
        String boot;
        String event;
        long sequence;

        public Cursor() {
            boot = null;
            event = null;
            sequence = 0;
        }
    }

    private final CommunicationConfig config;
    private final NdjsonTransmissionStore transmissions;
    private final Cursor cursor;
    private final Consumer<Recovered> recovered;
    private final URI server;
    private final BlockingQueue<String> lines;
    private final HttpClient web;
    private volatile Flow.Subscription subscription;
    private volatile CompletableFuture<HttpResponse<Flow.Publisher<List<ByteBuffer>>>> opening;
    private volatile String receiveFailure;
    private volatile boolean closed;
    private volatile String txProblem;
    private volatile String notice;
    private String boot;
    private long liveBoundary;
    private long sequence;
    private boolean resume;
    private final ScheduledExecutorService readinessChecks;
    private String requestId;

    public NdjsonTransport(
            CommunicationConfig config,
            NdjsonTransmissionStore transmissions,
            Cursor cursor,
            Consumer<Recovered> recovered) {
        this.config = config;
        this.transmissions = transmissions;
        this.cursor = cursor;
        this.recovered = recovered;
        this.server = NdjsonHttp.serverUri(config.serverUrl());
        this.lines = new ArrayBlockingQueue<>(64);
        this.web = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10))
                .followRedirects(HttpClient.Redirect.NEVER).build();
        this.opening = null;
        this.subscription = null;
        this.receiveFailure = null;
        this.closed = false;
        this.txProblem = "Transmission readiness not checked";
        this.notice = null;
        this.boot = null;
        this.liveBoundary = 0;
        this.sequence = 0;
        this.resume = false;
        this.readinessChecks = Executors.newSingleThreadScheduledExecutor(task -> {
            Thread thread = new Thread(task, "NDJSON-readiness-" + config.id());
            thread.setDaemon(true);
            return thread;
        });
        this.requestId = null;
    }

    @Override
    public void connect() throws IOException {
        String path = "api/v1/aprs/feeds/" + config.sourceId() + "/stream";
        if (cursor.event != null) path += "?after=" + URLEncoder.encode(cursor.event, StandardCharsets.UTF_8);
        if (closed) throw new IOException("Stopped");
        opening = web.sendAsync(HttpRequest.newBuilder(server.resolve(path)).header("Accept", "application/x-ndjson").GET().build(),
                HttpResponse.BodyHandlers.ofPublisher());
        try {
            var response = opening.get(10, TimeUnit.SECONDS);
            if (response.statusCode() != 200 || !response.headers().firstValue("Content-Type").orElse("")
                    .toLowerCase().startsWith("application/x-ndjson")) throw new IOException("Expected NDJSON stream response");
            response.body().subscribe(new Flow.Subscriber<>() {
                private final ByteArrayOutputStream buffer = new ByteArrayOutputStream();
                public void onSubscribe(Flow.Subscription value) {
                    subscription = value;
                    if (closed) value.cancel(); else value.request(1);
                }
                public void onNext(List<ByteBuffer> chunks) {
                    for (ByteBuffer chunk : chunks) while (chunk.hasRemaining()) {
                        byte b = chunk.get();
                        if (b == '\n') {
                            if (!lines.offer(buffer.toString(StandardCharsets.UTF_8))) { receiveFailure = "NDJSON receive queue overflow"; subscription.cancel(); return; }
                            buffer.reset();
                        } else if (buffer.size() >= NdjsonHttp.MAX_BYTES) {
                            receiveFailure = "NDJSON record exceeds limit"; subscription.cancel(); return;
                        } else buffer.write(b);
                    }
                    subscription.request(1);
                }
                public void onError(Throwable failure) { receiveFailure = "NDJSON receive stream failed"; }
                public void onComplete() { receiveFailure = "NDJSON receive stream closed"; }
            });
        } catch (Exception failure) {
            if (failure instanceof InterruptedException) Thread.currentThread().interrupt();
            throw new IOException("NDJSON stream connection failed");
        }
        JsonNode hello = record();
        if (!"hello".equals(hello.path("event").asText())) throw new IOException("Expected NDJSON hello");
        boot = requiredText(hello, "boot_id");
        liveBoundary = number(hello, "latest_sequence");
        for (JsonNode feature : hello.path("capabilities").path("features"))
            if ("history_resume".equals(feature.asText())) resume = true;
        sequence = resume && cursor.event != null && boot.equals(cursor.boot) ? cursor.sequence : liveBoundary;
        if (!resume || !boot.equals(cursor.boot)) {
            cursor.event = null;
            cursor.sequence = 0;
            cursor.boot = boot;
        }
        refreshReadiness();
        if (!closed) readinessChecks.scheduleWithFixedDelay(this::refreshReadiness, 15, 15, TimeUnit.SECONDS);
    }

    @Override
    public Packet read() throws IOException {
        JsonNode event = record();
        if (!boot.equals(requiredText(event, "boot_id"))) throw new IOException("NDJSON producer restarted");
        switch (requiredText(event, "event")) {
            case "heartbeat":
                return null;
            case "gap":
                notice = "NDJSON reception history gap; missed packets cannot be recovered";
                cursor.event = null;
                sequence = liveBoundary;
                return null;
            case "error":
                throw new IOException("NDJSON server reported a stream error");
            case "rx":
                break;
            default:
                throw new IOException("Unexpected NDJSON event");
        }
        long next = number(event, "sequence");
        String id = requiredText(event, "event_id");
        if (next <= sequence) return null;
        if (next != sequence + 1) throw new IOException("NDJSON reception sequence gap");
        if (!config.sourceId().equals(event.path("receiver").path("interface").asText()))
            throw new IOException("NDJSON reception belongs to a different source");
        byte[] bytes;
        try {
            String encoded = requiredText(event.path("packet"), "raw_tnc2_base64");
            bytes = Base64.getDecoder().decode(encoded);
            if (bytes.length > 4096
                    || !Base64.getEncoder().encodeToString(bytes).equals(encoded)) throw new IllegalArgumentException();
            JsonNode text = event.path("packet").path("tnc2");
            if (!text.isMissingNode()
                    && (!text.isTextual() || !Arrays.equals(bytes, text.asText().getBytes(StandardCharsets.UTF_8))))
                throw new IllegalArgumentException();
        } catch (IllegalArgumentException e) {
            throw new IOException("Invalid NDJSON packet bytes");
        }
        String raw = new String(bytes, StandardCharsets.ISO_8859_1);
        int separator = raw.indexOf('>');
        if (separator < 1 || separator > 10 || raw.indexOf(':', separator) < 0)
            throw new IOException("Invalid NDJSON TNC2 packet");
        boolean replay = next <= liveBoundary;
        Instant time = Instant.now();
        if (replay && event.has("created_at")) {
            try { time = Instant.parse(event.path("created_at").asText()); }
            catch (RuntimeException invalid) { throw new IOException("Invalid NDJSON reception timestamp"); }
        }
        Packet packet = null;
        try { packet = Packet.parse(raw); }
        catch (IllegalArgumentException invalid) { notice = "NDJSON packet skipped: outside supported APRS packet format"; }
        if (replay && packet != null) recovered.accept(new Recovered(packet, time));
        sequence = next;
        if (resume) {
            cursor.boot = boot;
            cursor.event = id;
            cursor.sequence = next;
        }
        return replay ? null : packet;
    }

    private JsonNode record() throws IOException {
        try {
            String line = null;
            long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(45);
            while (!closed && line == null) {
                line = lines.poll(1, TimeUnit.SECONDS);
                if (System.nanoTime() > deadline) throw new IOException("NDJSON heartbeat timed out");
                if (line == null && receiveFailure != null) throw new IOException(receiveFailure);
            }
            if (closed) throw new IOException("NDJSON stopped");
            if (line.getBytes(StandardCharsets.UTF_8).length > NdjsonHttp.MAX_BYTES)
                throw new IOException("NDJSON record exceeds limit");
            JsonNode value = NdjsonHttp.JSON.readTree(line);
            validateEnvelope(value);
            return value;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IOException("NDJSON stopped");
        } catch (JsonProcessingException | RuntimeException e) {
            throw new IOException("Invalid NDJSON record");
        }
    }

    static void validateEnvelope(JsonNode value) throws IOException {
        if (value == null
                || !value.isObject()
                || !"lora-aprs-json".equals(value.path("protocol").asText())
                || !"1".equals(value.path("protocol_version").asText())
                || !"1.0".equals(value.path("schema_version").asText()))
            throw new IOException("Unsupported NDJSON protocol or schema");
    }

    private static String requiredText(JsonNode value, String field) throws IOException {
        if (!value.path(field).isTextual() || value.path(field).asText().isBlank())
            throw new IOException("Missing NDJSON field");
        return value.path(field).asText();
    }

    private static long number(JsonNode value, String field) throws IOException {
        JsonNode n = value.path(field);
        if (!n.isIntegralNumber() || !n.canConvertToLong() || n.longValue() < 0)
            throw new IOException("Invalid NDJSON sequence");
        return n.longValue();
    }

    private void refreshReadiness() {
        if (closed) return;
        try {
            var feed = NdjsonHttp.discover(config.serverUrl()).stream()
                    .filter(f -> f.id().equals(config.sourceId()))
                    .findFirst();
            if (feed.isEmpty()
                    || !feed.get().active()
                    || !feed.get().txEnabled()
                    || !"CONNECTED".equals(feed.get().health())) {
                txProblem =
                        "Receive stream connected; upstream transmission connection is unavailable or TX is disabled";
                return;
            }
            // A random status lookup validates the key without sending an APRS packet. Source permissions
            // are enforced by the server on submission; the reference API has no permission-probe endpoint.
            var auth = NdjsonHttp.request(server.resolve("api/v1/aprs/tx/" + UUID.randomUUID()), config.apiKey(), null);
            if (auth.status() != 404) {
                txProblem = "Receive stream connected; transmission key could not be authenticated";
                return;
            }
            txProblem = null;
        } catch (IOException e) {
            txProblem = "Receive stream connected; cannot verify transmission availability";
        }
    }

    @Override
    public String readiness() {
        return txProblem == null ? "CONNECTED" : "TX_UNAVAILABLE";
    }

    @Override
    public String diagnostic() {
        if (txProblem != null) return txProblem;
        String warning = transmissions.warning(config.id());
        return notice != null ? notice : warning;
    }

    @Override
    public long writeTimeoutSeconds() {
        return 0;
    } // Each HTTP operation is bounded; remote queuing is not a socket write.

    @Override
    public void requestId(String value) {
        requestId = value;
    }

    public record Recovered(Packet packet, Instant time) {}

    @Override public boolean canTransmit() { return !closed && config.transmitEnabled() && txProblem == null; }

    @Override public void send(Packet original) throws IOException {
        String packet = new Packet(original.source(), original.destination(),
                config.digiPath() == null || config.digiPath().isBlank() ? original.path() : List.of(config.digiPath().split(",")),
                original.information()).line();
        String id = requestId == null ? UUID.randomUUID().toString() : requestId;
        requestId = null;
        String endpoint = server + "api/v1/aprs/tx#" + config.sourceId();
        var saved = transmissions.prepare(id, config.id(), endpoint, packet);
        if (!saved.endpoint().equals(endpoint)
                || !saved.fingerprint().equals(NdjsonTransmissionStore.fingerprint(packet))) fail(id, "UNCERTAIN");
        if ("SENT".equals(saved.state())) return;
        if (!"PENDING".equals(saved.state())) throw new NdjsonSendException(saved.state());
        NdjsonHttp.Reply reply = null;
        if (saved.fresh()) {
            var body = Map.of(
                    "protocol",
                    "lora-aprs-json",
                    "protocol_version",
                    "1",
                    "schema_version",
                    "1.0",
                    "event",
                    "tx_request",
                    "request_id",
                    id,
                    "connection_id",
                    config.sourceId(),
                    "packet",
                    Map.of(
                            "raw_tnc2_base64",
                            Base64.getEncoder().encodeToString(packet.getBytes(StandardCharsets.ISO_8859_1))),
                    "options",
                    Map.of("append_rxt", false, "priority", "normal"));
            try {
                reply = NdjsonHttp.request(server.resolve("api/v1/aprs/tx"), config.apiKey(), body);
            } catch (IOException uncertain) {
                /* Query the original ID; a failed POST may have been accepted. */
            }
        }
        while (!closed) {
            if (Instant.now().isAfter(saved.created().plusSeconds(600))) fail(id, "UNCERTAIN");
            if (reply == null) {
                try {
                    reply = NdjsonHttp.request(server.resolve("api/v1/aprs/tx/" + id), config.apiKey(), null);
                } catch (IOException transientFailure) {
                    pause();
                    continue;
                }
                if (reply.status() == 404 || reply.status() == 401 || reply.status() == 403) fail(id, "UNCERTAIN");
            } else if (reply.status() == 401
                    || reply.status() == 403
                    || reply.status() == 400
                    || reply.status() == 409
                    || reply.status() == 429)
                fail(
                        id,
                        "REJECTED",
                        switch (reply.status()) {
                            case 401 -> "unauthorized";
                            case 403 -> "forbidden";
                            case 409 -> "conflict";
                            case 429 -> "rate_limited";
                            default -> "bad_request";
                        });
            if (reply.status() >= 500) {
                reply = null;
                pause();
                continue;
            }
            JsonNode result = reply.body();
            try {
                validateEnvelope(result);
                if (!"tx_result".equals(result.path("event").asText())
                        || !id.equals(result.path("request_id").asText()))
                    throw new IOException("Invalid transmission result");
            } catch (IOException invalid) {
                fail(id, "UNCERTAIN");
            }
            switch (result.path("status").asText()) {
                case "sent":
                    transmissions.complete(id, "SENT");
                    return;
                case "failed":
                    fail(id, "FAILED");
                    break;
                case "rejected":
                    fail(id, "REJECTED", result.path("code").asText());
                    break;
                case "queued":
                    break;
                default:
                    fail(id, "UNCERTAIN");
            }
            reply = null;
            pause();
        }
        throw new IOException("NDJSON stopped; pending request retained for reconciliation");
    }

    private void fail(String id, String state) throws NdjsonSendException {
        fail(id, state, "");
    }

    private void fail(String id, String state, String code) throws NdjsonSendException {
        transmissions.complete(id, state);
        NdjsonSendException failure = new NdjsonSendException(state, code);
        notice = failure.getMessage();
        throw failure;
    }

    private void pause() throws IOException {
        try {
            Thread.sleep(500);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IOException("NDJSON stopped");
        }
    }

    @Override
    public void close() {
        closed = true;
        readinessChecks.shutdownNow();
        Flow.Subscription active = subscription;
        if (active != null) active.cancel();
        if (opening != null) opening.cancel(true);
        web.shutdownNow();
    }
}
