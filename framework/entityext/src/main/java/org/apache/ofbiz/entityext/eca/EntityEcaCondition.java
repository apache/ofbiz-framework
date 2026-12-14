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
package org.apache.ofbiz.entityext.eca;

import java.util.ArrayList;
import java.util.LinkedList;
import java.util.List;
import java.util.Map;
import java.util.Objects;

import org.apache.ofbiz.base.util.Debug;
import org.apache.ofbiz.base.util.ObjectType;
import org.apache.ofbiz.base.util.UtilMisc;
import org.apache.ofbiz.base.util.UtilValidate;
import org.apache.ofbiz.entity.GenericEntity;
import org.apache.ofbiz.entity.GenericEntityException;
import org.apache.ofbiz.service.DispatchContext;
import org.apache.ofbiz.service.GenericServiceException;
import org.apache.ofbiz.service.LocalDispatcher;
import org.apache.ofbiz.service.ServiceUtil;
import org.w3c.dom.Element;

/**
 * EntityEcaCondition
 */
@SuppressWarnings("serial")
public final class EntityEcaCondition implements java.io.Serializable {

    private static final String MODULE = EntityEcaCondition.class.getName();

    /** Field compared on the left-hand side, from the {@code field-name} attribute. */
    private String lhsValueName = null;
    /** Right-hand side: the constant from {@code value}, or the field named by {@code to-field-name}. */
    private String rhsValueName = null;
    /** Comparison operator, from the {@code operator} attribute, such as {@code equals} or {@code less}. */
    private String operator = null;
    /** Type both sides are converted to before comparing, from the {@code type} attribute. */
    private String compareType = null;
    /** Format used to parse the values for the conversion, from the {@code format} attribute. */
    private String format = null;
    /** Whether the right-hand side is a constant ({@code <condition>}) rather than a field ({@code <condition-field>}). */
    private boolean constant = false;
    /** Whether this is a {@code <condition-service>}, decided by a service rather than a comparison. */
    private boolean isService = false;
    /** Service of a {@code <condition-service>}, from the {@code service-name} attribute. */
    private String conditionService = null;

    /**
     * Creates a condition from a {@code <condition>}, {@code <condition-field>} or {@code <condition-service>} element
     * of an entity ECA rule.
     * @param condition the condition element
     * @param constant true for a {@code <condition>}, which compares a field to a constant value
     * @param isService true for a {@code <condition-service>}, which asks a service
     */
    public EntityEcaCondition(Element condition, boolean constant, boolean isService) {
        if (isService) {
            this.isService = isService;
            this.conditionService = condition.getAttribute("service-name");
        } else {
            this.lhsValueName = condition.getAttribute("field-name");
            this.constant = constant;
            if (constant) {
                this.rhsValueName = condition.getAttribute("value");
            } else {
                this.rhsValueName = condition.getAttribute("to-field-name");
            }
            this.operator = condition.getAttribute("operator");
            this.compareType = condition.getAttribute("type");
            this.format = condition.getAttribute("format");
        }
    }

    /**
     * Evaluates the condition for the value an entity ECA rule is being checked against. A field condition compares
     * the value's field to the constant or the other field; a service condition runs its service synchronously with
     * the context as {@code serviceContext} and returns the service's {@code conditionReply}, or false when the
     * service returns an error.
     * @param dctx the dispatch context, which supplies the class loader and the dispatcher
     * @param value the entity value whose fields are compared
     * @param context the rule context, passed to a condition service
     * @return whether the condition holds
     * @throws GenericEntityException if {@code dctx}, its class loader or {@code value} is null, or the condition
     *     service cannot be called
     */
    public boolean eval(DispatchContext dctx, GenericEntity value, Map<String, Object> context) throws GenericEntityException {
        if (dctx == null || value == null || dctx.getClassLoader() == null) {
            throw new GenericEntityException("Cannot have null Value or DispatchContext!");
        }

        if (Debug.verboseOn()) {
            Debug.logVerbose(this.toString(), MODULE);
        }

        // condition-service; run the service and return the reply result
        if (isService) {
            try {
                LocalDispatcher dispatcher = dctx.getDispatcher();
                Map<String, Object> conditionServiceResult = dispatcher.runSync(conditionService,
                        UtilMisc.<String, Object>toMap("serviceContext", context, "userLogin", context.get("userLogin")));

                Boolean conditionReply = Boolean.FALSE;
                if (ServiceUtil.isError(conditionServiceResult)) {
                    Debug.logError("Error in condition-service : "
                            + ServiceUtil.getErrorMessage(conditionServiceResult), MODULE);
                } else {
                    conditionReply = (Boolean) conditionServiceResult.get("conditionReply");
                }
                return conditionReply;
            } catch (GenericServiceException gse) {
                throw new GenericEntityException("Error in calling condition service " + conditionService + ". " + gse.getMessage());
            }
        }

        Object lhsValue = value.get(lhsValueName);

        Object rhsValue;
        if (constant) {
            rhsValue = rhsValueName;
        } else {
            rhsValue = value.get(rhsValueName);
        }

        if (Debug.verboseOn()) {
            Debug.logVerbose("Comparing : " + lhsValue + " " + operator + " " + rhsValue, MODULE);
        }

        // evaluate the condition & invoke the action(s)
        List<Object> messages = new LinkedList<>();
        Boolean cond = ObjectType.doRealCompare(lhsValue, rhsValue, operator, compareType, format, messages, null, dctx.getClassLoader(), constant);

        // if any messages were returned send them out
        if (!messages.isEmpty()) {
            for (Object message: messages) {
                Debug.logWarning((String) message, MODULE);
            }
        }
        return cond;
    }

    /**
     * {@return the name of the field on the left-hand side of the comparison}
     */
    public String getLValue() {
        return this.lhsValueName;
    }

    /**
     * {@return the right-hand side of the comparison: a non-empty constant in double quotes, otherwise the field name}
     */
    public String getRValue() {
        if (constant && !rhsValueName.isEmpty()) {
            return "\"".concat(this.rhsValueName).concat("\"");
        }
        return this.rhsValueName;
    }

    /**
     * {@return the comparison operator}
     */
    public String getOperator() {
        return this.operator;
    }

    @Override
    public String toString() {
        StringBuilder buf = new StringBuilder();
        if (UtilValidate.isNotEmpty(conditionService)) buf.append("[").append(conditionService).append("]");
        if (UtilValidate.isNotEmpty(lhsValueName)) buf.append("[").append(lhsValueName).append("]");
        if (UtilValidate.isNotEmpty(operator)) buf.append("[").append(operator).append("]");
        if (UtilValidate.isNotEmpty(rhsValueName)) buf.append("[").append(rhsValueName).append("]");
        if (UtilValidate.isNotEmpty(constant)) buf.append("[").append(constant).append("]");
        if (UtilValidate.isNotEmpty(compareType)) buf.append("[").append(compareType).append("]");
        if (UtilValidate.isNotEmpty(format)) buf.append("[").append(format).append("]");
        return buf.toString();
    }
    @Override
    public int hashCode() {
        final int prime = 31;
        int result = 1;
        result = prime * result + ((lhsValueName == null) ? 0 : lhsValueName.hashCode());
        result = prime * result + ((operator == null) ? 0 : operator.hashCode());
        result = prime * result + ((rhsValueName == null) ? 0 : rhsValueName.hashCode());
        result = prime * result + (constant ? 1231 : 1237);
        result = prime * result + ((compareType == null) ? 0 : compareType.hashCode());
        result = prime * result + ((format == null) ? 0 : format.hashCode());
        return result;
    }

    @Override
    public boolean equals(Object obj) {
        if (obj instanceof EntityEcaCondition) {
            EntityEcaCondition other = (EntityEcaCondition) obj;

            if (!Objects.equals(this.conditionService, other.conditionService)) return false;
            if (!Objects.equals(this.lhsValueName, other.lhsValueName)) return false;
            if (!Objects.equals(this.rhsValueName, other.rhsValueName)) return false;
            if (!Objects.equals(this.operator, other.operator)) return false;
            if (!Objects.equals(this.compareType, other.compareType)) return false;
            if (!Objects.equals(this.format, other.format)) return false;
            if (this.constant != other.constant) return false;
            if (this.isService != other.isService) return false;

            return true;
        } else {
            return false;
        }
    }

    /**
     * {@return the names of the entity fields this condition reads, so that the rule can load any the value lacks}
     */
    protected List<String> getFieldNames() {
        List<String> fieldNameList = new ArrayList<>();
        if (UtilValidate.isNotEmpty(lhsValueName)) {
            fieldNameList.add(lhsValueName);
        }
        if (!constant && UtilValidate.isNotEmpty(rhsValueName)) {
            fieldNameList.add(rhsValueName);
        }
        return fieldNameList;
    }
}
