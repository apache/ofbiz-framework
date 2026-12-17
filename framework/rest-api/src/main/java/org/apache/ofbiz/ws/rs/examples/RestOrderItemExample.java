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
package org.apache.ofbiz.ws.rs.examples;

import org.apache.ofbiz.base.model.DomainModel;

/**
 * Example order item, an element of the {@code items} list of a {@link RestOrderExample}.
 */
public final class RestOrderItemExample extends DomainModel {

    private String productId;
    private Integer quantity;

    /**
     * {@return the id of the ordered product}
     */
    public String getProductId() {
        return productId;
    }

    /**
     * Sets the id of the ordered product.
     * @param productId the product id
     */
    public void setProductId(String productId) {
        this.productId = productId;
    }

    /**
     * {@return the ordered quantity}
     */
    public Integer getQuantity() {
        return quantity;
    }

    /**
     * Sets the ordered quantity.
     * @param quantity the quantity
     */
    public void setQuantity(Integer quantity) {
        this.quantity = quantity;
    }
}
