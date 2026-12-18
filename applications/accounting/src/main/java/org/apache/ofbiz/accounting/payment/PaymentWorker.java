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
package org.apache.ofbiz.accounting.payment;

import java.math.BigDecimal;
import java.math.MathContext;
import java.math.RoundingMode;
import java.util.HashMap;
import java.util.LinkedList;
import java.util.List;
import java.util.Map;

import jakarta.servlet.ServletRequest;

import org.apache.ofbiz.base.util.Debug;
import org.apache.ofbiz.base.util.UtilFormatOut;
import org.apache.ofbiz.base.util.UtilMisc;
import org.apache.ofbiz.base.util.UtilNumber;
import org.apache.ofbiz.base.util.UtilValidate;
import org.apache.ofbiz.entity.Delegator;
import org.apache.ofbiz.entity.GenericEntityException;
import org.apache.ofbiz.entity.GenericValue;
import org.apache.ofbiz.entity.condition.EntityCondition;
import org.apache.ofbiz.entity.condition.EntityExpr;
import org.apache.ofbiz.entity.condition.EntityOperator;
import org.apache.ofbiz.entity.util.EntityQuery;
import org.apache.ofbiz.entity.util.EntityUtil;


/**
 * Worker methods for Payments
 */
public final class PaymentWorker {

    private static final String MODULE = PaymentWorker.class.getName();
    private static final int DECIMALS = UtilNumber.getBigDecimalScale("invoice.decimals");
    private static final RoundingMode ROUNDING_MODE = UtilNumber.getRoundingMode("invoice.rounding");

    private PaymentWorker() { }

    /**
     * Checks that a payment method belongs to a given party. An id that is not a stored PaymentMethod
     * (for example a payment method type such as EXT_OFFLINE) is treated as owned, so callers can keep
     * handling those ids as before.
     * @param delegator       the delegator
     * @param partyId         the party that must own the payment method
     * @param paymentMethodId the payment method id to check
     * @return true when the id is not a stored payment method, or it is owned by the given party
     * @throws GenericEntityException if the payment method lookup fails
     */
    public static boolean isPartyPaymentMethod(Delegator delegator, String partyId, String paymentMethodId) throws GenericEntityException {
        GenericValue paymentMethod = EntityQuery.use(delegator).from("PaymentMethod")
                .where("paymentMethodId", paymentMethodId).queryOne();
        if (paymentMethod == null) {
            return true;
        }
        return partyId != null && partyId.equals(paymentMethod.getString("partyId"));
    }

    // to be able to use in minilanguage where Boolean cannot be used
    /**
     * Returns the currently active payment methods of a party with their details, as
     * {@link #getPartyPaymentMethodValueMaps(Delegator, String, Boolean)} does with {@code showOld} false.
     * @param delegator the delegator used to read the payment methods
     * @param partyId the party whose payment methods are returned
     * @return one map per payment method; empty when there is none or they cannot be read
     */
    public static List<Map<String, GenericValue>> getPartyPaymentMethodValueMaps(Delegator delegator, String partyId) {
        return (getPartyPaymentMethodValueMaps(delegator, partyId, false));
    }

    /**
     * Returns the payment methods of a party with their details. Each map holds the {@code paymentMethod} and, by its type, the
     * related {@code creditCard}, {@code giftCard}, {@code eftAccount}, {@code companyCheckAccount}, {@code personalCheckAccount} or
     * {@code certifiedCheckAccount}. A read failure is logged and gives the maps built so far.
     * @param delegator the delegator used to read the payment methods
     * @param partyId the party whose payment methods are returned
     * @param showOld true to include expired payment methods, false for the currently active ones only; not null
     * @return one map per payment method; empty when there is none
     */
    public static List<Map<String, GenericValue>> getPartyPaymentMethodValueMaps(Delegator delegator, String partyId, Boolean showOld) {
        List<Map<String, GenericValue>> paymentMethodValueMaps = new LinkedList<>();
        try {
            List<GenericValue> paymentMethods = EntityQuery.use(delegator).from("PaymentMethod").where("partyId", partyId).queryList();

            if (!showOld) {
                paymentMethods = EntityUtil.filterByDate(paymentMethods, true);
            }

            for (GenericValue paymentMethod : paymentMethods) {
                Map<String, GenericValue> valueMap = new HashMap<>();

                paymentMethodValueMaps.add(valueMap);
                valueMap.put("paymentMethod", paymentMethod);
                if ("CREDIT_CARD".equals(paymentMethod.getString("paymentMethodTypeId"))) {
                    GenericValue creditCard = paymentMethod.getRelatedOne("CreditCard", false);
                    if (creditCard != null) {
                        valueMap.put("creditCard", creditCard);
                    }
                } else if ("GIFT_CARD".equals(paymentMethod.getString("paymentMethodTypeId"))) {
                    GenericValue giftCard = paymentMethod.getRelatedOne("GiftCard", false);
                    if (giftCard != null) {
                        valueMap.put("giftCard", giftCard);
                    }
                } else if ("EFT_ACCOUNT".equals(paymentMethod.getString("paymentMethodTypeId"))) {
                    GenericValue eftAccount = paymentMethod.getRelatedOne("EftAccount", false);
                    if (eftAccount != null) {
                        valueMap.put("eftAccount", eftAccount);
                    }
                } else if ("COMPANY_CHECK".equals(paymentMethod.getString("paymentMethodTypeId"))) {
                    GenericValue companyCheckAccount = paymentMethod.getRelatedOne("CheckAccount", false);
                    if (companyCheckAccount != null) {
                        valueMap.put("companyCheckAccount", companyCheckAccount);
                    }
                } else if ("PERSONAL_CHECK".equals(paymentMethod.getString("paymentMethodTypeId"))) {
                    GenericValue personalCheckAccount = paymentMethod.getRelatedOne("CheckAccount", false);
                    if (personalCheckAccount != null) {
                        valueMap.put("personalCheckAccount", personalCheckAccount);
                    }
                } else if ("CERTIFIED_CHECK".equals(paymentMethod.getString("paymentMethodTypeId"))) {
                    GenericValue certifiedCheckAccount = paymentMethod.getRelatedOne("CheckAccount", false);
                    if (certifiedCheckAccount != null) {
                        valueMap.put("certifiedCheckAccount", certifiedCheckAccount);
                    }
                }
            }
        } catch (GenericEntityException e) {
            Debug.logWarning(e, MODULE);
        }
        return paymentMethodValueMaps;
    }

    /**
     * Returns the payment method being edited on a payment method screen, with its details. The id is the {@code paymentMethodId}
     * request attribute (set after a create) or else parameter; the {@code CreditCard}, {@code GiftCard}, {@code EftAccount} and
     * {@code CheckAccount} with that id are read. {@code tryEntity} is false when the request has an {@code _ERROR_MESSAGE_} or the
     * payment method does not exist, so the form shows the submitted parameters instead of the stored values.
     * @param request the HTTP request, read for its {@code delegator} attribute, the {@code paymentMethodId}, {@code DONE_PAGE} and
     *     {@code contactMechId} parameters and the {@code _ERROR_MESSAGE_} attribute
     * @param partyId the party of the payment method screen
     * @return a map with {@code donePage} ({@code viewprofile} by default), {@code paymentMethodId}, {@code tryEntity}, and when found
     *     {@code paymentMethod}, {@code creditCard}, {@code giftCard}, {@code eftAccount}, {@code checkAccount} and the
     *     {@code curContactMechId} of the first of those details
     */
    public static Map<String, Object> getPaymentMethodAndRelated(ServletRequest request, String partyId) {
        Delegator delegator = (Delegator) request.getAttribute("delegator");
        Map<String, Object> results = new HashMap<>();

        Boolean tryEntity = true;
        if (request.getAttribute("_ERROR_MESSAGE_") != null) {
            tryEntity = false;
        }

        String donePage = request.getParameter("DONE_PAGE");
        if (UtilValidate.isEmpty(donePage)) {
            donePage = "viewprofile";
        }
        results.put("donePage", donePage);

        String paymentMethodId = request.getParameter("paymentMethodId");

        // check for a create
        if (request.getAttribute("paymentMethodId") != null) {
            paymentMethodId = (String) request.getAttribute("paymentMethodId");
        }

        results.put("paymentMethodId", paymentMethodId);

        GenericValue paymentMethod = null;
        GenericValue creditCard = null;
        GenericValue giftCard = null;
        GenericValue eftAccount = null;
        GenericValue checkAccount = null;

        if (UtilValidate.isNotEmpty(paymentMethodId)) {
            try {
                paymentMethod = EntityQuery.use(delegator).from("PaymentMethod").where("paymentMethodId", paymentMethodId).queryOne();
                creditCard = EntityQuery.use(delegator).from("CreditCard").where("paymentMethodId", paymentMethodId).queryOne();
                giftCard = EntityQuery.use(delegator).from("GiftCard").where("paymentMethodId", paymentMethodId).queryOne();
                eftAccount = EntityQuery.use(delegator).from("EftAccount").where("paymentMethodId", paymentMethodId).queryOne();
                checkAccount = EntityQuery.use(delegator).from("CheckAccount").where("paymentMethodId", paymentMethodId).queryOne();
            } catch (GenericEntityException e) {
                Debug.logWarning(e, MODULE);
            }
        }
        if (paymentMethod != null) {
            results.put("paymentMethod", paymentMethod);
        } else {
            tryEntity = false;
        }

        if (creditCard != null) {
            results.put("creditCard", creditCard);
        }
        if (giftCard != null) {
            results.put("giftCard", giftCard);
        }
        if (eftAccount != null) {
            results.put("eftAccount", eftAccount);
        }
        if (checkAccount != null) {
            results.put("checkAccount", checkAccount);
        }

        String curContactMechId = null;

        if (creditCard != null) {
            curContactMechId = UtilFormatOut.checkNull(tryEntity ? creditCard.getString("contactMechId") : request.getParameter("contactMechId"));
        } else if (giftCard != null) {
            curContactMechId = UtilFormatOut.checkNull(tryEntity ? giftCard.getString("contactMechId") : request.getParameter("contactMechId"));
        } else if (eftAccount != null) {
            curContactMechId = UtilFormatOut.checkNull(tryEntity ? eftAccount.getString("contactMechId") : request.getParameter("contactMechId"));
        } else if (checkAccount != null) {
            curContactMechId = UtilFormatOut.checkNull(tryEntity ? checkAccount.getString("contactMechId") : request.getParameter("contactMechId"));
        }
        if (curContactMechId != null) {
            results.put("curContactMechId", curContactMechId);
        }

        results.put("tryEntity", tryEntity);

        return results;
    }

    /**
     * Returns the postal address of the party's most recent current {@code PAYMENT_LOCATION} contact mechanism. Read failures are
     * logged and give null.
     * @param delegator the delegator used to read the contact mechanisms
     * @param partyId the party whose payment address is returned
     * @return the {@code PostalAddress}, or null when the party has none
     */
    public static GenericValue getPaymentAddress(Delegator delegator, String partyId) {
        GenericValue purpose = null;
        try {
            purpose = EntityQuery.use(delegator).from("PartyContactWithPurpose")
                    .where("partyId", partyId, "contactMechPurposeTypeId", "PAYMENT_LOCATION")
                    .orderBy("-purposeFromDate").filterByDate("contactFromDate", "contactThruDate", "purposeFromDate", "purposeThruDate")
                    .queryFirst();
        } catch (GenericEntityException e) {
            Debug.logError(e, "Trouble getting PartyContactWithPurpose view entity list", MODULE);
        }

        // get the address for the primary contact mech
        GenericValue postalAddress = null;
        if (purpose != null) {
            try {
                postalAddress = EntityQuery.use(delegator).from("PostalAddress").where("contactMechId",
                        purpose.getString("contactMechId")).queryOne();
            } catch (GenericEntityException e) {
                Debug.logError(e, "Trouble getting PostalAddress record for contactMechId: " + purpose.getString("contactMechId"), MODULE);
            }
        }

        return postalAddress;
    }

    /**
     * Returns the total from a list of Payment entities
     * @param payments List of Payment GenericValue items
     * @return total payments as BigDecimal
     */

    public static BigDecimal getPaymentsTotal(List<GenericValue> payments) {
        if (payments == null) {
            throw new IllegalArgumentException("Payment list cannot be null");
        }

        BigDecimal paymentsTotal = BigDecimal.ZERO;
        for (GenericValue payment : payments) {
            paymentsTotal = paymentsTotal.add(payment.getBigDecimal("amount")).setScale(DECIMALS, ROUNDING_MODE);
        }
        return paymentsTotal;
    }

    /**
     * Method to return the total amount of an payment which is applied to a payment
     * @param delegator the delegator
     * @param paymentId paymentId of the Payment
     * @return the applied total as BigDecimal
     */
    public static BigDecimal getPaymentApplied(Delegator delegator, String paymentId) {
        return getPaymentApplied(delegator, paymentId, false);
    }

    /**
     * Returns the total amount of a payment which is applied, as {@link #getPaymentApplied(GenericValue, Boolean)} does for the
     * {@code Payment} with the given id.
     * @param delegator the delegator used to read the payment, not null
     * @param paymentId the id of an existing payment
     * @param actual false for the currency of the payment, true for the actual currency
     * @return the applied total, scaled and rounded with the {@code invoice.decimals} and {@code invoice.rounding} settings
     * @throws IllegalArgumentException if the delegator is null or the payment does not exist
     */
    public static BigDecimal getPaymentApplied(Delegator delegator, String paymentId, Boolean actual) {
        if (delegator == null) {
            throw new IllegalArgumentException("Null delegator is not allowed in this method");
        }

        GenericValue payment = null;
        try {
            payment = EntityQuery.use(delegator).from("Payment").where("paymentId", paymentId).queryOne();
        } catch (GenericEntityException e) {
            Debug.logError(e, "Problem getting Payment", MODULE);
        }

        if (payment == null) {
            throw new IllegalArgumentException("The paymentId passed does not match an existing payment");
        }

        return getPaymentApplied(payment, actual);
    }
    /**
     * Method to return the amount applied converted to the currency of payment
     * @param delegator the delegator used to read the payment application, its payment and invoice
     * @param paymentApplicationId the payment application id
     * @return appliedAmount the applied amount as BigDecimal
     */
    public static BigDecimal getPaymentAppliedAmount(Delegator delegator, String paymentApplicationId) {
        GenericValue paymentApplication = null;
        BigDecimal appliedAmount = BigDecimal.ZERO;
        try {
            paymentApplication = EntityQuery.use(delegator).from("PaymentApplication").where("paymentApplicationId", paymentApplicationId).queryOne();
            appliedAmount = paymentApplication.getBigDecimal("amountApplied");
            if (paymentApplication.get("paymentId") != null) {
                GenericValue payment = paymentApplication.getRelatedOne("Payment", false);
                if (paymentApplication.get("invoiceId") != null && payment.get("actualCurrencyAmount") != null
                        && payment.get("actualCurrencyUomId") != null) {
                    GenericValue invoice = paymentApplication.getRelatedOne("Invoice", false);
                    if (payment.getString("actualCurrencyUomId").equals(invoice.getString("currencyUomId"))) {
                        appliedAmount = appliedAmount.multiply(payment.getBigDecimal("amount"))
                                .divide(payment.getBigDecimal("actualCurrencyAmount"), new MathContext(100));
                    }
                }
            }
        } catch (GenericEntityException e) {
            Debug.logError(e, "Problem getting Payment", MODULE);
        }
        return appliedAmount;
    }

    /**
     * Method to return the total amount of an payment which is applied to a payment
     * @param payment GenericValue object of the Payment
     * @return the applied total as BigDecimal in the currency of the payment
     */
    public static BigDecimal getPaymentApplied(GenericValue payment) {
        return getPaymentApplied(payment, false);
    }

    /**
     * Method to return the total amount of a payment which is applied to a payment
     * @param payment GenericValue object of the Payment
     * @param actual false for currency of the payment, true for the actual currency
     * @return the applied total as BigDecimal in the currency of the payment
     */
    public static BigDecimal getPaymentApplied(GenericValue payment, Boolean actual) {
        BigDecimal paymentApplied = BigDecimal.ZERO;
        List<GenericValue> paymentApplications = null;
        try {
            List<EntityExpr> cond = UtilMisc.toList(
                    EntityCondition.makeCondition("paymentId", EntityOperator.EQUALS, payment.getString("paymentId")),
                    EntityCondition.makeCondition("toPaymentId", EntityOperator.EQUALS, payment.getString("paymentId")));
            EntityCondition partyCond = EntityCondition.makeCondition(cond, EntityOperator.OR);
            paymentApplications = payment.getDelegator().findList("PaymentApplication", partyCond, null,
                    UtilMisc.toList("invoiceId", "billingAccountId"), null, false);
            if (UtilValidate.isNotEmpty(paymentApplications)) {
                for (GenericValue paymentApplication : paymentApplications) {
                    BigDecimal amountApplied = paymentApplication.getBigDecimal("amountApplied");
                    // check currency invoice and if different convert amount applied for display
                    if (actual.equals(Boolean.FALSE) && paymentApplication.get("invoiceId") != null && payment.get("actualCurrencyAmount") != null
                            && payment.get("actualCurrencyUomId") != null) {
                        GenericValue invoice = paymentApplication.getRelatedOne("Invoice", false);
                        if (payment.getString("actualCurrencyUomId").equals(invoice.getString("currencyUomId"))) {
                            amountApplied = amountApplied.multiply(payment.getBigDecimal("amount"))
                                    .divide(payment.getBigDecimal("actualCurrencyAmount"), new MathContext(100));
                        }
                    }
                    paymentApplied = paymentApplied.add(amountApplied).setScale(DECIMALS, ROUNDING_MODE);
                }
            }
        } catch (GenericEntityException e) {
            Debug.logError(e, "Trouble getting entities", MODULE);
        }
        return paymentApplied;
    }

    /**
     * Returns the amount of a payment that is not applied yet: its {@code amount} minus {@link #getPaymentApplied(GenericValue)}.
     * @param payment the {@code Payment}; may be null
     * @return the amount not applied, scaled and rounded with the {@code invoice.decimals} and {@code invoice.rounding} settings, or
     *     zero when the payment is null
     */
    public static BigDecimal getPaymentNotApplied(GenericValue payment) {
        if (payment != null) {
            return payment.getBigDecimal("amount").subtract(getPaymentApplied(payment)).setScale(DECIMALS, ROUNDING_MODE);
        }
        return BigDecimal.ZERO;
    }

    /**
     * Returns the amount of a payment that is not applied yet, in the payment's currency or, when {@code actual} is true and the
     * payment has an {@code actualCurrencyAmount}, in its actual currency.
     * @param payment the {@code Payment}, not null
     * @param actual true for the actual currency, false for the currency of the payment; not null
     * @return the amount not applied, scaled and rounded with the {@code invoice.decimals} and {@code invoice.rounding} settings
     */
    public static BigDecimal getPaymentNotApplied(GenericValue payment, Boolean actual) {
        if (actual.equals(Boolean.TRUE) && UtilValidate.isNotEmpty(payment.getBigDecimal("actualCurrencyAmount"))) {
            return payment.getBigDecimal("actualCurrencyAmount").subtract(getPaymentApplied(payment, actual)).setScale(DECIMALS, ROUNDING_MODE);
        }
        return payment.getBigDecimal("amount").subtract(getPaymentApplied(payment)).setScale(DECIMALS, ROUNDING_MODE);
    }

    /**
     * Returns the amount of the payment with the given id that is not applied yet, in the currency of the payment.
     * @param delegator the delegator used to read the payment, not null
     * @param paymentId the id of an existing payment
     * @return the amount not applied, scaled and rounded with the {@code invoice.decimals} and {@code invoice.rounding} settings
     * @throws IllegalArgumentException if the delegator is null or the payment does not exist
     */
    public static BigDecimal getPaymentNotApplied(Delegator delegator, String paymentId) {
        return getPaymentNotApplied(delegator, paymentId, false);
    }

    /**
     * Returns the amount of the payment with the given id that is not applied yet: its {@code amount} minus the applied total
     * computed with {@code actual}.
     * @param delegator the delegator used to read the payment, not null
     * @param paymentId the id of an existing payment
     * @param actual passed to {@link #getPaymentApplied(Delegator, String, Boolean)} for the applied total
     * @return the amount not applied, scaled and rounded with the {@code invoice.decimals} and {@code invoice.rounding} settings
     * @throws IllegalArgumentException if the delegator is null or the payment does not exist
     */
    public static BigDecimal getPaymentNotApplied(Delegator delegator, String paymentId, Boolean actual) {
        if (delegator == null) {
            throw new IllegalArgumentException("Null delegator is not allowed in this method");
        }

        GenericValue payment = null;
        try {
            payment = EntityQuery.use(delegator).from("Payment").where("paymentId", paymentId).queryOne();
        } catch (GenericEntityException e) {
            Debug.logError(e, "Problem getting Payment", MODULE);
        }

        if (payment == null) {
            throw new IllegalArgumentException("The paymentId passed does not match an existing payment");
        }
        return payment.getBigDecimal("amount").subtract(getPaymentApplied(delegator, paymentId, actual)).setScale(DECIMALS, ROUNDING_MODE);
    }
}
