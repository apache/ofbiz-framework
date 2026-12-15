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

package org.apache.ofbiz.party.party;

import org.apache.ofbiz.base.util.Debug;
import org.apache.ofbiz.base.util.UtilFormatOut;
import org.apache.ofbiz.entity.Delegator;
import org.apache.ofbiz.entity.GenericEntityException;
import org.apache.ofbiz.entity.GenericValue;
import org.apache.ofbiz.entity.model.ModelEntity;
import org.apache.ofbiz.entity.util.EntityQuery;

/**
 * PartyHelper
 */
public final class PartyHelper {

    private static final String MODULE = PartyHelper.class.getName();

    private PartyHelper() { }

    /**
     * Returns the display name of a party, first name first; see {@link #getPartyName(GenericValue, boolean)}.
     * @param partyObject a {@code Person}, {@code PartyGroup} or other value with a {@code partyId} field, may be null
     * @return the party name, or an empty string when {@code partyObject} is null or has no {@code partyId}
     */
    public static String getPartyName(GenericValue partyObject) {
        return getPartyName(partyObject, false);
    }

    /**
     * Returns the display name of a party, read from the cached {@code PartyNameView}.
     * @param delegator the delegator used to read {@code PartyNameView}
     * @param partyId the party to name
     * @param lastNameFirst whether a person's name is written as "last, first middle"
     * @return the party name, or {@code partyId} itself when no {@code PartyNameView} record is found or it cannot be read
     */
    public static String getPartyName(Delegator delegator, String partyId, boolean lastNameFirst) {
        GenericValue partyObject = null;
        try {
            partyObject = EntityQuery.use(delegator).from("PartyNameView")
                    .where("partyId", partyId)
                    .cache()
                    .queryOne();
        } catch (GenericEntityException e) {
            Debug.logError(e, "Error finding PartyNameView in getPartyName", MODULE);
        }
        if (partyObject == null) {
            return partyId;
        }
        return formatPartyNameObject(partyObject, lastNameFirst);
    }

    /**
     * Returns the display name of a party. A {@code Person} or {@code PartyGroup} value is formatted directly; any other
     * value is used only for its {@code partyId}, whose name is then looked up in {@code PartyNameView}.
     * @param partyObject a {@code Person}, {@code PartyGroup} or other value with a {@code partyId} field, may be null
     * @param lastNameFirst whether a person's name is written as "last, first middle"
     * @return the party name, the {@code partyId} when no name is found, or an empty string when {@code partyObject}
     *     is null or has no {@code partyId}
     */
    public static String getPartyName(GenericValue partyObject, boolean lastNameFirst) {
        if (partyObject == null) {
            return "";
        }
        if ("PartyGroup".equals(partyObject.getEntityName()) || "Person".equals(partyObject.getEntityName())) {
            return formatPartyNameObject(partyObject, lastNameFirst);
        }
        String partyId = null;
        try {
            partyId = partyObject.getString("partyId");
        } catch (IllegalArgumentException e) {
            Debug.logError(e, "Party object does not contain a party ID", MODULE);
        }

        if (partyId == null) {
            Debug.logWarning("No party ID found; cannot get name based on entity: " + partyObject.getEntityName(), MODULE);
            return "";
        }
        return getPartyName(partyObject.getDelegator(), partyId, lastNameFirst);
    }

    /**
     * Formats the name fields of a value: the first, middle and last names when the entity has all three fields,
     * followed by the {@code groupName} when the entity has that field and it is set. Missing parts are skipped.
     * @param partyValue a value such as {@code Person}, {@code PartyGroup} or {@code PartyNameView}, may be null
     * @param lastNameFirst whether a person's name is written as "last, first middle" rather than "first middle last"
     * @return the formatted name, or an empty string when {@code partyValue} is null or has none of these fields
     */
    public static String formatPartyNameObject(GenericValue partyValue, boolean lastNameFirst) {
        if (partyValue == null) {
            return "";
        }
        StringBuilder result = new StringBuilder();
        ModelEntity modelEntity = partyValue.getModelEntity();
        if (modelEntity.isField("firstName") && modelEntity.isField("middleName") && modelEntity.isField("lastName")) {
            if (lastNameFirst) {
                if (!UtilFormatOut.checkNull(partyValue.getString("lastName")).isEmpty()) {
                    result.append(UtilFormatOut.checkNull(partyValue.getString("lastName")));
                    if (partyValue.getString("firstName") != null) {
                        result.append(", ");
                    }
                }
                result.append(UtilFormatOut.checkNull(partyValue.getString("firstName")));
                if (partyValue.getString("middleName") != null) {
                    result.append(" ");
                }
                result.append(UtilFormatOut.checkNull(partyValue.getString("middleName")));
            } else {
                result.append(UtilFormatOut.ifNotEmpty(partyValue.getString("firstName"), "", " "));
                result.append(UtilFormatOut.ifNotEmpty(partyValue.getString("middleName"), "", " "));
                result.append(UtilFormatOut.checkNull(partyValue.getString("lastName")));
            }
        }
        if (modelEntity.isField("groupName") && partyValue.get("groupName") != null) {
            result.append(partyValue.getString("groupName"));
        }
        return result.toString();
    }
}
