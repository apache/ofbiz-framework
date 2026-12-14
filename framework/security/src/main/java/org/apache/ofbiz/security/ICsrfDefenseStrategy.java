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

import org.apache.ofbiz.webapp.control.RequestHandlerExceptionAllowExternalRequests;

/**
 * Policy used by {@link CsrfUtil} to generate and check CSRF tokens. The implementation is chosen by the
 * {@code csrf.defense.strategy} property in {@code security.properties}.
 */
public interface ICsrfDefenseStrategy {

    /**
     * Generates a new CSRF token value.
     * @return the new token, or {@code null} when the strategy does not use tokens
     */
    String generateToken();

    /**
     * Limit the number of subfolders in request uri to reduce the number of CSRF tokens needed.
     * @param requestUri the request URI, without the leading slash and the {@code /control/} part
     * @return the number of path segments to keep when looking up the token, or less than 1 to keep the whole URI
     */
    int maxSubFolderInRequestUrlForTokenMapLookup(String requestUri);

    /**
     * Override security csrf-token value in request map
     * @param requestUri the request URI of the request map
     * @param requestMapMethod  get, post or all
     * @param securityCsrfToken the {@code csrf-token} attribute of the request map's {@code security} element, may be
     *     {@code null} when not set
     * @return {@code true} when requests to this request map must carry a valid CSRF token
     */
    boolean modifySecurityCsrfToken(String requestUri, String requestMapMethod, String securityCsrfToken);

    /**
     * Whether to reuse the token after it is consumed
     * @param requestUri the request URI the token was checked for
     * @param requestMethod GET, POST, or PUT
     * @return {@code true} to keep the token in the token map, {@code false} to remove it so that it is used only once
     */
    boolean keepTokenAfterUse(String requestUri, String requestMethod);

    /**
     * Handles a non-AJAX request whose CSRF token is missing or does not match the one in the token map.
     * @param requestUri the request URI that was checked
     * @param request the HTTP request
     * @throws RequestHandlerExceptionAllowExternalRequests to stop the request; an implementation that does nothing
     *     lets the request through
     */
    void invalidTokenResponse(String requestUri, HttpServletRequest request)
            throws RequestHandlerExceptionAllowExternalRequests;

}
