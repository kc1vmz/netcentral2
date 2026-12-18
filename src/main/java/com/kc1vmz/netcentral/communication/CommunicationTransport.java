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

import java.io.IOException;

public interface CommunicationTransport extends AutoCloseable {
    void connect() throws IOException;

    Packet read() throws IOException;

    void send(Packet packet) throws IOException;

    boolean canTransmit();

    default String readiness() { return canTransmit() ? "CONNECTED" : "RECEIVE_ONLY"; }
    default String diagnostic() { return null; }
    default long writeTimeoutSeconds() { return 5; }
    default void requestId(String id) {}

    @Override
    void close();
}
