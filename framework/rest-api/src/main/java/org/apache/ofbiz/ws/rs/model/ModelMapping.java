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
package org.apache.ofbiz.ws.rs.model;

/**
 * Model of a {@code <mapping>} element of an {@code <api>}: names the class of the elements of a list parameter, so that
 * the generated OpenAPI document can describe them.
 */
public class ModelMapping {

    private String name;
    private String className;

    /**
     * {@return the name of the list service parameter the mapping applies to, from the {@code name} attribute}
     */
    public String getName() {
        return name;
    }

    /**
     * Sets the name of the list service parameter the mapping applies to and returns this instance.
     * @param name the service parameter name
     * @return this {@link ModelMapping} instance
     */
    public ModelMapping name(String name) {
        this.name = name;
        return this;
    }

    /**
     * Sets the name of the list service parameter the mapping applies to.
     * @param name the service parameter name
     */
    public void setName(String name) {
        this.name = name;
    }

    /**
     * {@return the fully qualified name of the list element class, from the {@code className} attribute}
     */
    public String getClassName() {
        return className;
    }

    /**
     * Sets the class of the list elements and returns this instance.
     * @param className the fully qualified class name
     * @return this {@link ModelMapping} instance
     */
    public ModelMapping className(String className) {
        this.className = className;
        return this;
    }

    /**
     * Sets the class of the list elements.
     * @param className the fully qualified class name
     */
    public void setClassName(String className) {
        this.className = className;
    }
}
