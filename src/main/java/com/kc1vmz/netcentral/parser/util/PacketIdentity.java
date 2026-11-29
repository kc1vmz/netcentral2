package com.kc1vmz.netcentral.parser.util;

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

import java.nio.charset.StandardCharsets;
/** Internal identity envelope for the retained pure APRS decoders; not a transport frame. */
public final class PacketIdentity {
    private PacketIdentity() {}
    public static byte[] of(String from,String to) { return (from+":"+to).getBytes(StandardCharsets.US_ASCII); }
    public static String getCallsignFrom(byte[] data) { return new String(data,StandardCharsets.US_ASCII).split(":",2)[0]; }
    public static String getCallsignTo(byte[] data) { return new String(data,StandardCharsets.US_ASCII).split(":",2)[1]; }
}
