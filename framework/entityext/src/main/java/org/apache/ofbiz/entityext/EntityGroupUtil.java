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
package org.apache.ofbiz.entityext;

import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedList;
import java.util.List;
import java.util.Set;

import org.apache.ofbiz.entity.Delegator;
import org.apache.ofbiz.entity.GenericEntityException;
import org.apache.ofbiz.entity.GenericValue;
import org.apache.ofbiz.entity.model.ModelEntity;
import org.apache.ofbiz.entity.model.ModelViewEntity;
import org.apache.ofbiz.entity.util.EntityQuery;

/**
 * EntityEcaUtil
 */
public final class EntityGroupUtil {

    private EntityGroupUtil() { }

    /**
     * Returns the names of the entities selected by the {@code EntityGroupEntry} records of an entity group. A group
     * with no entries selects every entity; view entities are never returned.
     * @param entityGroupId the {@code EntityGroup} whose entries select the entities
     * @param delegator the delegator
     * @param requireStampFields whether to leave out entities that lack either of the two update stamp fields
     * @return the entity names
     * @throws GenericEntityException if the group entries or the entity model cannot be read
     */
    public static Set<String> getEntityNamesByGroup(String entityGroupId, Delegator delegator, boolean requireStampFields)
            throws GenericEntityException {
        Set<String> entityNames = new HashSet<>();

        List<GenericValue> entitySyncGroupIncludes = EntityQuery.use(delegator).from("EntityGroupEntry").where("entityGroupId", entityGroupId)
                .queryList();
        List<ModelEntity> modelEntities = getModelEntitiesFromRecords(entitySyncGroupIncludes, delegator, requireStampFields);
        for (ModelEntity modelEntity: modelEntities) {
            entityNames.add(modelEntity.getEntityName());
        }

        return entityNames;
    }

    /**
     * Returns the names of the entities selected by the include rules of an EntitySync, its EntitySyncInclude and
     * EntitySyncIncludeGroup records. Only entities with both update stamp fields are returned.
     * @param entitySyncId the EntitySync to read the include rules from
     * @param delegator the delegator
     * @return the entity names, empty when the EntitySync does not exist
     * @throws GenericEntityException if the EntitySync or its include rules cannot be read
     */
    public static Set<String> getEntityNamesByEntitySync(String entitySyncId, Delegator delegator) throws GenericEntityException {
        Set<String> entityNames = new HashSet<>();
        GenericValue entitySync = EntityQuery.use(delegator).from("EntitySync").where("entitySyncId", entitySyncId).queryOne();
        if (entitySync == null) {
            return entityNames;
        }
        List<GenericValue> entitySyncIncludes = entitySync.getRelated("EntitySyncInclude", null, null, false);
        entitySyncIncludes.addAll(entitySync.getRelated("EntitySyncInclGrpDetailView", null, null, false));
        for (ModelEntity modelEntity: getModelEntitiesFromRecords(entitySyncIncludes, delegator, true)) {
            entityNames.add(modelEntity.getEntityName());
        }
        return entityNames;
    }

    /**
     * Returns the model entities, other than view entities, that a list of include rules selects. Each rule matches
     * an entity by name or by package prefix in its {@code entityOrPackage} field; an entity is selected when an
     * {@code ESIA_ALWAYS} rule matches it, or when an {@code ESIA_INCLUDE} rule matches it and no {@code ESIA_EXCLUDE}
     * rule does. An empty rule list selects every entity.
     * @param entityGroupEntryValues the include rules, such as {@code EntityGroupEntry} or {@code EntitySyncInclude}
     *     records, each with {@code entityOrPackage} and {@code applEnumId} fields
     * @param delegator the delegator whose entity model is searched
     * @param requireStampFields whether to leave out entities that lack either of the two update stamp fields
     * @return the selected model entities
     * @throws GenericEntityException if the entity model cannot be read
     */
    public static List<ModelEntity> getModelEntitiesFromRecords(List<GenericValue> entityGroupEntryValues, Delegator delegator,
                                                                boolean requireStampFields) throws GenericEntityException {
        List<ModelEntity> entityModelToUseList = new LinkedList<>();

        for (String entityName: delegator.getModelReader().getEntityNames()) {
            ModelEntity modelEntity = delegator.getModelEntity(entityName);

            // if view-entity, throw it out
            if (modelEntity instanceof ModelViewEntity) {
                continue;
            }

            // if it doesn't have either or both of the two update stamp fields, throw it out
            if (requireStampFields && (!modelEntity.isField(ModelEntity.STAMP_FIELD) || !modelEntity.isField(ModelEntity.STAMP_TX_FIELD))) {
                continue;
            }

            // if there are no includes records, always include; otherwise check each one to make sure at least one matches
            if (entityGroupEntryValues.isEmpty()) {
                entityModelToUseList.add(modelEntity);
            } else {
                // we have different types of include applications: ESIA_INCLUDE, ESIA_EXCLUDE, ESIA_ALWAYS
                // if we find an always we can break right there because this will always be include regardless of excludes, etc
                // if we find an include or exclude we have to finish going through the rest of them just in case there is something
                // that overrides it (ie an exclude for an include or an always for an exclude)
                boolean matchesInclude = false;
                boolean matchesExclude = false;
                boolean matchesAlways = false;
                Iterator<GenericValue> entitySyncIncludeIter = entityGroupEntryValues.iterator();
                while (entitySyncIncludeIter.hasNext()) {
                    GenericValue entitySyncInclude = entitySyncIncludeIter.next();
                    String entityOrPackage = entitySyncInclude.getString("entityOrPackage");
                    boolean matches = false;
                    if (entityName.equals(entityOrPackage)) {
                        matches = true;
                    } else if (modelEntity.getPackageName().startsWith(entityOrPackage)) {
                        matches = true;
                    }

                    if (matches) {
                        if ("ESIA_INCLUDE".equals(entitySyncInclude.getString("applEnumId"))) {
                            matchesInclude = true;
                        } else if ("ESIA_EXCLUDE".equals(entitySyncInclude.getString("applEnumId"))) {
                            matchesExclude = true;
                        } else if ("ESIA_ALWAYS".equals(entitySyncInclude.getString("applEnumId"))) {
                            matchesAlways = true;
                            break;
                        }
                    }
                }

                if (matchesAlways || (matchesInclude && !matchesExclude)) {
                    // make sure this log message is not checked in uncommented:
                    //Debug.logInfo("Adding [" + modelEntity.getEntityName() + "] to list of Entities to sync", MODULE);
                    entityModelToUseList.add(modelEntity);
                }
            }
        }

        return entityModelToUseList;
    }
}
