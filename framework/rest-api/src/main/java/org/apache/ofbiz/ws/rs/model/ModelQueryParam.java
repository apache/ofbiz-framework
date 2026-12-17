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
 * Model of a {@code <queryParam>} element of an operation, which adds a query parameter to the generated OpenAPI document of
 * a {@code get} operation.
 */
public class ModelQueryParam {

    private String name;
    private String description;
    private String type;

    /**
     * {@return the query parameter name, from the {@code name} attribute}
     */
    public String getName() {
        return name;
    }

    /**
     * Sets the query parameter name.
     * @param name the name, which must be that of an input parameter of the operation's service to be documented
     */
    public void setName(String name) {
        this.name = name;
    }

    /**
     * Sets the query parameter name and returns this instance.
     * @param name the name, which must be that of an input parameter of the operation's service to be documented
     * @return this {@link ModelQueryParam} instance
     */
    public ModelQueryParam name(String name) {
        this.name = name;
        return this;
    }

    /**
     * {@return the description, from the {@code description} attribute}
     */
    public String getDescription() {
        return description;
    }


    /**
     * Sets the description.
     * @param description the description; when empty, that of the service parameter is used
     */
    public void setDescription(String description) {
        this.description = description;
    }

    /**
     * Sets the description and returns this instance.
     * @param description the description; when empty, that of the service parameter is used
     * @return this {@link ModelQueryParam} instance
     */
    public ModelQueryParam description(String description) {
        this.description = description;
        return this;
    }

    /**
     * {@return the OpenAPI type, from the {@code type} attribute, or {@code string} when it is {@code null}}
     */
    public String getType() {
        return type != null ? type : "string";
    }

    /**
     * Sets the OpenAPI type.
     * @param type the type, such as {@code string}, {@code integer} or {@code boolean}
     */
    public void setType(String type) {
        this.type = type;
    }

    /**
     * Sets the OpenAPI type and returns this instance.
     * @param type the type, such as {@code string}, {@code integer} or {@code boolean}
     * @return this {@link ModelQueryParam} instance
     */
    public ModelQueryParam type(String type) {
        this.type = type;
        return this;
    }

}
