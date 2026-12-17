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
package org.apache.ofbiz.webtools.labelmanager;

import java.io.File;
import java.io.IOException;
import java.net.MalformedURLException;
import java.util.Collection;
import java.util.LinkedList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;

import javax.xml.parsers.ParserConfigurationException;

import org.apache.ofbiz.base.component.ComponentConfig;
import org.apache.ofbiz.base.component.ComponentConfig.ClasspathInfo;
import org.apache.ofbiz.base.util.Debug;
import org.apache.ofbiz.base.util.FileUtil;
import org.apache.ofbiz.base.util.GeneralException;
import org.apache.ofbiz.base.util.UtilCodec;
import org.apache.ofbiz.base.util.UtilValidate;
import org.apache.ofbiz.base.util.UtilXml;
import org.w3c.dom.Comment;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.Node;
import org.xml.sax.SAXException;

/**
 * Finds and loads the UI labels of all components for the webtools label manager. The component names and label files
 * are looked up once and shared; each instance holds the labels loaded by its own searches.
 */
public final class LabelManagerFactory {

    private static final String MODULE = LabelManagerFactory.class.getName();
    /**
     * Separator between the label key and the file name in the keys of {@link #getLabels()}.
     */
    public static final String KEY_SEPARATOR = "#";

    private static Set<String> componentNamesFound = null;
    private static Map<String, LabelFile> filesFound = null;

    private Map<String, LabelInfo> labels = new TreeMap<>();
    private Set<String> localesFound = new TreeSet<>();
    private List<LabelInfo> duplicatedLocalesLabelsList = new LinkedList<>();

    /**
     * Creates an empty factory, first looking up the components and their label files if that has not been done yet.
     * @return a new factory without labels
     * @throws IOException if searching for the label files fails
     */
    public static synchronized LabelManagerFactory getInstance() throws IOException {
        if (componentNamesFound == null) {
            loadComponentNames();
        }
        if (filesFound == null) {
            loadLabelFiles();
        }
        return new LabelManagerFactory();
    }

    private LabelManagerFactory() { }

    /**
     * Looks up the names of all loaded components and replaces the shared set of component names.
     */
    protected static void loadComponentNames() {
        componentNamesFound = new TreeSet<>();
        Collection<ComponentConfig> componentConfigs = ComponentConfig.getAllComponents();
        for (ComponentConfig componentConfig : componentConfigs) {
            componentNamesFound.add(componentConfig.getComponentName());
        }
    }

    /**
     * Looks up the XML files with a {@code resource} root element in the classpath directories of all components and
     * replaces the shared map of label files. The map is keyed by file name, so of several files with the same name only the
     * last one found is kept.
     * @throws IOException if searching for the files fails
     */
    protected static void loadLabelFiles() throws IOException {
        filesFound = new TreeMap<>();
        List<ClasspathInfo> cpInfos = ComponentConfig.getAllClasspathInfos();
        for (ClasspathInfo cpi : cpInfos) {
            if (ClasspathInfo.Type.DIR == cpi.type()) {
                List<File> resourceFiles = FileUtil.findXmlFiles(cpi.location().toString(), null, "resource", null);
                for (File resourceFile : resourceFiles) {
                    filesFound.put(resourceFile.getName(),
                            new LabelFile(resourceFile, cpi.componentConfig().getComponentName()));
                }
            }
        }
    }

    /**
     * Loads the labels of the matching label files into this factory, adding to those already loaded. Only the component and
     * the file name select files; the key and the locale are not used as filters. Nothing is loaded when all four criteria
     * are empty, as that would load every label of the project.
     * @param component the component name, or empty for any component
     * @param fileName the label file name, or empty for any file
     * @param key a label key; it only counts as a criterion being given
     * @param locale a locale; it only counts as a criterion being given
     * @param onlyNotUsedLabels whether to skip labels whose key has a form that is usually built at run time, such as
     *     entity field descriptions, because a search for references cannot find their use
     * @throws MalformedURLException if the path of a label file cannot be converted to a URL
     * @throws SAXException if a label file is not well-formed
     * @throws ParserConfigurationException if the XML parser cannot be created
     * @throws IOException if a label file cannot be read
     * @throws GeneralException if an {@code xml:lang} attribute separates language and country with an underscore
     */
    public void findMatchingLabels(String component, String fileName, String key, String locale, boolean onlyNotUsedLabels)
            throws MalformedURLException, SAXException, ParserConfigurationException, IOException, GeneralException {
        if (UtilValidate.isEmpty(component) && UtilValidate.isEmpty(fileName) && UtilValidate.isEmpty(key) && UtilValidate.isEmpty(locale)) {
            // Important! Don't allow unparameterized queries - doing so will result in loading the entire project into memory
            return;
        }
        for (LabelFile fileInfo : filesFound.values()) {
            if (UtilValidate.isNotEmpty(component) && !component.equals(fileInfo.getComponentName())) {
                continue;
            }
            if (UtilValidate.isNotEmpty(fileName) && !fileName.equals(fileInfo.getFileName())) {
                continue;
            }
            if (Debug.infoOn()) {
                Debug.logInfo("Current file : " + fileInfo.getFileName(), MODULE);
            }
            Document resourceDocument = UtilXml.readXmlDocument(fileInfo.getFile().toURI().toURL(), false);
            Element resourceElem = resourceDocument.getDocumentElement();
            String labelKeyComment = "";
            for (Node propertyNode : UtilXml.childNodeList(resourceElem.getFirstChild())) {
                if (propertyNode instanceof Element) {
                    Element propertyElem = (Element) propertyNode;
                    String labelKey = UtilCodec.canonicalize(propertyElem.getAttribute("key"));
                    if (onlyNotUsedLabels
                            && (labelKey.contains(".description.")
                                    || labelKey.contains(".transitionName.")
                                    || labelKey.contains(".partyRelationshipName.")
                                    || labelKey.contains(".geoName.")
                                    || labelKey.contains(".categoryName.")
                                    || labelKey.contains("FieldDescription.")
                                    || labelKey.contains("TemporalExpression_")
                                    || labelKey.contains(".portalPageName.")
                                    || labelKey.contains("ProductStoreGroup.productStoreGroupName.NA")
                                    || labelKey.contains("week.")
                                    || labelKey.contains("second.")
                                    || labelKey.contains("hour.")
                                    || labelKey.contains("millisecond.")
                                    || labelKey.contains("service.")
                                    || labelKey.contains("check.")
                                    || (labelKey.length() == 2) // These are languages Ids
                                    || labelKey.contains("pt_") // These are languages Ids
                                    || labelKey.contains("en_"))) {
                        continue; // OFBIZ-8154 WIP
                    }
                    String labelComment = "";
                    for (Node valueNode : UtilXml.childNodeList(propertyElem.getFirstChild())) {
                        if (valueNode instanceof Element) {
                            Element valueElem = (Element) valueNode;
                            // No longer supporting old way of specifying xml:lang value.
                            // Old way: en_AU, new way: en-AU
                            String localeName = valueElem.getAttribute("xml:lang");
                            if (localeName.contains("_")) {
                                GeneralException e = new GeneralException("Confusion in labels with the separator used between languages and"
                                        + "countries. Please use a dash instead of an underscore.");
                                throw e;
                            }
                            String labelValue = UtilCodec.canonicalize(UtilXml.nodeValue(valueElem.getFirstChild()));
                            LabelInfo label = labels.get(labelKey + KEY_SEPARATOR + fileInfo.getFileName());

                            if (UtilValidate.isEmpty(label)) {
                                label = new LabelInfo(labelKey, labelKeyComment, fileInfo.getFileName(), localeName, labelValue, labelComment);
                                labels.put(labelKey + KEY_SEPARATOR + fileInfo.getFileName(), label);
                            } else {
                                if (label.setLabelValue(localeName, labelValue, labelComment, false)) {
                                    duplicatedLocalesLabelsList.add(label);
                                }
                            }
                            localesFound.add(localeName);
                            labelComment = "";
                        } else if (valueNode instanceof Comment) {
                            labelComment = labelComment + UtilCodec.canonicalize(valueNode.getNodeValue());
                        }
                    }
                    labelKeyComment = "";
                } else if (propertyNode instanceof Comment) {
                    labelKeyComment = labelKeyComment + UtilCodec.canonicalize(propertyNode.getNodeValue());
                }
            }
        }
    }

    /**
     * Returns a label file by name.
     * @param fileName the file name, without its path
     * @return the label file, or {@code null} when there is none with that name
     */
    public LabelFile getLabelFile(String fileName) {
        return filesFound.get(fileName);
    }

    /**
     * {@return the loaded labels, modifiable, keyed by label key, {@link #KEY_SEPARATOR} and file name}
     */
    public Map<String, LabelInfo> getLabels() {
        return labels;
    }

    /**
     * {@return a copy of the set of locales found in the label files loaded so far}
     */
    public Set<String> getLocalesFound() {
        return new TreeSet<>(localesFound);
    }

    /**
     * Returns the label files of all components. {@link #getInstance()} must have been called before.
     * @return the label files, ordered by file name
     */
    public static Collection<LabelFile> getFilesFound() {
        return filesFound.values();
    }

    /**
     * {@return the names of all components, or {@code null} before the first call of {@link #getInstance()}}
     */
    public static Set<String> getComponentNamesFound() {
        return componentNamesFound;
    }

    /**
     * {@return the keys of {@link #getLabels()}, as a view that follows changes to that map}
     */
    public Set<String> getLabelsList() {
        return labels.keySet();
    }

    /**
     * {@return the number of entries in {@link #getDuplicatedLocalesLabelsList()}}
     */
    public int getDuplicatedLocalesLabels() {
        return duplicatedLocalesLabelsList.size();
    }

    /**
     * {@return the labels that define a locale more than once, with one entry for each repeated value}
     */
    public List<LabelInfo> getDuplicatedLocalesLabelsList() {
        return duplicatedLocalesLabelsList;
    }

    /**
     * Sets the values and comments of a label for several locales, creating the label when none is given. Only the loaded
     * labels change, not the label file. A locale with neither a value nor a comment is skipped, and one with only a comment
     * loses its value.
     * @param localeNames the locales to set
     * @param localeValues the values, in the order of {@code localeNames}
     * @param localeComments the comments, in the order of {@code localeNames}, or empty for none
     * @param label the label to update, or {@code null} to create one
     * @param key the key of a new label
     * @param keyComment the comment of the label
     * @param fileName the label file name of a new label
     * @return the number of locales that had a value or a comment
     */
    public int updateLabelValue(List<String> localeNames, List<String> localeValues, List<String> localeComments, LabelInfo label, String key,
                                String keyComment, String fileName) {
        int notEmptyLabels = 0;
        for (int i = 0; i < localeNames.size(); i++) {
            String localeName = localeNames.get(i);
            String localeValue = localeValues.get(i);
            String localeComment = null;
            if (UtilValidate.isNotEmpty(localeComments)) localeComment = localeComments.get(i);
            if (UtilValidate.isNotEmpty(localeValue) || UtilValidate.isNotEmpty(localeComment)) {
                if (label == null) {
                    try {
                        label = new LabelInfo(key, keyComment, fileName, localeName, localeValue, localeComment);
                        labels.put(key + KEY_SEPARATOR + fileName, label);
                    } catch (Exception e) {
                        Debug.logError(e, MODULE);
                    }
                } else {
                    label.setLabelKeyComment(keyComment);
                }
                if (label != null) {
                    label.setLabelValue(localeName, localeValue, localeComment, true);
                    notEmptyLabels++;
                }
            }
        }
        return notEmptyLabels;
    }
}
