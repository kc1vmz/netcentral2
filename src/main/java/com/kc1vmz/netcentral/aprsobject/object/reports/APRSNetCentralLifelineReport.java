package com.kc1vmz.netcentral.aprsobject.object.reports;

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

import com.kc1vmz.netcentral.operations.Lifelines;

/** One mandatory lifeline value per federation packet, including an explicitly blank ETAG. */
public class APRSNetCentralLifelineReport extends APRSNetCentralReport {
    private final String key;
    private final String value;
    public APRSNetCentralLifelineReport(String call, String key, String value) {
        this.key = key;
        this.value = value;
        setObjectName(call);
        setReportObjectType("LF");
        setReportType("VR");
        setReportData(key + "=" + value);
    }
    public String getKey() { return key; }
    public String getValue() { return value; }
    public static APRSNetCentralLifelineReport isValid(String call, String wire) {
        if (!wire.startsWith("LFVR")) return null;
        String[] pair = wire.substring(4).split("=", 2);
        if (pair.length != 2 || !Lifelines.KEYS.contains(pair[0])) return null;
        if (pair[1].length() > 80 || pair[1].chars().anyMatch(c -> c < 32 || c > 126)) return null;
        return new APRSNetCentralLifelineReport(call, pair[0], pair[1]);
    }
}
