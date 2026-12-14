/*
 * Licensed to the Apache Software Foundation (ASF) under one
 * or more contributor license agreements.  See the NOTICE file
 * distributed with this work for additional information
 * regarding copyright ownership.  The ASF licenses this file
 * to you under the Apache License, Version 2.0 (the
 * "License"); you may not use this file except in compliance
 * with the License.  You may obtain a copy of the License at
 *
 * http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing,
 * software distributed under the License is distributed on an
 * "AS IS" BASIS, WITHOUT WARRANTIES OR CONDITIONS OF ANY
 * KIND, either express or implied.  See the License for the
 * specific language governing permissions and limitations
 * under the License.
 *******************************************************************************/
package org.apache.ofbiz.security;

import jakarta.servlet.http.HttpServletRequest;

/**
 * CSRF defense strategy that turns the protection off: it generates no tokens, treats every request map as not
 * needing a token and ignores invalid tokens. It is the default when {@code csrf.defense.strategy} is not set.
 */
public class NoCsrfDefenseStrategy implements ICsrfDefenseStrategy {

    @Override
    public String generateToken() {
        return null;
    }

    @Override
    public int maxSubFolderInRequestUrlForTokenMapLookup(String requestUri) {
        return 0;
    }

    @Override
    public boolean modifySecurityCsrfToken(String requestUri, String requestMapMethod, String securityCsrfToken) {
        // all SecurityCsrfToken checks in request maps are read as false
        return false;
    }

    @Override
    public boolean keepTokenAfterUse(String requestUri, String requestMethod) {
        return false;
    }

    @Override
    public void invalidTokenResponse(String requestUri, HttpServletRequest request) {

    }
}
