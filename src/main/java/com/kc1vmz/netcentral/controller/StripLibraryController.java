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

import com.kc1vmz.netcentral.accessor.StripLibraryAccessor;
import com.kc1vmz.netcentral.accessor.StripLibraryAccessor.Input;
import com.kc1vmz.netcentral.accessor.StripLibraryAccessor.Library;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import java.util.Map;

@RestController
@RequestMapping("/api/v1/strip-library")
public class StripLibraryController {
    private final StripLibraryAccessor library;
    public StripLibraryController(StripLibraryAccessor library) { this.library = library; }
    @GetMapping public Library list() { return library.list(); }
    @PostMapping public Library create(@RequestBody Input input) { return library.save(null, input); }
    @PutMapping("/{id}") public Library update(@PathVariable String id, @RequestBody Input input) { return library.save(id, input); }
    @DeleteMapping("/{id}") public Library delete(@PathVariable String id, @RequestParam long version) { return library.delete(id, version); }
    @ExceptionHandler(ResponseStatusException.class)
    public ResponseEntity<Map<String,String>> invalid(ResponseStatusException error) {
        return ResponseEntity.status(error.getStatusCode()).body(Map.of("message", error.getReason()));
    }
    @ExceptionHandler(AccessDeniedException.class)
    public ResponseEntity<Map<String,String>> forbidden(AccessDeniedException error) {
        return ResponseEntity.status(403).body(Map.of("message", error.getMessage()));
    }
}

