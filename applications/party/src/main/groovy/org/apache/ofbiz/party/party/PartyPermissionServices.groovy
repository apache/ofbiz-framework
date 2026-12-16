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

import org.apache.ofbiz.base.util.UtilProperties
import org.apache.ofbiz.entity.GenericValue

// ============== Basic Permission Checking =============

//Returns hasPermission=true if user has one of the base PARTYMGR CRUD+ADMIN permissions
/**
 * Party Manager base permission logic
 */
Map basePermissionCheck() {
    parameters.primaryPermission = 'PARTYMGR'
    Map serviceResult = run service: 'genericBasePermissionCheck', with: parameters
    return serviceResult
}

//Returns hasPermission=true if userLogin partyId equals partyId parameter
/**
 * Party ID Permission Check
 */
Map partyIdPermissionCheck(Map parameters) {
    Map result = success()
    Boolean hasPermission
    String partyId = parameters.partyId

    if (partyId && userLogin.partyId && partyId == userLogin.partyId) {
        hasPermission = true
    } else {
        String resourceDescription = parameters.resourceDescription ?: UtilProperties.getPropertyValue('CommonUiLabels',
                'CommonPermissionThisOperation')
        String failMessage = UtilProperties.getMessage('PartyUiLabels',
                'PartyPermissionErrorPartyId', [resourceDescription: resourceDescription], parameters.locale)
        hasPermission = false
        result.failMessage = failMessage
    }
    result.hasPermission = hasPermission
    return result
}

//Returns hasPermission=true if userLogin party equals partyId parameter OR
//      user has one of the base PARTYMGR CRUD+ADMIN permissions
/**
 * Base Permission Plus Party ID Permission Check
 */
Map basePlusPartyIdPermissionCheck() {
    Map result = run service: 'basePermissionCheck', with: parameters
    if (!result.hasPermission) {
        result = partyIdPermissionCheck(parameters)
    }
    return result
}

//Returns hasPermission=true if the userLogin party has the EMPLOYEE role OR
//      user has the PORTALPAGE_ADMIN permission
/**
 * Employee permission logic, used by portlets meant for employees
 */
Map employeePermissionCheck() {
    Map result = success()
    boolean hasPermission = security.hasPermission('PORTALPAGE_ADMIN', userLogin)
    if (!hasPermission && userLogin.partyId) {
        hasPermission = from('PartyRole').where(partyId: userLogin.partyId, roleTypeId: 'EMPLOYEE').cache().queryOne() != null
    }
    if (!hasPermission) {
        String resourceDescription = parameters.resourceDescription ?: UtilProperties.getPropertyValue('CommonUiLabels',
                'CommonPermissionThisOperation')
        result.failMessage = UtilProperties.getMessage('PartyUiLabels',
                'PartyPermissionErrorEmployee', [resourceDescription: resourceDescription], parameters.locale)
    }
    result.hasPermission = hasPermission
    return result
}

// ============== Additional Permission Checking =============

//Returns hasPermission=true if userLogin partyId equals partyId parameter OR
//       user has one of the base PARTYMGR or PARTYMGR_STS CRUD+ADMIN permissions
/**
 * Party status permission logic
 */
Map partyStatusPermissionCheck() {
    Map result = success()
    Boolean hasPermission = false
    if (parameters.partyId && parameters.partyId == userLogin.partyId) {
        hasPermission = true
        result.hasPermission = hasPermission
    }
    if (!hasPermission) {
        parameters.altPermission = 'PARTYMGR_STS'
        result = run service: 'basePermissionCheck', with: parameters
    }
    return result
}

//Returns hasPermission=true if userLogin partyId equals partyId parameter OR
//       user has one of the base PARTYMGR or PARTYMGR_GRP CRUD+ADMIN permissions
/**
 * Party group permission logic
 */
Map partyGroupPermissionCheck() {
    parameters.altPermission = 'PARTYMGR_GRP'
    Map result = basePlusPartyIdPermissionCheck()
    return result
}

//Returns hasPermission=true if user has one of the base PARTYMGR or PARTYMGR_SRC CRUD+ADMIN permissions
/**
 * Party datasource permission logic
 */
Map partyDatasourcePermissionCheck() {
    parameters.altPermission = 'PARTYMGR_SRC'
    Map result = run service: 'basePermissionCheck', with: parameters
    return result
}

//Returns hasPermission=true if user has one of the base PARTYMGR or PARTYMGR_ROLE CRUD+ADMIN permissions
/**
 * Party role permission logic
 */
Map partyRolePermissionCheck() {
    parameters.altPermission = 'PARTYMGR_ROLE'
    Map result = basePlusPartyIdPermissionCheck()
    return result
}

//Returns hasPermission=true if user has one of the base PARTYMGR or PARTYMGR_REL CRUD+ADMIN permissions
/**
 * Party relationship permission logic
 */
Map partyRelationshipPermissionCheck() {
    Map result = success()
    if (parameters.partyIdFrom) {
        parameters.altPermission = 'PARTYMGR_REL'
        result = run service: 'basePermissionCheck', with: parameters
    } else {
        parameters.partyIdFrom = userLogin.partyId
        result.hasPermission = true
    }
    return result
}

//Returns hasPermission=true if userLogin partyId equals partyId parameter OR
//       user has one of the base PARTYMGR or PARTYMGR_PCM CRUD+ADMIN permissions
/**
 * Party contact mech permission logic
 */
Map partyContactMechPermissionCheck() {
    Map result = success()
    if (!parameters.partyId || userLogin.partyId == parameters.partyId) {
        Boolean hasPermission = true
        result.hasPermission = hasPermission
    } else {
        parameters.altPermission = 'PARTYMGR_PCM'
        result = run service: 'basePermissionCheck', with: parameters
    }
    return result
}

//Accept/Decline PartyInvitation Permission Checks
/**
 * Accept and Decline PartyInvitation Permission Logic
 */
Map accAndDecPartyInvitationPermissionCheck() {
    Map result = success()
    Boolean hasPermission = false
    if (security.hasEntityPermission('PARTYMGR_UPDATE', '_UPDATE', parameters.userLogin)) {
        hasPermission = true
        result.hasPermission = hasPermission
    }
    if (!hasPermission) {
        GenericValue partyInvitation = from('PartyInvitation').where(parameters).queryOne()
        if (partyInvitation?.partyId) {
            if (partyInvitation.partyId == userLogin.partyId) {
                hasPermission = true
                result.hasPermission = hasPermission
            }
        } else {
            require(partyInvitation?.emailAddress as boolean, 'PartyUiLabels', 'PartyInvitationNotValidError')
            Map serviceResult = run service: 'findPartyFromEmailAddress', with: [address: partyInvitation.emailAddress]
            String partyId = serviceResult.partyId
            if (!partyId) {
                return error('PartyUiLabels', 'PartyInvitationNotValidError')
            }
            if (partyId == userLogin.partyId) {
                hasPermission = true
                result.hasPermission = hasPermission
            }
        }
    }
    if (!hasPermission) {
        String failMessage = UtilProperties.getMessage('PartyUiLabels', 'PartyInvitationAccAndDecPermissionError', parameters.locale)
        logWarning(failMessage)
        result.failMessage = failMessage
        result.hasPermission = hasPermission
    }
    return result
}

//Cancel PartyInvitation Permission Checks
/**
 * Cancel PartyInvitation Permission Logic
 */
Map cancelPartyInvitationPermissionCheck() {
    Map result = success()
    Boolean hasPermission = false
    if (security.hasEntityPermission('PARTYMGR_UPDATE', '_UPDATE', parameters.userLogin)) {
        hasPermission = true
        result.hasPermission = hasPermission
    }
    if (!hasPermission) {
        GenericValue partyInvitation = from('PartyInvitation').where(parameters).queryOne()
        if (partyInvitation?.partyIdFrom
                && partyInvitation.partyIdFrom == userLogin.partyId) {
            hasPermission = true
            result.hasPermission = hasPermission
        }
        if (!hasPermission) {
            if (partyInvitation?.partyId) {
                if (partyInvitation?.partyId == userLogin.partyId) {
                    hasPermission = true
                    result.hasPermission = hasPermission
                }
            } else {
                if (!partyInvitation?.emailAddress) {
                    String errorMessage = label('PartyUiLabels', 'PartyInvitationNotValidError')
                    logError(errorMessage)
                    fail(errorMessage)
                }
                Map findPartyCtx = [address: partyInvitation.emailAddress]
                Map serviceResult = run service: 'findPartyFromEmailAddress', with: findPartyCtx
                String partyId = serviceResult.partyId
                if (partyId) {
                    if (partyId == userLogin.partyId) {
                        hasPermission = true
                        result.hasPermission = hasPermission
                    }
                } else {
                    String errorMessage = label('PartyUiLabels', 'PartyInvitationNotValidError')
                    logError(errorMessage)
                    return error(errorMessage)
                }
            }
        }
    }
    if (!hasPermission) {
        String failMessage = UtilProperties.getMessage('PartyUiLabels', 'PartyInvitationCancelPermissionError', parameters.locale)
        logWarning(failMessage)
        result.failMessage = failMessage
        result.hasPermission = hasPermission
    }
    return result
}

//Returns hasPermission=true if userLogin partyId is the sender or recipient of the communication event
//       (see isCommunicationEventParty) OR user has one of the base PARTYMGR or PARTYMGR_CME CRUD+ADMIN permissions
/**
 * Communication Event permission logic
 */
Map partyCommunicationEventPermissionCheck() {
    Map result = success()
    String action = parameters.mainAction ?: parameters.action
    if (parameters.communicationEventTypeId == 'EMAIL_COMMUNICATION' && action == 'CREATE') {
        parameters.altPermission = 'PARTYMGR_CME-EMAIL'
    } else if (parameters.communicationEventTypeId == 'COMMENT_NOTE' && action == 'CREATE') {
        parameters.altPermission = 'PARTYMGR_CME-NOTE'
    } else if (isCommunicationEventParty(action)) {
        result.hasPermission = true
    } else {
        parameters.altPermission = 'PARTYMGR_CME'
    }
    if (!result.hasPermission) {
        parameters.mainAction = action
        result = run service: 'basePermissionCheck', with: parameters
    }
    return result
}

//Returns hasPermission=true under the same rule as partyCommunicationEventPermissionCheck, for callers
//      (e.g. CommEventContentAssoc) that only carry communicationEventId rather than partyIdFrom/partyIdTo
/**
 * Communication Event content-association permission logic
 */
Map commEventContentAssocPermissionCheck() {
    GenericValue communicationEvent = parameters.communicationEventId
            ? from('CommunicationEvent').where(communicationEventId: parameters.communicationEventId).queryOne()
            : null
    if (communicationEvent) {
        parameters.partyIdFrom = communicationEvent.partyIdFrom
        parameters.partyIdTo = communicationEvent.partyIdTo
        parameters.communicationEventTypeId = communicationEvent.communicationEventTypeId
    }
    return partyCommunicationEventPermissionCheck()
}

/**
 * Whether the logged-in party is the sender or recipient of the communication event.
 * The partyIdFrom or partyIdTo parameter must be the logged-in party. For any action other
 * than CREATE, the stored communication event must also have that party as its sender or
 * recipient, because the parameters alone are chosen by the caller.
 */
boolean isCommunicationEventParty(String action) {
    String partyId = userLogin.partyId
    if (!partyId || (parameters.partyIdFrom != partyId && parameters.partyIdTo != partyId)) {
        return false
    }
    if (action == 'CREATE') {
        return true
    }
    GenericValue communicationEvent = parameters.communicationEventId
            ? from('CommunicationEvent').where(communicationEventId: parameters.communicationEventId).queryOne()
            : null
    return communicationEvent
            && (communicationEvent.partyIdFrom == partyId || communicationEvent.partyIdTo == partyId)
}
