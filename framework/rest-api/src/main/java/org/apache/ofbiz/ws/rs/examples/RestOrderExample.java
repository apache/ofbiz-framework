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

import java.util.List;

import org.apache.ofbiz.base.model.DomainModel;

/**
 * Example order used as the {@code Order} parameter of the {@code createRestOrderExample} service, showing how a
 * {@link DomainModel} describes a nested JSON request body.
 */
public final class RestOrderExample extends DomainModel {

    private String orderId;
    private String customerName;
    private List<RestOrderItemExample> items;

    /**
     * {@return the order id, or {@code null} when the request gave none}
     */
    public String getOrderId() {
        return orderId;
    }

    /**
     * Sets the order id, which the example service returns unchanged.
     * @param orderId the order id
     */
    public void setOrderId(String orderId) {
        this.orderId = orderId;
    }


    /**
     * {@return the customer name}
     */
    public String getCustomerName() {
        return customerName;
    }

    /**
     * Sets the customer name.
     * @param customerName the customer name
     */
    public void setCustomerName(String customerName) {
        this.customerName = customerName;
    }

    /**
     * {@return the order items, or {@code null} when the request gave none}
     */
    public List<RestOrderItemExample> getItems() {
        return items;
    }

    /**
     * Sets the order items.
     * @param items the order items
     */
    public void setItems(List<RestOrderItemExample> items) {
        this.items = items;
    }
}
