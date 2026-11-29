package com.kc1vmz.netcentral.config;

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

import org.springdoc.core.properties.SwaggerUiConfigProperties;
import org.springdoc.core.properties.SwaggerUiOAuthProperties;
import org.springdoc.core.providers.ObjectMapperProvider;
import org.springdoc.webmvc.ui.SwaggerIndexPageTransformer;
import org.springdoc.webmvc.ui.SwaggerWelcomeCommon;
import org.springframework.stereotype.Component;

/** Keep the existing session CSRF repository, including its masked token handling. */
@Component
public class SwaggerCsrfTransformer extends SwaggerIndexPageTransformer {
    public SwaggerCsrfTransformer(SwaggerUiConfigProperties ui, SwaggerUiOAuthProperties oauth,
            SwaggerWelcomeCommon welcome, ObjectMapperProvider mapper) {
        super(ui, oauth, welcome, mapper);
    }

    @Override
    protected String addCSRF(String html) {
        return html.replace("SwaggerUIBundle({", "SwaggerUIBundle({" + """
            requestInterceptor: async function(request) {
              const target = new URL(request.url, window.location.href);
              const base = window.location.pathname.substring(0, window.location.pathname.indexOf('/swagger-ui/'));
              if (target.origin === window.location.origin && target.pathname.startsWith(base + '/api/v1/')) {
                request.credentials = 'same-origin';
                if (!['GET', 'HEAD', 'OPTIONS'].includes((request.method || 'GET').toUpperCase())) {
                  const response = await fetch(base + '/api/v1/csrf', {credentials: 'same-origin', cache: 'no-store'});
                  if (!response.ok) throw new Error('Could not obtain CSRF token; sign in again.');
                  const csrf = await response.json();
                  request.headers = request.headers || {};
                  request.headers[csrf.headerName] = csrf.token;
                }
              }
              return request;
            },
            """);
    }
}
