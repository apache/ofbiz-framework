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
*/
package org.apache.ofbiz.order.customer

import org.apache.ofbiz.base.util.UtilProperties
import org.apache.ofbiz.service.ServiceUtil

/**
 * Map the shipToXxx request parameters to the fields of a postal address
 * @return the address fields, or an error map when a required field is missing
 */
static Map shipToAddress(Map parameters) {
    return addressFields(parameters, 'shipTo')
}

/**
 * Map the billToXxx request parameters to the fields of a postal address
 * @return the address fields, or an error map when a required field is missing
 */
static Map billToAddress(Map parameters) {
    return addressFields(parameters, 'billTo')
}

private static Map addressFields(Map parameters, String prefix) {
    Locale locale = parameters.locale ?: Locale.getDefault()
    Map processedMap = [:]
    List<String> errorMessages = []
    if (parameters["${prefix}ContactMechId"]) {
        processedMap.contactMechId = parameters["${prefix}ContactMechId"]
    }
    if (parameters["${prefix}Name"]) {
        processedMap.toName = parameters["${prefix}Name"]
    }
    if (parameters["${prefix}AttnName"]) {
        processedMap.attnName = parameters["${prefix}AttnName"]
    }
    // address2 is copied even when empty so that clearing it on an existing address takes effect
    processedMap.address2 = parameters["${prefix}Address2"]
    Map<String, List<String>> requiredFields = [
            address1: ["${prefix}Address1", 'PartyUiLabels', 'PartyAddressLine1MissingError'],
            city: ["${prefix}City", 'PartyUiLabels', 'PartyCityMissing'],
            stateProvinceGeoId: ["${prefix}StateProvinceGeoId", 'PartyUiLabels', 'PartyStateMissingError'],
            postalCode: ["${prefix}PostalCode", 'PartyUiLabels', 'PartyPostalInformationNotFound'],
            countryGeoId: ["${prefix}CountryGeoId", 'CommonUiLabels', 'CommonCountryMissing']]
    requiredFields.each { String field, List<String> source ->
        if (parameters[source[0]]) {
            processedMap[field] = parameters[source[0]]
        } else {
            errorMessages << UtilProperties.getMessage(source[1], source[2], locale)
        }
    }
    if (errorMessages) {
        return ServiceUtil.returnError(errorMessages)
    }
    return processedMap
}
