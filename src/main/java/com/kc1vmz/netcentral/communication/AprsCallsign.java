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

import java.util.Locale;
import java.util.regex.Pattern;

public final class AprsCallsign {
    private static final Pattern TEXT = Pattern.compile("[A-Z0-9]+(?:-[A-Z0-9]{1,2})?", Pattern.CASE_INSENSITIVE);
    private static final Pattern AX25 = Pattern.compile("[A-Z0-9]{1,6}(?:-(?:[0-9]|1[0-5]))?");

    private AprsCallsign() {}

    public static boolean isStation(String value) {
        if (!isTextAddress(value)) return false;
        int separator = value.indexOf('-');
        return (separator < 0 ? value.length() : separator) >= 3;
    }

    public static boolean isTextAddress(String value) {
        return value != null && value.length() <= 9 && TEXT.matcher(value).matches();
    }

    static boolean isAx25Address(String value) {
        return value != null && AX25.matcher(value).matches();
    }

    public static String normalize(String value) {
        String upper = value.strip().toUpperCase(Locale.ROOT);
        return upper.endsWith("-0") ? upper.substring(0, upper.length() - 2) : upper;
    }

    static boolean usesAx25(String transport) {
        return transport.startsWith("KISS_") || transport.equals("KENWOOD_SERIAL");
    }

    static boolean supports(String transport, Packet packet) {
        return supports(transport, packet.source(), packet.destination())
                && (!packet.overridePath() || !usesAx25(transport) || packet.path().stream().allMatch(AprsCallsign::isAx25Address));
    }

    static boolean supports(String transport, String source, String destination) {
        return usesAx25(transport)
                ? isAx25Address(source) && isAx25Address(destination)
                : isTextAddress(source) && isTextAddress(destination);
    }
}
