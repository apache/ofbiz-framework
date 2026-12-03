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

import org.apache.ofbiz.party.party.PartyHelper

import org.apache.ofbiz.base.util.UtilDateTime
import org.apache.ofbiz.entity.GenericValue

// Party Invitation Services
Map createPartyInvitation() {
    Map result = success()
    GenericValue newEntity = makeValue('PartyInvitation', parameters)
    newEntity.partyInvitationId = delegator.getNextSeqId('PartyInvitation')
    result.partyInvitationId = newEntity.partyInvitationId
    if (! parameters.toName && parameters.partyId) {
        newEntity.toName = PartyHelper.getPartyName(delegator, parameters.partyId, false)
    }
    newEntity.lastInviteDate = newEntity.lastInviteDate ?: UtilDateTime.nowTimestamp()
    newEntity.create()
    return result
}

Map updatePartyInvitation() {
    GenericValue lookedUpValue = from('PartyInvitation').where(parameters).queryOne()
    if (!lookedUpValue) {
        return error('PartyUiLabels', 'PartyInvitationNotValidError')
    }
    if (! parameters.toName && parameters.partyId) {
        parameters.toName = PartyHelper.getPartyName(delegator, parameters.partyId, false)
    }
    lookedUpValue.setNonPKFields(parameters)
    lookedUpValue.store()
    return success()
}

Map acceptPartyInvitation() {
    List partyInvitationGroupAssocs = from('PartyInvitationGroupAssoc')
            .where(partyInvitationId: parameters.partyInvitationId)
            .queryList()
    if (partyInvitationGroupAssocs) {
        Map createPartyRelationshipCtx = [partyIdTo: parameters.partyId,
                                          partyRelationshipTypeId: 'GROUP_ROLLUP']
        partyInvitationGroupAssocs.each {
            createPartyRelationshipCtx.partyIdFrom = it.partyIdTo
            run service: 'createPartyRelationship', with: createPartyRelationshipCtx
        }
    }

    List partyInvitationRoleAssocs = from('PartyInvitationRoleAssoc')
            .where(partyInvitationId: parameters.partyInvitationId)
            .queryList()
    if (partyInvitationRoleAssocs) {
        // createPartyRole carries the permission check, ensurePartyRole does not
        partyInvitationRoleAssocs.each {
            if (!from('PartyRole').where(partyId: parameters.partyId, roleTypeId: it.roleTypeId).queryOne()) {
                run service: 'createPartyRole', with: [partyId: parameters.partyId, roleTypeId: it.roleTypeId]
            }
        }
    }

    // updatePartyInvitation requires PARTYMGR_UPDATE; accepting is part of this already permitted operation
    GenericValue systemUserLogin = from('UserLogin').where(userLoginId: 'system').cache().queryOne()
    Map updatePartyInvitationCtx = [partyInvitationId: parameters.partyInvitationId,
                                    statusId: 'PARTYINV_ACCEPTED',
                                    userLogin: systemUserLogin]
    Map result = run service: 'updatePartyInvitation', with: updatePartyInvitationCtx
    return result
}

Map declinePartyInvitation() {
    // updatePartyInvitation requires PARTYMGR_UPDATE; declining is part of this already permitted operation
    GenericValue systemUserLogin = from('UserLogin').where(userLoginId: 'system').cache().queryOne()
    return run(service: 'updatePartyInvitation', with: [partyInvitationId: parameters.partyInvitationId,
                                                        statusId: 'PARTYINV_DECLINED',
                                                        userLogin: systemUserLogin])
}

Map cancelPartyInvitation() {
    // updatePartyInvitation requires PARTYMGR_UPDATE; cancelling is part of this already permitted operation
    GenericValue systemUserLogin = from('UserLogin').where(userLoginId: 'system').cache().queryOne()
    return run(service: 'updatePartyInvitation', with: [partyInvitationId: parameters.partyInvitationId,
                                                        statusId: 'PARTYINV_CANCELLED',
                                                        userLogin: systemUserLogin])
}
