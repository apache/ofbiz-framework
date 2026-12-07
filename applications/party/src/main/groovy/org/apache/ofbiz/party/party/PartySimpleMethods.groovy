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
package org.apache.ofbiz.party.party

import org.apache.ofbiz.entity.GenericValue
import org.apache.ofbiz.minilang.SimpleMapProcessor
import org.apache.ofbiz.service.GenericServiceException
import org.apache.ofbiz.service.ServiceUtil

/**
 * Creates a party group, role and contactMechs
 * @return result
 */
Map createPartyGroupRoleAndContactMechs() {
    try {
        parameters.partyGroupContext = resolvePartyGroupMap()
    } catch (GenericServiceException e) {
        fail(e.toString())
    }

    parameters.partyGroupContext.partyTypeId = 'PARTY_GROUP'
    Map serviceResult = run service: 'createPartyGroup', with: parameters.partyGroupContext
    if (ServiceUtil.isError(serviceResult)) {
        return serviceResult
    }
    Map result = success()
    result.partyId = serviceResult.partyId
    parameters.partyId = serviceResult.partyId

    if (parameters.roleTypeId) {
        Map serviceResultCPR = run service: 'createPartyRole', with: [partyId: serviceResult.partyId,
                                                                     roleTypeId: parameters.roleTypeId]
        if (ServiceUtil.isError(serviceResultCPR)) {
            return serviceResultCPR
        }
    }
    try {
        if (parameters.address1) {
            parameters.postalAddressContext = resolvePostalAddressMap()
        }
        if (parameters.contactNumber) {
            parameters.telecomNumberContext = resolveTelecomNumberMap()
        }
        if (parameters.emailAddress) {
            resolveEmailAddressMap()
            Map emailAddressContext = [:]
            emailAddressContext.partyId = parameters.partyId
            emailAddressContext.emailAddress = parameters.emailAddress
            parameters.emailAddressContext = emailAddressContext
        }
    } catch (GenericServiceException e) {
        fail(e.toString())
    }

    run service: 'createPartyContactMechs', with: parameters
    return result
}

/**
 * Verify the party already holds the given role before a role-based association is created,
 * so that a later ensurePartyRole does not silently create a spurious PartyRole
 * @return success if the PartyRole exists, error otherwise
 */
Map checkPartyRoleExists() {
    if (from('PartyRole').where(partyId: parameters.partyId, roleTypeId: parameters.roleTypeId).cache().queryOne()) {
        return success()
    }
    GenericValue roleType = from('RoleType').where(roleTypeId: parameters.roleTypeId).cache().queryOne()
    return error('PartyErrorUiLabels', 'PartyRoleAssociationRequired',
            [partyId: parameters.partyId, roleDescription: roleType?.get('description', locale) ?: parameters.roleTypeId])
}

// TODO need to convert from MapProcessor
Map resolvePartyGroupMap() {
    return resolvePartyProcessMap('party/minilang/party/PartyMapProcs.xml', 'partyGroup')
}
Map resolvePostalAddressMap() {
    return resolvePartyProcessMap('party/minilang/contact/PartyContactMechMapProcs.xml', 'postalAddress')
}
Map resolveTelecomNumberMap() {
    return resolvePartyProcessMap('party/minilang/contact/PartyContactMechMapProcs.xml', 'telecomNumber')
}
Map resolveEmailAddressMap() {
    return resolvePartyProcessMap('party/minilang/contact/PartyContactMechMapProcs.xml', 'emailAddress')
}
Map resolvePartyProcessMap(String mapProcessorPath, String processMapName) {
    List messages = []
    Map resultMap = [:]
    SimpleMapProcessor.runSimpleMapProcessor('component://' + mapProcessorPath, processMapName, parameters, resultMap, messages, context.locale)
    // Check errors
    if (messages) {
        throw new GenericServiceException(messages.join(','))
    }
    return resultMap
}
