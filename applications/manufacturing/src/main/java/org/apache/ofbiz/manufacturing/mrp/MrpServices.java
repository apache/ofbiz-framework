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

package org.apache.ofbiz.manufacturing.mrp;

import java.io.IOException;
import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedList;
import java.util.List;
import java.util.ListIterator;
import java.util.Locale;
import java.util.Map;

import org.apache.ofbiz.base.util.DateRange;
import org.apache.ofbiz.base.util.Debug;
import org.apache.ofbiz.base.util.UtilDateTime;
import org.apache.ofbiz.base.util.UtilGenerics;
import org.apache.ofbiz.base.util.UtilMisc;
import org.apache.ofbiz.base.util.UtilProperties;
import org.apache.ofbiz.base.util.UtilValidate;
import org.apache.ofbiz.entity.Delegator;
import org.apache.ofbiz.entity.GenericEntityException;
import org.apache.ofbiz.entity.GenericValue;
import org.apache.ofbiz.entity.condition.EntityCondition;
import org.apache.ofbiz.entity.condition.EntityOperator;
import org.apache.ofbiz.entity.serialize.SerializeException;
import org.apache.ofbiz.entity.serialize.XmlSerializer;
import org.apache.ofbiz.entity.util.EntityQuery;
import org.apache.ofbiz.entity.util.EntityUtil;
import org.apache.ofbiz.manufacturing.bom.BOMNode;
import org.apache.ofbiz.service.DispatchContext;
import org.apache.ofbiz.service.GenericServiceException;
import org.apache.ofbiz.service.LocalDispatcher;
import org.apache.ofbiz.service.ModelService;
import org.apache.ofbiz.service.ServiceUtil;

import com.ibm.icu.util.Calendar;

/**
 * Services for running MRP
 */
public class MrpServices {

    private static final String MODULE = MrpServices.class.getName();
    private static final String RESOURCE = "ManufacturingUiLabels";
    private static final String MAIN_SUPPLIER_PREF_ORDER_ID = "10_MAIN_SUPPL";

    private static boolean shouldApplyFacilityDaysToShip(String mrpEventTypeId) {
        return "SALES_ORDER_SHIP".equals(mrpEventTypeId);
    }

    private static boolean shouldApplySupplierLeadTime(String mrpEventTypeId, boolean isBuilt) {
        return !isBuilt && "SALES_ORDER_SHIP".equals(mrpEventTypeId);
    }

    /**
     * Implements the {@code initMrpEvents} service: deletes every {@code MrpEvent} record, and the facility's proposed
     * {@code PRODUCT_REQUIREMENT} and {@code INTERNAL_REQUIREMENT} requirements with their roles and statuses, then creates the
     * {@code MrpEvent} records of the run from the approved sales and purchase orders, approved requirements, open production
     * runs, sales forecasts and, as {@code REQUIRED_MRP} events, the facility's products without events that are under their
     * {@code ProductFacility} minimum stock.
     * @param ctx the dispatch context
     * @param context the service context: {@code mrpId}, {@code facilityId}, an optional {@code defaultYearsOffset} (the number of
     *     years after now used as the date of orders without one; now when missing) and {@code locale}
     * @return a success result, or an error result when a record cannot be read, removed or created
     */
    public static Map<String, Object> initMrpEvents(DispatchContext ctx, Map<String, ? extends Object> context) {
        Delegator delegator = ctx.getDelegator();
        LocalDispatcher dispatcher = ctx.getDispatcher();
        Timestamp now = UtilDateTime.nowTimestamp();
        Locale locale = (Locale) context.get("locale");
        String facilityId = (String) context.get("facilityId");
        Integer defaultYearsOffset = (Integer) context.get("defaultYearsOffset");
        String mrpId = (String) context.get("mrpId");

        //Erases the old table for the moment and initializes it with the new orders,
        //Does not modify the old one now.

        List<GenericValue> listResult = null;
        try {
            listResult = EntityQuery.use(delegator).from("MrpEvent").queryList();
        } catch (GenericEntityException e) {
            Debug.logError(e, "Error : findList(\"MrpEvent\", null, null, null, null, false)", MODULE);
            return ServiceUtil.returnError(UtilProperties.getMessage(RESOURCE, "ManufacturingMrpEventFindError", locale));
        }
        if (listResult != null) {
            try {
                delegator.removeAll(listResult);
            } catch (GenericEntityException e) {
                Debug.logError(e, "Error : removeAll(listResult), listResult =" + listResult, MODULE);
                return ServiceUtil.returnError(UtilProperties.getMessage(RESOURCE, "ManufacturingMrpEventRemoveError", locale));
            }
        }

        // Proposed requirements are deleted
        List<GenericValue> listResultRoles = new LinkedList<>();
        try {
            listResult = EntityQuery.use(delegator).from("Requirement")
                    .where("requirementTypeId", "PRODUCT_REQUIREMENT", "facilityId", facilityId,
                            "statusId", "REQ_PROPOSED")
                    .queryList();
        } catch (GenericEntityException e) {
            return ServiceUtil.returnError(UtilProperties.getMessage(RESOURCE, "ManufacturingMrpEventFindError", locale));
        }
        List<GenericValue> requirementStatus = new ArrayList<>();
        if (listResult != null) {
            try {
                for (GenericValue tmpRequirement : listResult) {
                    listResultRoles.addAll(tmpRequirement.getRelated("RequirementRole", null, null, false));
                    requirementStatus.addAll(tmpRequirement.getRelated("RequirementStatus", null, null, false));
                }
                delegator.removeAll(listResultRoles);
                delegator.removeAll(requirementStatus);
                delegator.removeAll(listResult);
            } catch (GenericEntityException e) {
                return ServiceUtil.returnError(UtilProperties.getMessage(RESOURCE, "ManufacturingMrpEventRemoveError", locale));
            }
        }
        try {
            listResult = EntityQuery.use(delegator).from("Requirement")
                    .where("requirementTypeId", "INTERNAL_REQUIREMENT", "facilityId", facilityId,
                            "statusId", "REQ_PROPOSED")
                    .queryList();
        } catch (GenericEntityException e) {
            return ServiceUtil.returnError(UtilProperties.getMessage(RESOURCE, "ManufacturingMrpEventFindError", locale));
        }
        if (listResult != null) {
            try {
                for (GenericValue tempRequirement : listResult) {
                    requirementStatus.addAll(tempRequirement.getRelated("RequirementStatus", null, null, false));
                }
                delegator.removeAll(requirementStatus);
                delegator.removeAll(listResult);
            } catch (GenericEntityException e) {
                return ServiceUtil.returnError(UtilProperties.getMessage(RESOURCE, "ManufacturingMrpEventRemoveError", locale));
            }
        }

        Map<String, Object> parameters = null;
        List<GenericValue> resultList = null;
        // ----------------------------------------
        // Loads all the approved sales order items and purchase order items
        // ----------------------------------------
        // This is the default required date for orders without dates specified:
        // by convention it is a date far in the future of 100 years.
        Timestamp notAssignedDate = null;
        if (UtilValidate.isEmpty(defaultYearsOffset)) {
            notAssignedDate = now;
        } else {
            Calendar calendar = UtilDateTime.toCalendar(now);
            calendar.add(Calendar.YEAR, defaultYearsOffset);
            notAssignedDate = new Timestamp(calendar.getTimeInMillis());
        }
        try {
            resultList = EntityQuery.use(delegator).from("OrderHeaderItemAndShipGroup")
                    .where("orderTypeId", "SALES_ORDER",
                            "oiStatusId", "ITEM_APPROVED",
                            "facilityId", facilityId)
                    .orderBy("orderId").queryList();
        } catch (GenericEntityException e) {
            return ServiceUtil.returnError(UtilProperties.getMessage(RESOURCE, "ManufacturingMrpEventFindError", locale));
        }
        for (GenericValue genericResult : resultList) {
            String productId = genericResult.getString("productId");
            BigDecimal reservedQuantity = genericResult.getBigDecimal("reservedQuantity");
            BigDecimal shipGroupQuantity = genericResult.getBigDecimal("quantity");
            BigDecimal cancelledQuantity = genericResult.getBigDecimal("cancelQuantity");
            BigDecimal eventQuantityTmp = BigDecimal.ZERO;

            if (UtilValidate.isNotEmpty(reservedQuantity)) {
                eventQuantityTmp = reservedQuantity.negate();
            } else {
                if (UtilValidate.isNotEmpty(cancelledQuantity)) {
                    shipGroupQuantity = shipGroupQuantity.subtract(cancelledQuantity);
                }
                eventQuantityTmp = shipGroupQuantity.negate();
            }

            if (eventQuantityTmp.compareTo(BigDecimal.ZERO) == 0) {
                continue;
            }
            // This is the order in which order dates are considered:
            //   OrderItemShipGroup.shipByDate
            //   OrderItemShipGroup.shipAfterDate
            //   OrderItem.shipBeforeDate
            //   OrderItem.shipAfterDate
            //   OrderItem.estimatedDeliveryDate
            Timestamp requiredByDate = genericResult.getTimestamp("shipByDate");
            if (UtilValidate.isEmpty(requiredByDate)) {
                requiredByDate = genericResult.getTimestamp("shipAfterDate");
                if (UtilValidate.isEmpty(requiredByDate)) {
                    requiredByDate = genericResult.getTimestamp("oiShipBeforeDate");
                    if (UtilValidate.isEmpty(requiredByDate)) {
                        requiredByDate = genericResult.getTimestamp("oiShipAfterDate");
                        if (UtilValidate.isEmpty(requiredByDate)) {
                            requiredByDate = genericResult.getTimestamp("oiEstimatedDeliveryDate");
                            if (requiredByDate == null) {
                                requiredByDate = notAssignedDate;
                            }
                        }
                    }
                }
            }
            parameters = UtilMisc.toMap("mrpId", mrpId, "productId", productId, "eventDate", requiredByDate, "mrpEventTypeId", "SALES_ORDER_SHIP");
            try {
                String salesOrderFacilityId = genericResult.getString("facilityId");
                InventoryEventPlannedServices.createOrUpdateMrpEvent(parameters, eventQuantityTmp, salesOrderFacilityId,
                        genericResult.getString("orderId") + "-" + genericResult.getString("orderItemSeqId"), false, delegator);
            } catch (GenericEntityException e) {
                return ServiceUtil.returnError(UtilProperties.getMessage(RESOURCE, "ManufacturingMrpEventProblemInitializing", UtilMisc.toMap(
                        "mrpEventTypeId", "SALES_ORDER_SHIP"), locale));
            }
        }
        // ----------------------------------------
        // Loads all the approved product requirements (po requirements)
        // ----------------------------------------
        try {
            resultList = EntityQuery.use(delegator).from("Requirement")
                    .where("requirementTypeId", "PRODUCT_REQUIREMENT",
                            "statusId", "REQ_APPROVED",
                            "facilityId", facilityId)
                    .queryList();
        } catch (GenericEntityException e) {
            return ServiceUtil.returnError(UtilProperties.getMessage(RESOURCE, "ManufacturingMrpEventFindError", locale));
        }
        for (GenericValue genericResult : resultList) {
            String productId = genericResult.getString("productId");
            BigDecimal eventQuantityTmp = genericResult.getBigDecimal("quantity");
            if (productId == null || eventQuantityTmp == null) {
                continue;
            }
            Timestamp estimatedShipDate = genericResult.getTimestamp("requiredByDate");
            if (estimatedShipDate == null) {
                estimatedShipDate = now;
            }

            parameters = UtilMisc.toMap("mrpId", mrpId, "productId", productId, "eventDate", estimatedShipDate, "mrpEventTypeId", "PROD_REQ_RECP");
            try {
                String requirementFacilityId = genericResult.getString("facilityId");
                InventoryEventPlannedServices.createOrUpdateMrpEvent(parameters, eventQuantityTmp, requirementFacilityId,
                        genericResult.getString("requirementId"), false, delegator);
            } catch (GenericEntityException e) {
                return ServiceUtil.returnError(UtilProperties.getMessage(RESOURCE, "ManufacturingMrpEventProblemInitializing", UtilMisc.toMap(
                        "mrpEventTypeId", "PROD_REQ_RECP"), locale));
            }
        }

        // ----------------------------------------
        // Loads all the approved purchase order items
        // ----------------------------------------
        String orderId = null;
        GenericValue orderDeliverySchedule = null;
        try {
            List<GenericValue> facilityContactMechs = EntityQuery.use(delegator).from("FacilityContactMech")
                    .where("facilityId", facilityId)
                    .filterByDate().queryList();
            List<String> facilityContactMechIds = EntityUtil.getFieldListFromEntityList(facilityContactMechs, "contactMechId", true);

            resultList = EntityQuery.use(delegator)
                    .select("orderId", "orderItemSeqId", "productId", "quantity", "cancelQuantity", "oiEstimatedDeliveryDate")
                    .from("OrderHeaderItemAndShipGroup")
                    .where(EntityCondition.makeCondition("orderTypeId", EntityOperator.EQUALS, "PURCHASE_ORDER"),
                            EntityCondition.makeCondition("oiStatusId", EntityOperator.EQUALS, "ITEM_APPROVED"),
                            EntityCondition.makeCondition("contactMechId", EntityOperator.IN, facilityContactMechIds))
                    .orderBy("orderDate")
                    .queryList();

        } catch (GenericEntityException e) {
            return ServiceUtil.returnError(UtilProperties.getMessage(RESOURCE, "ManufacturingMrpEventFindError", locale));
        }
        for (GenericValue genericResult : resultList) {
            try {
                String newOrderId = genericResult.getString("orderId");
                if (!newOrderId.equals(orderId)) {
                    orderDeliverySchedule = null;
                    orderId = newOrderId;
                    orderDeliverySchedule = EntityQuery.use(delegator).from("OrderDeliverySchedule").where("orderId", orderId, "orderItemSeqId",
                            "_NA_").queryOne();
                }
                String productId = genericResult.getString("productId");
                BigDecimal shipGroupQuantity = genericResult.getBigDecimal("quantity");
                BigDecimal cancelledQuantity = genericResult.getBigDecimal("cancelQuantity");
                if (UtilValidate.isEmpty(shipGroupQuantity)) {
                    shipGroupQuantity = BigDecimal.ZERO;
                }
                if (UtilValidate.isNotEmpty(cancelledQuantity)) {
                    shipGroupQuantity = shipGroupQuantity.subtract(cancelledQuantity);
                }

                try {
                    List<GenericValue> shipmentReceipts = EntityQuery.use(delegator).select("quantityAccepted", "quantityRejected").from(
                            "ShipmentReceipt").where("orderId", genericResult.getString("orderId"), "orderItemSeqId", genericResult.getString(
                                    "orderItemSeqId")).queryList();
                    for (GenericValue shipmentReceipt : shipmentReceipts) {
                        shipGroupQuantity = shipGroupQuantity.subtract(shipmentReceipt.getBigDecimal("quantityAccepted"));
                        shipGroupQuantity = shipGroupQuantity.subtract(shipmentReceipt.getBigDecimal("quantityRejected"));
                    }
                } catch (GenericEntityException e) {
                    Debug.logWarning(e, MODULE);
                }
                GenericValue orderItemDeliverySchedule = null;
                orderItemDeliverySchedule = EntityQuery.use(delegator).from("OrderDeliverySchedule").where("orderId", orderId, "orderItemSeqId",
                        genericResult.getString("orderItemSeqId")).queryOne();
                Timestamp estimatedShipDate = null;
                if (orderItemDeliverySchedule != null && orderItemDeliverySchedule.get("estimatedReadyDate") != null) {
                    estimatedShipDate = orderItemDeliverySchedule.getTimestamp("estimatedReadyDate");
                } else if (orderDeliverySchedule != null && orderDeliverySchedule.get("estimatedReadyDate") != null) {
                    estimatedShipDate = orderDeliverySchedule.getTimestamp("estimatedReadyDate");
                } else {
                    estimatedShipDate = genericResult.getTimestamp("oiEstimatedDeliveryDate");
                }
                if (estimatedShipDate == null) {
                    estimatedShipDate = now;
                }

                parameters = UtilMisc.toMap("mrpId", mrpId, "productId", productId, "eventDate", estimatedShipDate, "mrpEventTypeId",
                        "PUR_ORDER_RECP");
                String purchaseOrderFacilityId = UtilValidate.isNotEmpty(facilityId) ? facilityId : null;
                InventoryEventPlannedServices.createOrUpdateMrpEvent(parameters, shipGroupQuantity, purchaseOrderFacilityId,
                        genericResult.getString("orderId") + "-" + genericResult.getString("orderItemSeqId"), false, delegator);
            } catch (GenericEntityException e) {
                return ServiceUtil.returnError(UtilProperties.getMessage(RESOURCE, "ManufacturingMrpEventProblemInitializing", UtilMisc.toMap(
                        "mrpEventTypeId", "PUR_ORDER_RECP"), locale));
            }
        }

        // ----------------------------------------
        // PRODUCTION Run: components
        // ----------------------------------------
        try {
            resultList = EntityQuery.use(delegator).from("WorkEffortAndGoods")
                    .where("workEffortGoodStdTypeId", "PRUNT_PROD_NEEDED",
                            "statusId", "WEGS_CREATED",
                            "facilityId", facilityId)
                    .queryList();
            for (GenericValue genericResult : resultList) {
                if ("PRUN_CLOSED".equals(genericResult.getString("currentStatusId"))
                        || "PRUN_COMPLETED".equals(genericResult.getString("currentStatusId"))
                        || "PRUN_CANCELLED".equals(genericResult.getString("currentStatusId"))) {
                    continue;
                }
                String productId = genericResult.getString("productId");
                // get the inventory already consumed
                BigDecimal consumedInventoryTotal = BigDecimal.ZERO;
                List<GenericValue> consumedInventoryItems = EntityQuery.use(delegator).from("WorkEffortAndInventoryAssign")
                        .where("workEffortId", genericResult.get("workEffortId"), "productId", productId)
                        .queryList();
                for (GenericValue consumedInventoryItem : consumedInventoryItems) {
                    consumedInventoryTotal = consumedInventoryTotal.add(consumedInventoryItem.getBigDecimal("quantity"));
                }
                BigDecimal eventQuantityTmp = consumedInventoryTotal.subtract(genericResult.getBigDecimal("estimatedQuantity"));
                Timestamp estimatedShipDate = genericResult.getTimestamp("estimatedStartDate");
                if (estimatedShipDate == null) {
                    estimatedShipDate = now;
                }

                parameters = UtilMisc.toMap("mrpId", mrpId, "productId", productId, "eventDate", estimatedShipDate, "mrpEventTypeId",
                        "MANUF_ORDER_REQ");
                String eventName = (UtilValidate.isEmpty(genericResult.getString("workEffortParentId")) ? genericResult.getString("workEffortId")
                        : genericResult.getString("workEffortParentId") + "-" + genericResult.getString("workEffortId"));
                String productionFacilityId = genericResult.getString("facilityId");
                InventoryEventPlannedServices.createOrUpdateMrpEvent(parameters, eventQuantityTmp, productionFacilityId, eventName, false,
                        delegator);
            }
        } catch (GenericEntityException e) {
            return ServiceUtil.returnError(UtilProperties.getMessage(RESOURCE, "ManufacturingMrpEventProblemInitializing", UtilMisc.toMap(
                    "mrpEventTypeId", "MANUF_ORDER_REQ"), locale) + " " + e.getMessage());
        }

        // ----------------------------------------
        // PRODUCTION Run: product produced
        // ----------------------------------------
        try {
            resultList = EntityQuery.use(delegator).from("WorkEffortAndGoods")
                    .where("workEffortGoodStdTypeId", "PRUN_PROD_DELIV",
                            "statusId", "WEGS_CREATED",
                            "workEffortTypeId", "PROD_ORDER_HEADER",
                            "facilityId", facilityId)
                    .queryList();
            for (GenericValue genericResult : resultList) {
                if ("PRUN_CLOSED".equals(genericResult.getString("currentStatusId"))
                        || "PRUN_COMPLETED".equals(genericResult.getString("currentStatusId"))
                        || "PRUN_CANCELLED".equals(genericResult.getString("currentStatusId"))) {
                    continue;
                }
                BigDecimal qtyToProduce = genericResult.getBigDecimal("quantityToProduce");
                if (qtyToProduce == null) {
                    qtyToProduce = BigDecimal.ZERO;
                }
                BigDecimal qtyProduced = genericResult.getBigDecimal("quantityProduced");
                if (qtyProduced == null) {
                    qtyProduced = BigDecimal.ZERO;
                }
                if (qtyProduced.compareTo(qtyToProduce) >= 0) {
                    continue;
                }
                BigDecimal qtyDiff = qtyToProduce.subtract(qtyProduced);
                String productId = genericResult.getString("productId");
                BigDecimal eventQuantityTmp = qtyDiff;
                Timestamp estimatedShipDate = genericResult.getTimestamp("estimatedCompletionDate");
                if (estimatedShipDate == null) {
                    estimatedShipDate = now;
                }

                parameters = UtilMisc.toMap("mrpId", mrpId, "productId", productId, "eventDate", estimatedShipDate, "mrpEventTypeId",
                        "MANUF_ORDER_RECP");
                String productionFacilityId = genericResult.getString("facilityId");
                InventoryEventPlannedServices.createOrUpdateMrpEvent(parameters, eventQuantityTmp, productionFacilityId,
                        genericResult.getString("workEffortId"), false, delegator);
            }
        } catch (GenericEntityException e) {
            return ServiceUtil.returnError(UtilProperties.getMessage(RESOURCE, "ManufacturingMrpEventProblemInitializing", UtilMisc.toMap(
                    "mrpEventTypeId", "MANUF_ORDER_RECP"), locale) + " " + e.getMessage());
        }

        // ----------------------------------------
        // Products without upcoming events but that are already under minimum quantity in warehouse
        // ----------------------------------------
        try {
            resultList = EntityQuery.use(delegator).from("ProductFacility")
                    .where("facilityId", facilityId)
                    .queryList();
        } catch (GenericEntityException e) {
            Debug.logError(e, "Unable to retrieve ProductFacility records.", MODULE);
            return ServiceUtil.returnError(UtilProperties.getMessage(RESOURCE, "ManufacturingMrpCannotFindProductFacility", locale));
        }
        for (GenericValue genericResult : resultList) {
            String productId = genericResult.getString("productId");
            BigDecimal minimumStock = genericResult.getBigDecimal("minimumStock");
            if (minimumStock == null) {
                minimumStock = BigDecimal.ZERO;
            }
            try {
                long numOfEvents = EntityQuery.use(delegator).from("MrpEvent")
                        .where("mrpId", mrpId, "productId", productId)
                        .queryCount();
                if (numOfEvents > 0) {
                    continue;
                }
            } catch (GenericEntityException e) {
                Debug.logError(e, "Unable to count MrpEvent records.", MODULE);
                return ServiceUtil.returnError(UtilProperties.getMessage(RESOURCE, "ManufacturingMrpCannotCountRecords", locale));
            }
            BigDecimal qoh = findProductMrpQoh(mrpId, productId, facilityId, dispatcher, delegator);
            if (qoh.compareTo(minimumStock) >= 0) {
                continue;
            }
            parameters = UtilMisc.toMap("mrpId", mrpId, "productId", productId, "eventDate", now, "mrpEventTypeId", "REQUIRED_MRP");
            try {
                String productFacilityId = genericResult.getString("facilityId");
                InventoryEventPlannedServices.createOrUpdateMrpEvent(parameters, BigDecimal.ZERO, productFacilityId, null, false, delegator);
            } catch (GenericEntityException e) {
                return ServiceUtil.returnError(UtilProperties.getMessage(RESOURCE, "ManufacturingMrpEventProblemInitializing", UtilMisc.toMap(
                        "mrpEventTypeId", "REQUIRED_MRP"), locale));
            }
        }

        // ----------------------------------------
        // SALES FORECASTS
        // ----------------------------------------
        GenericValue facility = null;
        try {
            facility = EntityQuery.use(delegator).from("Facility").where("facilityId", facilityId).queryOne();
        } catch (GenericEntityException e) {
            return ServiceUtil.returnError(UtilProperties.getMessage(RESOURCE, "ManufacturingMrpEventFindError", locale));
        }
        String partyId = (String) facility.get("ownerPartyId");
        try {
            resultList = EntityQuery.use(delegator).from("SalesForecast")
                    .where("organizationPartyId", partyId)
                    .queryList();
        } catch (GenericEntityException e) {
            return ServiceUtil.returnError(UtilProperties.getMessage(RESOURCE, "ManufacturingMrpCannotFindSalesForecasts", locale));
        }
        for (GenericValue genericResult : resultList) {
            String customTimePeriodId = genericResult.getString("customTimePeriodId");
            GenericValue customTimePeriod = null;
            try {
                customTimePeriod = EntityQuery.use(delegator).from("CustomTimePeriod").where("customTimePeriodId", customTimePeriodId).queryOne();
            } catch (GenericEntityException e) {
                return ServiceUtil.returnError(UtilProperties.getMessage(RESOURCE, "ManufacturingMrpCannotFindCustomTimePeriod", locale));
            }
            if (customTimePeriod != null) {
                if (UtilValidate.isNotEmpty(customTimePeriod.getTimestamp("thruDate"))
                        && customTimePeriod.getTimestamp("thruDate").before(UtilDateTime.nowTimestamp())) {
                    continue;
                } else {
                    List<GenericValue> salesForecastDetails = null;
                    try {
                        salesForecastDetails = EntityQuery.use(delegator).from("SalesForecastDetail")
                                .where("salesForecastId", genericResult.get("salesForecastId"))
                                .queryList();
                    } catch (GenericEntityException e) {
                        return ServiceUtil.returnError(UtilProperties.getMessage(RESOURCE, "ManufacturingMrpCannotFindSalesForecastDetails", locale));
                    }
                    for (GenericValue sfd : salesForecastDetails) {
                        String productId = sfd.getString("productId");
                        BigDecimal eventQuantityTmp = sfd.getBigDecimal("quantity");
                        if (productId == null || eventQuantityTmp == null) {
                            continue;
                        }
                        eventQuantityTmp = eventQuantityTmp.negate();
                        parameters = UtilMisc.toMap("mrpId", mrpId, "productId", productId, "eventDate", customTimePeriod.getTimestamp("fromDate"),
                                "mrpEventTypeId", "SALES_FORECAST");
                        try {
                            InventoryEventPlannedServices.createOrUpdateMrpEvent(parameters, eventQuantityTmp, null, sfd.getString(
                                    "salesForecastDetailId"), false, delegator);
                        } catch (GenericEntityException e) {
                            return ServiceUtil.returnError(UtilProperties.getMessage(RESOURCE, "ManufacturingMrpEventProblemInitializing",
                                    UtilMisc.toMap("mrpEventTypeId", "SALES_FORECAST"), locale));
                        }
                    }
                }
            }
        }
        Map<String, Object> result = new HashMap<>();
        result.put(ModelService.RESPONSE_MESSAGE, ModelService.RESPOND_SUCCESS);
        Debug.logInfo("return from initMrpEvent", MODULE);
        return result;
    }

    /**
     * Find the quantity on hand of products for MRP.
     * <ul>
     * <li>PreConditions : none</li>
     * <li>Result : We get the quantity of product available in the stocks.</li>
     * </ul>
     * @param mrpId the id of the MRP run, used to log an error event when the inventory cannot be counted
     * @param product the product for which the Quantity Available is required
     * @param facilityId the facility whose inventory is counted; when null, the inventory of every facility is counted
     * @param dispatcher the dispatcher used to run the inventory service
     * @param delegator the delegator used to write the error event
     * @return the sum of all the totalAvailableToPromise of the inventoryItem related to the product, if the related facility is Mrp available
     * (not yet implemented!!)
     */
    public static BigDecimal findProductMrpQoh(String mrpId, GenericValue product, String facilityId, LocalDispatcher dispatcher,
                                               Delegator delegator) {
        return findProductMrpQoh(mrpId, product.getString("productId"), facilityId, dispatcher, delegator);
    }

    /**
     * Returns the quantity on hand of a product, read with the {@code getInventoryAvailableByFacility} service, or with the
     * {@code getProductInventoryAvailable} service when no facility is given.
     * @param mrpId the id of the MRP run, used to log an error event when the inventory service cannot be run
     * @param productId the id of the product
     * @param facilityId the facility whose inventory is counted; when null, the inventory of every facility is counted
     * @param dispatcher the dispatcher used to run the inventory service
     * @param delegator the delegator used to write the error event
     * @return the {@code quantityOnHandTotal} returned by the service, null when the service returns an error, or 0 when the
     *     service cannot be run
     */
    public static BigDecimal findProductMrpQoh(String mrpId, String productId, String facilityId, LocalDispatcher dispatcher, Delegator delegator) {
        Map<String, Object> resultMap = null;
        try {
            if (facilityId == null) {
                resultMap = dispatcher.runSync("getProductInventoryAvailable", UtilMisc.toMap("productId", productId));
            } else {
                resultMap = dispatcher.runSync("getInventoryAvailableByFacility", UtilMisc.toMap("productId", productId, "facilityId", facilityId));
            }
            if (ServiceUtil.isError(resultMap)) {
                String errorMessage = ServiceUtil.getErrorMessage(resultMap);
                Debug.logError(errorMessage, MODULE);
            }
        } catch (GenericServiceException e) {
            Debug.logError(e, "Error calling getProductInventoryAvailableByFacility service", MODULE);
            logMrpError(mrpId, productId, facilityId, "Unable to count inventory", delegator);
            return BigDecimal.ZERO;
        }
        return ((BigDecimal) resultMap.get("quantityOnHandTotal"));
    }

    private static int getSupplierProductLeadTimeDays(Delegator delegator, String productId, Timestamp effectiveDate)
            throws GenericEntityException {
        EntityQuery supplierProductQuery = EntityQuery.use(delegator)
                .from("SupplierProduct")
                .where("productId", productId)
                .orderBy("availableFromDate", "supplierPrefOrderId", "partyId");
        if (effectiveDate != null) {
            supplierProductQuery.filterByDate(effectiveDate, "availableFromDate", "availableThruDate");
        } else {
            supplierProductQuery.filterByDate();
        }

        List<GenericValue> supplierProducts = supplierProductQuery.queryList();
        if (UtilValidate.isEmpty(supplierProducts)) {
            return 0;
        }
        GenericValue fallbackSupplierProduct = null;
        for (GenericValue supplierProduct : supplierProducts) {
            BigDecimal standardLeadTimeDays = supplierProduct.getBigDecimal("standardLeadTimeDays");
            if (UtilValidate.isEmpty(standardLeadTimeDays)) {
                continue;
            }
            if (MAIN_SUPPLIER_PREF_ORDER_ID.equals(supplierProduct.getString("supplierPrefOrderId"))) {
                return standardLeadTimeDays.intValue();
            }
            if (fallbackSupplierProduct == null) {
                fallbackSupplierProduct = supplierProduct;
            }
        }

        return fallbackSupplierProduct != null
                ? fallbackSupplierProduct.getBigDecimal("standardLeadTimeDays").intValue()
                : 0;
    }

    /**
     * Records an error of an MRP run as an {@code ERROR} {@code MrpEvent} dated now, without facility.
     * @param mrpId the id of the MRP run
     * @param productId the id of the product the error is about; nothing is recorded when empty
     * @param errorMessage the message, stored as the event name; nothing is recorded when empty
     * @param delegator the delegator used to write the event
     */
    public static void logMrpError(String mrpId, String productId, String errorMessage, Delegator delegator) {
        logMrpError(mrpId, productId, null, UtilDateTime.nowTimestamp(), errorMessage, delegator);
    }

    /**
     * Records an error of an MRP run as an {@code ERROR} {@code MrpEvent} dated now.
     * @param mrpId the id of the MRP run
     * @param productId the id of the product the error is about; nothing is recorded when empty
     * @param facilityId the facility of the event; may be null
     * @param errorMessage the message, stored as the event name; nothing is recorded when empty
     * @param delegator the delegator used to write the event
     */
    public static void logMrpError(String mrpId, String productId, String facilityId, String errorMessage, Delegator delegator) {
        logMrpError(mrpId, productId, facilityId, UtilDateTime.nowTimestamp(), errorMessage, delegator);
    }

    /**
     * Records an error of an MRP run as an {@code ERROR} {@code MrpEvent} without facility.
     * @param mrpId the id of the MRP run
     * @param productId the id of the product the error is about; nothing is recorded when empty
     * @param eventDate the date of the event, part of its primary key
     * @param errorMessage the message, stored as the event name; nothing is recorded when empty
     * @param delegator the delegator used to write the event
     */
    public static void logMrpError(String mrpId, String productId, Timestamp eventDate, String errorMessage, Delegator delegator) {
        logMrpError(mrpId, productId, null, eventDate, errorMessage, delegator);
    }

    /**
     * Records an error of an MRP run as an {@code ERROR} {@code MrpEvent}, replacing any error event of the product at the same
     * date. A failure writing the event is logged, not thrown.
     * @param mrpId the id of the MRP run
     * @param productId the id of the product the error is about; nothing is recorded when empty
     * @param facilityId the facility of the event; may be null
     * @param eventDate the date of the event, part of its primary key
     * @param errorMessage the message, stored as the event name; nothing is recorded when empty
     * @param delegator the delegator used to write the event
     */
    public static void logMrpError(String mrpId, String productId, String facilityId, Timestamp eventDate, String errorMessage,
            Delegator delegator) {
        try {
            if (UtilValidate.isNotEmpty(productId) && UtilValidate.isNotEmpty(errorMessage)) {
                GenericValue inventoryEventError = delegator.makeValue("MrpEvent", UtilMisc.toMap("productId", productId,
                        "mrpId", mrpId,
                        "eventDate", eventDate,
                        "mrpEventTypeId", "ERROR",
                        "facilityId", facilityId,
                        "eventName", errorMessage));
                delegator.createOrStore(inventoryEventError);
            }
        } catch (GenericEntityException e) {
            Debug.logError(e, "Error calling logMrpError for productId [" + productId + "] and errorMessage [" + errorMessage + "]", MODULE);
        }
    }

    /**
     * Returns whether a proposed supply order should be classified as late for the current MRP run.
     * An order raised by a {@code REQUIRED_MRP} event (stock under its minimum) is never late.
     * @param requirementStartDate the date the proposed order has to start to cover the requirement; must not be null
     * @param runStartedAt the start time of the MRP run
     * @param sourceEvent the {@code MrpEvent} that raised the requirement; may be null
     * @return true if the order would have to start before the run started
     */
    public static boolean isProposedOrderLate(Timestamp requirementStartDate, Timestamp runStartedAt, GenericValue sourceEvent) {
        if (sourceEvent != null && "REQUIRED_MRP".equals(sourceEvent.getString("mrpEventTypeId"))) {
            return false;
        }
        return requirementStartDate.compareTo(runStartedAt) < 0;
    }

    /**
     * Process the bill of material (bom) of the product  to insert components in the MrpEvent table.
     * Before inserting in the entity, test if there is the record already existing to add quantity rather to create a new one.
     * @param mrpId                the mrp id
     * @param product              GenericValue oject of the product
     * @param eventQuantity        the product quantity needed
     * @param startDate            the startDate of the productionRun which will used to produce the product
     * @param routingTaskStartDate Map with all the routingTask as keys and startDate of each of them
     * @param listComponent        a List with all the components
     * @param facilityId           the facility of the created events; may be null
     */

    public static void processBomComponent(String mrpId, GenericValue product, BigDecimal eventQuantity, Timestamp startDate,
                                           Map<String, Object> routingTaskStartDate, List<BOMNode> listComponent, String facilityId) {
        // TODO : change the return type to boolean to be able to test if all is ok or if it have had a exception
        Delegator delegator = product.getDelegator();

        if (UtilValidate.isNotEmpty(listComponent)) {
            for (BOMNode node : listComponent) {
                GenericValue productComponent = node.getProductAssoc();
                // read the startDate for the component
                String routingTask = node.getProductAssoc().getString("routingWorkEffortId");
                Timestamp eventDate = (routingTask == null || !routingTaskStartDate.containsKey(routingTask)) ? startDate
                        : (Timestamp) routingTaskStartDate.get(routingTask);
                // if the components is valid at the event Date create the Mrp requirement in the M entity
                if (EntityUtil.isValueActive(productComponent, eventDate)) {
                    Map<String, Object> parameters = UtilMisc.<String, Object>toMap("productId", node.getProduct().getString("productId"));
                    parameters.put("mrpId", mrpId);
                    parameters.put("eventDate", eventDate);
                    parameters.put("mrpEventTypeId", "MRP_REQUIREMENT");
                    BigDecimal componentEventQuantity = node.getQuantity();
                    try {
                        InventoryEventPlannedServices.createOrUpdateMrpEvent(parameters, componentEventQuantity.negate(), facilityId, product.get(
                                "productId") + ": " + eventDate, false, delegator);
                    } catch (GenericEntityException e) {
                        Debug.logError("Error : findOne(\"MrpEvent\", parameters) =" + parameters + "--" + e.getMessage(), MODULE);
                        logMrpError(mrpId, node.getProduct().getString("productId"), facilityId,
                                "Unable to create event (processBomComponent)", delegator);
                    }
                }
            }
        }
    }

    private static String getMrpRunLogIdFromContext(Delegator delegator, Map<String, ? extends Object> context) {
        String mrpRunLogId = (String) context.get("mrpRunLogId");
        if (UtilValidate.isNotEmpty(mrpRunLogId)) {
            return mrpRunLogId;
        }
        mrpRunLogId = (String) context.get("jobTrackerId");
        return UtilValidate.isNotEmpty(mrpRunLogId) ? mrpRunLogId : delegator.getNextSeqId("MrpRunLog");
    }

    /**
     * Create queue-time run log and tracker metadata before queueing MRP through executeMrp.
     * Implements the {@code createMrpRunLogAndTrackerBeforeQueueingMrp} service, which runs in a new transaction. The
     * {@code RuntimeData} and {@code JobTracker} records are created only when {@code jobTrackerId} equals the run log id and
     * no such tracker exists yet.
     * @param ctx the dispatch context
     * @param context the service context: optional {@code mrpRunLogId} (else {@code jobTrackerId}, else a new sequence id),
     *     {@code jobTrackerId}, {@code mrpName} (else the {@code ManufacturingMrpRunDefaultName} label), {@code facilityId},
     *     {@code facilityGroupId}, {@code defaultYearsOffset}, {@code runStatusId} ({@code SERVICE_PENDING} by default),
     *     {@code startedAt} (now by default), {@code userLogin} and {@code locale}
     * @return a success result with the {@code mrpRunLogId}, or an error result when a record cannot be created
     */
    public static Map<String, Object> createMrpRunLogAndTrackerBeforeQueueingMrp(DispatchContext ctx, Map<String, ? extends Object> context) {
        Delegator delegator = ctx.getDelegator();
        LocalDispatcher dispatcher = ctx.getDispatcher();
        GenericValue userLogin = (GenericValue) context.get("userLogin");
        Locale locale = (Locale) context.get("locale");
        Timestamp startedAt = (Timestamp) context.get("startedAt");
        if (startedAt == null) {
            startedAt = UtilDateTime.nowTimestamp();
        }
        String mrpRunLogId = getMrpRunLogIdFromContext(delegator, context);
        Map<String, Object> createMrpRunLogContext = new HashMap<>();
        createMrpRunLogContext.put("mrpRunLogId", mrpRunLogId);
        createMrpRunLogContext.put("mrpName", UtilValidate.isNotEmpty((String) context.get("mrpName")) ? context.get("mrpName")
                : UtilProperties.getMessage(RESOURCE, "ManufacturingMrpRunDefaultName", locale));
        if (UtilValidate.isNotEmpty((String) context.get("facilityId"))) {
            createMrpRunLogContext.put("facilityId", context.get("facilityId"));
        }
        if (UtilValidate.isNotEmpty((String) context.get("facilityGroupId"))) {
            createMrpRunLogContext.put("facilityGroupId", context.get("facilityGroupId"));
        }
        if (context.get("defaultYearsOffset") != null) {
            createMrpRunLogContext.put("defaultYearsOffset", context.get("defaultYearsOffset"));
        }
        if (userLogin != null && UtilValidate.isNotEmpty(userLogin.getString("userLoginId"))) {
            createMrpRunLogContext.put("runByUserLoginId", userLogin.getString("userLoginId"));
        }
        createMrpRunLogContext.put("runStatusId",
                UtilValidate.isNotEmpty((String) context.get("runStatusId")) ? context.get("runStatusId") : "SERVICE_PENDING");
        createMrpRunLogContext.put("startedAt", startedAt);
        createMrpRunLogContext.put("userLogin", userLogin);
        try {
            createMrpRunLogContext = ctx.makeValidContext("createMrpRunLog", ModelService.IN_PARAM, createMrpRunLogContext);
            Map<String, Object> response = dispatcher.runSync("createMrpRunLog", createMrpRunLogContext);
            if (ServiceUtil.isError(response)) {
                return ServiceUtil.returnError(ServiceUtil.getErrorMessage(response));
            }
            String jobTrackerId = (String) context.get("jobTrackerId");
            if (mrpRunLogId.equals(jobTrackerId)) {
                GenericValue existingJobTracker = EntityQuery.use(delegator).from("JobTracker").where("jobTrackerId", mrpRunLogId).queryOne();
                if (existingJobTracker == null) {
                    Map<String, Object> trackedParameters = new HashMap<>(context);
                    trackedParameters.remove("timeZone");
                    String runtimeDataId = delegator.getNextSeqId("RuntimeData");
                    delegator.create("RuntimeData", UtilMisc.toMap("runtimeDataId", runtimeDataId,
                            "runtimeInfo", XmlSerializer.serialize(trackedParameters)));

                    String userLoginId = userLogin != null ? userLogin.getString("userLoginId") : null;
                    Map<String, Object> createJobTrackerContext = new HashMap<>();
                    createJobTrackerContext.put("jobTrackerId", mrpRunLogId);
                    createJobTrackerContext.put("serviceName", "executeMrp");
                    createJobTrackerContext.put("runtimeDataId", runtimeDataId);
                    createJobTrackerContext.put("statusId", "JOB_T_SCHEDULED");
                    createJobTrackerContext.put("jobsTotalQty", 1L);
                    createJobTrackerContext.put("persistResult", "Y");
                    if (UtilValidate.isNotEmpty(userLoginId)) {
                        createJobTrackerContext.put("runAsUser", userLoginId);
                    }
                    createJobTrackerContext.put("startDate", startedAt);
                    createJobTrackerContext.put("createdDate", startedAt);
                    if (UtilValidate.isNotEmpty(userLoginId)) {
                        createJobTrackerContext.put("createdByUserLogin", userLoginId);
                    }
                    createJobTrackerContext.put("lastModifiedDate", startedAt);
                    if (UtilValidate.isNotEmpty(userLoginId)) {
                        createJobTrackerContext.put("lastModifiedByUserLogin", userLoginId);
                    }
                    createJobTrackerContext.put("userLogin", userLogin);
                    createJobTrackerContext = ctx.makeValidContext("createJobTracker", ModelService.IN_PARAM, createJobTrackerContext);
                    response = dispatcher.runSync("createJobTracker", createJobTrackerContext);
                    if (ServiceUtil.isError(response)) {
                        return ServiceUtil.returnError(ServiceUtil.getErrorMessage(response));
                    }
                }
            }
        } catch (GenericEntityException | GenericServiceException e) {
            Debug.logError(e, "Unable to create or refresh MrpRunLog [" + mrpRunLogId + "]", MODULE);
            return ServiceUtil.returnError(e.getMessage());
        } catch (SerializeException | IOException e) {
            Debug.logError(e, "Unable to prepare JobTracker for MrpRunLog [" + mrpRunLogId + "]", MODULE);
            return ServiceUtil.returnError(e.getMessage());
        }
        Map<String, Object> result = ServiceUtil.returnSuccess();
        result.put("mrpRunLogId", mrpRunLogId);
        return result;
    }

    /**
     * Launch executeMrp through generic MRP infrastructure so API and direct callers share durable run tracking.
     *
     * MrpRunLog is the execution history record for the MRP run. It stays available even if later MRP events
     * are re-created or deleted, and it keeps the JobSandbox jobId that shows which persisted async job did
     * the work. This method starts the lifecycle and executeMrp completes it:
     * 1. Create MrpRunLog as SERVICE_PENDING, plus RuntimeData and JobTracker for the queued executeMrp job.
     * 2. Queue executeMrp as persisted async work.
     * 3. When executeMrp starts, startMrpRunLog marks MrpRunLog as SERVICE_RUNNING.
     * 4. When executeMrp ends, finishMrpRunLog marks MrpRunLog as SERVICE_FINISHED or SERVICE_FAILED.
     * 5. If queueing fails and executeMrp never runs, mark MrpRunLog as SERVICE_FAILED.
     * 6. If queueing succeeds, attach JobSandbox.jobId to MrpRunLog so the run history identifies the job.
     * @param ctx the dispatch context
     * @param context the service context: {@code facilityId} or {@code facilityGroupId} (one is required), optional
     *     {@code mrpName} and {@code defaultYearsOffset}, the other {@code executeMrp} inputs, {@code userLogin} and {@code locale}
     * @return a success result with the queued run's state read back from {@code MrpRunLog}: {@code runId} and {@code mrpRunLogId}
     *     (the same id), {@code jobId}, {@code statusId}, {@code runTime} (an ISO-8601 duration) and {@code durationMillis}
     *     (in milliseconds) among others; or an error result when no facility is given or the run cannot be logged or queued
     */
    public static Map<String, Object> launchMrpRun(DispatchContext ctx, Map<String, ? extends Object> context) {
        Delegator delegator = ctx.getDelegator();
        LocalDispatcher dispatcher = ctx.getDispatcher();
        GenericValue userLogin = (GenericValue) context.get("userLogin");
        Locale locale = (Locale) context.get("locale");
        String facilityId = (String) context.get("facilityId");
        String facilityGroupId = (String) context.get("facilityGroupId");
        if (UtilValidate.isEmpty(facilityId) && UtilValidate.isEmpty(facilityGroupId)) {
            return ServiceUtil.returnError(UtilProperties.getMessage(RESOURCE, "ManufacturingMrpFacilityNotAvailable", locale));
        }
        Timestamp queuedAfter = UtilDateTime.nowTimestamp();
        String mrpRunLogId = delegator.getNextSeqId("MrpRunLog");
        Map<String, Object> executeMrpContext = new HashMap<>(context);
        executeMrpContext.put("mrpRunLogId", mrpRunLogId);
        executeMrpContext.put("jobTrackerId", mrpRunLogId);
        executeMrpContext.put("userLogin", userLogin);

        try {
            executeMrpContext = ctx.makeValidContext("executeMrp", ModelService.IN_PARAM, executeMrpContext);
            // Step 1: create durable pending run metadata before persisted async queueing can reference it.
            /*
             * createMrpRunLogAndTrackerBeforeQueueingMrp creates the durable MrpRunLog row and, when jobTrackerId matches,
             * prepares RuntimeData and JobTracker for the upcoming executeMrp job. It requires a new transaction
             * because the next step calls dispatcher.runAsync("executeMrp", executeMrpContext, true): persisted async
             * execution creates a JobSandbox row and may start executeMrp before launchMrpRun commits.
             * Without createMrpRunLogAndTrackerBeforeQueueingMrp's new-transaction boundary, executeMrp can race
             * ahead of the metadata rows it needs for durable run tracking.
             */
            Map<String, Object> createMrpRunLogAndTrackerBeforeQueueingMrpContext =
                    ctx.makeValidContext("createMrpRunLogAndTrackerBeforeQueueingMrp", ModelService.IN_PARAM, executeMrpContext);
            Map<String, Object> createMrpRunLogAndTrackerResponse = dispatcher.runSync("createMrpRunLogAndTrackerBeforeQueueingMrp",
                    createMrpRunLogAndTrackerBeforeQueueingMrpContext, 60, true);
            if (ServiceUtil.isError(createMrpRunLogAndTrackerResponse)) {
                return ServiceUtil.returnError(UtilProperties.getMessage(RESOURCE, "ManufacturingMrpRunLogAndTrackerCreateError",
                        UtilMisc.toMap("errorString", ServiceUtil.getErrorMessage(createMrpRunLogAndTrackerResponse)), locale));
            }
        } catch (GenericServiceException e) {
            Debug.logError(e, "Unable to create MrpRunLog and tracker before queueing executeMrp", MODULE);
            return ServiceUtil.returnError(UtilProperties.getMessage(RESOURCE, "ManufacturingMrpRunLogAndTrackerCreateError",
                    UtilMisc.toMap("errorString", e.getMessage()), locale));
        }

        try {
            // Step 2: queue executeMrp as a persisted async job so the long-running MRP work can be tracked.
            dispatcher.runAsync("executeMrp", executeMrpContext, true);
            // Steps 3 and 4 happen inside executeMrp when the queued job starts and finishes.
        } catch (GenericServiceException e) {
            Timestamp failedAt = UtilDateTime.nowTimestamp();
            Map<String, Object> updateMrpRunLogContext = UtilMisc.toMap("mrpRunLogId", mrpRunLogId, "runStatusId", "SERVICE_FAILED",
                    "finishedAt", failedAt, "failureReason", "QUEUE_ERROR", "failureMessage", e.getMessage(), "userLogin", userLogin);
            try {
                GenericValue runLog = EntityQuery.use(delegator).from("MrpRunLog").where("mrpRunLogId", mrpRunLogId).queryOne();
                if (runLog != null && runLog.getTimestamp("startedAt") != null) {
                    updateMrpRunLogContext.put("durationMillis", new DateRange(runLog.getTimestamp("startedAt"), failedAt).durationInMillis());
                }
                // Step 5: record SERVICE_FAILED when executeMrp never starts because async queueing failed.
                /*
                 * updateMrpRunLog uses a new transaction to mark the queued MrpRunLog as failed because
                 * dispatcher.runAsync("executeMrp", ...) failed and executeMrp will not run at all. Because
                 * finishMrpRunLog only runs inside executeMrp, this update records the queue failure before
                 * launchMrpRun returns an error.
                 */
                updateMrpRunLogContext = ctx.makeValidContext("updateMrpRunLog", ModelService.IN_PARAM, updateMrpRunLogContext);
                Map<String, Object> updateMrpRunLogResponse = dispatcher.runSync("updateMrpRunLog", updateMrpRunLogContext, 60, true);
                if (ServiceUtil.isError(updateMrpRunLogResponse)) {
                    Debug.logWarning("Unable to mark queued MrpRunLog [" + mrpRunLogId + "] failed: "
                            + ServiceUtil.getErrorMessage(updateMrpRunLogResponse), MODULE);
                }
            } catch (GenericEntityException | GenericServiceException updateMrpRunLogException) {
                Debug.logWarning(updateMrpRunLogException,
                        "Unable to call updateMrpRunLog to mark queued run failed for [" + mrpRunLogId + "]", MODULE);
            }
            return ServiceUtil.returnError(UtilProperties.getMessage(RESOURCE, "ManufacturingMrpJobQueueError",
                    UtilMisc.toMap("errorString", e.getMessage()), locale));
        }

        // Step 6: find the persisted async executeMrp JobSandbox row so MrpRunLog records which job did the work.
        GenericValue queuedJob = findLaunchedMrpJob(delegator, queuedAfter, mrpRunLogId, userLogin);
        if (queuedJob != null && UtilValidate.isNotEmpty(queuedJob.getString("jobId"))) {
            Map<String, Object> updateMrpRunLogContext = UtilMisc.toMap("mrpRunLogId", mrpRunLogId, "jobId", queuedJob.getString("jobId"),
                    "userLogin", userLogin);
            try {
                /*
                 * updateMrpRunLog uses a new transaction so the JobSandbox link is retained even if
                 * launchMrpRun later fails while reading status or shaping the response.
                 */
                updateMrpRunLogContext = ctx.makeValidContext("updateMrpRunLog", ModelService.IN_PARAM, updateMrpRunLogContext);
                Map<String, Object> updateMrpRunLogResponse = dispatcher.runSync("updateMrpRunLog", updateMrpRunLogContext, 60, true);
                if (ServiceUtil.isError(updateMrpRunLogResponse)) {
                    Debug.logWarning("Unable to attach JobSandbox [" + queuedJob.getString("jobId") + "] to MrpRunLog [" + mrpRunLogId + "]: "
                            + ServiceUtil.getErrorMessage(updateMrpRunLogResponse), MODULE);
                }
            } catch (GenericServiceException updateMrpRunLogException) {
                Debug.logWarning(updateMrpRunLogException, "Unable to call updateMrpRunLog to attach job for [" + mrpRunLogId + "]", MODULE);
            }
        }
        // Return the durable run state that was just queued. Steps 3 and 4 happen later inside executeMrp.
        Map<String, Object> result = ServiceUtil.returnSuccess();
        GenericValue runLog = null;
        try {
            runLog = EntityQuery.use(delegator).from("MrpRunLog").where("mrpRunLogId", mrpRunLogId).queryOne();
        } catch (GenericEntityException e) {
            Debug.logWarning(e, "Unable to read MrpRunLog [" + mrpRunLogId + "] after queueing executeMrp", MODULE);
        }
        GenericValue status = null;
        try {
            if (runLog != null && UtilValidate.isNotEmpty(runLog.getString("runStatusId"))) {
                status = EntityQuery.use(delegator).from("StatusItem").where("statusId", runLog.getString("runStatusId")).cache(true).queryOne();
            }
        } catch (GenericEntityException e) {
            Debug.logWarning(e, "Unable to read status for MrpRunLog [" + mrpRunLogId + "]", MODULE);
        }
        Map<String, Object> resultFields = new HashMap<>();
        resultFields.put("runId", mrpRunLogId);
        resultFields.put("mrpRunLogId", mrpRunLogId);
        resultFields.put("jobId", runLog != null ? runLog.getString("jobId") : null);
        resultFields.put("mrpId", runLog != null ? runLog.getString("mrpId") : null);
        resultFields.put("mrpName", runLog != null ? runLog.getString("mrpName") : context.get("mrpName"));
        resultFields.put("facilityGroupId", runLog != null ? runLog.getString("facilityGroupId") : context.get("facilityGroupId"));
        resultFields.put("facilityId", runLog != null ? runLog.getString("facilityId") : context.get("facilityId"));
        resultFields.put("defaultYearsOffset", runLog != null && runLog.getLong("defaultYearsOffset") != null
                ? runLog.getLong("defaultYearsOffset").intValue() : context.get("defaultYearsOffset"));
        resultFields.put("statusId", runLog != null ? runLog.getString("runStatusId") : "SERVICE_PENDING");
        resultFields.put("statusDescription", status != null ? status.getString("description") : null);
        resultFields.put("failureReason", runLog != null ? runLog.getString("failureReason") : null);
        resultFields.put("failureMessage", runLog != null ? runLog.getString("failureMessage") : null);
        Timestamp startedAt = runLog != null ? runLog.getTimestamp("startedAt") : null;
        Timestamp finishedAt = runLog != null ? runLog.getTimestamp("finishedAt") : null;
        Long durationMillis = runLog != null ? runLog.getLong("durationMillis") : null;
        if (durationMillis == null && startedAt != null && finishedAt != null) {
            durationMillis = new DateRange(startedAt, finishedAt).durationInMillis();
        }
        resultFields.put("runTime", durationMillis != null ? Duration.ofMillis(durationMillis).toString() : null);
        resultFields.put("durationMillis", durationMillis);
        resultFields.put("startDateTime", startedAt);
        resultFields.put("finishDateTime", finishedAt);
        resultFields.put("runAsUser", runLog != null ? runLog.getString("runByUserLoginId") : null);
        result.putAll(resultFields);
        return result;
    }

    private static GenericValue findLaunchedMrpJob(Delegator delegator, Timestamp queuedAfter, String jobTrackerId, GenericValue userLogin) {
        List<EntityCondition> conditions = new ArrayList<>();
        conditions.add(EntityCondition.makeCondition("serviceName", "executeMrp"));
        if (UtilValidate.isNotEmpty(jobTrackerId)) {
            conditions.add(EntityCondition.makeCondition("jobTrackerId", jobTrackerId));
        } else if (queuedAfter != null) {
            conditions.add(EntityCondition.makeCondition("createdStamp", EntityOperator.GREATER_THAN_EQUAL_TO, queuedAfter));
        }
        if (userLogin != null && UtilValidate.isNotEmpty(userLogin.getString("userLoginId"))) {
            conditions.add(EntityCondition.makeCondition("authUserLoginId", userLogin.getString("userLoginId")));
        }
        try {
            return EntityQuery.use(delegator).from("JobSandbox")
                    .where(EntityCondition.makeCondition(conditions, EntityOperator.AND))
                    .orderBy("-createdStamp")
                    .queryFirst();
        } catch (GenericEntityException e) {
            Debug.logWarning(e, "Unable to find queued executeMrp JobSandbox for MrpRunLog [" + jobTrackerId + "]", MODULE);
            return null;
        }
    }

    private static String startMrpRunLog(DispatchContext ctx, Map<String, ? extends Object> context, GenericValue userLogin, String mrpRunLogId,
                                         Timestamp startedAt) {
        if (UtilValidate.isEmpty(mrpRunLogId)) {
            return null;
        }
        LocalDispatcher dispatcher = ctx.getDispatcher();
        Delegator delegator = ctx.getDelegator();
        try {
            GenericValue existingMrpRunLog = EntityQuery.use(delegator).from("MrpRunLog").where("mrpRunLogId", mrpRunLogId).queryOne();
            if (existingMrpRunLog == null) {
                Map<String, Object> createParameters = new HashMap<>();
                createParameters.put("mrpRunLogId", mrpRunLogId);
                createParameters.put("mrpName", context.get("mrpName"));
                createParameters.put("facilityId", context.get("facilityId"));
                createParameters.put("facilityGroupId", context.get("facilityGroupId"));
                createParameters.put("defaultYearsOffset", context.get("defaultYearsOffset"));
                createParameters.put("runStatusId", "SERVICE_RUNNING");
                createParameters.put("startedAt", startedAt);
                createParameters.put("userLogin", userLogin);
                Map<String, Object> createResponse = dispatcher.runSync("createMrpRunLogAndTrackerBeforeQueueingMrp", createParameters, 60, true);
                if (ServiceUtil.isError(createResponse)) {
                    Debug.logWarning("Unable to create MrpRunLog [" + mrpRunLogId + "]: " + ServiceUtil.getErrorMessage(createResponse), MODULE);
                } else {
                    return mrpRunLogId;
                }
            }
        } catch (GenericEntityException e) {
            Debug.logWarning(e, "Unable to query MrpRunLog [" + mrpRunLogId + "] before starting", MODULE);
        } catch (GenericServiceException e) {
            Debug.logWarning(e, "Unable to call createMrpRunLog for [" + mrpRunLogId + "]", MODULE);
        }
        Map<String, Object> updateMrpRunLogContext = UtilMisc.toMap("mrpRunLogId", mrpRunLogId, "runStatusId", "SERVICE_RUNNING",
                "startedAt", startedAt, "userLogin", userLogin);
        try {
            /*
             * updateMrpRunLog uses a new transaction so executeMrp records that the durable run log started,
             * even if later MRP processing fails and executeMrp returns an error.
             */
            Map<String, Object> updateMrpRunLogResponse = dispatcher.runSync("updateMrpRunLog", updateMrpRunLogContext, 60, true);
            if (ServiceUtil.isError(updateMrpRunLogResponse)) {
                Debug.logWarning("Unable to mark as running MrpRunLog [" + mrpRunLogId + "]: "
                        + ServiceUtil.getErrorMessage(updateMrpRunLogResponse), MODULE);
            }
        } catch (GenericServiceException e) {
            Debug.logWarning(e, "Unable to call updateMrpRunLog to mark as running [" + mrpRunLogId + "]", MODULE);
        }
        String jobTrackerId = (String) context.get("jobTrackerId");
        if (UtilValidate.isNotEmpty(jobTrackerId)) {
            try {
                GenericValue jobTracker = EntityQuery.use(delegator).from("JobTracker").where("jobTrackerId", jobTrackerId).queryOne();
                if (jobTracker != null && "JOB_T_SCHEDULED".equals(jobTracker.getString("statusId"))) {
                    Map<String, Object> updateJobTrackerContext = UtilMisc.toMap("jobTrackerId", jobTrackerId, "statusId", "JOB_T_RUNNING",
                            "startDate", startedAt, "userLogin", userLogin);
                    /*
                     * updateJobTracker uses a new transaction because executeMrp is the queued service that moves the
                     * durable MRP job from scheduled to running. If executeMrp later fails and rolls back, the service
                     * engine still needs the committed JOB_T_RUNNING state so it can complete the tracker with OFBiz's
                     * valid JOB_T_RUNNING to JOB_T_FINISHED or JOB_T_FAILED transition.
                     */
                    Map<String, Object> updateJobTrackerResponse = dispatcher.runSync("updateJobTracker", updateJobTrackerContext, 60, true);
                    if (ServiceUtil.isError(updateJobTrackerResponse)) {
                        Debug.logWarning("Unable to mark JobTracker [" + jobTrackerId + "] as running for MrpRunLog [" + mrpRunLogId + "]: "
                                + ServiceUtil.getErrorMessage(updateJobTrackerResponse), MODULE);
                    }
                }
            } catch (GenericEntityException e) {
                Debug.logWarning(e, "Unable to query JobTracker [" + jobTrackerId + "] before starting MrpRunLog [" + mrpRunLogId + "]", MODULE);
            } catch (GenericServiceException e) {
                Debug.logWarning(e, "Unable to call updateJobTracker to mark as running [" + jobTrackerId + "]", MODULE);
            }
        }
        return mrpRunLogId;
    }

    private static String failureReasonFromResult(Map<String, Object> result) {
        return ServiceUtil.isError(result) ? "SERVICE_ERROR" : null;
    }

    private static String failureReasonFromException(RuntimeException e) {
        return "RUNTIME_EXCEPTION";
    }

    private static String cleanFailureMessage(Map<String, Object> result) {
        return conciseFailureMessage(ServiceUtil.getErrorMessage(result));
    }

    private static String cleanFailureMessage(RuntimeException e) {
        String errorMessage = e.getMessage();
        return conciseFailureMessage(UtilValidate.isNotEmpty(errorMessage) ? errorMessage : e.toString());
    }

    private static String conciseFailureMessage(String errorMessage) {
        if (UtilValidate.isEmpty(errorMessage)) {
            return null;
        }
        String cleanedMessage = errorMessage.replaceAll("\\s+", " ").trim();
        // Keep only the user-facing failure summary in MrpRunLog, not serialized debug payloads such as "{key=value}".
        cleanedMessage = stripTrailingSerializedMap(cleanedMessage);
        return UtilValidate.isNotEmpty(cleanedMessage) ? cleanedMessage : null;
    }

    private static String stripTrailingSerializedMap(String errorMessage) {
        int mapStart = errorMessage.lastIndexOf('{');
        if (mapStart < 0 || !errorMessage.endsWith("}")) {
            return errorMessage;
        }
        String trailingValue = errorMessage.substring(mapStart);
        if (!trailingValue.contains("=")) {
            return errorMessage;
        }
        String prefix = errorMessage.substring(0, mapStart).trim();
        while (!prefix.isEmpty() && ",;:".indexOf(prefix.charAt(prefix.length() - 1)) >= 0) {
            prefix = prefix.substring(0, prefix.length() - 1).trim();
        }
        return prefix;
    }

    private static Long countMrpEventsForRun(Delegator delegator, String mrpId) {
        if (UtilValidate.isEmpty(mrpId)) {
            return null;
        }
        try {
            return EntityQuery.use(delegator).from("MrpEvent").where("mrpId", mrpId).queryCount();
        } catch (GenericEntityException e) {
            Debug.logWarning(e, "Unable to count MrpEvent rows for mrpId [" + mrpId + "]", MODULE);
            return null;
        }
    }

    private static String buildOutcomeMessage(Long mrpEventCount, long proposedRequirementCount, Locale locale) {
        if (mrpEventCount == null) {
            return null;
        }
        return UtilProperties.getMessage(RESOURCE, "ManufacturingMrpRunOutcomeSummary",
                UtilMisc.toMap("mrpEventCount", mrpEventCount, "proposedRequirementCount", proposedRequirementCount), locale);
    }

    private static Map<String, Object> finishMrpRunLog(LocalDispatcher dispatcher, GenericValue userLogin, String mrpRunLogId, Timestamp startedAt,
                                                       String mrpId, String failureReason, String failureMessage, Long mrpEventCount,
                                                       Long proposedRequirementCount, String outcomeMessage, Map<String, Object> result) {
        if (UtilValidate.isEmpty(mrpRunLogId)) {
            return result;
        }
        Timestamp finishedAt = UtilDateTime.nowTimestamp();
        String statusId = ServiceUtil.isError(result) ? "SERVICE_FAILED" : "SERVICE_FINISHED";
        try {
            Map<String, Object> parameters = UtilMisc.toMap("mrpRunLogId", mrpRunLogId, "runStatusId", statusId, "startedAt", startedAt,
                    "finishedAt", finishedAt, "userLogin", userLogin);
            if (UtilValidate.isNotEmpty(mrpId)) {
                parameters.put("mrpId", mrpId);
            }
            if (UtilValidate.isNotEmpty(failureReason)) {
                parameters.put("failureReason", failureReason);
            }
            if (UtilValidate.isNotEmpty(failureMessage)) {
                parameters.put("failureMessage", failureMessage);
            }
            if (!ServiceUtil.isError(result)) {
                parameters.put("failureReason", null);
                parameters.put("failureMessage", null);
                parameters.put("mrpEventCount", mrpEventCount);
                parameters.put("proposedRequirementCount", proposedRequirementCount);
                parameters.put("outcomeMessage", outcomeMessage);
            } else {
                parameters.put("mrpEventCount", null);
                parameters.put("proposedRequirementCount", null);
                parameters.put("outcomeMessage", outcomeMessage);
            }
            if (startedAt != null && finishedAt != null) {
                parameters.put("durationMillis", new DateRange(startedAt, finishedAt).durationInMillis());
            }
            /*
             * updateMrpRunLog uses a new transaction so executeMrp preserves the final run status and counts,
             * even when executeMrp returns an error result that rolls back the MRP processing transaction.
             */
            Map<String, Object> updateMrpRunLogResponse = dispatcher.runSync("updateMrpRunLog", parameters, 60, true);
            if (ServiceUtil.isError(updateMrpRunLogResponse)) {
                Debug.logWarning("Unable to finish MrpRunLog [" + mrpRunLogId + "]: "
                        + ServiceUtil.getErrorMessage(updateMrpRunLogResponse), MODULE);
            }
        } catch (RuntimeException e) {
            Debug.logWarning(e, "Unable to prepare MrpRunLog finish parameters for [" + mrpRunLogId + "]", MODULE);
        } catch (GenericServiceException e) {
            Debug.logWarning(e, "Unable to call updateMrpRunLog to finish [" + mrpRunLogId + "]", MODULE);
        }
        return result;
    }

    /**
     * Launch the MRP.
     * <ul>
     * <li>PreConditions : none</li>
     * <li>Result : The date when we must order or begin to build the products and subproducts we need are calculated</li>
     * <li>INPUT : parameters to get from the context: <ul><li>String mrpName</li></ul></li>
     * <li>OUTPUT : Result to put in the map : <ul><li>none</li></ul></li>
     * </ul>
     * @param ctx     The DispatchContext that this service is operating in.
     * @param context Map containing the input parameters, productId routingId, quantity, startDate.
     * @return Map with the result of the service, the output parameters.
     */
    public static Map<String, Object> executeMrp(DispatchContext ctx, Map<String, ? extends Object> context) {
        Debug.logInfo("executeMrp called", MODULE);
        Delegator delegator = ctx.getDelegator();
        LocalDispatcher dispatcher = ctx.getDispatcher();
        GenericValue userLogin = (GenericValue) context.get("userLogin");
        Timestamp now = UtilDateTime.nowTimestamp();
        String mrpRunLogId = getMrpRunLogIdFromContext(delegator, context);
        mrpRunLogId = startMrpRunLog(ctx, context, userLogin, mrpRunLogId, now);
        Locale locale = (Locale) context.get("locale");
        String mrpName = (String) context.get("mrpName");
        Integer defaultYearsOffset = (Integer) context.get("defaultYearsOffset");
        String facilityGroupId = (String) context.get("facilityGroupId");
        String facilityId = (String) context.get("facilityId");
        String manufacturingFacilityId = null;
        String mrpId = null;
        long proposedRequirementCount = 0;
        try {
            if (UtilValidate.isEmpty(facilityId) && UtilValidate.isEmpty(facilityGroupId)) {
                Map<String, Object> errorResult = ServiceUtil.returnError(UtilProperties.getMessage(RESOURCE, "ManufacturingMrpFacilityNotAvailable",
                        locale));
                return finishMrpRunLog(dispatcher, userLogin, mrpRunLogId, now, mrpId, failureReasonFromResult(errorResult),
                        cleanFailureMessage(errorResult), null, null, null, errorResult);
            }
            if (UtilValidate.isEmpty(facilityId)) {
                try {
                    GenericValue facilityGroup = EntityQuery.use(delegator)
                            .from("FacilityGroup")
                            .where("facilityGroupId", facilityGroupId)
                            .queryOne();
                    if (UtilValidate.isEmpty(facilityGroup)) {
                        Map<String, Object> errorResult = ServiceUtil.returnError(UtilProperties.getMessage(RESOURCE,
                                "ManufacturingMrpFacilityGroupIsNotValid", UtilMisc.toMap("facilityGroupId", facilityGroupId), locale));
                        return finishMrpRunLog(dispatcher, userLogin, mrpRunLogId, now, mrpId, failureReasonFromResult(errorResult),
                                cleanFailureMessage(errorResult), null, null, null, errorResult);
                    }
                    List<GenericValue> facilities = facilityGroup.getRelated("FacilityGroupMember", null, UtilMisc.toList("sequenceNum"), false);
                    if (UtilValidate.isEmpty(facilities)) {
                        Map<String, Object> errorResult = ServiceUtil.returnError(UtilProperties.getMessage(RESOURCE,
                                "ManufacturingMrpFacilityGroupIsNotAssociatedToFacility",
                                UtilMisc.toMap("facilityGroupId", facilityGroupId), locale));
                        return finishMrpRunLog(dispatcher, userLogin, mrpRunLogId, now, mrpId, failureReasonFromResult(errorResult),
                                cleanFailureMessage(errorResult), null, null, null, errorResult);
                    }
                    for (GenericValue facilityMember : facilities) {
                        GenericValue facility = facilityMember.getRelatedOne("Facility", false);
                        if ("WAREHOUSE".equals(facility.getString("facilityTypeId")) && UtilValidate.isEmpty(facilityId)) {
                            facilityId = facility.getString("facilityId");
                        }
                        if ("PLANT".equals(facility.getString("facilityTypeId")) && UtilValidate.isEmpty(manufacturingFacilityId)) {
                            manufacturingFacilityId = facility.getString("facilityId");
                        }
                    }
                } catch (GenericEntityException e) {
                    Map<String, Object> errorResult = ServiceUtil.returnError(UtilProperties.getMessage(RESOURCE,
                            "ManufacturingMrpFacilityGroupCannotBeLoad", UtilMisc.toMap("errorString", e.getMessage()), locale));
                    return finishMrpRunLog(dispatcher, userLogin, mrpRunLogId, now, mrpId, failureReasonFromResult(errorResult),
                            cleanFailureMessage(errorResult), null, null, null, errorResult);
                }
            } else {
                manufacturingFacilityId = facilityId;
            }

            if (UtilValidate.isEmpty(facilityId) || UtilValidate.isEmpty(manufacturingFacilityId)) {
                Map<String, Object> errorResult = ServiceUtil.returnError(UtilProperties.getMessage(RESOURCE,
                        "ManufacturingMrpFacilityOrManufacturingFacilityNotAvailable", locale));
                return finishMrpRunLog(dispatcher, userLogin, mrpRunLogId, now, mrpId, failureReasonFromResult(errorResult),
                        cleanFailureMessage(errorResult), null, null, null, errorResult);
            }

            int bomLevelWithNoEvent = 0;
            BigDecimal stockTmp = BigDecimal.ZERO;
            String oldProductId = null;
            String productId = null;
            GenericValue product = null;
            GenericValue productFacility = null;
            BigDecimal eventQuantity = BigDecimal.ZERO;
            Timestamp eventDate = null;
            BigDecimal reorderQuantity = BigDecimal.ZERO;
            BigDecimal minimumStock = BigDecimal.ZERO;
            List<BOMNode> components = null;
            boolean isBuilt = false;
            GenericValue routing = null;

            mrpId = delegator.getNextSeqId("MrpEvent");

            Map<String, Object> result = null;
            Map<String, Object> parameters = null;
            List<GenericValue> listInventoryEventForMRP = null;
            ListIterator<GenericValue> iteratorListInventoryEventForMRP = null;

            // Initialization of the MrpEvent table, This table will contain the products we want to buy or build.
            parameters = UtilMisc.<String, Object>toMap("mrpId", mrpId, "reInitialize", Boolean.TRUE, "defaultYearsOffset", defaultYearsOffset,
                    "userLogin", userLogin);
            parameters.put("facilityId", facilityId);
            parameters.put("manufacturingFacilityId", manufacturingFacilityId);
            try {
                result = dispatcher.runSync("initMrpEvents", parameters);
                if (ServiceUtil.isError(result)) {
                    Map<String, Object> errorResult = ServiceUtil.returnError(ServiceUtil.getErrorMessage(result));
                    return finishMrpRunLog(dispatcher, userLogin, mrpRunLogId, now, mrpId, failureReasonFromResult(errorResult),
                            cleanFailureMessage(errorResult), null, null, null, errorResult);
                }
            } catch (GenericServiceException e) {
                Map<String, Object> errorResult = ServiceUtil.returnError(UtilProperties.getMessage(RESOURCE,
                        "ManufacturingMrpErrorRunningInitMrpEvents", UtilMisc.toMap("errorString", e.getMessage()), locale));
                return finishMrpRunLog(dispatcher, userLogin, mrpRunLogId, now, mrpId, failureReasonFromResult(errorResult),
                        cleanFailureMessage(errorResult), null, null, null, errorResult);
            }
            long bomLevel = 0;
            do {
                // Find all products in MrpEventView, ordered by bom and eventDate
                EntityCondition filterByConditions = null;
                if (bomLevel == 0) {
                    filterByConditions = EntityCondition.makeCondition(
                            EntityCondition.makeCondition("billOfMaterialLevel", EntityOperator.EQUALS, null),
                            EntityOperator.OR,
                            EntityCondition.makeCondition("billOfMaterialLevel", EntityOperator.EQUALS, bomLevel));
                } else {
                    filterByConditions = EntityCondition.makeCondition("billOfMaterialLevel", EntityOperator.EQUALS, bomLevel);
                }
                try {
                    listInventoryEventForMRP = EntityQuery.use(delegator).from("MrpEventView")
                            .where(filterByConditions)
                            .orderBy("productId", "eventDate")
                            .queryList();
                } catch (GenericEntityException e) {
                    Long bomLevelToString = bomLevel;
                    Map<String, Object> errorResult = ServiceUtil.returnError(UtilProperties.getMessage(RESOURCE,
                            "ManufacturingMrpErrorForBomLevel",
                            UtilMisc.toMap("bomLevel", bomLevelToString.toString(), "errorString", e.getMessage()), locale));
                    return finishMrpRunLog(dispatcher, userLogin, mrpRunLogId, now, mrpId, failureReasonFromResult(errorResult),
                            cleanFailureMessage(errorResult), null, null, null, errorResult);
                }

                if (UtilValidate.isNotEmpty(listInventoryEventForMRP)) {
                    bomLevelWithNoEvent = 0;

                    oldProductId = "";
                    int eventCount = 0;
                    for (GenericValue inventoryEventForMRP : listInventoryEventForMRP) {
                        eventCount++;

                        productId = inventoryEventForMRP.getString("productId");
                        boolean isLastEvent = (eventCount == listInventoryEventForMRP.size()
                                || !productId.equals(listInventoryEventForMRP.get(eventCount).getString("productId")));
                        eventQuantity = inventoryEventForMRP.getBigDecimal("quantity");

                        if (!productId.equals(oldProductId)) {
                            BigDecimal positiveEventQuantity = eventQuantity.compareTo(BigDecimal.ZERO) > 0
                                    ? eventQuantity : eventQuantity.negate();
                            // It's a new product, so it's necessary to  read the MrpQoh
                            try {
                                product = inventoryEventForMRP.getRelatedOne("Product", true);
                                productFacility = EntityUtil.getFirst(product.getRelated("ProductFacility",
                                        UtilMisc.toMap("facilityId", facilityId), null, true));
                            } catch (GenericEntityException e) {
                                Map<String, Object> errorResult = ServiceUtil.returnError(UtilProperties.getMessage(RESOURCE,
                                        "ManufacturingMrpCannotFindProductForEvent", locale));
                                return finishMrpRunLog(dispatcher, userLogin, mrpRunLogId, now, mrpId, failureReasonFromResult(errorResult),
                                        cleanFailureMessage(errorResult), null, null, null, errorResult);
                            }
                            stockTmp = findProductMrpQoh(mrpId, product, facilityId, dispatcher, delegator);
                            try {
                                InventoryEventPlannedServices.createOrUpdateMrpEvent(UtilMisc.<String, Object>toMap("mrpId", mrpId,
                                        "productId", product.getString("productId"),
                                        "mrpEventTypeId", "INITIAL_QOH", "eventDate", now),
                                        stockTmp, facilityId, null, false, delegator);
                            } catch (GenericEntityException e) {
                                Map<String, Object> errorResult = ServiceUtil.returnError(UtilProperties.getMessage(RESOURCE,
                                        "ManufacturingMrpCreateOrUpdateEvent", UtilMisc.toMap("parameters", parameters), locale));
                                return finishMrpRunLog(dispatcher, userLogin, mrpRunLogId, now, mrpId, failureReasonFromResult(errorResult),
                                        cleanFailureMessage(errorResult), null, null, null, errorResult);
                            }
                            // days to ship is only relevant for sales order planning. Otherwise MRP will push event dates
                            // for manufacturing parts
                            // as well and cause problems
                            if (productFacility != null) {
                                reorderQuantity = (productFacility.getBigDecimal("reorderQuantity") != null
                                        ? productFacility.getBigDecimal("reorderQuantity") : BigDecimal.ONE.negate());
                                minimumStock = (productFacility.getBigDecimal("minimumStock") != null
                                        ? productFacility.getBigDecimal("minimumStock") : BigDecimal.ZERO);
                            } else {
                                minimumStock = BigDecimal.ZERO;
                                reorderQuantity = BigDecimal.ONE.negate();
                            }
                            // -----------------------------------------------------
                            // The components are also loaded thru the configurator
                            Map<String, Object> serviceResponse = null;
                            try {
                                serviceResponse = dispatcher.runSync("getManufacturingComponents", UtilMisc.<String, Object>toMap("productId",
                                        product.getString("productId"), "quantity", positiveEventQuantity, "excludeWIPs", Boolean.FALSE,
                                        "userLogin", userLogin));
                                if (ServiceUtil.isError(serviceResponse)) {
                                    Map<String, Object> errorResult = ServiceUtil.returnError(ServiceUtil.getErrorMessage(serviceResponse));
                                    return finishMrpRunLog(dispatcher, userLogin, mrpRunLogId, now, mrpId, failureReasonFromResult(errorResult),
                                            cleanFailureMessage(errorResult), null, null, null, errorResult);
                                }
                            } catch (GenericServiceException e) {
                                Map<String, Object> errorResult = ServiceUtil.returnError(UtilProperties.getMessage(RESOURCE,
                                        "ManufacturingMrpErrorExplodingProduct",
                                        UtilMisc.toMap("productId", product.getString("productId")), locale));
                                return finishMrpRunLog(dispatcher, userLogin, mrpRunLogId, now, mrpId, failureReasonFromResult(errorResult),
                                        cleanFailureMessage(errorResult), null, null, null, errorResult);
                            }
                            components = UtilGenerics.cast(serviceResponse.get("components"));
                            if (UtilValidate.isNotEmpty(components)) {
                                BOMNode node = components.get(0).getParentNode();
                                isBuilt = node.isManufactured();
                            } else {
                                isBuilt = false;
                            }
                            // #####################################################

                            oldProductId = productId;
                        }

                        stockTmp = stockTmp.add(eventQuantity);
                        if (stockTmp.compareTo(minimumStock) < 0
                                && (eventQuantity.compareTo(BigDecimal.ZERO) < 0 || isLastEvent)) { // No need to
                            // create a supply event/requirement if the current event is not a demand and there are other events to process
                            BigDecimal qtyToStock = minimumStock.subtract(stockTmp);
                            //need to buy or build the product as we have not enough stock
                            eventDate = inventoryEventForMRP.getTimestamp("eventDate");
                            // to be just before the requirement
                            eventDate.setTime(eventDate.getTime() - 1);
                            ProposedOrder proposedOrder = new ProposedOrder(product, facilityId, manufacturingFacilityId, isBuilt,
                                    eventDate, qtyToStock);
                            proposedOrder.setMrpName(mrpName);
                            // calculate the ProposedOrder quantity and update the quantity object property.
                            proposedOrder.calculateQuantityToSupply(reorderQuantity, minimumStock, iteratorListInventoryEventForMRP);

                            // -----------------------------------------------------
                            // The components are also loaded thru the configurator
                            Map<String, Object> serviceResponse = null;
                            try {
                                serviceResponse = dispatcher.runSync("getManufacturingComponents", UtilMisc.<String, Object>toMap("productId",
                                        product.getString("productId"), "quantity", proposedOrder.getQuantity(), "excludeWIPs", Boolean.FALSE,
                                        "userLogin", userLogin));
                                if (ServiceUtil.isError(serviceResponse)) {
                                    Map<String, Object> errorResult = ServiceUtil.returnError(ServiceUtil.getErrorMessage(serviceResponse));
                                    return finishMrpRunLog(dispatcher, userLogin, mrpRunLogId, now, mrpId, failureReasonFromResult(errorResult),
                                            cleanFailureMessage(errorResult), null, null, null, errorResult);
                                }
                            } catch (GenericServiceException e) {
                                Map<String, Object> errorResult = ServiceUtil.returnError(UtilProperties.getMessage(RESOURCE,
                                        "ManufacturingMrpErrorExplodingProduct",
                                        UtilMisc.toMap("productId", product.getString("productId")), locale));
                                return finishMrpRunLog(dispatcher, userLogin, mrpRunLogId, now, mrpId, failureReasonFromResult(errorResult),
                                        cleanFailureMessage(errorResult), null, null, null, errorResult);
                            }
                            components = UtilGenerics.cast(serviceResponse.get("components"));
                            String routingId = (String) serviceResponse.get("workEffortId");
                            if (routingId != null) {
                                try {
                                    routing = EntityQuery.use(delegator).from("WorkEffort").where("workEffortId", routingId).queryOne();
                                } catch (GenericEntityException e) {
                                    Map<String, Object> errorResult = ServiceUtil.returnError(UtilProperties.getMessage(RESOURCE,
                                            "ManufacturingMrpCannotFindProductForEvent", locale));
                                    return finishMrpRunLog(dispatcher, userLogin, mrpRunLogId, now, mrpId, failureReasonFromResult(errorResult),
                                            cleanFailureMessage(errorResult), null, null, null, errorResult);
                                }
                            } else {
                                routing = null;
                            }
                            if (UtilValidate.isNotEmpty(components)) {
                                BOMNode node = components.get(0).getParentNode();
                                isBuilt = node.isManufactured();
                            } else {
                                isBuilt = false;
                            }
                            // #####################################################

                            String mrpEventTypeId = inventoryEventForMRP.getString("mrpEventTypeId");
                            int facilityDaysToShip = 0;
                            if (productFacility != null && shouldApplyFacilityDaysToShip(mrpEventTypeId)) {
                                facilityDaysToShip = (productFacility.getLong("daysToShip") != null
                                        ? productFacility.getLong("daysToShip").intValue() : 0);
                            }
                            int supplierLeadTimeDays = 0;
                            if (shouldApplySupplierLeadTime(mrpEventTypeId, isBuilt)) {
                                try {
                                    supplierLeadTimeDays = getSupplierProductLeadTimeDays(delegator, product.getString("productId"), eventDate);
                                } catch (GenericEntityException e) {
                                    Map<String, Object> errorResult = ServiceUtil.returnError(UtilProperties.getMessage(RESOURCE,
                                            "ManufacturingMrpCannotFindProductForEvent", locale));
                                    return finishMrpRunLog(dispatcher, userLogin, mrpRunLogId, now, mrpId, failureReasonFromResult(errorResult),
                                            cleanFailureMessage(errorResult), null, null, null, errorResult);
                                }
                            }

                            // calculate the ProposedOrder requirementStartDate and update the requirementStartDate object property.
                            Map<String, Object> routingTaskStartDate = proposedOrder.calculateStartDate(mrpEventTypeId, facilityDaysToShip,
                                    supplierLeadTimeDays, routing, delegator, dispatcher, userLogin);
                            if (isBuilt) {
                                // process the product components
                                processBomComponent(mrpId, product, proposedOrder.getQuantity(), proposedOrder.getRequirementStartDate(),
                                        routingTaskStartDate, components, manufacturingFacilityId);
                            }
                            // create the  ProposedOrder (only if the product is warehouse managed), and the MrpEvent associated
                            String requirementId = null;
                            if (productFacility != null) {
                                requirementId = proposedOrder.create(ctx, userLogin);
                            }
                            if (UtilValidate.isNotEmpty(requirementId)) {
                                proposedRequirementCount += 1;
                            }
                            if (UtilValidate.isEmpty(productFacility) && !isBuilt) {
                                logMrpError(mrpId, productId, now,
                                        "No ProductFacility record for [" + facilityId + "]; no requirement created.", delegator);
                            }
                            String eventName = null;
                            if (UtilValidate.isNotEmpty(requirementId)) {
                                eventName = "*" + requirementId + " (" + proposedOrder.getRequirementStartDate() + ")*";
                            }
                            Map<String, Object> eventMap = UtilMisc.<String, Object>toMap("productId", product.getString("productId"),
                                    "mrpId", mrpId,
                                    "eventDate", eventDate,
                                    "mrpEventTypeId", (isBuilt ? "PROP_MANUF_O_RECP" : "PROP_PUR_O_RECP"));
                            try {
                                InventoryEventPlannedServices.createOrUpdateMrpEvent(eventMap, proposedOrder.getQuantity(), null,
                                        eventName, (proposedOrder.getRequirementStartDate().compareTo(now) < 0), delegator);
                            } catch (GenericEntityException e) {
                                Map<String, Object> errorResult = ServiceUtil.returnError(UtilProperties.getMessage(RESOURCE,
                                        "ManufacturingMrpCreateOrUpdateEvent", UtilMisc.toMap("parameters", parameters), locale));
                                return finishMrpRunLog(dispatcher, userLogin, mrpRunLogId, now, mrpId, failureReasonFromResult(errorResult),
                                        cleanFailureMessage(errorResult), null, null, null, errorResult);
                            }
                            stockTmp = stockTmp.add(proposedOrder.getQuantity());
                        }
                    }
                } else {
                    bomLevelWithNoEvent += 1;
                }

                bomLevel += 1;
                // if there are 3 levels with no inventoryEvenPanned we stop
            } while (bomLevelWithNoEvent < 3);

            result = new HashMap<>();
            List<Object> msgResult = new LinkedList<>();
            result.put("msgResult", msgResult);
            result.put(ModelService.RESPONSE_MESSAGE, ModelService.RESPOND_SUCCESS);
            Debug.logInfo("return from executeMrp", MODULE);
            Long mrpEventCount = countMrpEventsForRun(delegator, mrpId);
            Long requirementCount = proposedRequirementCount;
            String outcomeMessage = buildOutcomeMessage(mrpEventCount, proposedRequirementCount, locale);
            return finishMrpRunLog(dispatcher, userLogin, mrpRunLogId, now, mrpId, null, null, mrpEventCount, requirementCount,
                    outcomeMessage, result);
        } catch (RuntimeException e) {
            String errorMessage = cleanFailureMessage(e);
            finishMrpRunLog(dispatcher, userLogin, mrpRunLogId, now, mrpId, failureReasonFromException(e), errorMessage,
                    null, null, null, ServiceUtil.returnError(errorMessage));
            throw e;
        }
    }
}
