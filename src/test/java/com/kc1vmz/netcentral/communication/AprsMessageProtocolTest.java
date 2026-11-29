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

import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.context.ApplicationEventPublisher;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

class AprsMessageProtocolTest {
    @Test
    void parsesMessageNumbersReplyAckAndControlWithoutStrippingSpaces() {
        var message = AprsMessageProtocol.parse(" H {18}6E\r\n");
        assertThat(message.body()).isEqualTo(" H ");
        assertThat(message.number()).isEqualTo("18");
        assertThat(message.replyAck()).isEqualTo("6E");
        assertThat(AprsMessageProtocol.parse("H{18}").replyAck()).isEmpty();
        assertThat(AprsMessageProtocol.parse("H{123456").number()).isNull();
        assertThat(AprsMessageProtocol.control("ack6E\r").number()).isEqualTo("6E");
        assertThat(AprsMessageProtocol.control("rej6E}18\n").kind()).isEqualTo("rej");
    }

    @Test
    void normalizesOnlyTrailingMessageLineEndingsAndPreservesBinaryData() {
        assertThat(new Packet("N1ABC","APRS",List.of(),":NET001   :H{18\r\n").information())
                .isEqualTo(":NET001   :H{18");
        String binary = "`abc" + (char) 0x1c + "xyz ";
        assertThat(new Packet("N1ABC","APRS",List.of(),binary).information()).isEqualTo(binary);
        assertThatThrownBy(() -> new Packet("N1ABC","APRS",List.of(),":NET001   :H\rINJECT"))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void kissDecoderAcceptsMessageCarriageReturnFromRadio() {
        var original = new Packet("N1ABC","APRS",List.of(),":NET001   :H{18");
        byte[] encoded = KissCodec.encode(original,0);
        var decoder = new KissCodec.Decoder();
        for (int i=0; i<encoded.length-1; i++) decoder.accept(encoded[i] & 255);
        decoder.accept(13);
        byte[] frame = decoder.accept(0xc0);
        assertThat(KissCodec.decode(frame,0)).isEqualTo(original);
    }

    @Test
    void repeatedNumberedMessagesReachAckHandlersWithoutRepeatingDomainEvents() {
        var publisher = mock(ApplicationEventPublisher.class);
        var hub = new PacketHub(publisher);
        hub.start();
        try {
            hub.receive("one",new Packet("N1ABC","APRS",List.of(),":NET001   :H{18"));
            hub.receive("two",new Packet("N1ABC","APRS",List.of("WIDE1-1"),":NET001   :H{18\r"));
            verify(publisher,timeout(3000)).publishEvent(isA(PacketHub.RepeatedMessage.class));
            verify(publisher,times(1)).publishEvent(isA(PacketHub.UniquePacket.class));
        } finally { hub.stop(); }
    }
}
