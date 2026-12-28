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

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.ServerSocket;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.assertj.core.api.Assertions.*;

class ProtocolTest {
    @TempDir
    Path directory;

    static CommunicationConfig config(String type, int port, boolean transmit) {
        return new CommunicationConfig("id", 0, "Test", type, true, transmit, "127.0.0.1", port,
                "N0CALL", "12345", "r/0/0/10", "COM9", 9600, null, null, "WIDE1-1", 0);
    }

    @Test
    void pathOverridesArePerPacketAndNeverReplaceTheInternetPath() {
        var packet = Packet.parse("N0CALL>APANC1:>Ready");
        var custom = new DigiPath("CUSTOM", "wide1-1, w1abc-2").apply(packet);
        var direct = new DigiPath("DIRECT", "").apply(packet);
        for (String type : List.of("TNC2_TCP", "TNC2_SERIAL", "KISS_TCP", "KISS_SERIAL", "NDJSON", "KENWOOD_SERIAL")) {
            var radio = config(type, 8001, true);
            assertThat(custom.forTransport(radio).line()).isEqualTo("N0CALL>APANC1,WIDE1-1,W1ABC-2:>Ready");
            assertThat(direct.forTransport(radio).line()).isEqualTo("N0CALL>APANC1:>Ready");
            assertThat(packet.forTransport(radio).line()).isEqualTo("N0CALL>APANC1,WIDE1-1:>Ready");
        }
        assertThat(custom.forTransport(config("APRS_IS", 14580, true)).path()).containsExactly("TCPIP*");
        var textOnly = new DigiPath("CUSTOM", "LORAGW-LR").apply(packet);
        assertThat(AprsCallsign.supports("KISS_TCP", textOnly)).isFalse();
        assertThat(AprsCallsign.supports("KENWOOD_SERIAL", textOnly)).isFalse();
        assertThat(AprsCallsign.supports("TNC2_TCP", textOnly)).isTrue();
        for (String invalid : List.of("", "WIDE1-1,", "WIDE1-1*", "tcpip", "TCPXX", "qAR",
                "WIDE 1", "A,B,C,D,E,F,G,H,I", "N1ABC:bad"))
            assertThatThrownBy(() -> new DigiPath("CUSTOM", invalid)).hasMessageContaining("digipeater");
    }

    @Test
    void kissRoundTripHandlesEscapedPortAndPartialFrames() {
        Packet original = new Packet("N0CALL-15", "APANC1", List.of("WIDE1-1", "N1ABC*"),
                ":N2ABC    :hello" + (char) 0xc0 + (char) 0xdb + (char) 0x1c);
        byte[] frame = KissCodec.encode(original, 12); // command byte C0 must itself be escaped
        assertThat(frame[1]).isEqualTo((byte) 0xdb);
        assertThat(frame[2]).isEqualTo((byte) 0xdc);
        KissCodec.Decoder decoder = new KissCodec.Decoder();
        byte[] decoded = null;
        for (byte value : frame) {
            byte[] next = decoder.accept(value & 255);
            if (next != null)
                decoded = next;
        }
        assertThat(KissCodec.decode(decoded, 12)).isEqualTo(original);
        assertThatThrownBy(() -> KissCodec.encode(new Packet("TOOLONG", "APANC1", List.of(), "test"), 0))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new Packet("N0CALL", "APANC1", List.of(), "bad\r\npacket"))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> KissCodec.decode(new byte[] { 0, 1, 2 }, 0))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void malformedEscapesAndOversizeFramesResynchronize() {
        KissCodec.Decoder decoder = new KissCodec.Decoder();
        for (int value : new int[] { 0xc0, 0, 0xdb, 0x01, 0xc0 })
            assertThat(decoder.accept(value)).isNull();
        decoder.accept(0xc0);
        for (int i = 0; i < 2048; i++)
            decoder.accept(1);
        assertThat(decoder.accept(0xc0)).isNull();
        decoder.accept(0xdb);
        decoder.accept(0xdd);
        assertThat(decoder.accept(0xc0)).containsExactly((byte) 0xdb);
    }

    @Test
    void serialIdentitiesRespectPlatformCaseAndAliases() throws Exception {
        assertThat(SerialOwnership.identity("com09", true)).isEqualTo("COM9");
        assertThat(SerialOwnership.identity("\\\\.\\COM9", true)).isEqualTo("COM9");
        assertThat(SerialOwnership.identity("/dev/ttyS0", false))
                .isNotEqualTo(SerialOwnership.identity("/dev/ttys0", false));
        Path port = Files.createFile(directory.resolve("port"));
        assertThat(SerialOwnership.identity(directory.resolve("x/../port").toString(), false))
                .isEqualTo(port.toRealPath().toString());
        SerialOwnership ownership = new SerialOwnership();
        assertThat(ownership.claim("COM9", "first")).isTrue();
        assertThat(ownership.claim("COM9", "second")).isFalse();
        ownership.release("COM9", "second");
        assertThat(ownership.available("COM9", "second")).isFalse();
    }

    @Test
    void aprsLoginReadAndSendUseLocalServerOnly() throws Exception {
        try (ServerSocket server = new ServerSocket(0); var executor = Executors.newSingleThreadExecutor()) {
            var exchange = executor.submit(() -> {
                try (var socket = server.accept()) {
                    socket.setSoTimeout(5000);
                    BufferedReader input = new BufferedReader(
                            new InputStreamReader(socket.getInputStream(), StandardCharsets.US_ASCII));
                    OutputStream output = socket.getOutputStream();
                    output.write("# local fixture\r\n".getBytes(StandardCharsets.US_ASCII));
                    output.flush();
                    String login = input.readLine();
                    assertThat(login).contains("user N0CALL-LR pass 12345 vers NetCentralV2", "filter r/0/0/10");
                    output.write("# logresp N0CALL-LR verified, server LOCAL\r\nN1ABC-23>APRS:!4903.50N/07201.75W-Test\r\n"
                            .getBytes(StandardCharsets.US_ASCII));
                    output.flush();
                    return input.readLine();
                }
            });
            var config = new CommunicationConfig("id", 0, "Test", "APRS_IS", true, true, "127.0.0.1",
                    server.getLocalPort(), "N0CALL-LR", "12345", "r/0/0/10", null, null, null, null, null, null);
            try (StreamTransport client = new StreamTransport(config)) {
                client.connect();
                assertThat(client.canTransmit()).isTrue();
                assertThat(client.read().source()).isEqualTo("N1ABC-23");
                client.send(new Packet("N0CALL-LR", "APANC1", List.of("WIDE1-1"), ":N1ABC-23 :hello"));
                assertThat(exchange.get(5, TimeUnit.SECONDS)).isEqualTo("N0CALL-LR>APANC1,TCPIP*::N1ABC-23 :hello");
            }
        }
    }

    @Test
    void unverifiedAprsConnectionCannotTransmit() throws Exception {
        try (ServerSocket server = new ServerSocket(0); var executor = Executors.newSingleThreadExecutor()) {
            var exchange = executor.submit(() -> {
                try (var socket = server.accept()) {
                    socket.setSoTimeout(5000);
                    OutputStream output = socket.getOutputStream();
                    output.write("# fixture\r\n".getBytes(StandardCharsets.US_ASCII));
                    output.flush();
                    BufferedReader reader = new BufferedReader(new InputStreamReader(socket.getInputStream()));
                    reader.readLine();
                    output.write("# logresp N0CALL unverified, server LOCAL\r\n".getBytes(StandardCharsets.US_ASCII));
                    output.flush();
                    reader.close();
                }
                return true;
            });
            try (StreamTransport client = new StreamTransport(config("APRS_IS", server.getLocalPort(), true))) {
                client.connect();
                assertThat(client.canTransmit()).isFalse();
                assertThatThrownBy(() -> client.send(new Packet("N0CALL", "APANC1", List.of(), "test")))
                        .isInstanceOf(IOException.class);
            }
            assertThat(exchange.get(5, TimeUnit.SECONDS)).isTrue();
        }
    }

    @Test
    void kissTcpSendsAndReceivesFramesOnLocalSocket() throws Exception {
        Packet packet = new Packet("N0CALL", "APANC1", List.of("WIDE1-1"), ":N1ABC    :hello");
        try (ServerSocket server = new ServerSocket(0); var executor = Executors.newSingleThreadExecutor()) {
            var exchange = executor.submit(() -> {
                try (var socket = server.accept()) {
                    socket.setSoTimeout(5000);
                    socket.getOutputStream().write(KissCodec.encode(packet, 0));
                    socket.getOutputStream().flush();
                    KissCodec.Decoder decoder = new KissCodec.Decoder();
                    byte[] frame = null;
                    while (frame == null)
                        frame = decoder.accept(socket.getInputStream().read());
                    return KissCodec.decode(frame, 0);
                }
            });
            try (StreamTransport client = new StreamTransport(config("KISS_TCP", server.getLocalPort(), true))) {
                client.connect();
                assertThat(client.read()).isEqualTo(packet);
                client.send(packet);
                assertThat(exchange.get(5, TimeUnit.SECONDS)).isEqualTo(packet);
            }
        }
    }
}
