package com.kc1vmz.netcentral.operations;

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

import com.kc1vmz.netcentral.aprsobject.object.APRSPosition;
import com.kc1vmz.netcentral.aprsobject.object.APRSWeatherReport;
import com.kc1vmz.netcentral.communication.Packet;
import com.kc1vmz.netcentral.parser.util.APRSTime;
import java.time.ZonedDateTime;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.*;

class WeatherParsingTest {
    private APRSWeatherReport weather(String information) {
        return (APRSWeatherReport) PacketDecoder.decode(Packet.parse("KC1TLF-15>APRS:" + information));
    }

    @Test void compressedWeatherUsesEncodedWindWithOrWithoutTimestamp() {
        for (String prefix : new String[]{"!", "=", "@271628z", "/271628z"}) {
            var report = weather(prefix + "/6RF_/L&x_76Cg010t072r000p000P000h55b10132");
            assertThat(report.getLat()).isEqualTo("4722.94N");
            assertThat(report.getLon()).isEqualTo("12244.18W");
            assertThat(report.getWindDirection()).isEqualTo(88);
            assertThat(report.getWindSpeed()).isEqualTo(4);
            assertThat(report.getGust()).isEqualTo(10);
            assertThat(report.getTemperature()).isEqualTo(72);
            assertThat(report.getRainfallLast1Hr()).isZero();
            assertThat(report.getRainfallLast24Hr()).isZero();
            assertThat(report.getRainfallSinceMidnight()).isZero();
            assertThat(report.getHumidity()).isEqualTo(55);
            assertThat(report.getBarometricPressure()).isEqualTo(10132);
        }
    }

    @Test void compressedWeatherSkipsMissingGustAndIgnoresDeviceComments() {
        var report = weather("!/6RF_/L&x_22Kg...t029P000h46b10322");
        assertThat(report.getGust()).isNull();
        assertThat(report.getTemperature()).isEqualTo(29);
        for (String suffix : new String[]{"_76C", "_76CWX3in1Plus2.0 t029", "_76Cg01", ">76Cg010t072"}) {
            assertThat(PacketDecoder.decode(Packet.parse("WX001>APRS:!/6RF_/L&x" + suffix)))
                    .isInstanceOf(APRSPosition.class);
        }
    }

    @Test void validPositionlessAndMalformedRain() {
        var valid = weather("_11270853c330s001g001t043r000P026h99b10107L038wNA");
        assertThat(valid.getTemperature()).isEqualTo(43);
        assertThat(valid.getRainfallSinceMidnight()).isEqualTo(26);
        assertThat(valid.getRainfallLast1Hr()).isZero();
        assertThat(valid.getRainfallLast24Hr()).isNull();
        assertThat(valid.getLuminosity()).isEqualTo(38);
        var broken = weather("_11270122c330s001g001t040r000P14.000000000000002h99b10163L000wNA");
        assertThat(broken.getRainfallSinceMidnight()).isNull();
        assertThat(broken.getTemperature()).isEqualTo(40);
        assertThat(broken.getHumidity()).isEqualTo(99);
        assertThat(broken.getBarometricPressure()).isEqualTo(10163);
        assertThat(broken.getLuminosity()).isZero();
    }

    @Test void shortPressureDoesNotConsumeSuffix() {
        String prefix = "@271628z4133.95N/07129.60W_219/005g011t059r000P001p205h70";
        var broken = weather(prefix + "b9998wU2100 {UIV32N}t999L999");
        assertThat(broken.getBarometricPressure()).isNull();
        assertThat(broken.getWindDirection()).isEqualTo(219);
        assertThat(broken.getWindSpeed()).isEqualTo(5);
        assertThat(broken.getTemperature()).isEqualTo(59);
        assertThat(broken.getRainfallLast24Hr()).isEqualTo(205);
        assertThat(broken.getHumidity()).isEqualTo(70);
        assertThat(broken.getLuminosity()).isNull();
        assertThat(weather(prefix + "b09998wU2100").getBarometricPressure()).isEqualTo(9998);
    }

    @Test void missingWindAndMeasurementsAreNotZero() {
        var report = weather("@271628z4133.95N/07129.60W_.../...g...t-05r000h00b.....");
        assertThat(report.getWindSpeed()).isNull();
        assertThat(report.getGust()).isNull();
        assertThat(report.getTemperature()).isEqualTo(-5);
        assertThat(report.getHumidity()).isEqualTo(100);
        assertThat(report.getBarometricPressure()).isNull();
        assertThat(PacketDecoder.decode(Packet.parse("WX001>APRS:@271628z4133.95N/07129.60W_WX3in1Plus2.0 U=13.9V")))
            .isNotInstanceOf(APRSWeatherReport.class);
    }

    @Test void timestampUsesNearestValidDateAndMinutePrecision() throws Exception {
        var now = ZonedDateTime.parse("2027-01-01T00:01:45.123Z");
        assertThat(APRSTime.convertAPRSTimeToZonedDateTime("12312359", now))
            .isEqualTo(ZonedDateTime.parse("2026-12-31T23:59:00Z"));
        assertThat(APRSTime.convertAPRSTimeToZonedDateTime("312359z", now))
            .isEqualTo(ZonedDateTime.parse("2026-12-31T23:59:00Z"));
    }
}
