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

package org.apache.ofbiz.party.party;

import java.sql.Timestamp;
import java.util.HashMap;
import java.util.LinkedList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import jakarta.servlet.ServletRequest;

import org.apache.ofbiz.base.util.Debug;
import org.apache.ofbiz.base.util.GeneralException;
import org.apache.ofbiz.base.util.UtilFormatOut;
import org.apache.ofbiz.base.util.UtilMisc;
import org.apache.ofbiz.base.util.UtilProperties;
import org.apache.ofbiz.base.util.UtilValidate;
import org.apache.ofbiz.entity.Delegator;
import org.apache.ofbiz.entity.GenericEntityException;
import org.apache.ofbiz.entity.GenericValue;
import org.apache.ofbiz.entity.condition.EntityCondition;
import org.apache.ofbiz.entity.condition.EntityConditionList;
import org.apache.ofbiz.entity.condition.EntityExpr;
import org.apache.ofbiz.entity.condition.EntityFunction;
import org.apache.ofbiz.entity.condition.EntityOperator;
import org.apache.ofbiz.entity.model.ModelEntity;
import org.apache.ofbiz.entity.util.EntityQuery;
import org.apache.ofbiz.entity.util.EntityUtil;
import org.apache.ofbiz.security.Security;
import org.apache.ofbiz.service.ModelService;

import static org.apache.ofbiz.service.ServiceUtil.getLocale;

/**
 * Worker methods for Party Information
 */
public final class PartyWorker {

    private static final String MODULE = PartyWorker.class.getName();
    private static final String RESOURCE = "ServiceErrorUiLabels";

    private PartyWorker() { }

    /**
     * Returns the {@code Party}, {@code Person} and {@code PartyGroup} records of a party, each under a caller-chosen key.
     * @param request the HTTP request, read for its {@code delegator} attribute
     * @param partyId the party to read
     * @param partyAttr the key for the {@code Party} value
     * @param personAttr the key for the {@code Person} value
     * @param partyGroupAttr the key for the {@code PartyGroup} value
     * @return the values found; a record that does not exist or cannot be read is left out
     */
    public static Map<String, GenericValue> getPartyOtherValues(ServletRequest request, String partyId, String partyAttr,
                                                                String personAttr, String partyGroupAttr) {
        Delegator delegator = (Delegator) request.getAttribute("delegator");
        Map<String, GenericValue> result = new HashMap<>();
        try {
            GenericValue party = EntityQuery.use(delegator).from("Party").where("partyId", partyId).queryOne();

            if (party != null) {
                result.put(partyAttr, party);
            }
        } catch (GenericEntityException e) {
            Debug.logWarning(e, "Problems getting Party entity", MODULE);
        }

        try {
            GenericValue person = EntityQuery.use(delegator).from("Person").where("partyId", partyId).queryOne();

            if (person != null) {
                result.put(personAttr, person);
            }
        } catch (GenericEntityException e) {
            Debug.logWarning(e, "Problems getting Person entity", MODULE);
        }

        try {
            GenericValue partyGroup = EntityQuery.use(delegator).from("PartyGroup").where("partyId", partyId).queryOne();

            if (partyGroup != null) {
                result.put(partyGroupAttr, partyGroup);
            }
        } catch (GenericEntityException e) {
            Debug.logWarning(e, "Problems getting PartyGroup entity", MODULE);
        }
        return result;
    }

    /**
     * Generate a sequenced club id using the prefix passed and a sequence value + check digit
     * @param delegator used to obtain a sequenced value
     * @param prefix prefix inserted at the beginning of the ID
     * @param length total length of the ID including prefix and check digit
     * @return Sequenced Club ID string with a length as defined starting with the prefix defined
     */
    public static String createClubId(Delegator delegator, String prefix, int length) {
        final String clubSeqName = "PartyClubSeq";
        String clubId = prefix != null ? prefix : "";

        // generate the sequenced number and pad
        Long seq = delegator.getNextSeqIdLong(clubSeqName);
        clubId = clubId + UtilFormatOut.formatPaddedNumber(seq, (length - clubId.length() - 1));

        // get the check digit
        int check = UtilValidate.getLuhnCheckDigit(clubId);
        clubId = clubId + Integer.toString(check);

        return clubId;
    }

    /**
     * Returns the most recently assigned current contact mechanism of a party with the given type.
     * @param partyId the party
     * @param contactMechTypeId the {@code ContactMechType}, such as {@code POSTAL_ADDRESS}
     * @param delegator the delegator used to read {@code PartyAndContactMech}
     * @return the {@code PartyAndContactMech} value, or {@code null} when there is none or it cannot be read
     */
    public static GenericValue findPartyLatestContactMech(String partyId, String contactMechTypeId, Delegator delegator) {
        try {
            return EntityQuery.use(delegator).from("PartyAndContactMech")
                    .where("partyId", partyId, "contactMechTypeId", contactMechTypeId)
                    .orderBy("-fromDate")
                    .filterByDate()
                    .queryFirst();
        } catch (GenericEntityException e) {
            Debug.logError(e, "Error while finding latest ContactMech for party with ID [" + partyId + "] TYPE [" + contactMechTypeId
                    + "]: " + e.toString(), MODULE);
            return null;
        }
    }

    /**
     * Returns the most recently assigned current postal address of a party.
     * @param partyId the party
     * @param delegator the delegator used to read the address
     * @return the {@code PostalAddress} value, or {@code null} when there is none or it cannot be read
     */
    public static GenericValue findPartyLatestPostalAddress(String partyId, Delegator delegator) {
        GenericValue pcm = findPartyLatestContactMech(partyId, "POSTAL_ADDRESS", delegator);
        if (pcm != null) {
            try {
                return pcm.getRelatedOne("PostalAddress", false);
            } catch (GenericEntityException e) {
                Debug.logError(e, "Error while finding latest PostalAddress for party with ID [" + partyId + "]: " + e.toString(), MODULE);
            }
        }
        return null;
    }

    /**
     * Returns the geographic point of the most recently assigned current postal address of a party.
     * @param partyId the party
     * @param delegator the delegator used to read the address and its point
     * @return the {@code GeoPoint} value, or {@code null} when the party has no address, the address has no point, or
     *     it cannot be read
     */
    public static GenericValue findPartyLatestPostalAddressGeoPoint(String partyId, Delegator delegator) {
        GenericValue latestPostalAddress = findPartyLatestPostalAddress(partyId, delegator);
        if (latestPostalAddress != null) {
            try {
                GenericValue latestGeoPoint = latestPostalAddress.getRelatedOne("GeoPoint", false);
                if (latestGeoPoint != null) {
                    return latestGeoPoint;
                }
                return null;
            } catch (GenericEntityException e) {
                Debug.logError(e, "Error while finding latest GeoPoint for party with ID [" + partyId + "]: " + e.toString(), MODULE);
            }
        }
        return null;
    }

    /**
     * Returns the most recently assigned current phone number of a party.
     * @param partyId the party
     * @param delegator the delegator used to read the number
     * @return the {@code TelecomNumber} value, or {@code null} when there is none or it cannot be read
     */
    public static GenericValue findPartyLatestTelecomNumber(String partyId, Delegator delegator) {
        GenericValue pcm = findPartyLatestContactMech(partyId, "TELECOM_NUMBER", delegator);
        if (pcm != null) {
            try {
                return pcm.getRelatedOne("TelecomNumber", false);
            } catch (GenericEntityException e) {
                Debug.logError(e, "Error while finding latest TelecomNumber for party with ID [" + partyId + "]: " + e.toString(), MODULE);
            }
        }
        return null;
    }

    /**
     * Returns the most recently updated user login of a party, enabled or not.
     * @param partyId the party
     * @param delegator the delegator used to read {@code UserLogin}
     * @return the {@code UserLogin} value, or {@code null} when there is none or it cannot be read
     */
    public static GenericValue findPartyLatestUserLogin(String partyId, Delegator delegator) {
        try {
            return EntityQuery.use(delegator).from("UserLogin").where("partyId", partyId).orderBy("-" + ModelEntity.STAMP_FIELD).queryFirst();
        } catch (GenericEntityException e) {
            Debug.logError(e, "Error while finding latest UserLogin for party with ID [" + partyId + "]: " + e.toString(), MODULE);
            return null;
        }
    }

    /**
     * Returns when a party last logged in, from its {@code UserLoginHistory}.
     * @param partyId the party
     * @param delegator the delegator used to read {@code UserLoginHistory}
     * @return the start of the latest login, or {@code null} when there is none or it cannot be read
     */
    public static Timestamp findPartyLastLoginTime(String partyId, Delegator delegator) {
        try {
            GenericValue v = EntityQuery.use(delegator).from("UserLoginHistory").where("partyId", partyId).orderBy("-fromDate").queryFirst();
            if (v != null) {
                return v.getTimestamp("fromDate");
            } else {
                return null;
            }
        } catch (GenericEntityException e) {
            Debug.logError(e, "Error while finding latest login time for party with ID [" + partyId + "]: " + e.toString(), MODULE);
            return null;
        }

    }

    /**
     * Returns the locale last used by a party, from the {@code lastLocale} of its most recently updated user login.
     * @param partyId the party
     * @param delegator the delegator used to read {@code UserLogin}
     * @return the locale, or {@code null} when the party has no user login or it has no last locale
     */
    public static Locale findPartyLastLocale(String partyId, Delegator delegator) {
        // just get the most recent UserLogin for this party, if there is one...
        GenericValue userLogin = findPartyLatestUserLogin(partyId, delegator);
        if (userLogin == null) {
            return null;
        }
        String localeString = userLogin.getString("lastLocale");
        if (UtilValidate.isNotEmpty(localeString)) {
            return UtilMisc.parseLocale(localeString);
        } else {
            return null;
        }
    }

    /**
     * Returns the first enabled person whose current postal address and name match the given values; see
     * {@link #findMatchingPersonPostalAddresses(Delegator, String, String, String, String, String, String, String, String, String, String)}.
     * @param delegator the delegator used to read the parties and addresses
     * @param address1 the first address line to match, not null
     * @param address2 the second address line to match; null to match only addresses without one
     * @param city the city to match, case-insensitively, not null
     * @param stateProvinceGeoId the state to match; null or {@code **} to ignore it, {@code NA} for {@code _NA_}
     * @param postalCode the postal code to match, not null; a value starting with {@code *} is ignored, and a
     *     ten-character value with a {@code -} is split into postal code and extension
     * @param postalCodeExt the postal code extension to match; null to ignore it
     * @param countryGeoId the country to match; null to ignore it
     * @param firstName the person's first name to match, case-insensitively, not null
     * @param middleName the person's middle name to match; null to ignore it
     * @param lastName the person's last name to match, case-insensitively, not null
     * @return the {@code partyId} of the most recently assigned match, or {@code null} when none matches
     * @throws GeneralException if the addresses or persons cannot be read
     */
    public static String findFirstMatchingPartyId(Delegator delegator, String address1, String address2, String city,
            String stateProvinceGeoId, String postalCode, String postalCodeExt, String countryGeoId,
            String firstName, String middleName, String lastName) throws GeneralException {

        String[] info = findFirstMatchingPartyAndContactMechId(delegator, address1, address2, city, stateProvinceGeoId, postalCode,
                postalCodeExt, countryGeoId, firstName, middleName, lastName);
        if (info != null) {
            return info[0];
        }
        return null;
    }

    /**
     * Returns the first enabled person whose current postal address and name match the given values, with that address;
     * see {@link #findMatchingPersonPostalAddresses(Delegator, String, String, String, String, String, String, String, String, String, String)}.
     * @param delegator the delegator used to read the parties and addresses
     * @param address1 the first address line to match, not null
     * @param address2 the second address line to match; null to match only addresses without one
     * @param city the city to match, case-insensitively, not null
     * @param stateProvinceGeoId the state to match; null or {@code **} to ignore it, {@code NA} for {@code _NA_}
     * @param postalCode the postal code to match, not null; a value starting with {@code *} is ignored, and a
     *     ten-character value with a {@code -} is split into postal code and extension
     * @param postalCodeExt the postal code extension to match; null to ignore it
     * @param countryGeoId the country to match; null to ignore it
     * @param firstName the person's first name to match, case-insensitively, not null
     * @param middleName the person's middle name to match; null to ignore it
     * @param lastName the person's last name to match, case-insensitively, not null
     * @return the {@code partyId} and {@code contactMechId} of the most recently assigned match, or {@code null} when none
     *     matches
     * @throws GeneralException if the addresses or persons cannot be read
     */
    public static String[] findFirstMatchingPartyAndContactMechId(Delegator delegator, String address1, String address2, String city,
            String stateProvinceGeoId, String postalCode, String postalCodeExt, String countryGeoId,
            String firstName, String middleName, String lastName) throws GeneralException {

        List<GenericValue> matching = findMatchingPersonPostalAddresses(delegator, address1, address2, city, stateProvinceGeoId, postalCode,
                postalCodeExt, countryGeoId, firstName, middleName, lastName);
        GenericValue v = EntityUtil.getFirst(matching);
        if (v != null) {
            return new String[] {v.getString("partyId"), v.getString("contactMechId") };
        }
        return null;
    }

    /** Finds all matching PartyAndPostalAddress records based on the values provided.  Excludes party records with a statusId of PARTY_DISABLED.
     * Results are ordered by descending PartyContactMech.fromDate.
     * The matching process is as follows:
     * 1. Calls {@link #findMatchingPartyPostalAddress(Delegator, String, String, String, String, String, String, String, String)}
     * to retrieve a list of address matched PartyAndPostalAddress records.  Results are limited to Parties of type PERSON.
     * 2. For each matching PartyAndPostalAddress record, the Person record for the Party is then retrieved and an upper case comparison
     * is performed against the supplied firstName, lastName and if provided, middleName.
     * @param delegator             Delegator instance
     * @param address1              PostalAddress.address1 to match against (Required).
     * @param address2              Optional PostalAddress.address2 to match against.
     * @param city                  PostalAddress.city value to match against (Required).
     * @param stateProvinceGeoId    Optional PostalAddress.stateProvinceGeoId value to match against.  If null or "**" is passed then
     * the value will be ignored during matching.  "NA" can be passed in place of "_NA_".
     * @param postalCode            PostalAddress.postalCode value to match against.  Cannot be null but can be skipped by passing a
     * value starting with an "*".  If the length of the supplied string is 10 characters and the string contains a "-" then the postal
     * code will be split at the "-" and the second half will be used as the postalCodeExt.
     * @param postalCodeExt         Optional PostalAddress.postalCodeExt value to match against.  Will be overridden if a postalCodeExt
     * value is retrieved from postalCode as described above.
     * @param countryGeoId          Optional PostalAddress.countryGeoId value to match against.
     * @param firstName             Person.firstName to match against (Required).
     * @param middleName            Optional Person.middleName to match against.
     * @param lastName              Person.lastName to match against (Required).
     * @return List of PartyAndPostalAddress GenericValue objects that match the supplied criteria.
     * @throws GeneralException if the addresses or persons cannot be read
     */
    public static List<GenericValue> findMatchingPersonPostalAddresses(Delegator delegator, String address1, String address2, String city,
            String stateProvinceGeoId, String postalCode, String postalCodeExt, String countryGeoId,
            String firstName, String middleName, String lastName) throws GeneralException {
        // return list
        List<GenericValue> returnList = new LinkedList<>();

        // address information
        if (firstName == null || lastName == null) {
            throw new IllegalArgumentException();
        }

        List<GenericValue> validFound = findMatchingPartyPostalAddress(delegator, address1, address2, city, stateProvinceGeoId, postalCode,
                postalCodeExt, countryGeoId, "PERSON");

        if (UtilValidate.isNotEmpty(validFound)) {
            for (GenericValue partyAndAddr: validFound) {
                String partyId = partyAndAddr.getString("partyId");
                if (UtilValidate.isNotEmpty(partyId)) {
                    GenericValue p = EntityQuery.use(delegator).from("Person").where("partyId", partyId).queryOne();
                    if (p != null) {
                        String fName = p.getString("firstName");
                        String lName = p.getString("lastName");
                        String mName = p.getString("middleName");
                        if (lName.toUpperCase(Locale.getDefault()).equals(lastName.toUpperCase(Locale.getDefault()))) {
                            if (fName.toUpperCase(Locale.getDefault()).equals(firstName.toUpperCase(Locale.getDefault()))) {
                                if (mName != null && middleName != null) {
                                    if (mName.toUpperCase(Locale.getDefault()).equals(middleName.toUpperCase(Locale.getDefault()))) {
                                        returnList.add(partyAndAddr);
                                    }
                                } else if (middleName == null) {
                                    returnList.add(partyAndAddr);
                                }
                            }
                        }
                    }
                }
            }
        }

        return returnList;
    }

    /**
     * Finds the enabled persons whose current postal address and name match the given values.
     * @param delegator the delegator used to read the parties and addresses
     * @param address1 the first address line to match, not null
     * @param address2 the second address line to match; null to match only addresses without one
     * @param city the city to match, case-insensitively, not null
     * @param stateProvinceGeoId the state to match; null or {@code **} to ignore it, {@code NA} for {@code _NA_}
     * @param postalCode the postal code to match, not null; a value starting with {@code *} is ignored, and a
     *     ten-character value with a {@code -} is split into postal code and extension
     * @param postalCodeExt the postal code extension to match; null to ignore it
     * @param countryGeoId the country to match; null to ignore it
     * @param firstName the person's first name to match, case-insensitively, not null
     * @param middleName the person's middle name to match; null to ignore it
     * @param lastName the person's last name to match, case-insensitively, not null
     * @return the matching {@code PartyAndPostalAddress} values, most recently assigned first
     * @throws GeneralException if the addresses or persons cannot be read
     * @deprecated Renamed to {@link #findMatchingPersonPostalAddresses(Delegator, String, String, String, String, String, String,
     * String, String, String, String)}
     */
    @Deprecated
    public static List<GenericValue> findMatchingPartyAndPostalAddress(Delegator delegator, String address1, String address2, String city,
                            String stateProvinceGeoId, String postalCode, String postalCodeExt, String countryGeoId,
                            String firstName, String middleName, String lastName) throws GeneralException {
        return PartyWorker.findMatchingPersonPostalAddresses(delegator, address1, address2, city, stateProvinceGeoId, postalCode,
                postalCodeExt, countryGeoId, firstName, middleName, lastName);
    }

    /**
     * Finds all matching parties based on the values provided.  Excludes party records with a statusId of PARTY_DISABLED.
     * Results are ordered by descending PartyContactMech.fromDate.
     * 1. Candidate addresses are found by querying PartyAndPostalAddress using the supplied city and if provided, stateProvinceGeoId,
     * postalCode, postalCodeExt and countryGeoId
     * 2. In-memory address line comparisons are then performed against the supplied address1 and if provided, address2.
     * Address lines are compared after the strings have been converted using {@link #makeMatchingString(Delegator, String)}.
     * @param delegator             Delegator instance
     * @param address1              PostalAddress.address1 to match against (Required).
     * @param address2              Optional PostalAddress.address2 to match against.
     * @param city                  PostalAddress.city value to match against (Required).
     * @param stateProvinceGeoId    Optional PostalAddress.stateProvinceGeoId value to match against.  If null or "**" is passed
     * then the value will be ignored during matching.  "NA" can be passed in place of "_NA_".
     * @param postalCode            PostalAddress.postalCode value to match against.  Cannot be null but can be skipped by passing
     * a value starting with an "*".  If the length of the supplied string is 10 characters and the string contains a "-" then the postal
     * code will be split at the "-" and the second half will be used as the postalCodeExt.
     * @param postalCodeExt         Optional PostalAddress.postalCodeExt value to match against.  Will be overridden if a postalCodeExt
     * value is retrieved from postalCode as described above.
     * @param countryGeoId          Optional PostalAddress.countryGeoId value to match against.
     * @param partyTypeId           Optional Party.partyTypeId to match against.
     * @return List of PartyAndPostalAddress GenericValue objects that match the supplied criteria.
     * @throws GenericEntityException if the addresses cannot be read
     */
    public static List<GenericValue> findMatchingPartyPostalAddress(Delegator delegator, String address1, String address2, String city,
                            String stateProvinceGeoId, String postalCode, String postalCodeExt, String countryGeoId, String partyTypeId)
            throws GenericEntityException {

        if (address1 == null || city == null || postalCode == null) {
            throw new IllegalArgumentException();
        }

        List<EntityCondition> addrExprs = new LinkedList<>();
        if (stateProvinceGeoId != null) {
            if ("**".equals(stateProvinceGeoId)) {
                Debug.logWarning("Illegal state code passed!", MODULE);
            } else if ("NA".equals(stateProvinceGeoId)) {
                addrExprs.add(EntityCondition.makeCondition("stateProvinceGeoId", EntityOperator.EQUALS, "_NA_"));
            } else {
                addrExprs.add(EntityCondition.makeCondition("stateProvinceGeoId", EntityOperator.EQUALS,
                        stateProvinceGeoId.toUpperCase(Locale.getDefault())));
            }
        }

        if (!postalCode.startsWith("*")) {
            if (postalCode.length() == 10 && postalCode.indexOf('-') != -1) {
                String[] zipSplit = postalCode.split("-", 2);
                postalCode = zipSplit[0];
                postalCodeExt = zipSplit[1];
            }
            addrExprs.add(EntityCondition.makeCondition("postalCode", EntityOperator.EQUALS, postalCode));
        }

        if (postalCodeExt != null) {
            addrExprs.add(EntityCondition.makeCondition("postalCodeExt", EntityOperator.EQUALS, postalCodeExt));
        }

        addrExprs.add(EntityCondition.makeCondition(EntityFunction.upperField("city"), EntityOperator.EQUALS, EntityFunction.upper(city)));

        if (countryGeoId != null) {
            addrExprs.add(EntityCondition.makeCondition("countryGeoId", EntityOperator.EQUALS, countryGeoId.toUpperCase(Locale.getDefault())));
        }

        // limit to only non-disabled status
        addrExprs.add(EntityCondition.makeCondition(EntityCondition.makeCondition("statusId", EntityOperator.EQUALS, null),
                EntityOperator.OR, EntityCondition.makeCondition("statusId", EntityOperator.NOT_EQUAL, "PARTY_DISABLED")));

        if (partyTypeId != null) {
            addrExprs.add(EntityCondition.makeCondition("partyTypeId", EntityOperator.EQUALS, partyTypeId));
        }

        List<GenericValue> addresses = EntityQuery.use(delegator).from("PartyAndPostalAddress")
                .where(EntityCondition.makeCondition(addrExprs, EntityOperator.AND))
                .orderBy("-fromDate")
                .filterByDate()
                .queryList();

        if (UtilValidate.isEmpty(addresses)) {
            // No address matches, return an empty list
            return addresses;
        }

        List<GenericValue> validFound = new LinkedList<>();
        // check the address line
        for (GenericValue address: addresses) {
            // address 1 field
            String addr1Source = PartyWorker.makeMatchingString(delegator, address1);
            String addr1Target = PartyWorker.makeMatchingString(delegator, address.getString("address1"));

            if (addr1Target != null) {
                Debug.logInfo("Comparing address1 : " + addr1Source + " / " + addr1Target, MODULE);
                if (addr1Target.equals(addr1Source)) {

                    // address 2 field
                    if (address2 != null) {
                        String addr2Source = PartyWorker.makeMatchingString(delegator, address2);
                        String addr2Target = PartyWorker.makeMatchingString(delegator, address.getString("address2"));
                        if (addr2Target != null) {
                            Debug.logInfo("Comparing address2 : " + addr2Source + " / " + addr2Target, MODULE);

                            if (addr2Source.equals(addr2Target)) {
                                Debug.logInfo("Matching address2; adding valid address", MODULE);
                                validFound.add(address);
                            }
                        }
                    } else {
                        if (address.get("address2") == null) {
                            Debug.logInfo("No address2; adding valid address", MODULE);
                            validFound.add(address);
                        }
                    }
                }
            }
        }
        return validFound;
    }

    /**
     * Converts the supplied String into a String suitable for address line matching.
     * Performs the following transformations on the supplied String:
     * - Converts to upper case
     * - Retrieves all records from the AddressMatchMap table and replaces all occurrences of addressMatchMap.mapKey with
     * addressMatchMap.mapValue using upper case matching.
     * - Removes all non-word characters from the String i.e. everything except A-Z, 0-9 and _
     * @param delegator     A Delegator instance
     * @param address       The address String to convert
     * @return              The converted Address
     */
    public static String makeMatchingString(Delegator delegator, String address) {
        if (address == null) {
            return null;
        }

        // upper case the address
        String str = address.trim().toUpperCase(Locale.getDefault());

        // replace mapped words
        List<GenericValue> addressMap = null;
        try {
            addressMap = EntityQuery.use(delegator).from("AddressMatchMap").orderBy("sequenceNum").queryList();
        } catch (GenericEntityException e) {
            Debug.logError(e, MODULE);
        }

        if (addressMap != null) {
            for (GenericValue v: addressMap) {
                str = str.replaceAll(v.getString("mapKey").toUpperCase(Locale.getDefault()), v.getString("mapValue")
                        .toUpperCase(Locale.getDefault()));
            }
        }

        // remove all non-word characters
        return str.replaceAll("\\W", "");
    }

    /**
     * Returns the parties reached from a party through relationships of one type, followed transitively, for example
     * all the organization units below an organization through {@code GROUP_ROLLUP}. Relationships are read through
     * the entity cache, whatever their date range.
     * @param delegator the delegator used to read {@code PartyRelationship}
     * @param partyIdFrom the party the relationships start from, not itself included
     * @param partyRelationshipTypeId the {@code PartyRelationshipType} to follow
     * @return the distinct {@code partyIdTo} values, or {@code null} when the relationships cannot be read
     */
    public static List<String> getAssociatedPartyIdsByRelationshipType(Delegator delegator, String partyIdFrom, String partyRelationshipTypeId) {
        List<GenericValue> partyList = new LinkedList<>();
        List<String> partyIds = null;
        try {
            EntityConditionList<EntityExpr> baseExprs = EntityCondition.makeCondition(UtilMisc.toList(
                    EntityCondition.makeCondition("partyIdFrom", partyIdFrom),
                    EntityCondition.makeCondition("partyRelationshipTypeId", partyRelationshipTypeId)), EntityOperator.AND);
            List<GenericValue> associatedParties = EntityQuery.use(delegator).from("PartyRelationship").where(baseExprs).cache(true).queryList();
            partyList.addAll(associatedParties);
            while (UtilValidate.isNotEmpty(associatedParties)) {
                List<GenericValue> currentAssociatedParties = new LinkedList<>();
                for (GenericValue associatedParty : associatedParties) {
                    EntityConditionList<EntityExpr> innerExprs = EntityCondition.makeCondition(UtilMisc.toList(
                            EntityCondition.makeCondition("partyIdFrom", associatedParty.get("partyIdTo")),
                            EntityCondition.makeCondition("partyRelationshipTypeId", partyRelationshipTypeId)), EntityOperator.AND);
                    List<GenericValue> associatedPartiesChilds = EntityQuery.use(delegator).from("PartyRelationship")
                            .where(innerExprs).cache(true).queryList();
                    if (UtilValidate.isNotEmpty(associatedPartiesChilds)) {
                        currentAssociatedParties.addAll(associatedPartiesChilds);
                    }
                    partyList.add(associatedParty);
                }
                associatedParties = currentAssociatedParties;
            }
            partyIds = EntityUtil.getFieldListFromEntityList(partyList, "partyIdTo", true);
        } catch (GenericEntityException e) {
            Debug.logWarning(e, MODULE);
        }
        return partyIds;
    }

    /**
     * Generic service to find party by id.
     * By default return the party find by partyId
     * but you can pass searchPartyFirst at false if you want search in partyIdentification before
     * or pass searchAllId at true to find apartyuct with this id (party.partyId and partyIdentification.idValue)
     * @param delegator the delegator
     * @param idToFind the party id to find
     * @param partyIdentificationTypeId the party identification type id to use
     * @param searchPartyFirst search first with party id
     * @param searchAllId search all the party ids
     * @return returns the parties founds
     * @throws GenericEntityException if the {@code Party} or {@code PartyIdentificationAndParty} records cannot be read
     */
    public static List<GenericValue> findPartiesById(Delegator delegator,
            String idToFind, String partyIdentificationTypeId,
            boolean searchPartyFirst, boolean searchAllId) throws GenericEntityException {

        if (Debug.verboseOn()) {
            Debug.logVerbose("Analyze partyIdentification: entered id = " + idToFind + ", partyIdentificationTypeId = "
                    + partyIdentificationTypeId, MODULE);
        }

        GenericValue party = null;
        List<GenericValue> partiesFound = null;

        // 1) look if the idToFind given is a real partyId
        if (searchPartyFirst) {
            party = EntityQuery.use(delegator).from("Party").where("partyId", idToFind).cache().queryOne();
        }

        if (searchAllId || (searchPartyFirst && UtilValidate.isEmpty(party))) {
            // 2) Retrieve party in PartyIdentification
            Map<String, String> conditions = UtilMisc.toMap("idValue", idToFind);
            if (UtilValidate.isNotEmpty(partyIdentificationTypeId)) {
                conditions.put("partyIdentificationTypeId", partyIdentificationTypeId);
            }
            partiesFound = EntityQuery.use(delegator).from("PartyIdentificationAndParty").where(conditions)
                    .orderBy("partyId").cache(true).queryList();
        }

        if (!searchPartyFirst) {
            party = EntityQuery.use(delegator).from("Party").where("partyId", idToFind).cache().queryOne();
        }

        if (party != null) {
            if (UtilValidate.isNotEmpty(partiesFound)) {
                partiesFound.add(party);
            } else {
                partiesFound = UtilMisc.toList(party);
            }
        }
        if (Debug.verboseOn()) {
            Debug.logVerbose("Analyze partyIdentification: found party.partyId = " + party + ", and list : " + partiesFound, MODULE);
        }
        return partiesFound;
    }

    /**
     * Finds the parties with a given id, looking first for a {@code Party} with that {@code partyId} and, when there is
     * none, for {@code PartyIdentification} records with that {@code idValue}.
     * @param delegator the delegator used to read the parties
     * @param idToFind the {@code partyId} or identification value
     * @param partyIdentificationTypeId the {@code PartyIdentificationType} to restrict the identification search to;
     *     null for any type
     * @return the {@code Party} or {@code PartyIdentificationAndParty} values found, or {@code null} when none is found
     * @throws GenericEntityException if the records cannot be read
     */
    public static List<GenericValue> findPartiesById(Delegator delegator, String idToFind, String partyIdentificationTypeId)
        throws GenericEntityException {
        return findPartiesById(delegator, idToFind, partyIdentificationTypeId, true, false);
    }

    /**
     * Returns the id of the first party found for a given id; see {@link #findPartiesById(Delegator, String, String)}.
     * @param delegator the delegator used to read the parties
     * @param idToFind the {@code partyId} or identification value
     * @param partyIdentificationTypeId the {@code PartyIdentificationType} to restrict the identification search to;
     *     null for any type
     * @return the {@code partyId}, or {@code null} when none is found
     * @throws GenericEntityException if the records cannot be read
     */
    public static String findPartyId(Delegator delegator, String idToFind, String partyIdentificationTypeId) throws GenericEntityException {
        GenericValue party = findParty(delegator, idToFind, partyIdentificationTypeId);
        if (party != null) {
            return party.getString("partyId");
        } else {
            return null;
        }
    }

    /**
     * Returns the id of the first party found for a given {@code partyId} or identification value of any type; see
     * {@link #findPartiesById(Delegator, String, String)}.
     * @param delegator the delegator used to read the parties
     * @param idToFind the {@code partyId} or identification value
     * @return the {@code partyId}, or {@code null} when none is found
     * @throws GenericEntityException if the records cannot be read
     */
    public static String findPartyId(Delegator delegator, String idToFind) throws GenericEntityException {
        return findPartyId(delegator, idToFind, null);
    }

    /**
     * Returns the first party found for a given id; see {@link #findPartiesById(Delegator, String, String)}.
     * @param delegator the delegator used to read the parties
     * @param idToFind the {@code partyId} or identification value
     * @param partyIdentificationTypeId the {@code PartyIdentificationType} to restrict the identification search to;
     *     null for any type
     * @return the {@code Party} value or, when found by identification, the {@code PartyIdentificationAndParty} value;
     *     {@code null} when none is found
     * @throws GenericEntityException if the records cannot be read
     */
    public static GenericValue findParty(Delegator delegator, String idToFind, String partyIdentificationTypeId) throws GenericEntityException {
        List<GenericValue> parties = findPartiesById(delegator, idToFind, partyIdentificationTypeId);
        GenericValue party = EntityUtil.getFirst(parties);
        return party;
    }

    /**
     * Finds the parties with a given id as {@code Party} values; see {@link #findPartiesById(Delegator, String, String)}.
     * @param delegator the delegator used to read the parties
     * @param idToFind the {@code partyId} or identification value
     * @param partyIdentificationTypeId the {@code PartyIdentificationType} to restrict the identification search to;
     *     null for any type
     * @return the {@code Party} values, or {@code null} when none is found
     * @throws GenericEntityException if the records cannot be read
     */
    public static List<GenericValue> findParties(Delegator delegator, String idToFind, String partyIdentificationTypeId)
            throws GenericEntityException {
        List<GenericValue> partiesByIds = findPartiesById(delegator, idToFind, partyIdentificationTypeId);
        List<GenericValue> parties = null;
        if (UtilValidate.isNotEmpty(partiesByIds)) {
            for (GenericValue party : partiesByIds) {
                GenericValue partyToAdd = party;
                //retreive party GV if the actual genericValue came from viewEntity
                if (!"Party".equals(party.getEntityName())) {
                    partyToAdd = EntityQuery.use(delegator).from("Party").where("partyId", party.get("partyId")).cache().queryOne();
                }

                if (UtilValidate.isEmpty(parties)) {
                    parties = UtilMisc.toList(partyToAdd);
                } else {
                    parties.add(partyToAdd);
                }
            }
        }
        return parties;
    }

    /**
     * Finds the parties with a given {@code partyId} or identification value of any type, as {@code Party} values.
     * @param delegator the delegator used to read the parties
     * @param idToFind the {@code partyId} or identification value
     * @return the {@code Party} values, or {@code null} when none is found
     * @throws GenericEntityException if the records cannot be read
     */
    public static List<GenericValue> findParties(Delegator delegator, String idToFind) throws GenericEntityException {
        return findParties(delegator, idToFind, null);
    }

    /**
     * Returns the first party found for a given {@code partyId} or identification value of any type.
     * @param delegator the delegator used to read the parties
     * @param idToFind the {@code partyId} or identification value
     * @return the {@code Party} or {@code PartyIdentificationAndParty} value, or {@code null} when none is found
     * @throws GenericEntityException if the records cannot be read
     */
    public static GenericValue findParty(Delegator delegator, String idToFind) throws GenericEntityException {
        return findParty(delegator, idToFind, null);
    }
    /** A small routine used all over to improve code efficiency, get the partyId and does a security check
     *<b>security check</b>: userLogin partyId must equal partyId, or must have [secEntity][secOperation] permission
     * @param userLogin the logged-in user, not null
     * @param security the security object used to check the permissions
     * @param context the service context, read for {@code partyId} and {@code locale}
     * @param result the service result map; on failure, receives the error response and message
     * @param secEntity the permission entity, such as {@code PAY_INFO}
     * @param secOperation the permission operation, such as {@code _CREATE}
     * @return the {@code partyId} of the context, else that of {@code userLogin}; returned even when the check fails, so
     *     callers test {@code result} for an error
     */
    public static String getPartyIdCheckSecurity(GenericValue userLogin, Security security, Map<String, ? extends Object> context,
                                                 Map<String, Object> result, String secEntity, String secOperation) {
        return getPartyIdCheckSecurity(userLogin, security, context, result, secEntity, secOperation, null, null);
    }
    /**
     * Returns the party a service acts on and checks that the user may act on it: the user's own party is always
     * allowed, any other party needs the {@code secEntity}/{@code secOperation} or the admin permission. On failure, or
     * when no party is given and the user has none, the error is put in {@code result}.
     * @param userLogin the logged-in user, not null
     * @param security the security object used to check the permissions
     * @param context the service context, read for {@code partyId} and {@code locale}
     * @param result the service result map; on failure, receives the error response and message
     * @param secEntity the permission entity, such as {@code PAY_INFO}
     * @param secOperation the permission operation, such as {@code _CREATE}
     * @param adminSecEntity the permission entity that also allows the operation; null for none
     * @param adminSecOperation the permission operation that also allows the operation; null for none
     * @return the {@code partyId} of the context, else that of {@code userLogin}; returned even when the check fails, so
     *     callers test {@code result} for an error
     */
    public static String getPartyIdCheckSecurity(GenericValue userLogin, Security security, Map<String, ? extends Object> context,
                                                 Map<String, Object> result, String secEntity, String secOperation, String adminSecEntity,
                                                 String adminSecOperation) {
        String partyId = (String) context.get("partyId");
        Locale locale = getLocale(context);
        if (UtilValidate.isEmpty(partyId)) {
            partyId = userLogin.getString("partyId");
        }

        // partyId might be null, so check it
        if (UtilValidate.isEmpty(partyId)) {
            result.put(ModelService.RESPONSE_MESSAGE, ModelService.RESPOND_ERROR);
            String errMsg = UtilProperties.getMessage(RESOURCE, "serviceUtil.party_id_missing", locale) + ".";
            result.put(ModelService.ERROR_MESSAGE, errMsg);
            return partyId;
        }

        // <b>security check</b>: userLogin partyId must equal partyId, or must have either of the two permissions
        if (!partyId.equals(userLogin.getString("partyId"))) {
            if (!security.hasEntityPermission(secEntity, secOperation, userLogin) && !(adminSecEntity != null && adminSecOperation != null
                    && security.hasEntityPermission(adminSecEntity, adminSecOperation, userLogin))) {
                result.put(ModelService.RESPONSE_MESSAGE, ModelService.RESPOND_ERROR);
                String errMsg = UtilProperties.getMessage(RESOURCE, "serviceUtil.no_permission_to_operation", locale) + ".";
                result.put(ModelService.ERROR_MESSAGE, errMsg);
                return partyId;
            }
        }
        return partyId;
    }

}
