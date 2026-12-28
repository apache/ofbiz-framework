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

import org.apache.ofbiz.base.util.UtilHttp
import org.apache.ofbiz.entity.GenericValue
import org.apache.ofbiz.security.CsrfUtil
import org.apache.ofbiz.security.SecuredUel

/** Duplicate content of portalPage, portalPageColumn, portalPagePortlet, portletAttribute,
 *        this method should be call with portalpageId and portalPage in context-->
 */
String duplicatePortalPage() {
    GenericValue portalPage = from('PortalPage').where(parameters).queryOne()
    Map createPage = [*: portalPage.getAllFields(),
                      portalPageId: null,
                      originalPortalPageId: portalPage.originalPortalPageId ?: parameters.portalPageId]
    Map serviceResult = run service: 'createPortalPage', with: createPage
    run service: 'duplicatePortalPageDetails', with: [fromPortalPageId: parameters.portalPageId,
                                                      toPortalPageId: serviceResult.portalPageId]
    request.setAttribute('portalPageId', serviceResult.portalPageId)
    return success()
}

/**
 * Sets a PortalPortlet attributes
 */
String setPortalPortletAttributes() {
    if (parameters) {
        // only the page owner or a user with PORTALPAGE_ADMIN can set portlet attributes,
        GenericValue portalPage = from('PortalPage').where(portalPageId: parameters.portalPageId).cache().queryOne()
        if (!portalPage) {
            return error(label('CommonUiLabels', 'PortalPageNotFound', [parameters: parameters]))
        }
        if (portalPage.ownerUserLoginId != userLogin.userLoginId
                && !security.hasPermission('PORTALPAGE_ADMIN', userLogin)) {
            return error(label('CommonUiLabels', 'PortalPageNotOwned', [portalPage: portalPage]))
        }

        Map portletPermission = run service: 'portalPortletCategoryPermissionCheck', with: [portalPortletId: parameters.portalPortletId]
        if (!portletPermission.hasPermission) {
            return error(portletPermission.failMessage ?: label('CommonUiLabels', 'PortalGenericPortletAdminOnly'))
        }
        delegator.removeByAnd('PortletAttribute', [portalPageId: parameters.portalPageId,
                                                   portalPortletId: parameters.portalPortletId,
                                                   portletSeqId: parameters.portletSeqId])
        List skipField = ['portalPageId',
                          'portalPortletId',
                          'portletSeqId',
                          'prevColumnSeqId',
                          'nextColumnSeqId',
                          'prevPortletId',
                          'nextPortletId',
                          CsrfUtil.getTokenNameNonAjax()]

        // users with COMMON_ADMIN are trusted administrators (see SECURITY.md) and may store risky
        // attribute values; other users are restricted to safe ones
        boolean allowUnsafeAttribute = security.hasPermission('COMMON_ADMIN', userLogin)

        // for an event, parameters also holds the request, session and servlet-context attributes:
        // only the submitted form fields are portlet attributes
        UtilHttp.getParameterMap(request).each {
            if (skipField.contains(it.key) || !it.value) {
                return
            }
            if (!allowUnsafeAttribute
                    && (!SecuredUel.isSafeVariableName(it.key)
                    || !SecuredUel.isSafeAttributeValue(it.value.toString()))) {
                logWarning("Rejected portlet attribute with unsafe name or value: $it.key")
                return
            }
            GenericValue porletAttr = from('PortletAttribute')
                    .where(portalPageId: parameters.portalPageId,
                            portalPortletId: parameters.portalPortletId,
                            portletSeqId: parameters.portletSeqId,
                            attrName: it.key)
                    .queryOne()
            if (porletAttr) {
                porletAttr.remove()
            }
            run service: 'createPortletAttribute', with: [*: parameters,
                                                          attrName: it.key,
                                                          attrValue: it.value]
        }
    }
    return success()
}

/**
 * Check if the page is a system page, then copy before allowing
 */
String copyIfRequiredSystemPage() {
    GenericValue portalPage = from('PortalPage').where(parameters).cache().queryOne()
            ?: from('PortalPage').where(portalPageId: parameters.parentPortalPageId).cache().queryOne()
    if (portalPage && portalPage.ownerUserLoginId == '_NA_' && from('PortalPage')
            .where(originalPortalPageId: portalPage.portalPageId,
                    ownerUserLoginId: userLogin.userLoginId)
            .queryCount() == 0) {
        // copy the portal page
        Map serviceResult = run service: 'createPortalPage', with: [*: portalPage.getAllFields(),
                                                                    portalPageId: null,
                                                                    originalPortalPageId: portalPage.portalPageId,
                                                                    ownerUserLoginId: userLogin.userLoginId]
        run service: 'duplicatePortalPageDetails', with: [fromPortalPageId: portalPage.portalPageId,
                                                          toPortalPageId: serviceResult.portalPageId]
        parameters.portalPageId = serviceResult.portalPageId
    } else if (portalPage) {
        parameters.portalPageId = portalPage.portalPageId
    }
    if (binding.hasVariable('request') && request) {
        request.setAttribute('portalPageId', parameters.portalPageId)
    }
    return success()
}
