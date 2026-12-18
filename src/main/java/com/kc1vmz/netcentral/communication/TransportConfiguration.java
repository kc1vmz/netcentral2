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

import org.springframework.context.annotation.Bean;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.context.annotation.Configuration;

@Configuration
public class TransportConfiguration {
    @Bean
    public TransportFactory transportFactory(NdjsonTransmissionStore transmissions, PacketHub packets) {
        var cursors = new ConcurrentHashMap<String, NdjsonTransport.Cursor>();
        return config -> "NDJSON".equals(config.type())
                ? new NdjsonTransport(config, transmissions,
                        cursors.computeIfAbsent(config.id() + ":" + config.serverUrl() + ":" + config.sourceId(), id -> new NdjsonTransport.Cursor()),
                        recovered -> packets.recovered(config.id(), recovered.packet(), recovered.time()))
                : new StreamTransport(config);
    }
}
