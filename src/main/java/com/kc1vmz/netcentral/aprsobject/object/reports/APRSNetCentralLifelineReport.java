package com.kc1vmz.netcentral.aprsobject.object.reports;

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
