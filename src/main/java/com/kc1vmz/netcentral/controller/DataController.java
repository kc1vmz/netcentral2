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

import com.kc1vmz.netcentral.accessor.DataMaintenanceAccessor;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.*;

@Controller
public class DataController {
    private final DataMaintenanceAccessor data;
    public DataController(DataMaintenanceAccessor data) { this.data = data; }

    @GetMapping("/setup/data")
    public String page() { data.requireSysadmin(); return "data-settings"; }

    @DeleteMapping({"/api/v1/data/aprs", "/api/v1/APRSObjects/all/now"})
    @ResponseBody
    public void aprs() { data.deleteAprs(); }

    @DeleteMapping("/api/v1/data/nets")
    @ResponseBody
    public void nets() { data.deleteNets(); }
}
