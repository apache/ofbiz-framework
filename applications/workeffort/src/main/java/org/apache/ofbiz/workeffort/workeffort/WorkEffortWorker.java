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

package org.apache.ofbiz.workeffort.workeffort;

import java.util.HashSet;
import java.util.LinkedList;
import java.util.List;
import java.util.Set;

import org.apache.ofbiz.base.util.Debug;
import org.apache.ofbiz.base.util.UtilValidate;
import org.apache.ofbiz.entity.Delegator;
import org.apache.ofbiz.entity.GenericEntityException;
import org.apache.ofbiz.entity.GenericValue;
import org.apache.ofbiz.entity.util.EntityQuery;


/** WorkEffortWorker - Work Effort worker class. */
public final class WorkEffortWorker {

    private static final String MODULE = WorkEffortWorker.class.getName();

    private WorkEffortWorker() { }

    /**
     * Returns the {@code WorkEffortAssoc} records of a given type below a work effort, walking from
     * {@code workEffortIdFrom} to {@code workEffortIdTo}; see {@link #getLowestLevelWorkEfforts(Delegator, String, String, String, String)}.
     * @param delegator the delegator used to read {@code WorkEffortAssoc}
     * @param workEffortId the work effort to start from
     * @param workEffortAssocTypeId the {@code WorkEffortAssocType} to follow
     * @return the association records found, empty when there is none or they cannot be read
     */
    public static List<GenericValue> getLowestLevelWorkEfforts(Delegator delegator, String workEffortId, String workEffortAssocTypeId) {
        return getLowestLevelWorkEfforts(delegator, workEffortId, workEffortAssocTypeId, "workEffortIdFrom", "workEffortIdTo");
    }

    /**
     * Returns the {@code WorkEffortAssoc} records of a given type below a work effort, at every level, read through the
     * entity cache without date filtering. Each level follows the associations whose {@code left} field is the
     * {@code right} field of the level above. The records are returned, not the {@code WorkEffort} values they point to;
     * a read error is logged and the records found so far are returned.
     * @param delegator the delegator used to read {@code WorkEffortAssoc}
     * @param workEffortId the work effort to start from
     * @param workEffortAssocTypeId the {@code WorkEffortAssocType} to follow
     * @param left the field holding the parent side, {@code workEffortIdFrom} when null
     * @param right the field holding the child side, {@code workEffortIdTo} when null
     * @return the association records found, empty when there is none
     */
    public static List<GenericValue> getLowestLevelWorkEfforts(Delegator delegator, String workEffortId, String workEffortAssocTypeId,
                                                               String left, String right) {
        if (left == null) {
            left = "workEffortIdFrom";
        }
        if (right == null) {
            right = "workEffortIdTo";
        }

        List<GenericValue> workEfforts = new LinkedList<>();
        try {
            List<GenericValue> childWEAssocsLevelFirst = EntityQuery.use(delegator).from("WorkEffortAssoc").where(left, workEffortId,
                    "workEffortAssocTypeId", workEffortAssocTypeId).cache(true).queryList();
            for (GenericValue childWEAssocLevelFirst : childWEAssocsLevelFirst) {
                List<GenericValue> childWEAssocsLevelNext = EntityQuery.use(delegator).from("WorkEffortAssoc").where(left,
                        childWEAssocLevelFirst.get(right), "workEffortAssocTypeId", workEffortAssocTypeId).cache(true).queryList();
                while (UtilValidate.isNotEmpty(childWEAssocsLevelNext)) {
                    List<GenericValue> tempWorkEffortList = new LinkedList<>();
                    for (GenericValue childWEAssocLevelNext : childWEAssocsLevelNext) {
                        List<GenericValue> childWEAssocsLevelNth = EntityQuery.use(delegator).from("WorkEffortAssoc").where(left,
                                childWEAssocLevelNext.get(right), "workEffortAssocTypeId", workEffortAssocTypeId).cache(true).queryList();
                        if (UtilValidate.isNotEmpty(childWEAssocsLevelNth)) {
                            tempWorkEffortList.addAll(childWEAssocsLevelNth);
                        }
                        workEfforts.add(childWEAssocLevelNext);
                    }
                    childWEAssocsLevelNext = tempWorkEffortList;
                }
                workEfforts.add(childWEAssocLevelFirst);
            }
        } catch (GenericEntityException e) {
            Debug.logWarning(e, MODULE);
        }
        return workEfforts;
    }

    /**
     * Removes from a list the values whose {@code workEffortId} already appeared earlier in it.
     * @param workEfforts the values to filter, changed in place; not null
     * @return the same list
     */
    public static List<GenericValue> removeDuplicateWorkEfforts(List<GenericValue> workEfforts) {
        Set<String> keys = new HashSet<>();
        Set<GenericValue> exclusions = new HashSet<>();
        for (GenericValue workEffort : workEfforts) {
            String workEffortId = workEffort.getString("workEffortId");
            if (keys.contains(workEffortId)) {
                exclusions.add(workEffort);
            } else {
                keys.add(workEffortId);
            }
        }
        workEfforts.removeAll(exclusions);
        return workEfforts;
    }
}
