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
package org.apache.ofbiz.ws.rs.common;

/**
 * HTTP authentication schemes the REST API accepts in the {@code Authorization} header.
 */
public enum AuthenticationScheme {

    /** HTTP Basic, used to obtain a token from the {@code /auth} endpoints. */
    BASIC("Basic"),
    /** Bearer token, used with a JWT to call the API resources. */
    BEARER("Bearer");
    private String scheme;
    /** Realm named in the {@code WWW-Authenticate} header of 401 responses. */
    public static final String REALM = "OFBiz";
    AuthenticationScheme(String scheme) {
        this.scheme = scheme;
    }
    /**
     * Returns the scheme string as used in HTTP {@code Authorization}
     * and {@code WWW-Authenticate} headers.
     *
     * @return the scheme name, either {@code "Basic"} or {@code "Bearer"}
     */
    public String getScheme() {
        return scheme;
    }
}
