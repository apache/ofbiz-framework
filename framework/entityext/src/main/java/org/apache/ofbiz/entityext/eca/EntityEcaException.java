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
package org.apache.ofbiz.entityext.eca;

import org.apache.ofbiz.entity.GenericEntityException;

/**
 * EntityEcaException
 */
@SuppressWarnings("serial")
public class EntityEcaException extends GenericEntityException {

    /**
     * Creates an exception with no message.
     */
    public EntityEcaException() {
        super();
    }

    /**
     * Creates an exception with a message.
     * @param str the detail message
     */
    public EntityEcaException(String str) {
        super(str);
    }

    /**
     * Creates an exception with a message and the exception that caused it.
     * @param str the detail message
     * @param nested the cause
     */
    public EntityEcaException(String str, Throwable nested) {
        super(str, nested);
    }
}
