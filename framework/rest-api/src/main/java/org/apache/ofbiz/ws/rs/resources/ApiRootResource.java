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
package org.apache.ofbiz.ws.rs.resources;

import org.apache.ofbiz.ws.rs.util.RestApiUtil;
import org.glassfish.jersey.server.model.Resource;
import org.glassfish.jersey.server.model.ResourceMethod;

import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.Application;
import jakarta.ws.rs.core.Context;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;

/**
 * JAX-RS resource at the root of the REST API that lists the annotated resources of the application.
 */
@Path("/")
@SuppressWarnings({"unchecked", "rawtypes"})
public class ApiRootResource {

    /**
     * Returns a JSON document describing all available REST resources in the
     * current application.
     *
     * <p>The output includes each resource path and the HTTP methods supported
     * by each endpoint.</p>
     *
     * @param application the JAX-RS application containing registered classes
     * @param request the current HTTP servlet request, used to determine the base URL
     * @return a JSON response containing all discovered REST resources
     */
    @GET
    @Produces(MediaType.APPLICATION_JSON)
    public Response listAllResources(@Context Application application, @Context HttpServletRequest request) {
        String basePath = request.getRequestURL().toString();

        ObjectNode root = JsonNodeFactory.instance.objectNode();
        ArrayNode resources = JsonNodeFactory.instance.arrayNode();
        root.set("resources", resources);
        for (Class<?> aClass : application.getClasses()) {
            if (isAnnotatedResourceClass(aClass)) {
                Resource resource = Resource.from(aClass);
                ObjectNode resourceNode = JsonNodeFactory.instance.objectNode();
                String uriPrefix = resource.getPath();
                for (ResourceMethod srm : resource.getResourceMethods()) {
                    addTo(resourceNode, uriPrefix, srm, joinUri(basePath, uriPrefix));
                }
                resources.add(resourceNode);
            }
        }
        return RestApiUtil.success("OFBiz Resources.", root);
    }

    private void addTo(ObjectNode resourceNode, String uriPrefix, ResourceMethod srm, String path) {
        if (resourceNode.get(uriPrefix) == null) {
            ObjectNode inner = JsonNodeFactory.instance.objectNode();
            inner.put("path", path);
            inner.set("verbs", JsonNodeFactory.instance.arrayNode());
            resourceNode.set(uriPrefix, inner);
        }
        ArrayNode arrayNode = (ArrayNode) resourceNode.get(uriPrefix).get("verbs");
        arrayNode.add(srm.getHttpMethod());
    }

    private boolean isAnnotatedResourceClass(Class rc) {
        if (rc.isAnnotationPresent(Path.class)) {
            return true;
        }
        for (Class i : rc.getInterfaces()) {
            if (i.isAnnotationPresent(Path.class)) {
                return true;
            }
        }
        return false;
    }

    /**
     * Joins multiple URI path segments into a single normalized URI.
     *
     * <p>This method ensures that duplicate or missing slashes between segments
     * are handled correctly.</p>
     *
     * @param parts the URI segments to join
     * @return the combined and normalized URI string
     */
    public static String joinUri(String... parts) {
        StringBuilder result = new StringBuilder();
        for (String part : parts) {
            if (result.length() > 0 && result.charAt(result.length() - 1) == '/') {
                result.setLength(result.length() - 1);
            }
            if (result.length() > 0 && !part.startsWith("/")) {
                result.append('/');
            }
            result.append(part);
        }
        return result.toString();
    }
}
