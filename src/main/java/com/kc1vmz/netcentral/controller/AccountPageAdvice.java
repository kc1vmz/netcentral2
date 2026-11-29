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

import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.bind.annotation.ModelAttribute;

import com.kc1vmz.netcentral.account.LocalPrincipal;

@ControllerAdvice(assignableTypes = { AccountPageController.class, HomeController.class,
        CommunicationPageController.class, NetPageController.class, SchedulePageController.class,
        OperationsPageController.class, HelpPageController.class, DataController.class })
public class AccountPageAdvice {
    @ModelAttribute("systemAdministrator")
    public boolean systemAdministrator(Authentication authentication) {
        return authentication != null && authentication.getPrincipal() instanceof LocalPrincipal
                && authentication.getAuthorities().stream().anyMatch(a -> a.getAuthority().equals("ROLE_SYSADMIN"));
    }

    @ModelAttribute("signedIn")
    public boolean signedIn(Authentication authentication) {
        return authentication != null && authentication.getPrincipal() instanceof LocalPrincipal;
    }
}
