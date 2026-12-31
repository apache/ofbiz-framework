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
package org.apache.ofbiz.common

import org.apache.ofbiz.base.util.GroovyUtil
import org.apache.ofbiz.entity.GenericValue
import org.apache.ofbiz.entity.condition.EntityCondition
import org.apache.ofbiz.entity.condition.EntityConditionBuilder
import org.apache.ofbiz.service.ServiceUtil
import org.codehaus.groovy.runtime.InvokerHelper

/**
 * Moves a PortalPortlet from the actual portalPage to a different one
 * @return Success response
 */
Map movePortletToPortalPage() {
    Map checkIsOwner = checkOwnerShip()
    if (ServiceUtil.isError(checkIsOwner)) {
        return checkIsOwner
    }
    GenericValue sourcePortalPagePortlet = from('PortalPagePortlet').where(parameters).queryOne()
    parameters.portalPageId = parameters.newPortalPageId
    String idOfcopyIfRequiredSystemPage = copyIfRequiredSystemPage()
    if (idOfcopyIfRequiredSystemPage) {
        // the renderer lays portlets out per column, so the moved portlet goes at the end of the first column
        GenericValue firstColumn = from('PortalPageColumn')
                .where(portalPageId: idOfcopyIfRequiredSystemPage)
                .orderBy('columnSeqId')
                .queryFirst()
        GenericValue targetPortalPortlet = makeValue('PortalPagePortlet', [*: parameters,
                                                                           portalPageId: idOfcopyIfRequiredSystemPage,
                                                                           columnSeqId: firstColumn?.columnSeqId,
                                                                           sequenceNum: nextPortletSequenceNum(idOfcopyIfRequiredSystemPage)])
        delegator.setNextSubSeqId(targetPortalPortlet, 'portletSeqId', 5, 1)
        targetPortalPortlet.create()
        sourcePortalPagePortlet.remove()
    }
    return success()
}

/**
 * Add a new Column to a PortalPage
 * @return Success response with the columnSeqId created
 */
Map addPortalPageColumn() {
    Map checkIsOwner = checkOwnerShip()
    if (ServiceUtil.isError(checkIsOwner)) {
        return checkIsOwner
    }
    GenericValue portalPageColumn = makeValue('PortalPageColumn', parameters)
    if (!portalPageColumn.columnSeqId) {
        delegator.setNextSubSeqId(portalPageColumn, 'columnSeqId', 5, 1)
    }
    portalPageColumn.create()
    return success([columnSeqId: portalPageColumn.columnSeqId])
}

/**
 * Delete a Column from a PortalPage
 * @return Success response after delete
 */
Map deletePortalPageColumn() {
    Map checkIsOwner = checkOwnerShip()
    if (ServiceUtil.isError(checkIsOwner)) {
        return checkIsOwner
    }
    GenericValue column = from('PortalPageColumn').where(parameters).queryOne()
    if (column) {
        column.getRelated('PortalPagePortlet', null, null, false).each {
            run service: 'deletePortalPagePortlet', with: it.getAllFields()
        }
        column.remove()
    }
    return success()
}
/**
 * Add a registered PortalPortlet to a PortalPage
 * @return Success response with the portletSeqId created
 */
Map createPortalPagePortlet() {
    Map checkIsOwner = checkOwnerShip()
    if (ServiceUtil.isError(checkIsOwner)) {
        return checkIsOwner
    }

    Map portletPermission = run service: 'portalPortletCategoryPermissionCheck', with: [portalPortletId: parameters.portalPortletId]
    if (!portletPermission.hasPermission) {
        return error(portletPermission.failMessage ?: label('CommonUiLabels', 'PortalGenericPortletAdminOnly'))
    }
    GenericValue portalPagePortlet = makeValue('PortalPagePortlet', parameters)
    // keep a supplied sequenceNum, as duplicatePortalPageDetails does to preserve the portlet order
    if (portalPagePortlet.sequenceNum == null) {
        portalPagePortlet.sequenceNum = nextPortletSequenceNum(parameters.portalPageId)
    }
    delegator.setNextSubSeqId(portalPagePortlet, 'portletSeqId', 5, 1)
    portalPagePortlet.create()
    return success([portletSeqId: portalPagePortlet.portletSeqId])
}

/**
 * Delete a PortalPortlet from a PortalPageColumn
 * @return Success response after delete
 */
Map deletePortalPagePortlet() {
    Map checkIsOwner = checkOwnerShip()
    if (ServiceUtil.isError(checkIsOwner)) {
        return checkIsOwner
    }
    GenericValue portalPagePortlet = from('PortalPagePortlet').where(parameters).queryOne()
    if (portalPagePortlet) {
        delegator.removeByAnd('PortletAttribute', [portalPageId: portalPagePortlet.portalPageId,
                                                   portalPortletId: portalPagePortlet.portalPortletId,
                                                   portletSeqId: portalPagePortlet.portletSeqId])
        portalPagePortlet.remove()
    }
    return success()
}

/**
 * Get all attributes of a Portlet either by providing userLogin or portalPageId with portalPortletId
 * @return Success response with all attributes
 */
Map getPortletAttributes() {
    if (!parameters.ownerUserLoginId && !parameters.portalPageId) {
        return error('Service getPortletAttributes did not receive either ownerUserLoginId OR portalPageId')
    }
    if (parameters.ownerUserLoginId) {
        GenericValue portalPagePortlet = from('PortalPageAndPortlet')
                .where(ownerUserLoginId: parameters.ownerUserLoginId,
                        portalPortletId: parameters.portalPortletId)
                .queryFirst()
        parameters.portalPageId = portalPagePortlet?.portalPageId
    }
    EntityCondition condition = new EntityConditionBuilder().AND {
        EQUALS(portalPageId: parameters.portalPageId)
        EQUALS(portalPortletId: parameters.portalPortletId)
        if (parameters.portletSeqId) {
            EQUALS(portletSeqId: parameters.portletSeqId)
        }
    }
    Map attributeMap = [:]
    from ('PortletAttribute')
            .where(condition)
            .queryList()
            .each {
                    attributeMap.(it.attrName) = it.attrValue
            }
    return success([attributeMap: attributeMap])
}

/**
 * Create a new Portal Page
 * @return Success response after creation with the portalPageId
 */
Map createPortalPage() {
    if (!parameters.portalPageName) {
        return success()
    }
    GenericValue newPortalPage = makeValue('PortalPage', parameters)
    newPortalPage.portalPageId = newPortalPage.portalPageId ?: delegator.getNextSeqId('PortalPage')
    newPortalPage.ownerUserLoginId = parameters.userLogin.userLoginId
    if (! newPortalPage.sequenceNum) {
        delegator.setNextSubSeqId(newPortalPage, 'sequenceNum', 5, 1)
    }
    newPortalPage.create()
    return success([portalPageId: newPortalPage.portalPageId])
}

/**
 * Update a Portal Page, only allowed to the page owner or a user with MYPORTALBASE_ADMIN.
 * The owner of the page cannot be changed.
 * @return Success response after update
 */
Map updatePortalPage() {
    Map checkIsOwner = checkOwnerShip()
    if (ServiceUtil.isError(checkIsOwner)) {
        return checkIsOwner
    }
    GenericValue portalPage = from('PortalPage').where(portalPageId: parameters.portalPageId).queryOne()
    String ownerUserLoginId = portalPage.ownerUserLoginId
    portalPage.setNonPKFields(parameters, true)
    portalPage.ownerUserLoginId = ownerUserLoginId
    portalPage.store()
    return success()
}

/**
 * Delete a new Portal Page
 * @return Success response after delete
 */
Map deletePortalPage() {
    Map checkIsOwner = checkOwnerShip()
    if (ServiceUtil.isError(checkIsOwner)) {
        return checkIsOwner
    }
    GenericValue portalPage = from('PortalPage').where(parameters).queryOne()
    if (portalPage.originalPortalPageId) {
        GenericValue originalPortalPage = from('PortalPage').where(portalPageId: portalPage.originalPortalPageId).cache().queryOne()
        GenericValue portalPageToUpdate = from('PortalPage')
                .where(sequenceNum: originalPortalPage.sequenceNum,
                        ownerUserLoginId: userLogin.userLoginId,
                        parentPortalPageId: parameters.parentPortalPageId)
                .queryFirst()
        if (portalPageToUpdate) {
            run service: 'updatePortalPage', with: [*: portalPageToUpdate.getAllFields(),
                                                    portalPageId: portalPageToUpdate.portalPageId,
                                                    sequenceNum: portalPage.sequenceNum]
        }
    }
    portalPage.removeRelated('PortalPageColumn')
    portalPage.removeRelated('PortalPagePortlet')
    portalPage.remove()
    return success()
}

/**
 * Update the portal page sequence numbers
 * @return Success response after update
 */
Map updatePortalPageSeq() {
    Map checkIsOwner = checkOwnerShip()
    if (ServiceUtil.isError(checkIsOwner)) {
        return checkIsOwner
    }
    GenericValue portalPage = from('PortalPage').where(parameters).queryOne()
    String mode = parameters.mode
    String orderBy = (['UP', 'BOT'].contains(mode) ? '-' : '') + 'sequenceNum'
    EntityCondition condition = new EntityConditionBuilder().AND {
        EQUALS(ownerUserLoginId: userLogin.userLoginId)
        if (['UP', 'TOP'].contains(mode)) {
            LESS_THAN(sequenceNum: portalPage.sequenceNum)
        } else {
            GREATER_THAN(sequenceNum: portalPage.sequenceNum)
        }
        EQUALS(ownerUserLoginId: userLogin.userLoginId)
        OR {
            EQUALS(parentPortalPageId: parameters.parentPortalPageId)
            EQUALS(originalPortalPageId: parameters.parentPortalPageId)
        }
    }
    GenericValue updatePortalPage = from('PortalPage').where(condition).orderBy(orderBy).queryFirst()

    if (updatePortalPage) {
        Long previousSequenceNum = portalPage.sequenceNum
        portalPage.sequenceNum = updatePortalPage.sequenceNum
        portalPage.store()
        run service: 'updatePortalPage', with: [*: updatePortalPage.getAllFields(),
                                                sequenceNum: previousSequenceNum]
    }
    return success()
}

/**
 * Updates a portlet Seq No for the Drag and Drop Feature
 * @return Success response after move
 */
Map updatePortletSeqDragDrop() {
    // update Portlet Seq with Drag & Drop
    parameters.portalPageId = parameters.o_portalPageId
    Map checkIsOwner = checkOwnerShip()
    if (ServiceUtil.isError(checkIsOwner)) {
        return checkIsOwner
    }
    GenericValue originPp = from('PortalPagePortlet')
            .where(portalPageId: parameters.o_portalPageId,
                    portalPortletId: parameters.o_portalPortletId,
                    portletSeqId: parameters.o_portletSeqId)
            .queryOne()
    if (!originPp) {
        return error('')
    }
    String columnSeqId = parameters.destinationColumn ?: originPp.columnSeqId

    Long newSequenceNo = 0L
    if (parameters.mode in ['DRAGDROPBEFORE', 'DRAGDROPAFTER']) {
        // only these modes carry a destination portlet
        GenericValue destiPp = from('PortalPagePortlet')
                .where(portalPageId: parameters.d_portalPageId,
                        portalPortletId: parameters.d_portalPortletId,
                        portletSeqId: parameters.d_portletSeqId)
                .queryOne()
        EntityCondition condition = new EntityConditionBuilder().AND {
            EQUALS(portalPageId: parameters.portalPageId)
            EQUALS(columnSeqId: columnSeqId)
            if (parameters.mode == 'DRAGDROPBEFORE') {
                GREATER_THAN_EQUAL_TO(sequenceNum: destiPp.sequenceNum)
                if (originPp.sequenceNum) {
                    LESS_THAN(sequenceNum: originPp.sequenceNum)
                }
            } else {
                GREATER_THAN(sequenceNum: originPp.sequenceNum)
                if (destiPp.sequenceNum) {
                    LESS_THAN_EQUAL_TO(sequenceNum: destiPp.sequenceNum)
                }
            }
        }

        newSequenceNo = destiPp.sequenceNum as Long
        Long increase = parameters.mode == 'DRAGDROPBEFORE' ? 1L : -1L
        from('PortalPagePortlet')
                .where(condition)
                .orderBy((parameters.mode == 'DRAGDROPBEFORE' ? '' : '-') + 'sequenceNum')
                .queryList()
                .each {
                    if (it.sequenceNum) {
                        it.sequenceNum = newSequenceNo + increase
                        increase += increase
                    } else {
                        it.sequenceNum = newSequenceNo
                    }
                    it.store()
                }
    } else if (parameters.mode != 'NEW') {
        // moving to another column (DRAGDROPBOTTOM) has no destination portlet: keep the sequence number
        newSequenceNo = originPp.sequenceNum
    }
    originPp.columnSeqId = columnSeqId
    originPp.sequenceNum = newSequenceNo
    originPp.store()
    return success()
}

/**
 * Duplicate content of portalPage, portalPageColumn, portalPagePortlet, portletAttribute,
 * this method should be call with parameters.toPortalPageId and portalPage in context
 * @return Success response
 */
Map duplicatePortalPageDetails() {
    logInfo("duplicate portalPage detail from parameters.toPortalPageId ${parameters.fromPortalPageId}" +
            " to new portalPageId=${parameters.toPortalPageId}")
    if (parameters.toPortalPageId) {
        from('PortalPageColumn')
                .where(portalPageId: parameters.fromPortalPageId)
                .queryList()
                .each {
                    run service: 'addPortalPageColumn', with: [*: it.getAllFields(),
                                                               portalPageId: parameters.toPortalPageId]
                }
        from('PortalPagePortlet')
                .where(portalPageId: parameters.fromPortalPageId)
                .queryList()
                .each {
                    run service: 'createPortalPagePortlet', with: [*: it.getAllFields(),
                                                                   portalPageId: parameters.toPortalPageId]
                    from('PortletAttribute')
                            .where(portalPageId: parameters.fromPortalPageId,
                                    portalPortletId: it.portalPortletId,
                                    portletSeqId: it.portletSeqId)
                            .queryList()
                            .each { attr ->
                                attr.portalPageId = parameters.toPortalPageId
                                attr.create()
                            }
                }
    }
    return success()
}

/**
 * PortalPage ownership check for entity-auto writes to a PortalPage child entity
 * (PortalPageColumn, PortalPagePortlet) that, unlike their groovy create/delete
 * siblings, don't go through checkOwnerShip
 */
Map portalPageChildPermissionCheck() {
    Map result = success()
    GenericValue portalPage = parameters.portalPageId
            ? from('PortalPage').where(portalPageId: parameters.portalPageId).cache().queryOne()
            : null
    result.hasPermission = portalPage != null &&
            (portalPage.ownerUserLoginId == userLogin.userLoginId || security.hasPermission('MYPORTALBASE_ADMIN', userLogin))
    return result
}

/**
 * Permission check for portlets of the GENERIC_PORTLET category: these portlets include
 * screens, forms and menus named by their attributes, so only users with COMMON_ADMIN may
 * add them to a page or set their attributes. Other portlets are not restricted here,
 * ownership being checked by the callers. Implements permissionInterface and reads
 * portalPortletId from the service context.
 */
Map portalPortletCategoryPermissionCheck() {
    Map result = success()
    String portalPortletId = parameters.portalPortletId
    boolean genericPortlet = portalPortletId && from('PortletPortletCategory')
            .where(portalPortletId: portalPortletId,
                    portletCategoryId: 'GENERIC_PORTLET')
            .cache()
            .queryFirst() != null
    result.hasPermission = !genericPortlet || security.hasPermission('COMMON_ADMIN', userLogin)
    if (!result.hasPermission) {
        result.failMessage = label('CommonUiLabels', 'PortalGenericPortletAdminOnly')
    }
    return result
}

/**
 * Check the ownership of a Portal Page
 */
private Map checkOwnerShip() {
    if (!parameters.portalPageId) {
        return [:]
    }
    GenericValue portalPage = from('PortalPage').where(parameters).cache().queryOne()
    if (!portalPage) {
        return error(label('CommonUiLabels', 'PortalPageNotFound', [parameters: parameters]))
    }

    // only page owner or user with MYPORTALBASE_ADMIN can modify the page detail
    if (portalPage.ownerUserLoginId != userLogin.userLoginId &&
            !security.hasPermission('MYPORTALBASE_ADMIN', userLogin)) {
        return error(label('CommonUiLabels', 'PortalPageNotOwned', [portalPage: portalPage]))
    }
    return success()
}

/**
 * The sequence number following the highest one of the portlets of a portal page, 1 when there is none
 */
private Long nextPortletSequenceNum(String portalPageId) {
    Long lastSequenceNum = from('PortalPagePortlet')
            .where(portalPageId: portalPageId)
            .orderBy('-sequenceNum')
            .queryFirst()?.sequenceNum
    return lastSequenceNum == null ? 1L : lastSequenceNum + 1
}

private String copyIfRequiredSystemPage() {
    Script script = InvokerHelper.createScript(
            GroovyUtil.getScriptClassFromLocation('component://common/src/main/groovy/org/apache/ofbiz/common/PortalPageMethods.groovy'), binding)
    script.invokeMethod('copyIfRequiredSystemPage', null)
    return parameters.portalPageId
}
