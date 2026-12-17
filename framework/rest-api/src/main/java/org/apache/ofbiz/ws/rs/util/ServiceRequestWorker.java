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
package org.apache.ofbiz.ws.rs.util;

import java.util.LinkedHashMap;
import java.util.Map;

import org.apache.ofbiz.service.ModelParam;
import org.apache.ofbiz.service.ModelService;

/**
 * Helper that prepares service results for REST responses.
 */
public final class ServiceRequestWorker {
    /**
     * Collects the non-internal OUT parameters of a service from its result, in alphabetical order. Parameters missing from the
     * result are included with a {@code null} value.
     * @param service the service definition
     * @param result the service result
     * @return the response data, keyed by parameter name
     */
    public static Map<String, Object> extractResponseData(ModelService service, Map<String, Object> result) {
        Map<String, Object> responseData = new LinkedHashMap<>();
        for (String outParamName : service.getOutParamNames()) {
            ModelParam outParam = service.getParam(outParamName);
            if (!outParam.isInternal()) {
                Object value = result.get(outParamName);
                responseData.put(outParamName, value);
            }
        }
        return responseData;
    }
}
