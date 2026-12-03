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
package org.apache.ofbiz.marketing.marketing;

import java.sql.Timestamp;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import org.apache.ofbiz.base.util.Debug;
import org.apache.ofbiz.base.util.UtilDateTime;
import org.apache.ofbiz.base.util.UtilMisc;
import org.apache.ofbiz.base.util.UtilProperties;
import org.apache.ofbiz.base.util.UtilValidate;
import org.apache.ofbiz.entity.Delegator;
import org.apache.ofbiz.entity.GenericEntityException;
import org.apache.ofbiz.entity.GenericValue;
import org.apache.ofbiz.entity.util.EntityQuery;
import org.apache.ofbiz.entity.util.EntityUtil;
import org.apache.ofbiz.service.DispatchContext;
import org.apache.ofbiz.service.GenericServiceException;
import org.apache.ofbiz.service.LocalDispatcher;
import org.apache.ofbiz.service.ServiceUtil;

/**
 * MarketingServices contains static service methods for Marketing Campaigns and Contact Lists.
 * See the documentation in marketing/servicedef/services.xml and use the service reference in
 * webtools.  Comments in this file are implemntation notes and technical details.
 */
public class MarketingServices {

    private static final String MODULE = MarketingServices.class.getName();
    /** Name of the marketing UI label resource bundle, used for this class's messages. */
    public static final String RESOURCE = "MarketingUiLabels";
    private static final String RES_ORDER = "OrderUiLabels";

    /**
     * Implements the {@code signUpForContactList} service: records a pending subscription of an email address to
     * a contact list, acting as the {@code system} user. Without a {@code partyId} the address is matched to the
     * party whose current primary email it is, else to the {@code _NA_} party. The address is added to that party
     * as an {@code OTHER_EMAIL} contact mechanism, earlier pending requests for the same list and address are
     * deleted, and a new {@code CLPT_PENDING} contact list party is created.
     * @param dctx the dispatch context of the running service
     * @param context the service input: {@code contactListId}, {@code email}, optional {@code partyId} and
     *     {@code baseLocation}, and {@code locale}
     * @return a success result with a confirmation message, or an error result when the email address is invalid,
     *     the contact list does not exist, the address is already subscribed, or a lookup or service call fails
     */
    public static Map<String, Object> signUpForContactList(DispatchContext dctx, Map<String, ? extends Object> context) {
        LocalDispatcher dispatcher = dctx.getDispatcher();
        Delegator delegator = dctx.getDelegator();
        Locale locale = (Locale) context.get("locale");

        Timestamp fromDate = UtilDateTime.nowTimestamp();
        String contactListId = (String) context.get("contactListId");
        String email = (String) context.get("email");
        String partyId = (String) context.get("partyId");
        String successMessage = UtilProperties.getMessage(RESOURCE, "MarketingNewsletterSubscriptionRequestSuccessMessage", locale);

        if (!UtilValidate.isEmail(email)) {
            String error = UtilProperties.getMessage(RESOURCE, "MarketingCampaignInvalidEmailInput", locale);
            return ServiceUtil.returnError(error);
        }

        try {
            // locate the contact list
            GenericValue contactList = EntityQuery.use(delegator).from("ContactList").where("contactListId", contactListId).queryOne();
            if (contactList == null) {
                String error = UtilProperties.getMessage(RESOURCE, "MarketingContactListNotFound", UtilMisc.<String, Object>toMap("contactListId",
                        contactListId), locale);
                return ServiceUtil.returnError(error);
            }

            // perform actions as the system user
            GenericValue userLogin = EntityQuery.use(delegator).from("UserLogin").where("userLoginId", "system").cache().queryOne();

            // associate the email with anonymous user TODO: do we need a custom contact mech purpose type, say MARKETING_EMAIL?
            if (partyId == null) {
                // Check existing email
                GenericValue contact = EntityQuery.use(delegator).from("PartyContactDetailByPurpose")
                        .where("infoString", email,
                                "contactMechTypeId", "EMAIL_ADDRESS",
                                "contactMechPurposeTypeId", "PRIMARY_EMAIL")
                        .orderBy("-fromDate")
                        .filterByDate("fromDate", "thruDate", "purposeFromDate", "purposeThruDate")
                        .queryFirst();
                if (contact != null) {
                    partyId = contact.getString("partyId");
                } else {
                    partyId = "_NA_";
                }
            }
            Map<String, Object> input = UtilMisc.toMap("userLogin", userLogin, "emailAddress", email, "partyId", partyId,
                    "fromDate", fromDate, "contactMechPurposeTypeId", "OTHER_EMAIL");
            Map<String, Object> serviceResults = dispatcher.runSync("createPartyEmailAddress", input);
            if (ServiceUtil.isError(serviceResults)) {
                throw new GenericServiceException(ServiceUtil.getErrorMessage(serviceResults));
            }
            String contactMechId = (String) serviceResults.get("contactMechId");

            //checks if user is already subscribed to newsletter
            input = UtilMisc.toMap("contactListId", contactList.get("contactListId"), "partyId", partyId, "preferredContactMechId", contactMechId);
            List<GenericValue> contactListPartyList = EntityQuery.use(delegator).from("ContactListParty").where(input).filterByDate().queryList();

            List<GenericValue> acceptedContactListPartyList = EntityUtil.filterByAnd(contactListPartyList,
                    UtilMisc.toMap("statusId", "CLPT_ACCEPTED"));
            if (UtilValidate.isNotEmpty(acceptedContactListPartyList)) {
                String error = UtilProperties.getMessage(RESOURCE, "MarketingNewsletterSubscriptionAlreadyExistsMsg", locale);
                Debug.logError(error, MODULE);
                return ServiceUtil.returnError(error);
            }
            /* checks if user has already requested to sign up: if yes, delete all the existing
             * pending records and then add a new one.
             */
            List<GenericValue> pendingContactListPartyList = EntityUtil.filterByAnd(contactListPartyList,
                    UtilMisc.toMap("statusId", "CLPT_PENDING"));
            if (UtilValidate.isNotEmpty(pendingContactListPartyList)) {
                successMessage = UtilProperties.getMessage(RESOURCE, "MarketingNewsletterSubscriptionReqstAlreadyExistsMsg", locale);
                int count = 0;
                for (GenericValue pendingCLP : pendingContactListPartyList) {
                    Map<String, Object> deletePendingCLPInput = UtilMisc.toMap("userLogin", userLogin,
                            "contactListId", pendingCLP.get("contactListId"), "fromDate", pendingCLP.get("fromDate"),
                            "partyId", pendingCLP.get("partyId"));

                    Map<String, Object> deletePendingCLPResults = dispatcher.runSync("deleteContactListParty", deletePendingCLPInput);
                    if (ServiceUtil.isSuccess(deletePendingCLPResults)) {
                        count++;
                    } else {
                        Debug.logError(ServiceUtil.getErrorMessage(deletePendingCLPResults), MODULE);
                    }
                }
                Debug.logInfo("Successfully deleted " + count + " old Contact List PENDING requests.", MODULE);
            }

            // create a new association at this fromDate to the anonymous party with status pending
            input = UtilMisc.toMap("userLogin", userLogin, "contactListId", contactList.get("contactListId"),
                "partyId", partyId, "fromDate", fromDate, "statusId", "CLPT_PENDING", "preferredContactMechId", contactMechId, "baseLocation",
                context.get("baseLocation"));
            serviceResults = dispatcher.runSync("createContactListParty", input);
            if (ServiceUtil.isError(serviceResults)) {
                throw new GenericServiceException(ServiceUtil.getErrorMessage(serviceResults));
            }
        } catch (GenericEntityException e) {
            String error = UtilProperties.getMessage(RES_ORDER, "checkhelper.problems_reading_database", locale);
            Debug.logInfo(e, error + e.getMessage(), MODULE);
            return ServiceUtil.returnError(error);
        } catch (GenericServiceException e) {
            String error = UtilProperties.getMessage(RESOURCE, "MarketingServiceError", locale);
            Debug.logInfo(e, error + e.getMessage(), MODULE);
            return ServiceUtil.returnError(error);
        }
        return ServiceUtil.returnSuccess(successMessage);
    }

    /**
     * Implements the {@code deleteContactListParty} service: deletes the contact list party that is in effect for
     * the given list, party and {@code fromDate}, together with its status history. A party may remove itself;
     * removing another party needs the {@code MARKETING_DELETE} permission. Nothing is deleted when the record has
     * no status history.
     * @param dctx the dispatch context of the running service
     * @param context the service input: {@code contactListId}, {@code partyId}, {@code fromDate}, {@code userLogin}
     *     and {@code locale}
     * @return a success result, whose message names the deleted record when one was deleted, or an error result
     *     when the permission is missing or the database access fails
     */
    public static Map<String, Object> deleteContactListParty(DispatchContext dctx, Map<String, ? extends Object> context) {
        Delegator delegator = dctx.getDelegator();
        Locale locale = (Locale) context.get("locale");

        String contactListId = (String) context.get("contactListId");
        String partyId = (String) context.get("partyId");
        Timestamp fromDate = (Timestamp) context.get("fromDate");
        GenericValue userLogin = (GenericValue) context.get("userLogin");
        // a party can remove itself from a contact list, removing anyone else needs MARKETING_DELETE
        if ((partyId == null || !partyId.equals(userLogin.getString("partyId")))
                && !dctx.getSecurity().hasEntityPermission("MARKETING", "_DELETE", userLogin)) {
            return ServiceUtil.returnError(UtilProperties.getMessage(RESOURCE, "MarketingDeletePermissionError",
                    UtilMisc.toMap("resourceDescription", UtilProperties.getMessage("CommonUiLabels", "CommonPermissionThisOperation", locale)),
                    locale));
        }
        String successMessage = UtilProperties.getMessage(RESOURCE, "MarketingNewsletterSubscriptionPendingRequestDeletedMessage", locale);

        Map<String, Object> input = UtilMisc.toMap("contactListId", contactListId, "partyId", partyId,
                "fromDate", fromDate);
        int cntListPartyRemoved = 0;
        try {
            GenericValue contactListParty = EntityQuery.use(delegator).from("ContactListParty").where(input).filterByDate().queryOne();
            if (contactListParty != null) {
                List<GenericValue> relContactListPartyStatusList = contactListParty.getRelated("ContactListPartyStatus", null, null, true);
                int cntLstPrtStatusRemoved = 0;
                if (relContactListPartyStatusList != null && relContactListPartyStatusList.size() > 0) {
                    cntLstPrtStatusRemoved = delegator.removeAll(relContactListPartyStatusList);
                }
                if (cntLstPrtStatusRemoved > 0) {
                    cntListPartyRemoved = delegator.removeValue(contactListParty);
                }
            }
            if (cntListPartyRemoved > 0) {
                successMessage = successMessage + "[contactListId: " + contactListId
                        + ", partyId: " + partyId + ", fromDate: "
                        + fromDate + ", Status: " + contactListParty.getString("statusId") + "]";
                Debug.logInfo(successMessage, MODULE);
            }
        } catch (GenericEntityException e) {
            String error = UtilProperties.getMessage(RES_ORDER, "checkhelper.problems_reading_database", locale);
            Debug.logError(e, error + e.getMessage(), MODULE);
            return ServiceUtil.returnError(error);
        }
        return ServiceUtil.returnSuccess(successMessage);
    }
}
