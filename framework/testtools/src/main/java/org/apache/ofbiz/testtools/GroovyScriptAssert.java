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
package org.apache.ofbiz.testtools;

import groovy.test.GroovyTestCase;
import org.apache.ofbiz.entity.Delegator;
import org.apache.ofbiz.security.Security;
import org.apache.ofbiz.service.LocalDispatcher;

/**
 * This test case engine allow writing test in groovy script that do not need compilation.
 */
public class GroovyScriptAssert extends GroovyTestCase {

    private Delegator delegator;
    private LocalDispatcher dispatcher;
    private Security security;

    /**
     * Sets the delegator the test script uses; {@link ModelTestSuite} sets it to the suite's test delegator.
     * @param delegator the test delegator
     */
    public final void setDelegator(Delegator delegator) {
        this.delegator = delegator;
    }
    /**
     * {@return the test delegator set by the suite}
     */
    public final Delegator getDelegator() {
        return delegator;
    }

    /**
     * {@return the test dispatcher set by the suite}
     */
    public final LocalDispatcher getDispatcher() {
        return dispatcher;
    }
    /**
     * Sets the dispatcher the test script uses; {@link ModelTestSuite} sets it to the suite's test dispatcher.
     * @param dispatcher the test dispatcher
     */
    public final void setDispatcher(LocalDispatcher dispatcher) {
        this.dispatcher = dispatcher;
    }
    /**
     * Sets the security object the test script uses for permission checks; {@link ModelTestSuite} sets it to the
     * test dispatcher's.
     * @param security the security object
     */
    public final void setSecurity(Security security) {
        this.security = security;
    }
    /**
     * {@return the security object set by the suite}
     */
    public final Security getSecurity() {
        return security;
    }
}
