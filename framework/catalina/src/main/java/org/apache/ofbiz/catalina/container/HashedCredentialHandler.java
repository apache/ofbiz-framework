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
package org.apache.ofbiz.catalina.container;

import org.apache.catalina.CredentialHandler;
import org.apache.ofbiz.base.crypto.HashCrypt;
import org.apache.ofbiz.common.login.LoginServices;

/**
 * Tomcat credential handler for {@link OFBizRealm} when {@code password.encrypt=true} in security.properties:
 * checks a password against the hashed {@code UserLogin.currentPassword} with the hash type OFBiz login uses.
 */
public class HashedCredentialHandler implements CredentialHandler {
    @Override
    public boolean matches(String inputCredentials, String storedCredentials) {
        return LoginServices.checkPassword(storedCredentials, true, inputCredentials);
    }

    @Override
    public String mutate(String inputCredentials) {
        return HashCrypt.cryptUTF8(LoginServices.getHashType(), null, inputCredentials);
    }
}
