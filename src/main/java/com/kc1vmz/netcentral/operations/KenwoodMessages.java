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

import com.kc1vmz.netcentral.communication.AprsMessageProtocol;

import com.kc1vmz.netcentral.communication.*;
import java.util.*;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.context.event.EventListener;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.event.TransactionalEventListener;

@Service
public class KenwoodMessages {
    private final OperationsStore store;
    private final CommunicationRepository configurations;
    private final RoutingService routing;
    private final CommunicationManager manager;
    private final TransmissionRouter router;
    private final RadioPolicy policy;
    private final ApplicationEventPublisher events;
    public KenwoodMessages(OperationsStore store,CommunicationRepository configurations,RoutingService routing,
            CommunicationManager manager,TransmissionRouter router,RadioPolicy policy,ApplicationEventPublisher events) {
        this.store=store;this.configurations=configurations;this.routing=routing;this.manager=manager;
        this.router=router;this.policy=policy;this.events=events;
    }
    public record Acknowledge(String instance,String from,String to,String number) {}

    @EventListener
    @Transactional
    public void repeated(PacketHub.RepeatedMessage event) {
        receive(new PacketHub.UniquePacket(event.received()));
    }

    @EventListener @Order(-10) @Transactional
    public void receive(PacketHub.UniquePacket event) {
        var received=event.received();var packet=received.packet();
        var config=configurations.find(received.instanceId());
        if(config==null || !config.type().equals("KENWOOD_SERIAL") || policy.ignored(packet.source()))return;
        String info=packet.information();
        if(info.length()<11 || info.charAt(0)!=':' || info.charAt(10)!=':'
            || !info.substring(1,10).strip().equalsIgnoreCase(config.username()))return;
        String body=AprsMessageProtocol.normalize(info.substring(11));
        var parsed=AprsMessageProtocol.parse(body);
        var control=AprsMessageProtocol.control(body);
        String acknowledged=control != null ? control.number() : parsed.replyAck();
        store.lock();
        if(acknowledged != null && !acknowledged.isEmpty()) {
            // Numbers come from the shared database sequence, not a per-net counter.
            var rows=store.jdbc().queryForList("SELECT m.id,m.net_id FROM net_message m JOIN managed_net n ON n.id=m.net_id WHERE m.direction='OUT' AND m.recipient=? AND m.ack_number=? AND n.closed_at IS NULL AND m.delivery IN ('PENDING','SENT')",
                packet.source(),acknowledged);
            if(rows.size()==1) {
                String net=rows.getFirst().get("NET_ID").toString();
                if(routing.permits("NET:"+net,config.id())) {
                    store.jdbc().update("UPDATE net_message SET delivery=? WHERE id=?",control == null || control.kind().equalsIgnoreCase("ack") ? "ACKNOWLEDGED":"REJECTED",rows.getFirst().get("ID"));
                    store.jdbc().update("UPDATE managed_net SET version=version+1 WHERE id=?",net);
                }
            }
            if(control != null) return;
        }
        if(parsed.number() != null) events.publishEvent(new Acknowledge(config.id(),config.username(),packet.source(),parsed.number()));
        if(parsed.number() != null && store.duplicateRadio(config.username(),packet.source(),parsed.body()+"{"+parsed.number()))return;
        String text=parsed.body();
        var data=store.mapper().createObjectNode().put("instance",config.name()).put("from",packet.source())
            .put("to",config.username()).put("message",text).put("receivedAt",received.time().toString());
        store.saveInternal("INSTALLATION_MESSAGE",UUID.randomUUID().toString(),"",data);
        store.jdbc().update("DELETE FROM domain_record WHERE kind='INSTALLATION_MESSAGE' AND record_key NOT IN (SELECT record_key FROM domain_record WHERE kind='INSTALLATION_MESSAGE' ORDER BY updated_at DESC,record_key FETCH FIRST 100 ROWS ONLY)");
    }
    @TransactionalEventListener
    public void acknowledge(Acknowledge event) {
        manager.send(event.instance(),List.of(router.message(event.from(),event.to(),"ack"+event.number(),false)),()->true);
    }
    public List<com.fasterxml.jackson.databind.JsonNode> list() {
        store.admin();
        return store.jdbc().query("SELECT payload FROM domain_record WHERE kind='INSTALLATION_MESSAGE' ORDER BY updated_at DESC,record_key FETCH FIRST 100 ROWS ONLY",(r,n)->store.json(r.getString(1)));
    }
}
