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
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

import org.apache.ofbiz.base.util.Debug;
import org.apache.ofbiz.base.util.UtilValidate;
import org.apache.ofbiz.base.util.UtilXml;
import org.apache.ofbiz.entity.Delegator;
import org.apache.ofbiz.entity.GenericEntity;
import org.apache.ofbiz.entity.GenericEntityException;
import org.apache.ofbiz.entity.GenericValue;
import org.apache.ofbiz.entity.util.EntityQuery;
import org.apache.ofbiz.service.DispatchContext;
import org.w3c.dom.Element;

/**
 * Entity event-condition-action rule.
 */
@SuppressWarnings("serial")
public final class EntityEcaRule implements java.io.Serializable {

    private static final String MODULE = EntityEcaRule.class.getName();

    /** Entity the rule applies to, from the {@code entity} attribute. */
    private final String entityName;
    /** Operations the rule fires on, from the {@code operation} attribute, such as {@code create-store} or {@code any}. */
    private final String operationName;
    /** Point in the operation the rule fires at, from the {@code event} attribute, such as {@code validate} or {@code return}. */
    private final String eventName;
    /** Whether the rule also fires when the operation failed, from the {@code run-on-error} attribute. */
    private final boolean runOnError;
    /** The rule's conditions, all of which must be true for its actions to run. */
    private final List<EntityEcaCondition> conditions;
    /** The rule's {@link EntityEcaAction} and {@link EntityEcaSetField} children, in document order. */
    private final List<Object> actionsAndSets;
    /** Whether the rule runs at all, from the {@code enabled} attribute. */
    private boolean enabled = true;
    /** Entity fields the conditions test, loaded from the database when the value does not hold them. */
    private final List<String> conditionFieldNames = new ArrayList<>();

    /**
     * Creates a rule from an {@code <eca>} element of an entity ECA file, with its {@code <condition>},
     * {@code <condition-field>}, {@code <condition-service>}, {@code <action>} and {@code <set>} children.
     * @param eca the {@code <eca>} element
     */
    public EntityEcaRule(Element eca) {
        this.entityName = eca.getAttribute("entity");
        this.operationName = eca.getAttribute("operation");
        this.eventName = eca.getAttribute("event");
        this.runOnError = "true".equals(eca.getAttribute("run-on-error"));
        this.enabled = !"false".equals(eca.getAttribute("enabled"));
        ArrayList<EntityEcaCondition> conditions = new ArrayList<>();
        ArrayList<Object> actionsAndSets = new ArrayList<>();
        for (Element element: UtilXml.childElementList(eca)) {
            if ("condition".equals(element.getNodeName())) {
                EntityEcaCondition ecaCond = new EntityEcaCondition(element, true, false);
                conditions.add(ecaCond);
                conditionFieldNames.addAll(ecaCond.getFieldNames());
            } else if ("condition-field".equals(element.getNodeName())) {
                EntityEcaCondition ecaCond = new EntityEcaCondition(element, false, false);
                conditions.add(ecaCond);
                conditionFieldNames.addAll(ecaCond.getFieldNames());
            } else if ("condition-service".equals(element.getNodeName())) {
                EntityEcaCondition ecaCond = new EntityEcaCondition(element, false, true);
                conditions.add(ecaCond);
            } else if ("action".equals(element.getNodeName())) {
                actionsAndSets.add(new EntityEcaAction(element));
            } else if ("set".equals(element.getNodeName())) {
                actionsAndSets.add(new EntityEcaSetField(element));
            } else {
                Debug.logWarning("Invalid eca child element " + element.getNodeName(), MODULE);
            }
        }
        conditions.trimToSize();
        this.conditions = Collections.unmodifiableList(conditions);
        actionsAndSets.trimToSize();
        this.actionsAndSets = Collections.unmodifiableList(actionsAndSets);
        if (Debug.verboseOn()) {
            Debug.logVerbose("Conditions: " + conditions, MODULE);
            Debug.logVerbose("actions and sets (intermixed): " + actionsAndSets, MODULE);
        }
    }

    /**
     * {@return the name of the entity the rule applies to}
     */
    public String getEntityName() {
        return this.entityName;
    }

    /**
     * {@return the operations the rule fires on, as written in the {@code operation} attribute}
     */
    public String getOperationName() {
        return this.operationName;
    }

    /**
     * {@return the event the rule fires at, as written in the {@code event} attribute}
     */
    public String getEventName() {
        return this.eventName;
    }

    /**
     * {@return whether the rule also fires when the entity operation failed}
     */
    public boolean getRunOnError() {
        return this.runOnError;
    }

    /**
     * {@return the rule's {@link EntityEcaAction} and {@link EntityEcaSetField} children, unmodifiable, in document order}
     */
    public List<Object> getActionsAndSets() {
        return this.actionsAndSets;
    }

    /**
     * {@return the rule's conditions, unmodifiable}
     */
    public List<EntityEcaCondition> getConditions() {
        return this.conditions;
    }

    /**
     * Evaluates the rule for an entity operation and, when it is enabled, matches the operation and all its conditions
     * are true, runs its actions and sets in order. Condition fields missing from the value are first loaded from the
     * database into it. Each service runs at most once per {@code actionsRun} set, so several matching rules give
     * OR logic without repeated calls.
     * @param currentOperation the operation being performed, such as {@code create}, {@code store} or {@code remove}
     * @param dctx the dispatch context used to evaluate conditions and run services
     * @param value the entity value being operated on
     * @param isError whether the operation failed; the rule is skipped then unless {@code run-on-error} is true
     * @param actionsRun the names of the services already run for this event, updated by this call
     * @throws GenericEntityException if loading the missing fields, evaluating a condition or running an action
     *     fails in a way that aborts the operation
     */
    public void eval(String currentOperation, DispatchContext dctx, GenericEntity value, boolean isError, Set<String> actionsRun)
            throws GenericEntityException {
        if (!enabled) {
            Debug.logInfo("Entity ECA [" + this.entityName + "] on [" + this.eventName + "] is disabled; not running.", MODULE);
            return;
        }

        //Debug.logInfo("eval eeca rule: operation=" + currentOperation + ", in event=" + this.eventName + ", on entity=" + this.entityName
        // + ", for value=" + value, MODULE);
        if (isError && !this.runOnError) {
            return;
        }

        if (!"any".equals(this.operationName) && this.operationName.indexOf(currentOperation) == -1) {
            return;
        }
        // Are fields tested in a condition missing? If so, we need to load them
        List<String> fieldsToLoad = new ArrayList<>();
        for (String conditionFieldName : conditionFieldNames) {
            if (value.get(conditionFieldName) == null) {
                fieldsToLoad.add(conditionFieldName);
            }
        }

        if (!fieldsToLoad.isEmpty()) {
            Delegator delegator = dctx.getDelegator();
            GenericValue oldValue = EntityQuery.use(delegator).from(entityName).where(value.getPrimaryKey()).queryOne();
            if (UtilValidate.isNotEmpty(oldValue)) {
                for (String fieldName : fieldsToLoad) {
                    value.put(fieldName, oldValue.get(fieldName));
                }
            }
        }

        Map<String, Object> context = new HashMap<>();
        context.putAll(value);

        boolean allCondTrue = true;
        for (EntityEcaCondition ec: conditions) {
            if (!ec.eval(dctx, value, context)) {
                allCondTrue = false;
                break;
            }
        }

        if (allCondTrue) {
            for (Object actionOrSet: actionsAndSets) {
                if (actionOrSet instanceof EntityEcaAction) {
                    EntityEcaAction ea = (EntityEcaAction) actionOrSet;
                    // in order to enable OR logic without multiple calls to the given service,
                    //only execute a given service name once per service call phase
                    if (actionsRun.add(ea.getServiceName())) {
                        if (Debug.infoOn()) {
                            Debug.logInfo("Running Entity ECA Service: " + ea.getServiceName() + ", triggered by rule on Entity: "
                                    + value.getEntityName(), MODULE);
                        }
                        ea.runAction(dctx, context, value);
                    }
                } else {
                    EntityEcaSetField sf = (EntityEcaSetField) actionOrSet;
                    sf.eval(context);
                }
            }
        }
    }

    /**
     * @deprecated Not thread-safe, no replacement.
     * @param enabled whether the rule should run
     */
    @Deprecated
    public void setEnabled(boolean enabled) {
        this.enabled = enabled;
    }

    /**
     * {@return whether the rule runs at all}
     */
    public boolean isEnabled() {
        return this.enabled;
    }

    @Override
    public int hashCode() {
        final int prime = 31;
        int result = 1;
        result = prime * result + ((entityName == null) ? 0 : entityName.hashCode());
        result = prime * result + ((operationName == null) ? 0 : operationName.hashCode());
        result = prime * result + ((eventName == null) ? 0 : eventName.hashCode());
        result = prime * result + ((actionsAndSets == null) ? 0 : actionsAndSets.hashCode());
        result = prime * result + ((conditions == null) ? 0 : conditions.hashCode());
        result = prime * result + ((conditionFieldNames == null) ? 0 : conditionFieldNames.hashCode());
        result = prime * result + (enabled ? 1231 : 1237);
        result = prime * result + (runOnError ? 1231 : 1237);
        return result;
    }

    @Override
    public boolean equals(Object obj) {
        if (obj instanceof EntityEcaRule) {
            EntityEcaRule other = (EntityEcaRule) obj;
            if (!Objects.equals(this.entityName, other.entityName)) {
                return false;
            }
            if (!Objects.equals(this.operationName, other.operationName)) {
                return false;
            }
            if (!Objects.equals(this.eventName, other.eventName)) {
                return false;
            }
            if (!this.conditions.equals(other.conditions)) {
                return false;
            }
            if (!this.actionsAndSets.equals(other.actionsAndSets)) {
                return false;
            }
            if (!this.conditionFieldNames.equals(other.conditionFieldNames)) {
                return false;
            }

            if (this.runOnError != other.runOnError) {
                return false;
            }

            return true;
        } else {
            return false;
        }
    }

    @Override
    public String toString() {
        return "EntityEcaRule:" + this.entityName + ":" + this.operationName + ":" + this.eventName + ":runOnError=" + this.runOnError
                + ":enabled=" + this.enabled + ":conditions=" + this.conditions + ":actionsAndSets=" + this.actionsAndSets + ":conditionFieldNames"
                + this.conditionFieldNames;
    }
}
