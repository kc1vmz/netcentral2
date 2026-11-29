package com.kc1vmz.netcentral.controller;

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

import jakarta.servlet.http.HttpServletRequest;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import com.kc1vmz.netcentral.accessor.LiveViewAccessor;
import com.kc1vmz.netcentral.account.LocalPrincipal;
import com.kc1vmz.netcentral.operations.LiveEventStream;
import com.kc1vmz.netcentral.operations.LiveDisconnectHandler;

@RestController
@RequestMapping("/api/v1/live")
public class LiveViewController {
    private final LiveViewAccessor views;
    private final LiveEventStream events;

    public LiveViewController(LiveViewAccessor views, LiveEventStream events) {
        this.views = views;
        this.events = events;
    }

    @GetMapping("/snapshot")
    public LiveViewAccessor.Snapshot snapshot(@AuthenticationPrincipal LocalPrincipal principal) {
        return views.snapshot(principal);
    }

    @GetMapping(value = "/events", produces = "text/event-stream")
    public SseEmitter events(@AuthenticationPrincipal LocalPrincipal principal, HttpServletRequest request) {
        var emitter = events.open(principal, request.getSession(false));
        request.setAttribute(LiveDisconnectHandler.LIVE_STREAM, true);
        return emitter;
    }
}
