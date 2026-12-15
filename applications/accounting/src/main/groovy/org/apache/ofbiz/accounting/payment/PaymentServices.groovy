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
package org.apache.ofbiz.accounting.payment

import java.math.RoundingMode
import java.sql.Timestamp

import org.apache.ofbiz.accounting.invoice.InvoiceWorker
import org.apache.ofbiz.accounting.util.UtilAccounting
import org.apache.ofbiz.base.util.UtilDateTime
import org.apache.ofbiz.base.util.UtilFormatOut
import org.apache.ofbiz.base.util.UtilMisc
import org.apache.ofbiz.base.util.UtilProperties
import org.apache.ofbiz.entity.GenericValue
import org.apache.ofbiz.entity.condition.EntityCondition
import org.apache.ofbiz.entity.condition.EntityConditionBuilder
import org.apache.ofbiz.entity.condition.EntityOperator
import org.apache.ofbiz.entity.util.EntityTypeUtil
import org.apache.ofbiz.entity.util.EntityUtilProperties
import org.apache.ofbiz.service.ServiceUtil

Map createPayment() {
    if (!security.hasEntityPermission('ACCOUNTING', '_CREATE', parameters.userLogin) &&
            (!security.hasEntityPermission('PAY_INFO', '_CREATE', parameters.userLogin) &&
                    userLogin.partyId != parameters.partyIdFrom && userLogin.partyId != parameters.partyIdTo)) {
        return error(label('AccountingUiLabels', 'AccountingCreatePaymentPermissionError'))
    }

    GenericValue payment = makeValue('Payment')
    payment.paymentId = parameters.paymentId ?: delegator.getNextSeqId('Payment')
    parameters.statusId = parameters.statusId ?: 'PMNT_NOT_PAID'

    if (parameters.paymentMethodId) {
        GenericValue paymentMethod = from('PaymentMethod').where('paymentMethodId', parameters.paymentMethodId).queryOne()
        if (parameters.paymentMethodTypeId != paymentMethod.paymentMethodTypeId) {
            logInfo('Replacing passed payment method type [' + parameters.paymentMethodTypeId + '] with payment method type ['
                    + paymentMethod.paymentMethodTypeId + '] for payment method [' + parameters.paymentMethodId + ']')
            parameters.paymentMethodTypeId = paymentMethod.paymentMethodTypeId
        }
    }

    if (parameters.paymentPreferenceId) {
        GenericValue orderPaymentPreference = from('OrderPaymentPreference')
                .where('orderPaymentPreferenceId', parameters.paymentPreferenceId).queryOne()
        parameters.paymentMethodId = parameters.paymentMethodId ?: orderPaymentPreference.paymentMethodId
        parameters.paymentMethodTypeId = parameters.paymentMethodTypeId ?: orderPaymentPreference.paymentMethodTypeId
    }

    if (!parameters.paymentMethodTypeId) {
        return error(label('AccountingUiLabels', 'AccountingPaymentMethodIdPaymentMethodTypeIdNullError'))
    }

    payment.setNonPKFields(parameters)
    payment.effectiveDate = payment.effectiveDate ?: UtilDateTime.nowTimestamp()
    payment.create()
    return success(paymentId: payment.paymentId)
}

Map getInvoicePaymentInfoList() {
    // Create a list with information on payment due dates and amounts for the invoice
    GenericValue invoice = parameters.invoice ?: from('Invoice').where('invoiceId', parameters.invoiceId).queryOne()
    List invoicePaymentInfoList = []

    BigDecimal invoiceTotalAmount = InvoiceWorker.getInvoiceTotal(invoice)
    BigDecimal invoiceTotalAmountPaid = InvoiceWorker.getInvoiceApplied(invoice)

    List invoiceTerms = from('InvoiceTerm')
            .where('invoiceId', invoice.invoiceId)
            .queryList()

    BigDecimal remainingAppliedAmount = invoiceTotalAmountPaid
    BigDecimal computedTotalAmount = (BigDecimal) 0

    for (invoiceTerm in invoiceTerms) {
        GenericValue termType = from('TermType').where('termTypeId', invoiceTerm.termTypeId).cache().queryOne()
        if (termType.parentTypeId == 'FIN_PAYMENT_TERM') {
            Map invoicePaymentInfo = [invoiceId: invoice.invoiceId,
                                      invoiceTermId: invoiceTerm.invoiceTermId,
                                      termTypeId: invoiceTerm.termTypeId,
                                      dueDate: UtilDateTime.getDayEnd(invoice.invoiceDate, invoiceTerm.termDays)]

            // the minilang calculate rounded to two decimals (half even) after the multiplication and after the division,
            // and treated a missing termValue as zero
            BigDecimal invoiceTermAmount = (((invoiceTerm.termValue ?: BigDecimal.ZERO) * invoiceTotalAmount)
                    .setScale(2, RoundingMode.HALF_EVEN) / 100).setScale(2, RoundingMode.HALF_EVEN)
            invoicePaymentInfo.amount = invoiceTermAmount
            computedTotalAmount += invoicePaymentInfo.amount as BigDecimal

            if (remainingAppliedAmount >= invoiceTermAmount) {
                invoicePaymentInfo.paidAmount = invoiceTermAmount
                remainingAppliedAmount -= invoiceTermAmount
            } else {
                invoicePaymentInfo.paidAmount = remainingAppliedAmount
                remainingAppliedAmount = (BigDecimal) 0
            }
            invoicePaymentInfo.outstandingAmount = invoicePaymentInfo.amount - invoicePaymentInfo.paidAmount
            invoicePaymentInfoList << invoicePaymentInfo
        }
    }

    if (remainingAppliedAmount > 0.0 || invoiceTotalAmount <= 0.0 || computedTotalAmount < invoiceTotalAmount) {
        Map invoicePaymentInfo = [invoiceId: invoice.invoiceId,
                                  amount: invoiceTotalAmount - computedTotalAmount,
                                  paidAmount: remainingAppliedAmount]
        invoicePaymentInfo.outstandingAmount = invoicePaymentInfo.amount - invoicePaymentInfo.paidAmount
        GenericValue invoiceTerm = from('InvoiceTerm')
                .where('invoiceId', invoice.invoiceId,
                        'termTypeId', 'FIN_PAYMENT_TERM')
                .queryFirst()
        if (invoiceTerm) {
            invoicePaymentInfo.termTypeId = invoiceTerm.termTypeId
            invoicePaymentInfo.dueDate = UtilDateTime.getDayEnd(invoice.invoiceDate, invoiceTerm.termDays)
        } else {
            invoicePaymentInfo.dueDate = UtilDateTime.getDayEnd(invoice.invoiceDate)
        }
        invoicePaymentInfoList << invoicePaymentInfo
    }
    return success(invoicePaymentInfoList: invoicePaymentInfoList)
}

Map updatePayment() {
    GenericValue payment = from('Payment').where(parameters).queryOne()
    if (!security.hasEntityPermission('ACCOUNTING', '_UPDATE', parameters.userLogin) &&
        (!security.hasEntityPermission('PAY_INFO', '_UPDATE', parameters.userLogin) &&
        userLogin.partyId != payment.partyIdFrom && userLogin.partyId != payment.partyIdTo)) {
        return error(label('AccountingUiLabels', 'AccountingUpdatePaymentPermissionError'))
    }
    if ('PMNT_NOT_PAID' != payment.statusId) {
        // check if only status change
        GenericValue oldPayment = makeValue('Payment', payment)
        GenericValue newPayment = makeValue('Payment', payment)
        newPayment.setNonPKFields(parameters)

        // fields :- comments, paymentRefNum, finAccountTransId, statusIhStatus does not allow an update of the information are editable for Payment
        oldPayment.statusId = newPayment.statusId
        oldPayment.comments = newPayment.comments
        oldPayment.paymentRefNum = newPayment.paymentRefNum ?: null
        oldPayment.finAccountTransId = newPayment.finAccountTransId ?: null
        if (oldPayment != newPayment) {
            return error(label('AccountingUiLabels', 'AccountingPSUpdateNotAllowedBecauseOfStatus'))
        }
    }
    String statusIdSave = payment.statusId  // do not allow status change here
    payment.setNonPKFields(parameters)
    payment.statusId = statusIdSave  // do not allow status change here
    payment.effectiveDate = payment.effectiveDate ?: UtilDateTime.nowTimestamp()
    if (payment.paymentMethodId) {
        GenericValue paymentMethod = from('PaymentMethod').where('paymentMethodId', payment.paymentMethodId).queryOne()
        if (payment.paymentMethodTypeId != paymentMethod.paymentMethodTypeId) {
            logInfo('Replacing passed payment method type [' + parameters.paymentMethodTypeId + '] with payment method type [' +
                paymentMethod.paymentMethodTypeId + '] for payment method [' + parameters.paymentMethodId + ']')
        }
        payment.paymentMethodTypeId = paymentMethod.paymentMethodTypeId
    }
    payment.store()
    if (parameters.statusId &&
            parameters.statusId != statusIdSave) {
        Map serviceResult = run service: 'setPaymentStatus', with: [*        : parameters,
                                                                    paymentId: payment.paymentId]
        if (!ServiceUtil.isSuccess(serviceResult)) {
            return serviceResult
        }
    }
    return success()
}

Map createPaymentAndApplicationForParty() {
    BigDecimal paymentAmount = 0
    List invoiceIds = []
    String paymentId
    for (GenericValue invoice : parameters.invoices) {
        if (invoice.statusId == 'INVOICE_READY') {
            Map serviceResult = run service: 'getInvoicePaymentInfoList', with: invoice.getAllFields()
            if (ServiceUtil.isError(serviceResult)) {
                return serviceResult
            }
            paymentAmount += serviceResult.invoicePaymentInfoList[0].outstandingAmount
        } else {
            return error(label('AccountingUiLabels', 'AccountingInvoicesRequiredInReadyStatus'))
        }
    }
    if (paymentAmount > 0) {
        Map serviceResult = run service: 'getPartyAccountingPreferences', with: parameters
        if (ServiceUtil.isError(serviceResult)) {
            return serviceResult
        }
        serviceResult = run service: 'createPayment', with: [paymentTypeId: 'VENDOR_PAYMENT',
                                                             partyIdFrom: parameters.organizationPartyId,
                                                             currencyUomId: serviceResult.partyAccountingPreference?.baseCurrencyUomId,
                                                             partyIdTo: parameters.partyId,
                                                             statusId: 'PMNT_SENT',
                                                             amount: paymentAmount,
                                                             paymentMethodTypeId: parameters.paymentMethodTypeId,
                                                             paymentMethodId: parameters.paymentMethodId,
                                                             paymentRefNum: parameters.checkStartNumber]
        if (ServiceUtil.isError(serviceResult)) {
            return serviceResult
        }
        paymentId = serviceResult.paymentId

        for (GenericValue invoice : parameters.invoices) {
            if (invoice.statusId == 'INVOICE_READY') {
                serviceResult = run service: 'getInvoicePaymentInfoList', with: invoice.getAllFields()
                if (ServiceUtil.isError(serviceResult)) {
                    return serviceResult
                }
                Map invoicePaymentInfo = serviceResult.invoicePaymentInfoList[0]
                if (invoicePaymentInfo.outstandingAmount > 0) {
                    serviceResult = run service: 'createPaymentApplication', with: [paymentId: paymentId,
                                                                                    amountApplied: invoicePaymentInfo.outstandingAmount,
                                                                                    invoiceId: invoice.invoiceId]
                    if (ServiceUtil.isError(serviceResult)) {
                        return serviceResult
                    }
                }
            }
            invoiceIds << invoice.invoiceId
        }
    }
    return success([paymentId: paymentId,
                    invoiceIds: invoiceIds,
                    amount: paymentAmount])
}

Map checkAndCreateBatchForValidPayments() {
    List disbursementPaymentIds = from('Payment')
            .where(EntityCondition.makeCondition('paymentId', EntityOperator.IN, parameters.paymentIds))
            .queryList()
            .stream()
            .filter { !UtilAccounting.isReceipt(it) }
            .map { it.paymentId }
            .collect()
            .toList()
    if (disbursementPaymentIds) {
        return error(label('AccountingUiLabels', 'AccountingCannotIncludeApPaymentError', [disbursementPaymentIds: disbursementPaymentIds]))
    }
    List batchPaymentIds = from('PaymentGroupMember')
            .where(EntityCondition.makeCondition('paymentId', EntityOperator.IN, parameters.paymentIds))
            .filterByDate()
            .distinct()
            .getFieldList('paymentId')
    if (batchPaymentIds) {
        return error(label('AccountingUiLabels', 'AccountingPaymentsAreAlreadyBatchedError', [batchPaymentIds: batchPaymentIds]))
    }
    Map result = run service: 'createPaymentGroupAndMember', with: parameters
    return result
}

Map getPaymentRunningTotal() {
    String currencyUomId
    List paymentIds = parameters.paymentIds
    BigDecimal runningTotal = 0
    from('Payment')
            .where(EntityCondition.makeCondition('paymentId', EntityOperator.IN, paymentIds))
            .queryList()
            .each {
                runningTotal += it.amount
            }

    if (parameters.organizationPartyId) {
        Map serviceResult = run service: 'getPartyAccountingPreferences', with: [organizationPartyId: parameters.organizationPartyId]
        GenericValue partyAcctgPreference = serviceResult.partyAccountingPreference
        currencyUomId = partyAcctgPreference?.baseCurrencyUomId ?:
                EntityUtilProperties.getPropertyValue('general', 'currency.uom.id.default', delegator)
    } else  {
        currencyUomId = EntityUtilProperties.getPropertyValue('general', 'currency.uom.id.default', delegator)
    }
    return success(paymentRunningTotal: UtilFormatOut.formatCurrency(runningTotal, currencyUomId, locale))
}

Map createPaymentContent() {
    GenericValue newEntity = makeValue('PaymentContent', parameters)
    newEntity.fromDate = newEntity.fromDate ?: UtilDateTime.nowTimestamp()
    newEntity.create()

    Map result = run service: 'updateContent', with: parameters
    if (ServiceUtil.isError(result)) {
        return result
    }

    return success([contentId: newEntity.contentId,
                    paymentId: newEntity.paymentId,
                    paymentContentTypeId: newEntity.paymentContentTypeId])
}

//TODO: This can be converted into entity-auto with a seca rule for updateContent
Map updatePaymentContent() {
    GenericValue lookedUpValue = from('PaymentContent').where(parameters).queryOne()
    if (lookedUpValue) {
        lookedUpValue.setNonPKFields(parameters)
        lookedUpValue.store()
        Map result = run service: 'updateContent', with: parameters
        if (ServiceUtil.isError(result)) {
            return result
        }
        return success()
    }
    return error('Error getting Payment Content')
}

Map massChangePaymentStatus() {
    parameters.paymentIds.each { paymentId ->
        Map result = run service: 'setPaymentStatus', with: [paymentId: paymentId,
                                                             statusId: parameters.statusId]
        if (ServiceUtil.isError(result)) {
            return result
        }
    }
    return success()
}

Map getInvoicePaymentInfoListByDueDateOffset() {
    List filteredInvoicePaymentInfoList = []
    Timestamp asOfDate = UtilDateTime.getDayEnd(UtilDateTime.nowTimestamp(), (long) parameters.daysOffset)
    EntityCondition condition = new EntityConditionBuilder().AND {
        EQUALS(invoiceTypeId: parameters.invoiceTypeId)
        NOT_IN(statusId: ['INVOICE_CANCELLED', 'INVOICE_PAID'])
    }
    if (parameters.partyId) {
        condition = new EntityConditionBuilder().AND(condition) {
            EQUALS(partyId: parameters.partyId)
        }
    }
    if (parameters.partyIdFrom) {
        condition = new EntityConditionBuilder().AND(condition) {
            EQUALS(partyIdFrom: parameters.partyIdFrom)
        }
    }

    from('Invoice')
        .where(condition)
        .orderBy('invoiceDate')
        .queryList()
        .each {
            Map serviceResult = run service: 'getInvoicePaymentInfoList', with: [invoice: it]
            if (ServiceUtil.isError(serviceResult)) {
                return serviceResult
            }
            invoicePaymentInfoList = serviceResult.invoicePaymentInfoList
            if (invoicePaymentInfoList) {
                invoicePaymentInfoList.each { Map invoicePaymentInfo ->
                    if (invoicePaymentInfo.outstandingAmount > 0 && invoicePaymentInfo.dueDate.before(asOfDate)) {
                        filteredInvoicePaymentInfoList << invoicePaymentInfo
                    }
                }
            }
        }

    return success(invoicePaymentInfoList: filteredInvoicePaymentInfoList)
}

Map voidPayment() {
    GenericValue payment = from('Payment').where(parameters).queryOne()
    if (!payment) {
        return error(UtilProperties.getResourceBundleMap('AccountingUiLabels', locale)?.AccountingNoPaymentsfound)
    }
    String paymentId = payment.paymentId
    Map paymentStatusCtx = [paymentId: paymentId,
                            statusId: 'PMNT_VOID']
    run service: 'setPaymentStatus', with: paymentStatusCtx
    from('PaymentApplication')
        .where(paymentId: paymentId)
        .queryList()
        .each { it ->
            Map invoice = from('Invoice').where(invoiceId: it.invoiceId).queryOne()
            if (invoice?.statusId == 'INVOICE_PAID') {
                run service: 'setInvoiceStatus', with: [*: invoice.getAllFields(),
                                                        paidDate: null,
                                                        statusId: 'INVOICE_READY']
            }
            run service: 'removePaymentApplication', with: [paymentApplicationId: it.paymentApplicationId]
        }

    from('AcctgTrans')
        .where(invoiceId: null,
                paymentId: paymentId)
        .queryList()
        .each { it ->
            Map result = run service: 'copyAcctgTransAndEntries', with: [fromAcctgTransId: it.acctgTransId,
                                                                         revert: 'Y']
            if (it.isPosted == 'Y') {
                run service: 'postAcctgTrans', with: [acctgTransId: result.acctgTransId]
            }
        }
    return success([finAccountTransId: payment.finAccountTransId,
                    statusId: 'FINACT_TRNS_CANCELED'])
}

Map getPaymentGroupReconciliationId() {
    GenericValue paymentGroupMember = from('PaymentGroupMember')
            .where('paymentGroupId', parameters.paymentGroupId)
            .queryFirst()
    String glReconciliationId = null
    if (paymentGroupMember) {
        GenericValue payment = paymentGroupMember.getRelatedOne('Payment', false)
        GenericValue finAccountTrans = payment.getRelatedOne('FinAccountTrans', false)
        if (finAccountTrans) {
            glReconciliationId = finAccountTrans.glReconciliationId
        }
    }
    return success(glReconciliationId: glReconciliationId)
}

Map createPaymentAndApplication() {
    Map createPaymentResp = run service: 'createPayment', with: parameters
    if (ServiceUtil.isError(createPaymentResp)) {
        return createPaymentResp
    }

    Map createPaymentApplicationResp = run service: 'createPaymentApplication', with: [*: parameters,
                                                                                       paymentId: createPaymentResp.paymentId,
                                                                                       amountApplied: parameters.amount]
    if (ServiceUtil.isError(createPaymentApplicationResp)) {
        return createPaymentApplicationResp
    }

    return success([paymentId: createPaymentResp.paymentId,
                    paymentApplicationId: createPaymentApplicationResp.paymentApplicationId])
}

Map createFinAccoutnTransFromPayment() {
    Map result = run service: 'createFinAccountTrans', with: [*: parameters,
                                                              finAccountTransTypeId: 'WITHDRAWAL',
                                                              transactionDate: UtilDateTime.nowTimestamp(),
                                                              entryDate: UtilDateTime.nowTimestamp(),
                                                              statusId: 'FINACT_TRNS_CREATED',
                                                              comments: "Pay to ${parameters.partyId} for invoice Ids - ${parameters.invoiceIds}"]

    if (ServiceUtil.isError(result)) {
        return result
    }
    String finAccountTransId = result.finAccountTransId
    result = run service: 'updatePayment', with: [finAccountTransId: finAccountTransId,
                                                  paymentId: parameters.paymentId]
    if (ServiceUtil.isError(result)) {
        return result
    }
    return success(finAccountTransId: finAccountTransId)
}

Map quickSendPayment() {
    Map updatePaymentResp = run service: 'updatePayment', with: parameters
    if (ServiceUtil.isError(updatePaymentResp)) {
        return updatePaymentResp
    }

    Map setPaymentStatusResp = run service: 'setPaymentStatus', with: [*: parameters,
                                                                       statusId: 'PMNT_SENT']
    if (ServiceUtil.isError(setPaymentStatusResp)) {
        return setPaymentStatusResp
    }

    return success()
}

/**
 * Service to cancel payment batch
 */
Map cancelPaymentBatch() {
    List<GenericValue> paymentGroupMemberAndTransList = from('PmtGrpMembrPaymentAndFinAcctTrans')
            .where('paymentGroupId', parameters.paymentGroupId)
            .queryList()

    if (paymentGroupMemberAndTransList) {
        if (paymentGroupMemberAndTransList[0].finAccountTransStatusId == 'FINACT_TRNS_APPROVED') {
            return error(label('AccountingUiLabels', 'AccountingTransactionIsAlreadyReconciled'))
        }

        for (GenericValue paymentGroupMember : paymentGroupMemberAndTransList) {
            Map result = run service: 'expirePaymentGroupMember', with: paymentGroupMember.getAllFields()
            if (ServiceUtil.isError(result)) {
                return result
            }

            GenericValue finAccountTrans = from('FinAccountTrans').where('finAccountTransId', paymentGroupMember.finAccountTransId).queryOne()
            if (finAccountTrans) {
                finAccountTrans.statusId = 'FINACT_TRNS_CANCELED'
                result = run service: 'setFinAccountTransStatus', with: [*: finAccountTrans.getAllFields(),
                                                                         statusId: 'FINACT_TRNS_CANCELED']
                if (ServiceUtil.isError(result)) {
                    return result
                }
            }
        }
    }
    return success()
}

Map getPayments() {
    List payments = []
    if (parameters.paymentGroupId) {
        List paymentIds = from('PaymentGroupMember')
                .where('paymentGroupId', parameters.paymentGroupId)
                .filterByDate()
                .distinct()
                .getFieldList('paymentId')
        if (paymentIds) {
            payments = from('Payment')
                    .where(EntityCondition.makeCondition('paymentId', EntityOperator.IN, paymentIds))
                    .queryList()
        }
    }
    if (parameters.finAccountTransId) {
        payments = from('Payment')
                .where('finAccountTransId', parameters.finAccountTransId)
                .queryList()
    }
    return success(payments: payments)
}

Map cancelCheckRunPayments() {
    List paymentGroupMemberAndTransList = from('PmtGrpMembrPaymentAndFinAcctTrans')
            .where('paymentGroupId', parameters.paymentGroupId)
            .queryList()
    if (paymentGroupMemberAndTransList) {
        if ('FINACT_TRNS_APPROVED' != paymentGroupMemberAndTransList[0].finAccountTransStatusId) {
            for (GenericValue paymentGroupMemberAndTrans : paymentGroupMemberAndTransList) {
                GenericValue payment = from('Payment').where('paymentId', paymentGroupMemberAndTrans.paymentId).queryOne()
                Map result = run service: 'voidPayment', with: payment.getAllFields()
                if (ServiceUtil.isError(result)) {
                    return result
                }
                result = run service: 'expirePaymentGroupMember', with: paymentGroupMemberAndTrans.getAllFields()
                if (ServiceUtil.isError(result)) {
                    return result
                }
            }
        } else {
            return error(label('AccountingUiLabels', 'AccountingCheckIsAlreadyIssued'))
        }
    }
    return success()
}

Map createPaymentGroupAndMember() {
    serviceResult = success()
    parameters.fromDate = parameters.fromDate ?:  UtilDateTime. nowTimestamp()
    parameters.paymentGroupName = parameters.paymentGroupName ?: 'Payment Group Name'

    Map result = run service: 'createPaymentGroup', with: parameters
    if (ServiceUtil.isError(result)) {
        return result
    }
    String paymentGroupId = result.paymentGroupId

    parameters.paymentIds.each { paymentId ->
        result = run service: 'createPaymentGroupMember', with: [paymentGroupId: paymentGroupId,
                                                                 fromDate: parameters.fromDate,
                                                                 paymentId: paymentId]
        if (ServiceUtil.isError(result)) {
            return result
        }
    }
    return success(paymentGroupId: paymentGroupId)
}

Map createPaymentAndPaymentGroupForInvoices() {
    Map result
    GenericValue paymentMethod = from('PaymentMethod').where('paymentMethodId', parameters.paymentMethodId).queryOne()

    if (paymentMethod) {
        GenericValue finAccount = from('FinAccount').where('finAccountId', paymentMethod.finAccountId).queryOne()
        if (finAccount?.statusId == 'FNACT_MANFROZEN') {
            return error(label('AccountingErrorUiLabels', 'AccountingFinAccountInactiveStatusError'))
        } else if (finAccount?.statusId == 'FNACT_CANCELLED') {
            return error(label('AccountingErrorUiLabels', 'AccountingFinAccountStatusNotValidError'))
        }
    }
    Map partyInvoices = [:]
    parameters.invoiceIds.each { invoiceId ->
        GenericValue invoice = from('Invoice').where('invoiceId', invoiceId).queryOne()
        UtilMisc.addToListInMap(invoice, partyInvoices, invoice.partyIdFrom)
    }
    List paymentIds = []
    partyInvoices.each { partyId, invoice ->
        if (parameters.checkStartNumber) {
            parameters.checkStartNumber = parameters.checkStartNumber + 1
        }
        result = run service: 'createPaymentAndApplicationForParty', with: [*: parameters,
                                                                            paymentMethodTypeId: paymentMethod.paymentMethodTypeId,
                                                                            finAccountId: paymentMethod.finAccountId,
                                                                            partyId: partyId,
                                                                            invoices: invoice]
        // a party whose invoices have nothing outstanding gets no payment
        if (result.paymentId) {
            paymentIds << result.paymentId
        }
    }
    if (paymentIds) {
        result = run service: 'createPaymentGroupAndMember',
                with: [paymentIds: paymentIds,
                       paymentGroupTypeId: 'CHECK_RUN',
                       paymentGroupName: "Payment group for Check Run(InvoiceIds-${parameters.invoiceIds})"]
        paymentGroupId = result.paymentGroupId
    }
    if (!result?.paymentGroupId) {
        return error(label('AccountingUiLabels', 'AccountingNoInvoicesReadyOrOutstandingAmountZero'))
    }
    return result
}

Map createPaymentFromOrder() {
    GenericValue orderHeader = from('OrderHeader').where(parameters).queryOne()
    if (orderHeader) {
        if (orderHeader.orderTypeId == 'PURCHASE_ORDER') {
            String purchaseAutoCreate = EntityUtilProperties.getPropertyValue('accounting',
                    'accounting.payment.purchaseorder.autocreate', 'Y', delegator)
            if (purchaseAutoCreate != 'Y') {
                logInfo('payment not created from approved order because config' +
                        '(accounting.payment.purchaseorder.autocreate) is not set to Y (accounting.properties)')
                return success()
            }
        } else if (orderHeader.orderTypeId == 'SALES_ORDER') {
            String salesAutoCreate = EntityUtilProperties.getPropertyValue('accounting',
                    'accounting.payment.salesorder.autocreate', 'Y', delegator)
            if (salesAutoCreate != 'Y') {
                logInfo('payment not created from approved order because config' +
                        ' (accounting.payment.salesorder.autocreate) is not set to Y (accounting.properties)')
                return success()
            }
        }

        /* check if orderPaymentPreference with payment already exist, if yes do not re-create */
        if (from('OrderPaymentPrefAndPayment')
                .where([EntityCondition.makeCondition('orderId', orderHeader.orderId),
                        EntityCondition.makeCondition('statusId', EntityOperator.NOT_EQUAL, 'PAYMENT_CANCELLED')])
                .queryCount() > 0) {
            logInfo("Payment not created for order ${orderHeader.orderId}, at least a single payment already exists")
            return success()
        }

        GenericValue orderRoleTo = from('OrderRole')
                .where(orderId: orderHeader.orderId,
                        roleTypeId: 'BILL_FROM_VENDOR')
                .queryFirst()
        GenericValue orderRoleFrom = from('OrderRole')
                .where(orderId: orderHeader.orderId,
                        roleTypeId: 'BILL_TO_CUSTOMER')
                .queryFirst()

        GenericValue agreement
        String organizationPartyId
        if (orderHeader.orderTypeId == 'PURCHASE_ORDER') {
            agreement = from('Agreement')
                    .where(partyIdFrom: orderRoleFrom.partyId,
                            partyIdTo: orderRoleTo.partyId,
                            agreementTypeId: 'PURCHASE_AGREEMENT')
                    .filterByDate()
                    .queryFirst()
            parameters.paymentTypeId = 'VENDOR_PAYMENT'
            organizationPartyId = orderRoleFrom.partyId
        } else {
            agreement = from('Agreement')
                    .where(partyIdFrom: orderRoleFrom.partyId,
                            partyIdTo: orderRoleTo.partyId,
                            agreementTypeId: 'SALES_AGREEMENT')
                    .filterByDate()
                    .queryFirst()
            parameters.paymentTypeId = 'CUSTOMER_PAYMENT'
            organizationPartyId = orderRoleTo.partyId
        }

        if (agreement) {
            GenericValue orderTerm = from('OrderTerm')
                    .where(orderId: orderHeader.orderId,
                            termTypeId: 'FIN_PAYMENT_TERM')
                    .queryFirst()
            if (orderTerm && orderTerm.termDays) {
                parameters.effectiveDate = UtilDateTime.addDaysToTimestamp(UtilDateTime.nowTimestamp(), orderTerm.termDays as int)
            }
        }
        parameters.effectiveDate = parameters.effectiveDate ?: UtilDateTime.nowTimestamp()

        /* check currency and when required use invoice currency rate or convert when invoice not available */

        Map result = run service: 'getPartyAccountingPreferences', with: [organizationPartyId: organizationPartyId]
        GenericValue partyAcctgPreference = result.partyAccountingPreference
        if (partyAcctgPreference?.baseCurrencyUomId &&
                orderHeader.currencyUom == partyAcctgPreference.baseCurrencyUomId) {
            parameters.currencyUomId = orderHeader.currencyUom
            parameters.amount = orderHeader.grandTotal

            /* get conversion rate from related invoice when exists */
            Map convertUomInMap = [originalValue: orderHeader.grandTotal,
                                   uomId: orderHeader.currencyUom,
                                   uomIdTo: partyAcctgPreference.baseCurrencyUomId]
            List<GenericValue> invoices = from('OrderItemBillingAndInvoiceAndItem')
                    .where(orderId: orderHeader.orderId)
                    .queryList()
            if (invoices) {
                GenericValue invoice = from('Invoice').where('invoiceId', invoices[0].invoiceId).queryOne()
                convertUomInMap.asOfDate = invoice.invoiceDate
            }
            logInfo('convertUomInMap = ' + convertUomInMap)

            result = run service: 'convertUom', with: convertUomInMap
            parameters.amount = result.convertedValue

            parameters.actualCurrencyAmount = orderHeader.grandTotal
            parameters.actualCurrencyUomId = orderHeader.currencyUom
            parameters.currencyUomId = partyAcctgPreference.baseCurrencyUomId
        } else {
            parameters.currencyUomId = orderHeader.currencyUom
            parameters.amount = orderHeader.grandTotal
        }

        parameters.partyIdFrom = orderRoleFrom.partyId
        parameters.partyIdTo = orderRoleTo.partyId
        parameters.paymentMethodTypeId = 'COMPANY_ACCOUNT'
        parameters.statusId = 'PMNT_NOT_PAID'

        result = run service: 'createPayment', with: parameters
        parameters.paymentId = result.paymentId

        parameters.orderId = orderHeader.orderId
        parameters.maxAmount = orderHeader.grandTotal

        result = run service: 'createOrderPaymentPreference', with: parameters
        parameters.paymentPreferenceId = result.orderPaymentPreferenceId

        result = run service: 'updatePayment', with: parameters
        result.paymentId = parameters.paymentId
        logInfo('payment ' + parameters.paymentId + ' with the not-paid status automatically created from order: '
                + parameters.orderId + ' (can be disabled in accounting.properties)')

        return result
    }
}

Map createPaymentApplication() {
    if (!security.hasEntityPermission('ACCOUNTING', '_CREATE', parameters.userLogin)) {
        return error(label('AccountingUiLabels', 'AccountingPaymentAuthorizationFailed'))
    }
    // Create a Payment Application
    if (!parameters.invoiceId && !parameters.billingAccountId && !parameters.taxAuthGeoId && !parameters.toPaymentId) {
        return error(label('AccountingUiLabels', 'AccountingPaymentApplicationParameterMissing'))
    }
    GenericValue paymentAppl = makeValue('PaymentApplication', parameters)

    GenericValue payment = from('Payment').where('paymentId', parameters.paymentId).queryOne()
    if (!payment) {
        return error(label('AccountingUiLabels', 'AccountingPaymentApplicationParameterMissing'))
    }

    BigDecimal notAppliedPayment = PaymentWorker.getPaymentNotApplied(payment)

    if (parameters.invoiceId) {
        // get the invoice and do some further validation against it
        GenericValue invoice = from('Invoice').where('invoiceId', parameters.invoiceId).queryOne()
        // check the currencies if they are compatible
        if (invoice.currencyUomId != payment.currencyUomId && invoice.currencyUomId != payment.actualCurrencyUomId) {
            return error(label('AccountingUiLabels', 'AccountingCurrenciesOfInvoiceAndPaymentNotCompatible'))
        }
        if (invoice.currencyUomId != payment.currencyUomId && invoice.currencyUomId == payment.actualCurrencyUomId) {
            // if required get the payment amount in foreign currency (local we already have)
            notAppliedPayment = PaymentWorker.getPaymentNotApplied(payment, true)
        }
        // get the amount that has not been applied yet for the invoice (outstanding amount)
        BigDecimal notAppliedInvoice = InvoiceWorker.getInvoiceNotApplied(invoice)
        paymentAppl.amountApplied = notAppliedInvoice <= notAppliedPayment
                ? notAppliedInvoice : notAppliedPayment

        if (invoice.billingAccountId) {
            paymentAppl.billingAccountId = invoice.billingAccountId
        }
    }

    if (parameters.toPaymentId) {
        // get the to payment and check the parent types are compatible
        GenericValue toPayment = from('Payment').where('paymentId', parameters.toPaymentId).queryOne()
        //  when amount not provided use the the lowest value available
        if (!parameters.amountApplied) {
            notAppliedPayment = PaymentWorker.getPaymentNotApplied(payment)
            BigDecimal notAppliedToPayment = PaymentWorker.getPaymentNotApplied(toPayment)
            paymentAppl.amountApplied = notAppliedPayment < notAppliedToPayment
                    ? notAppliedPayment : notAppliedToPayment
        }
    }

    if (!paymentAppl.amountApplied &&
            (parameters.billingAccountId || parameters.taxAuthGeoId)) {
        paymentAppl.amountApplied = notAppliedPayment
    }
    paymentAppl.paymentApplicationId = delegator.getNextSeqId('PaymentApplication')
    paymentAppl.create()

    return success([amountApplied: paymentAppl.amountApplied,
                    paymentApplicationId: paymentAppl.paymentApplicationId,
                    paymentTypeId: payment.paymentTypeId])
}

Map setPaymentStatus() {
    GenericValue payment = from('Payment').where('paymentId', parameters.paymentId).queryOne()
    if (!payment) {
        return error("No payment found with ID ${parameters.paymentId}")
    }
    String oldStatusId = payment.statusId
    GenericValue statusItem = from('StatusItem').where('statusId', parameters.statusId).cache().queryOne()
    if (!statusItem) {
        return error("No status found with status ID ${parameters.statusId}")
    }

    if (oldStatusId != parameters.statusId) {
        GenericValue statusChange = from('StatusValidChange').where('statusId', oldStatusId, 'statusIdTo', parameters.statusId).cache().queryOne()
        if (! statusChange) {
            return error(label('CommonUiLabels', 'CommonErrorNoStatusValidChange', [lookedUpValue: payment, parameters: parameters]))
        }

        // payment method is mandatory when set to sent or received
        if (['PMNT_RECEIVED', 'PMNT_SENT'].contains(parameters.statusId) && !payment.paymentMethodId) {
            return error(label('AccountingUiLabels', 'AccountingMissingPaymentMethod', [statusItem: statusItem]))
        }

        // check if the payment fully applied when set to confirmed
        if (parameters.statusId == 'PMNT_CONFIRMED' &&
                PaymentWorker.getPaymentNotApplied(payment) != 0) {
            return error(label('AccountingUiLabels', 'AccountingPSNotConfirmedNotFullyApplied'))
        }
    }

    // if new status is cancelled delete existing payment applications
    if (parameters.statusId == 'PMNT_CANCELLED') {
        from('PaymentApplication')
                .where(paymentId: payment.paymentId)
                .queryList()
                .each {
                    run service: 'removePaymentApplication', with: [paymentApplicationId: it.paymentApplicationId]
                }

        // if new status is cancelled and the payment is associated to an OrderPaymentPreference, update the status of that record too
        GenericValue orderPayPref = payment.getRelatedOne('OrderPaymentPreference', false)
        if (orderPayPref) {
            run service: 'updateOrderPaymentPreference', with: [orderPaymentPreferenceId: orderPayPref.orderPaymentPreferenceId,
                                                                statusId: 'PAYMENT_CANCELLED']
        }
    }

    // everything ok, so now change the status field
    payment.statusId = parameters.statusId
    payment.store()
    return success(oldStatusId: oldStatusId)
}

Map createMatchingPaymentApplication() {
    String autoCreate = EntityUtilProperties.getPropertyValue('accounting', 'accounting.payment.application.autocreate', 'Y', delegator)
    if ('Y' != autoCreate) {
        logInfo('payment application not automatically created because config is not set to Y')
        return success()
    }

    Map createPaymentApplicationCtx = [:]
    if (parameters.invoiceId) {
        GenericValue invoice = from('Invoice').where('invoiceId', parameters.invoiceId).queryOne()
        if (invoice) {
            BigDecimal invoiceTotal = InvoiceWorker.getInvoiceTotal(invoice)

            Map isInvoiceInForeignCurrencyResp = run service: 'isInvoiceInForeignCurrency', with: [invoiceId: invoice.invoiceId]
            if (ServiceUtil.isError(isInvoiceInForeignCurrencyResp)) {
                return isInvoiceInForeignCurrencyResp
            }

            EntityConditionBuilder exprBldr = new EntityConditionBuilder()
            EntityCondition expr = exprBldr.AND {
                NOT_EQUAL(statusId: 'PMNT_CONFIRMED')
                EQUALS(partyIdFrom: invoice.partyId)
                EQUALS(partyIdTo: invoice.partyIdFrom)
            }
            if (isInvoiceInForeignCurrencyResp.isForeign) {
                expr = exprBldr.AND(expr) {
                    EQUALS(actualCurrencyAmount: invoiceTotal)
                    EQUALS(actualCurrencyUomId: invoice.currencyUomId)
                }
            } else {
                expr = exprBldr.AND(expr) {
                    EQUALS(amount: invoiceTotal)
                    EQUALS(currencyUomId: invoice.currencyUomId)
                }
            }

            GenericValue payment = from('Payment')
                    .where(expr)
                    .orderBy('effectiveDate')
                    .queryFirst()

            if (payment && from('PaymentApplication')
                    .where('paymentId', payment.paymentId)
                    .queryCount() == 0) {
                createPaymentApplicationCtx.paymentId = payment.paymentId
                createPaymentApplicationCtx.invoiceId = parameters.invoiceId
                createPaymentApplicationCtx.amountApplied = isInvoiceInForeignCurrencyResp.isForeign
                        ? payment.actualCurrencyAmount : payment.amount
            }
        }
    }

    if (parameters.paymentId) {
        GenericValue payment = from('Payment').where(paymentId: parameters.paymentId).queryOne()

        if (payment) {
            EntityCondition expr = new EntityConditionBuilder().AND {
                NOT_IN(statusId: ['INVOICE_READY', 'INVOICE_PAID', 'INVOICE_CANCELLED', 'INVOICE_WRITEOFF'])
                EQUALS(partyIdFrom: payment.partyIdTo)
                EQUALS(partyId: payment.partyIdFrom)
            }

            List invoices = from('Invoice')
                    .where(expr)
                    .orderBy('invoiceDate')
                    .queryList()
            String invoiceId
            BigDecimal amountApplied
            for (GenericValue invoice: invoices) {
                boolean isPurchaseInvoice = EntityTypeUtil.hasParentType(delegator, 'InvoiceType', 'invoiceTypeId', invoice.invoiceTypeId,
                        'parentTypeId', 'PURCHASE_INVOICE')
                boolean isSalesInvoice = EntityTypeUtil.hasParentType(delegator, 'InvoiceType', 'invoiceTypeId', invoice.invoiceTypeId,
                        'parentTypeId', 'SALES_INVOICE')

                if (isPurchaseInvoice || isSalesInvoice) {
                    BigDecimal invoiceTotal = InvoiceWorker.getInvoiceTotal(invoice)

                    Map isInvoiceInForeignCurrencyResp = run service: 'isInvoiceInForeignCurrency', with: [invoiceId: invoice.invoiceId]
                    if (ServiceUtil.isError(isInvoiceInForeignCurrencyResp)) {
                        return isInvoiceInForeignCurrencyResp
                    }

                    if (isInvoiceInForeignCurrencyResp.isForeign) {
                        if (invoiceTotal == payment.actualCurrencyAmount && invoice.currencyUomId == payment.actualCurrencyUomId) {
                            invoiceId = invoice.invoiceId
                            amountApplied = payment.actualCurrencyAmount
                        }
                    } else if (invoiceTotal == payment.amount && invoice.currencyUomId == payment.currencyUomId) {
                        invoiceId = invoice.invoiceId
                        amountApplied = payment.amount
                    }
                }
            }

            if (invoiceId) {
                if (from('PaymentApplication')
                        .where(invoiceId: invoiceId)
                        .queryCount() == 0) {
                    createPaymentApplicationCtx.paymentId = parameters.paymentId
                    createPaymentApplicationCtx.invoiceId = invoiceId
                    createPaymentApplicationCtx.amountApplied = amountApplied
                }
            }
        }
    }

    if (createPaymentApplicationCtx.paymentId &&
            createPaymentApplicationCtx.invoiceId) {
        Map createPaymentApplicationResp = run service: 'createPaymentApplication', with: createPaymentApplicationCtx
        if (ServiceUtil.isError(createPaymentApplicationResp)) {
            return createPaymentApplicationResp
        }

        logInfo("payment application automatically created between invoiceId: $createPaymentApplicationCtx.invoiceId}" +
                " and paymentId: ${createPaymentApplicationCtx.paymentId} for" +
                " the amount: ${createPaymentApplicationCtx.amountApplied} (can be disabled in accounting.properties)")
    }
    return success()
}

/**
 * Remove an existing payment application
 * @return Success response after remove, error response otherwise.
 */
Map removePaymentApplication() {
    GenericValue paymentApplication = from('PaymentApplication').where(parameters).queryOne()
    if (!paymentApplication) {
        return error(label('AccountingUiLabels', 'AccountingPaymentApplicationNotFound', parameters))
    }
    Map paymentApplicationFields = paymentApplication.getAllFields()

    String toMessage = ''
    // the labels read ${paymentApplication.x} and, for the amount, ${currencyUomId}, the currency of the application
    Map labelContext = [paymentApplication: paymentApplication, currencyUomId: '']
    // check payment
    if (paymentApplication.paymentId) {
        GenericValue payment = from('Payment').where(paymentId: paymentApplication.paymentId).queryOne()
        if (payment.statusId == 'PMNT_CONFIRMED') {
            return error(label('AccountingUiLabels', 'AccountingPaymentApplicationCannotRemovedWithConfirmedStatus'))
        }
        labelContext.currencyUomId = payment.currencyUomId
    }

    // check invoice
    if (paymentApplication.invoiceId) {
        // if the invoice is already PAID, then set it back to READY and clear out the paidDate
        GenericValue invoice = from('Invoice').where(invoiceId: paymentApplication.invoiceId).queryOne()
        if (invoice.statusId == 'INVOICE_PAID') {
            run service: 'setInvoiceStatus', with: [invoiceId: paymentApplication.invoiceId,
                                                    statusId: 'INVOICE_READY']
        }
        labelContext.currencyUomId = invoice.currencyUomId
        toMessage = label('AccountingUiLabels', 'AccountingPaymentApplToInvoice', labelContext)
    }

    // check invoice item
    if (paymentApplication.invoiceItemSeqId) {
        toMessage = label('AccountingUiLabels', 'AccountingApplicationToInvoiceItem', labelContext)
    }

    // check toPayment
    if (paymentApplication.toPaymentId) {
        GenericValue toPayment = from('Payment').where(paymentId: paymentApplication.toPaymentId).queryOne()
        if (toPayment.statusId == 'PMNT_CONFIRMED') {
            return error(label('AccountingUiLabels', 'AccountingPaymentApplicationCannotRemovedWithConfirmedStatus'))
        }
        toMessage = label('AccountingUiLabels', 'AccountingPaymentApplToPayment', labelContext)
    }

    // check billing account
    if (paymentApplication.billingAccountId) {
        GenericValue billingAccount = from('BillingAccount').where(billingAccountId: paymentApplication.billingAccountId).queryOne()
        labelContext.currencyUomId = billingAccount.accountCurrencyUomId
        toMessage = label('AccountingUiLabels', 'AccountingPaymentApplToBillingAccount', labelContext)
    }

    // check tax authority
    if (paymentApplication.taxAuthGeoId) {
        toMessage = label('AccountingUiLabels', 'AccountingPaymentApplToTaxAuth', labelContext)
    }

    // finally delete application
    paymentApplication.remove()
    return success(label('AccountingUiLabels', 'AccountingPaymentApplRemoved', labelContext) + ' ' + toMessage, paymentApplicationFields)
}
