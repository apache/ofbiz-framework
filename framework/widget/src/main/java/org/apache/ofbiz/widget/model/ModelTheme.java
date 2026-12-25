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
 * dedicate language governing permissions and limitations
 * under the License.
 *******************************************************************************/
package org.apache.ofbiz.widget.model;

import java.io.Serializable;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.apache.commons.lang.SerializationUtils;
import org.apache.ofbiz.base.util.Debug;
import org.apache.ofbiz.base.util.GeneralException;
import org.apache.ofbiz.base.util.ObjectType;
import org.apache.ofbiz.base.util.UtilMisc;
import org.apache.ofbiz.base.util.UtilValidate;
import org.apache.ofbiz.base.util.UtilXml;
import org.apache.ofbiz.base.util.collections.FlexibleMapAccessor;
import org.apache.ofbiz.widget.renderer.VisualTheme;
import org.w3c.dom.Element;

/**
 * Widget Theme Library - Widget model class.
 */
@SuppressWarnings("serial")
public final class ModelTheme implements Serializable {

    private static final String MODULE = ModelTheme.class.getName();
    // the name of a property that appends to a list: VT_HDR_JAVASCRIPT['add'] or VT_HDR_JAVASCRIPT[]
    private static final Pattern LIST_APPEND = Pattern.compile("^([^\\[]+)(\\['add'\\]|\\[\\])$");
    //generic properties
    private final String name;
    private final Map<String, VisualTheme> visualThemes;
    private final Integer defaultViewSize;

    // Autocomplete configuration
    // Default number of items to be displayed in lookup ajax autocompleter
    private final Integer autocompleterDefaultViewSize;
    // Default minimum number of characters an user has to type before the ajax autocompleter activates (jQuery default is 1)
    private final Integer autocompleterDefaultMinLength;
    // Default delay in milliseconds the Autocomplete waits after a keystroke to activate itself. A zero-delay makes
    // sense for local data (more responsive), but can produce a lot of load for remote data, while being less responsive.
    private final Integer autocompleterDefaultDelay;
    // Show/hide the ID field that is returned from ajax autocompleter
    private final Boolean autocompleterDisplayReturnField;

    //layer modal
    // Default position and size for lookup layered windows
    private final String lookupPosition;
    private final Integer lookupWidth;
    private final Integer lookupHeight;
    private final String lookupShowDescription;
    //Default size for layered modal windows
    private final Integer linkDefaultLayeredModalWidth;
    private final Integer linkDefaultLayeredModalHeight;
    private final Integer linkDefaultLayeredDrawerWidth;

    //dedicate theme properties
    private final Map<String, Object> themePropertiesMap;
    // the named entries of the list properties: property name (VT_HDR_JAVASCRIPT) -> entry id -> value of the entry
    private final Map<String, Map<String, String>> namedListEntries;

    //template rendering
    private final Map<String, ModelTemplate> modelTemplateMap;
    private final Map<String, String> modelCommonScreensMap;
    private final Map<String, String> modelCommonFormsMap;
    private final Map<String, String> modelCommonMenusMap;

    /**
     * Only constructor to initialize a modelTheme from xml definition
     * @param themeElement
     */
    public ModelTheme(Element themeElement) {
        this.name = themeElement.getAttribute("name");
        Map<String, VisualTheme> initVisualThemes = new HashMap<>();
        Map<String, Object> initWidgetPropertiesMap = new HashMap<>();
        Map<String, Map<String, String>> initNamedListEntries = new HashMap<>();
        Map<String, Object> initThemePropertiesMap = new HashMap<>();
        Map<String, ModelTemplate> initModelTemplateMap = new HashMap<>();
        Map<String, String> initModelCommonScreensMap = new HashMap<>();
        Map<String, String> initModelCommonFormsMap = new HashMap<>();
        Map<String, String> initModelCommonMenusMap = new HashMap<>();

        // first resolve value from the origin theme
        Element originThemeElement = UtilXml.firstChildElement(themeElement, "extends");
        ModelTheme originTheme = null;
        if (originThemeElement != null) {
            originTheme = ThemeFactory.getModelThemeFromLocation(originThemeElement.getAttribute("location"));
        }

        if (originTheme != null) {
            initWidgetPropertiesMap.put("defaultViewSize", originTheme.defaultViewSize);
            initWidgetPropertiesMap.put("autocompleterDefaultViewSize", originTheme.autocompleterDefaultViewSize);
            initWidgetPropertiesMap.put("autocompleterDefaultMinLength", originTheme.autocompleterDefaultMinLength);
            initWidgetPropertiesMap.put("autocompleterDefaultDelay", originTheme.autocompleterDefaultDelay);
            initWidgetPropertiesMap.put("autocompleterDisplayReturnField", originTheme.autocompleterDisplayReturnField);
            initWidgetPropertiesMap.put("lookupPosition", originTheme.lookupPosition);
            initWidgetPropertiesMap.put("lookupWidth", originTheme.lookupWidth);
            initWidgetPropertiesMap.put("lookupHeight", originTheme.lookupHeight);
            initWidgetPropertiesMap.put("lookupShowDescription", originTheme.lookupShowDescription);
            initWidgetPropertiesMap.put("linkDefaultLayeredModalWidth", originTheme.linkDefaultLayeredModalWidth);
            initWidgetPropertiesMap.put("linkDefaultLayeredModalHeight", originTheme.linkDefaultLayeredModalHeight);
            initWidgetPropertiesMap.put("linkDefaultLayeredDrawerWidth", originTheme.linkDefaultLayeredDrawerWidth);

            // resolve all decicate properties from origin and sucharge by the present dedicate properties
            if (originTheme.themePropertiesMap != null) {
                for (String key : originTheme.themePropertiesMap.keySet()) {
                    initThemePropertiesMap.put(key, SerializationUtils.clone((Serializable) originTheme.themePropertiesMap.get(key)));
                }
            }

            // the named entries of the lists are inherited with the lists
            if (originTheme.namedListEntries != null) {
                for (Map.Entry<String, Map<String, String>> entries : originTheme.namedListEntries.entrySet()) {
                    initNamedListEntries.put(entries.getKey(), new HashMap<>(entries.getValue()));
                }
            }

            // Add modelTemplate present on origin and not on this
            if (originTheme.modelTemplateMap != null) {
                initModelTemplateMap = UtilMisc.makeMapWritable(originTheme.modelTemplateMap);
            }
            if (originTheme.modelCommonScreensMap != null) {
                initModelCommonScreensMap = UtilMisc.makeMapWritable(originTheme.modelCommonScreensMap);
            }
            if (originTheme.modelCommonFormsMap != null) {
                initModelCommonFormsMap = UtilMisc.makeMapWritable(originTheme.modelCommonFormsMap);
            }
            if (originTheme.modelCommonMenusMap != null) {
                initModelCommonMenusMap = UtilMisc.makeMapWritable(originTheme.modelCommonMenusMap);
            }
        }

        //second collect value from XML and surcharge
        for (Element childElement : UtilXml.childElementList(themeElement)) {
            switch (childElement.getNodeName()) {
            case "widget-properties":
                addWidgetProperties(initWidgetPropertiesMap, childElement);
                break;
            case "visual-themes":
                for (Element visualTheme : UtilXml.childElementList(childElement)) {
                    initVisualThemes.put(visualTheme.getAttribute("id"), new VisualTheme(this, visualTheme));
                }
                break;
            case "theme-properties":
                for (Element property : UtilXml.childElementList(childElement)) {
                    addThemeProperty(initThemePropertiesMap, initNamedListEntries, property);
                }
                break;
            case "templates":
                for (Element template : UtilXml.childElementList(childElement)) {
                    String modelTemplateName = template.getAttribute("name");
                    if (initModelTemplateMap.containsKey(modelTemplateName)) {
                        ModelTemplate surchargeModelTemplate = new ModelTemplate(template);
                        ModelTemplate originModelTemplate = initModelTemplateMap.get(modelTemplateName);
                        initModelTemplateMap.put(modelTemplateName, new ModelTemplate(surchargeModelTemplate, originModelTemplate));
                    } else {
                        initModelTemplateMap.put(modelTemplateName, new ModelTemplate(template));
                    }
                }
                break;
            case "common-screens":
                for (Element screenPurpose : UtilXml.childElementList(childElement)) {
                    String defaultLocation = screenPurpose.getAttribute("default-location");
                    for (Element screen : UtilXml.childElementList(screenPurpose)) {
                        String name = screen.getAttribute("name");
                        String location = screen.getAttribute("location");
                        if (UtilValidate.isEmpty(location)) {
                            location = defaultLocation;
                        }
                        if (UtilValidate.isEmpty(location)) {
                            Debug.logWarning("We can resolve the screen location " + name + " in the theme " + this.name + " so no added it", MODULE);
                            continue;
                        }
                        initModelCommonScreensMap.put(name, location);
                    }
                }
                break;
            case "common-forms":
                for (Element formPurpose : UtilXml.childElementList(childElement)) {
                    String defaultLocation = formPurpose.getAttribute("default-location");
                    for (Element form : UtilXml.childElementList(formPurpose)) {
                        String name = form.getAttribute("name");
                        String location = form.getAttribute("location");
                        if (UtilValidate.isEmpty(location)) {
                            location = defaultLocation;
                        }
                        if (UtilValidate.isEmpty(location)) {
                            Debug.logWarning("We can resolve the form location " + name + " in the theme " + this.name + " so no added it", MODULE);
                            continue;
                        }
                        initModelCommonFormsMap.put(name, location);
                    }
                }
                break;
            case "common-menus":
                for (Element menuPurpose : UtilXml.childElementList(childElement)) {
                    String defaultLocation = menuPurpose.getAttribute("default-location");
                    for (Element menu : UtilXml.childElementList(menuPurpose)) {
                        String name = menu.getAttribute("name");
                        String location = menu.getAttribute("location");
                        if (UtilValidate.isEmpty(location)) {
                            location = defaultLocation;
                        }
                        if (UtilValidate.isEmpty(location)) {
                            Debug.logWarning("We can resolve the menu location " + name + " in the theme " + this.name + " so no added it", MODULE);
                            continue;
                        }
                        initModelCommonMenusMap.put(name, location);
                    }
                }
                break;
            }
        }

        // now store all values on final variable
        this.defaultViewSize = (Integer) initWidgetPropertiesMap.get("defaultViewSize");
        this.autocompleterDefaultViewSize = (Integer) initWidgetPropertiesMap.get("autocompleterDefaultViewSize");
        this.autocompleterDefaultMinLength = (Integer) initWidgetPropertiesMap.get("autocompleterDefaultMinLength");
        this.autocompleterDefaultDelay = (Integer) initWidgetPropertiesMap.get("autocompleterDefaultDelay");
        this.autocompleterDisplayReturnField = (Boolean) initWidgetPropertiesMap.get("autocompleterDisplayReturnField");
        this.lookupShowDescription = (String) initWidgetPropertiesMap.get("lookupShowDescription");
        this.lookupPosition = (String) initWidgetPropertiesMap.get("lookupPosition");
        this.lookupWidth = (Integer) initWidgetPropertiesMap.get("lookupWidth");
        this.lookupHeight = (Integer) initWidgetPropertiesMap.get("lookupHeight");
        this.linkDefaultLayeredModalWidth = (Integer) initWidgetPropertiesMap.get("linkDefaultLayeredModalWidth");
        this.linkDefaultLayeredModalHeight = (Integer) initWidgetPropertiesMap.get("linkDefaultLayeredModalHeight");
        this.linkDefaultLayeredDrawerWidth = (Integer) initWidgetPropertiesMap.get("linkDefaultLayeredDrawerWidth") != null
                ? (Integer) initWidgetPropertiesMap.get("linkDefaultLayeredDrawerWidth") : this.linkDefaultLayeredModalWidth;
        this.visualThemes = Collections.unmodifiableMap(initVisualThemes);
        this.themePropertiesMap = Collections.unmodifiableMap(initThemePropertiesMap);
        this.namedListEntries = Collections.unmodifiableMap(initNamedListEntries);
        this.modelTemplateMap = Collections.unmodifiableMap(initModelTemplateMap);
        this.modelCommonScreensMap = Collections.unmodifiableMap(initModelCommonScreensMap);
        this.modelCommonFormsMap = Collections.unmodifiableMap(initModelCommonFormsMap);
        this.modelCommonMenusMap = Collections.unmodifiableMap(initModelCommonMenusMap);
    }

    /**
     * Gets name.
     * @return the name
     */
    public String getName() {
        return name;
    }

    /**
     * Gets visual theme ids.
     * @return the visual theme ids
     */
    public List<String> getVisualThemeIds() {
        return new ArrayList<>(visualThemes.keySet());
    }

    /**
     * Gets visual theme.
     * @param visualThemeId the visual theme id
     * @return the visual theme
     */
    public VisualTheme getVisualTheme(String visualThemeId) {
        return visualThemes.get(visualThemeId);
    }

    /**
     * Gets default view size.
     * @return the default view size
     */
    public Integer getDefaultViewSize() {
        return defaultViewSize;
    }

    /**
     * Gets autocompleter default view size.
     * @return the autocompleter default view size
     */
    public Integer getAutocompleterDefaultViewSize() {
        return autocompleterDefaultViewSize;
    }

    /**
     * Gets autocompleter default min length.
     * @return the autocompleter default min length
     */
    public Integer getAutocompleterDefaultMinLength() {
        return autocompleterDefaultMinLength;
    }

    /**
     * Gets autocompleter display return field.
     * @return the autocompleter display return field
     */
    public Boolean getAutocompleterDisplayReturnField() {
        return autocompleterDisplayReturnField;
    }

    /**
     * Gets autocompleter default delay.
     * @return the autocompleter default delay
     */
    public Integer getAutocompleterDefaultDelay() {
        return autocompleterDefaultDelay;
    }

    /**
     * Gets link default layered modal height.
     * @return the link default layered modal height
     */
    public Integer getLinkDefaultLayeredModalHeight() {
        return linkDefaultLayeredModalHeight;
    }

    /**
     * Gets link default layered modal width.
     * @return the link default layered modal width
     */
    public Integer getLinkDefaultLayeredModalWidth() {
        return linkDefaultLayeredModalWidth;
    }

    /**
     * Gets link default layered drawer width. Falls back to the layered modal width when not set.
     * @return the link default layered drawer width
     */
    public Integer getLinkDefaultLayeredDrawerWidth() {
        return linkDefaultLayeredDrawerWidth;
    }

    /**
     * Gets lookup height.
     * @return the lookup height
     */
    public Integer getLookupHeight() {
        return lookupHeight;
    }

    /**
     * Gets lookup width.
     * @return the lookup width
     */
    public Integer getLookupWidth() {
        return lookupWidth;
    }

    /**
     * Gets lookup position.
     * @return the lookup position
     */
    public String getLookupPosition() {
        return lookupPosition;
    }

    /**
     * Gets lookup show description.
     * @return the lookup show description
     */
    public String getLookupShowDescription() {
        return lookupShowDescription;
    }

    /**
     * for a map preloaded with the origin values, surcharge them from xml definition
     * @param initWidgetPropertiesMap
     * @param widgetProperties
     */
    private static void addWidgetProperties(Map<String, Object> initWidgetPropertiesMap, Element widgetProperties) {
        for (Element childElement : UtilXml.childElementList(widgetProperties)) {
            switch (childElement.getNodeName()) {
            case "default-view-size":
                initWidgetPropertiesMap.put("defaultViewSize", Integer.valueOf(childElement.getAttribute("value")));
                break;
            case "autocompleter":
                initWidgetPropertiesMap.put("autocompleterDefaultDelay", Integer.valueOf(childElement.getAttribute("default-delay")));
                initWidgetPropertiesMap.put("autocompleterDefaultMinLength", Integer.valueOf(childElement.getAttribute("default-min-lenght")));
                initWidgetPropertiesMap.put("autocompleterDefaultViewSize", Integer.valueOf(childElement.getAttribute("default-view-size")));
                initWidgetPropertiesMap.put("autocompleterDisplayReturnField", "true"
                        .equalsIgnoreCase(childElement.getAttribute("display-return-field")));
                break;
            case "lookup":
                initWidgetPropertiesMap.put("lookupPosition", childElement.getAttribute("position"));
                initWidgetPropertiesMap.put("lookupHeight", Integer.valueOf(childElement.getAttribute("height")));
                initWidgetPropertiesMap.put("lookupWidth", Integer.valueOf(childElement.getAttribute("width")));
                initWidgetPropertiesMap.put("lookupShowDescription", childElement.getAttribute("show-description"));
                break;
            case "layered-modal":
                initWidgetPropertiesMap.put("linkDefaultLayeredModalHeight", Integer.valueOf(childElement.getAttribute("height")));
                initWidgetPropertiesMap.put("linkDefaultLayeredModalWidth", Integer.valueOf(childElement.getAttribute("width")));
                break;
            case "layered-drawer":
                initWidgetPropertiesMap.put("linkDefaultLayeredDrawerWidth", Integer.valueOf(childElement.getAttribute("width")));
                break;
            }
        }
    }

    /**
     * for a map preloaded with the theme properties values, surcharge them from xml definition.
     * A property that appends to a list (VT_HDR_JAVASCRIPT['add']) can be given an id: a theme that extends this one
     * replaces the entry by declaring the same id with another value, or removes it with an empty value.
     * @param initThemePropertiesMap
     * @param initNamedListEntries the ids of the entries of the list properties
     * @param property
     */
    private void addThemeProperty(Map<String, Object> initThemePropertiesMap,
            Map<String, Map<String, String>> initNamedListEntries, Element property) {
        String propertyName = property.getAttribute("name");
        String entryId = property.getAttribute("id");
        if (UtilValidate.isNotEmpty(entryId)) {
            Matcher listAppend = LIST_APPEND.matcher(propertyName);
            if (listAppend.matches()) {
                putNamedListEntry(initThemePropertiesMap, initNamedListEntries, listAppend.group(1), entryId,
                        property.getAttribute("value"));
                return;
            }
            Debug.logWarning("The id " + entryId + " is only supported on the properties that append to a list (name['add']),"
                    + " ignored for the property " + propertyName + " on theme " + this.name, MODULE);
        }
        FlexibleMapAccessor<Object> name = FlexibleMapAccessor.getInstance(propertyName);
        String value = property.getAttribute("value");
        String type = property.getAttribute("type");
        if (UtilValidate.isEmpty(type) || type.endsWith("String")) {
            name.put(initThemePropertiesMap, value);
        } else {
            try {
                name.put(initThemePropertiesMap, ObjectType.simpleTypeOrObjectConvert(value, type, null, null));
            } catch (GeneralException e) {
                Debug.logError("Impossible to parse the value " + value + " to type " + type
                        + " for the property " + name + " on theme " + this.name, MODULE);
            }
        }
    }

    /**
     * Adds an entry with an id to a list property, or replaces (new value) or removes (empty value) the entry that
     * has the same id, inherited from the theme that this theme extends.
     */
    @SuppressWarnings("unchecked")
    private static void putNamedListEntry(Map<String, Object> themeProperties,
            Map<String, Map<String, String>> namedListEntries, String listName, String entryId, String value) {
        Map<String, String> ids = namedListEntries.computeIfAbsent(listName, key -> new HashMap<>());
        String previous = ids.get(entryId);
        Object list = themeProperties.get(listName);
        if (previous != null && list instanceof List) {
            List<Object> entries = (List<Object>) list;
            int index = entries.indexOf(previous);
            if (index >= 0) {
                if (UtilValidate.isEmpty(value)) {
                    entries.remove(index);
                    ids.remove(entryId);
                } else {
                    entries.set(index, value);
                    ids.put(entryId, value);
                }
                return;
            }
        }
        if (UtilValidate.isEmpty(value)) {
            return; // nothing to remove
        }
        FlexibleMapAccessor.getInstance(listName + "['add']").put(themeProperties, value);
        ids.put(entryId, value);
    }

    /**
     * Gets property.
     * @param propertyName the property name
     * @return the property
     */
    public Object getProperty(String propertyName) {
        if (!themePropertiesMap.containsKey(propertyName)
                || themePropertiesMap.get(propertyName) == null) {
            return "";
        }
        return themePropertiesMap.get(propertyName);
    }

    /**
     * return the themes properties like VisualThemesRessources, keep the name for understanding compatibility
     * @return
     */
    public Map<String, Object> getThemeResources() {
        return themePropertiesMap;
    }

    /**
     * Gets type.
     * @param name the name
     * @return the type
     */
    public String getType(String name) {
        ModelTemplate modelTemplate = modelTemplateMap.get(name);
        if (modelTemplate != null) {
            return modelTemplate.getType();
        }
        return null;
    }

    /**
     * Gets encoder.
     * @param name the name
     * @return the encoder
     */
    public String getEncoder(String name) {
        ModelTemplate modelTemplate = modelTemplateMap.get(name);
        if (modelTemplate != null) {
            return modelTemplate.getEncoder();
        }
        return null;
    }

    /**
     * Gets compress.
     * @param name the name
     * @return the compress
     */
    public String getCompress(String name) {
        ModelTemplate modelTemplate = modelTemplateMap.get(name);
        if (modelTemplate != null) {
            return modelTemplate.getCompress();
        }
        return null;
    }

    /**
     * Gets content type.
     * @param name the name
     * @return the content type
     */
    public String getContentType(String name) {
        ModelTemplate modelTemplate = modelTemplateMap.get(name);
        if (modelTemplate != null) {
            return modelTemplate.getContentType();
        }
        return null;
    }

    /**
     * Gets encoding.
     * @param name the name
     * @return the encoding
     */
    public String getEncoding(String name) {
        ModelTemplate modelTemplate = modelTemplateMap.get(name);
        if (modelTemplate != null) {
            return modelTemplate.getEncoding();
        }
        return null;
    }

    /**
     * Gets screen renderer location.
     * @param name the name
     * @return the screen renderer location
     */
    public String getScreenRendererLocation(String name) {
        ModelTemplate modelTemplate = modelTemplateMap.get(name);
        if (modelTemplate != null) {
            return modelTemplate.getScreenRendererLocation();
        }
        return null;
    }

    /**
     * Gets form renderer location.
     * @param name the name
     * @return the form renderer location
     */
    public String getFormRendererLocation(String name) {
        ModelTemplate modelTemplate = modelTemplateMap.get(name);
        if (modelTemplate != null) {
            return modelTemplate.getFormRendererLocation();
        }
        return null;
    }

    /**
     * Gets tree renderer location.
     * @param name the name
     * @return the tree renderer location
     */
    public String getTreeRendererLocation(String name) {
        ModelTemplate modelTemplate = modelTemplateMap.get(name);
        if (modelTemplate != null) {
            return modelTemplate.getTreeRendererLocation();
        }
        return null;
    }

    /**
     * Gets menu renderer location.
     * @param name the name
     * @return the menu renderer location
     */
    public String getMenuRendererLocation(String name) {
        ModelTemplate modelTemplate = modelTemplateMap.get(name);
        if (modelTemplate != null) {
            return modelTemplate.getMenuRendererLocation();
        }
        return null;
    }

    /**
     * Gets error template location.
     * @param name the name
     * @return the error template location
     */
    public String getErrorTemplateLocation(String name) {
        ModelTemplate modelTemplate = modelTemplateMap.get(name);
        if (modelTemplate != null) {
            return modelTemplate.getErrorTemplateLocation();
        }
        return null;
    }

    /**
     * Gets model common screens.
     * @return the model common screens
     */
    public Map<String, String> getModelCommonScreens() {
        return modelCommonScreensMap;
    }

    /**
     * Gets model common forms.
     * @return the model common forms
     */
    public Map<String, String> getModelCommonForms() {
        return modelCommonFormsMap;
    }

    /**
     * Gets model common menus.
     * @return the model common menus
     */
    public Map<String, String> getModelCommonMenus() {
        return modelCommonMenusMap;
    }

    /**
     * the ModelTemplate class, manage the complexity of macro library definition and the rendering technology
     */
    private class ModelTemplate implements Serializable {
        private final String name;
        private final String type;
        private final String compress;
        private final String encoder;
        private final String contentType;
        private final String encoding;
        private final String screenRendererLocation;
        private final String formRendererLocation;
        private final String menuRendererLocation;
        private final String treeRendererLocation;
        private final String errorTemplateLocation;

        /**
         * Constructor to initialize a ModelTemplate class from xml definition
         * @param template
         */
        ModelTemplate(Element template) {
            this.name = template.getAttribute("name");
            this.type = template.getAttribute("type");
            this.compress = template.getAttribute("compress");
            this.encoder = template.getAttribute("encoder");
            this.contentType = template.getAttribute("contentType");
            this.encoding = template.getAttribute("encoding");

            String screenRendererLocation = null;
            String formRendererLocation = null;
            String menuRendererLocation = null;
            String treeRendererLocation = null;
            String errorTemplateLocation = null;
            for (Element templateFile : UtilXml.childElementList(template)) {
                switch (templateFile.getAttribute("widget")) {
                case "screen":
                    screenRendererLocation = templateFile.getAttribute("location");
                    break;
                case "form":
                    formRendererLocation = templateFile.getAttribute("location");
                    break;
                case "tree":
                    treeRendererLocation = templateFile.getAttribute("location");
                    break;
                case "menu":
                    menuRendererLocation = templateFile.getAttribute("location");
                    break;
                case "error":
                    errorTemplateLocation = templateFile.getAttribute("location");
                    break;
                }
            }
            this.screenRendererLocation = screenRendererLocation;
            this.formRendererLocation = formRendererLocation;
            this.menuRendererLocation = menuRendererLocation;
            this.treeRendererLocation = treeRendererLocation;
            this.errorTemplateLocation = errorTemplateLocation;
        }

        /**
         * Constructor to create a new ModelTemplate from the fusion on two ModelTemplates
         * @param currentModelTemplate
         * @param originModelTemplate
         */
        ModelTemplate(ModelTemplate currentModelTemplate, ModelTemplate originModelTemplate) {
            boolean exist = currentModelTemplate != null;
            this.name = exist ? currentModelTemplate.name : originModelTemplate.name;
            this.type = exist ? currentModelTemplate.type : originModelTemplate.type;
            this.compress = exist && currentModelTemplate.compress != null
                    ? currentModelTemplate.compress
                    : originModelTemplate.compress;
            this.encoder = exist && currentModelTemplate.encoder != null
                    ? currentModelTemplate.encoder
                    : originModelTemplate.encoder;
            this.contentType = exist && currentModelTemplate.contentType != null
                    ? currentModelTemplate.contentType
                    : originModelTemplate.contentType;
            this.encoding = exist && currentModelTemplate.encoding != null
                    ? currentModelTemplate.encoding
                    : originModelTemplate.encoding;
            this.screenRendererLocation = exist && currentModelTemplate.screenRendererLocation != null
                    ? currentModelTemplate.screenRendererLocation
                    : originModelTemplate.screenRendererLocation;
            this.formRendererLocation = exist && currentModelTemplate.formRendererLocation != null
                    ? currentModelTemplate.formRendererLocation
                    : originModelTemplate.formRendererLocation;
            this.treeRendererLocation = exist && currentModelTemplate.treeRendererLocation != null
                    ? currentModelTemplate.treeRendererLocation
                    : originModelTemplate.treeRendererLocation;
            this.menuRendererLocation = exist && currentModelTemplate.menuRendererLocation != null
                    ? currentModelTemplate.menuRendererLocation
                    : originModelTemplate.menuRendererLocation;
            this.errorTemplateLocation = exist && currentModelTemplate.errorTemplateLocation != null
                    ? currentModelTemplate.errorTemplateLocation
                    : originModelTemplate.errorTemplateLocation;
        }
        public String getEncoder() {
            return encoder;
        }
        public String getType() {
            return type;
        }
        public String getCompress() {
            return compress;
        }
        public String getContentType() {
            return contentType;
        }
        public String getEncoding() {
            return encoding;
        }

        public String getScreenRendererLocation() {
            return screenRendererLocation;
        }
        public String getFormRendererLocation() {
            return formRendererLocation;
        }
        public String getTreeRendererLocation() {
            return treeRendererLocation;
        }
        public String getMenuRendererLocation() {
            return menuRendererLocation;
        }
        public String getErrorTemplateLocation() {
            return errorTemplateLocation;
        }
    }
}
