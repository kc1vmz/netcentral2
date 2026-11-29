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

import com.fazecast.jSerialComm.SerialPortTimeoutException;
import java.io.ByteArrayOutputStream;
import java.io.EOFException;
import java.io.IOException;
import java.io.InputStream;
import java.net.SocketTimeoutException;
import java.nio.charset.StandardCharsets;

/** Bounded line framing shared by TCP and serial TNC2; partial reads survive timeouts. */
final class PacketLineReader {
    private final boolean carriageReturnTerminates;
    private final ByteArrayOutputStream line = new ByteArrayOutputStream();
    private boolean oversized;

    PacketLineReader(boolean carriageReturnTerminates) {
        this.carriageReturnTerminates = carriageReturnTerminates;
    }

    String read(InputStream input) throws IOException {
        while (true) {
            int value;
            try {
                value = input.read();
            } catch (SocketTimeoutException | SerialPortTimeoutException timeout) {
                return null;
            }
            if (value < 0) throw new EOFException("Connection closed");
            if (value == '\n' || (carriageReturnTerminates && value == '\r')) {
                String result = line.toString(StandardCharsets.ISO_8859_1);
                line.reset();
                if (oversized) { oversized = false; return null; }
                return result.endsWith("\r") ? result.substring(0, result.length() - 1) : result;
            }
            if (line.size() >= 1024) oversized = true;
            if (!oversized) line.write(value);
        }
    }
}
