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
package org.apache.ofbiz.ws.rs.model;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;

import javax.xml.parsers.ParserConfigurationException;

import org.apache.ofbiz.base.util.Debug;
import org.apache.ofbiz.base.util.UtilValidate;
import org.apache.ofbiz.base.util.UtilXml;
import org.w3c.dom.Element;
import org.xml.sax.SAXException;

/**
 * Reads the {@code *.rest.xml} files that define REST resources into {@link ModelApi} objects.
 */
public final class ModelApiReader {
    private static final String MODULE = ModelApiReader.class.getName();

    private ModelApiReader() {

    }

    /**
     * Parses the given {@code *.rest.xml} file and returns a fully populated
     * {@link ModelApi} instance including all nested resources and operations.
     *
     * @param apiDef the {@code *.rest.xml} file to parse.
     * @return the parsed {@link ModelApi}, or {@code null} if the file could
     *         not be read or parsed
     */
    public static ModelApi getModelApi(final File apiDef) {
        Element docElement;
        try {
            docElement = UtilXml.readXmlDocument(new FileInputStream(apiDef), true, "REST API file", true)
                    .getDocumentElement();
        } catch (SAXException | ParserConfigurationException | IOException e) {
            e.printStackTrace();
            throw new RuntimeException("Failed to parse REST API definition: " + apiDef, e);
        }
        docElement.normalize();
        ModelApi api = new ModelApi();

        api.setDisplayName(UtilXml.checkEmpty(docElement.getAttribute("displayName")).intern());
        api.setName(UtilXml.checkEmpty(docElement.getAttribute("name")).intern());
        api.setDescription(UtilXml.checkEmpty(docElement.getAttribute("description")).intern());
        api.setApiGroupPath(UtilXml.checkEmpty(docElement.getAttribute("apiGroupPath")).intern());
        api.setPublish(parseBooleanDefaultTrue(docElement.getAttribute("publish")));
        for (Element resourceEle : UtilXml.childElementList(docElement, "resource")) {
            createModelResource(resourceEle, api);
        }
        for (Element mappingEle : UtilXml.childElementList(docElement, "mapping")) {
            createModelMapping(mappingEle, api);
        }
        return api;
    }

    private static void createModelMapping(Element mappingEle, ModelApi modelApi) {
        ModelMapping mapping = new ModelMapping().name(UtilXml.checkEmpty(mappingEle.getAttribute("name")).intern()).className(UtilXml.checkEmpty(
                mappingEle.getAttribute("className")).intern());
        modelApi.addMapping(mapping);
    }

    private static void createModelResource(Element resourceEle, ModelApi api) {
        ModelResource resource = buildResource(resourceEle);
        createOperations(resourceEle, resource);

        // recursive children
        for (Element nestedResourceEle : UtilXml.childElementList(resourceEle, "resource")) {
            createModelResource(nestedResourceEle, resource);
        }

        Debug.logInfo(resource.toString(), MODULE);
        api.addResource(resource);
    }

    private static void createModelResource(Element resourceEle, ModelResource parentResource) {
        ModelResource resource = buildResource(resourceEle);
        createOperations(resourceEle, resource);

        for (Element nestedResourceEle : UtilXml.childElementList(resourceEle, "resource")) {
            createModelResource(nestedResourceEle, resource);
        }

        Debug.logInfo(resource.toString(), MODULE);
        parentResource.addSubResource(resource);
    }
    private static ModelResource buildResource(Element resourceEle) {
        return new ModelResource()
                .name(UtilXml.checkEmpty(resourceEle.getAttribute("name")).intern())
                .description(UtilXml.checkEmpty(resourceEle.getAttribute("description")).intern())
                .displayName(UtilXml.checkEmpty(resourceEle.getAttribute("displayName")).intern())
                .path(UtilXml.checkEmpty(resourceEle.getAttribute("path")).intern())
                .publish(parseBooleanDefaultTrue(resourceEle.getAttribute("publish")))
                .auth(parseBooleanDefaultTrue(resourceEle.getAttribute("auth")))
                .primaryPermission(UtilXml.checkEmpty(resourceEle.getAttribute("primaryPermission")).intern())
                .mainAction(UtilXml.checkEmpty(resourceEle.getAttribute("mainAction")).intern())
                .customHeaders(UtilXml.checkEmpty(resourceEle.getAttribute("customHeaders")).intern());
    }

    private static void createOperations(Element resourceEle, ModelResource resource) {
        for (Element operationEle : UtilXml.childElementList(resourceEle, "operation")) {
            Element serviceEle = UtilXml.firstChildElement(operationEle, "service");
            if (!UtilValidate.isEmpty(serviceEle)) {
                String serviceName = UtilXml.checkEmpty(serviceEle.getAttribute("name")).intern();
                ModelOperation op = new ModelOperation()
                        .path(UtilXml.checkEmpty(operationEle.getAttribute("path")).intern())
                        .verb(UtilXml.checkEmpty(operationEle.getAttribute("verb")).intern()).service(serviceName)
                        .produces(UtilXml.checkEmpty(operationEle.getAttribute("produces")).intern())
                        .consumes(UtilXml.checkEmpty(operationEle.getAttribute("consumes")).intern())
                        .description(UtilXml.checkEmpty(operationEle.getAttribute("description")).intern())
                        .auth(parseBooleanDefaultTrue(operationEle.getAttribute("auth")))
                        .primaryPermission(UtilXml.checkEmpty(operationEle.getAttribute("primaryPermission"),
                                resourceEle.getAttribute("primaryPermission")).intern())
                        .mainAction(UtilXml.checkEmpty(operationEle.getAttribute("mainAction"),
                                resourceEle.getAttribute("mainAction")).intern())
                        .addApiResponses(UtilXml.checkEmpty(operationEle.getAttribute("addApiResponses")).intern())
                        .customHeaders(UtilXml.checkEmpty(operationEle.getAttribute("customHeaders"),
                                resourceEle.getAttribute("customHeaders")).intern());
                createQueryParams(operationEle, op);
                createExamples(operationEle, op);
                resource.addOperation(op);
            } else {
                Debug.logWarning("Error during creation of ModelApi, due to missing 'service' Attribute in ApiModelXml for"
                        + "ModelResource [%s]", MODULE, resource.getName());
            }
        }
    }


    /**
     * Parses an {@code xs:boolean}-typed attribute that {@code rest-api.xsd} declares with
     * {@code default="true"} (currently {@code publish} and {@code auth}). DOM's
     * {@code Element.getAttribute} returns {@code ""} for an attribute that is absent from the
     * source XML, so the omitted case must be defaulted explicitly rather than handed to
     * {@link Boolean#parseBoolean(String)}, which would otherwise resolve it to {@code false}.
     *
     * @param attributeValue the raw attribute value, or {@code ""} if the attribute was omitted
     * @return {@code true} if the attribute was omitted or explicitly {@code "true"}; {@code false} otherwise
     */
    private static boolean parseBooleanDefaultTrue(String attributeValue) {
        String value = UtilXml.checkEmpty(attributeValue).intern();
        return value.isEmpty() || Boolean.parseBoolean(value);
    }

    private static void createQueryParams(Element operationEle, ModelOperation operation) {
        for (Element queryParamEle : UtilXml.childElementList(operationEle, "queryParam")) {
            ModelQueryParam qp = new ModelQueryParam()
                    .name(UtilXml.checkEmpty(queryParamEle.getAttribute("name")).intern())
                    .type(UtilXml.checkEmpty(queryParamEle.getAttribute("type")).intern())
                    .description(UtilXml.checkEmpty(queryParamEle.getAttribute("description")).intern());
            operation.addQueryParam(qp);
        }
    }

    private static void createExamples(Element operationEle, ModelOperation operation) {
        for (Element queryParamEle : UtilXml.childElementList(operationEle, "example")) {
            ModelExample example = new ModelExample()
                    .type(UtilXml.checkEmpty(queryParamEle.getAttribute("type")).intern())
                    .code(UtilXml.checkEmpty(queryParamEle.getAttribute("code")).intern())
                    .exampleText(UtilXml.checkEmpty(queryParamEle.getTextContent()).intern());
            operation.addExample(example);
        }
    }

}
