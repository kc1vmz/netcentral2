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

import java.util.regex.Pattern;

/** Message-only parsing; never trim binary position payloads. */
public final class AprsMessageProtocol {
    private static final Pattern SUFFIX = Pattern.compile("\\{([A-Za-z0-9]{1,5})(?:}([A-Za-z0-9]{0,5}))?$");
    private static final Pattern CONTROL = Pattern.compile("(?i)^(ack|rej)([A-Za-z0-9]{1,5})(?:}[A-Za-z0-9]{0,5})?$");
    private AprsMessageProtocol() {}
    public record Message(String body, String number, String replyAck) {}
    public record Control(String kind, String number) {}
    public static String normalize(String text) {
        int end = text.length();
        while (end > 0 && (text.charAt(end-1) == '\r' || text.charAt(end-1) == '\n')) end--;
        return text.substring(0,end);
    }
    public static Message parse(String text) {
        text = normalize(text);
        var match = SUFFIX.matcher(text);
        return match.find() ? new Message(text.substring(0,match.start()),match.group(1),match.group(2))
                : new Message(text,null,null);
    }
    public static Control control(String text) {
        var match = CONTROL.matcher(normalize(text));
        return match.matches() ? new Control(match.group(1),match.group(2)) : null;
    }
}
