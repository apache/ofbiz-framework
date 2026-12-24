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
 * Model of an {@code <example>} element of an operation: a sample body shown in the generated OpenAPI document for the
 * response with the same status code.
 */
public class ModelExample {

    private String type;
    private String code;
    private String exampleText;

    /**
     * {@return the kind of example, {@code response} or {@code parameter}, from the {@code type} attribute}
     */
    public String getType() {
        return type;
    }

    /**
     * Sets the kind of example.
     * @param type the kind, {@code response} or {@code parameter}; only {@code response} examples are shown
     */
    public void setType(String type) {
        this.type = type;
    }

    /**
     * Sets the kind of example and returns this instance.
     * @param type the kind, {@code response} or {@code parameter}; only {@code response} examples are shown
     * @return this {@link ModelExample} instance
     */
    public ModelExample type(String type) {
        this.type = type;
        return this;
    }

    /**
     * {@return the HTTP status code the example is for, from the {@code code} attribute}
     */
    public String getCode() {
        return code;
    }

    /**
     * Sets the HTTP status code the example is for.
     * @param code the status code, such as {@code 200}
     */
    public void setCode(String code) {
        this.code = code;
    }

    /**
     * Sets the HTTP status code the example is for and returns this instance.
     * @param code the status code, such as {@code 200}
     * @return this {@link ModelExample} instance
     */
    public ModelExample code(String code) {
        this.code = code;
        return this;
    }


    /**
     * {@return the text of the {@code <example>} element, normally a JSON object}
     */
    public String getExampleText() {
        return exampleText;
    }


    /**
     * Sets the example text.
     * @param exampleText the text, shown as a JSON object when it parses as one and as plain text otherwise
     */
    public void setExampleText(String exampleText) {
        this.exampleText = exampleText;
    }

    /**
     * Sets the example text and returns this instance.
     * @param exampleText the text, shown as a JSON object when it parses as one and as plain text otherwise
     * @return this {@link ModelExample} instance
     */
    public ModelExample exampleText(String exampleText) {
        this.exampleText = exampleText;
        return this;
    }

}
