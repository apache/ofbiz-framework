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

import java.util.Map;

import org.apache.ofbiz.service.DispatchContext;
import org.apache.ofbiz.service.ServiceUtil;

/**
 * Example services that show how to expose a service through the REST API.
 */
public class RestExampleServices {
    /**
     * Implements the {@code createRestOrderExample} service: returns the order id of the order it is given. Nothing is
     * stored.
     * @param dctx the dispatch context
     * @param context the service context: {@code Order}, a {@link RestOrderExample}
     * @return a success result with the {@code orderId} of the order, {@code null} when the order has none
     */
    public static Map<String, Object> createRestOrderExample(DispatchContext dctx, Map<String, Object> context) {
        RestOrderExample order = (RestOrderExample) context.get("Order");
        Map<String, Object> result = ServiceUtil.returnSuccess();
        result.put("orderId", order.getOrderId());
        return result;
    }
}
